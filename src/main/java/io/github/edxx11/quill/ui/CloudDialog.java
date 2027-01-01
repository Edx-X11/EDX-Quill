package io.github.edxx11.quill.ui;

import io.github.edxx11.quill.cloud.Backups;
import io.github.edxx11.quill.cloud.CloudStore;
import io.github.edxx11.quill.cloud.OnlineStore;
import io.github.edxx11.quill.cloud.SyncedFolders;
import io.github.edxx11.quill.cloud.WebDavStore;
import io.github.edxx11.quill.io.Formats;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.io.File;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;

/** File → Backup and cloud: where copies go. And File → Version history: getting one back. */
final class CloudDialog extends JDialog {

    private static final String HELP = Dialogs.WIKI + "/Backup-and-Cloud";

    private final DocTab window;
    private final Cloud cloud = Cloud.get();
    private final JPanel body = new JPanel();

    CloudDialog(DocTab window) {
        super(window.window(), "Backup and cloud", ModalityType.APPLICATION_MODAL);
        this.window = window;
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.setBackground(Theme.NIGHT2);
        body.setBorder(BorderFactory.createEmptyBorder(16, 20, 8, 20));
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(Theme.NIGHT2);
        JScrollPane scroll = new JScrollPane(body);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(Theme.NIGHT2);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        root.add(scroll, BorderLayout.CENTER);
        JPanel buttons = new JPanel(new BorderLayout());
        buttons.setOpaque(false);
        buttons.setBorder(BorderFactory.createEmptyBorder(8, 14, 14, 14));
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        left.setOpaque(false);
        left.add(button("How it works", () -> Dialogs.browse(HELP)));
        left.add(button("Back up now", () -> {
            window.backUpNow();
            fill();
        }));
        buttons.add(left, BorderLayout.WEST);
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        right.setOpaque(false);
        JButton done = button("Done", this::dispose);
        done.setBackground(Theme.DEEP_ROSE);
        done.setForeground(Theme.ON_ACCENT);
        right.add(done);
        buttons.add(right, BorderLayout.EAST);
        root.add(buttons, BorderLayout.SOUTH);
        setContentPane(root);
        getRootPane().setDefaultButton(done);
        getRootPane().registerKeyboardAction(e -> dispose(), KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW);
        fill();
        setSize(620, 600);
        setLocationRelativeTo(window.window());
    }

    private static JButton button(String text, Runnable r) {
        JButton b = new JButton(text);
        b.addActionListener(e -> r.run());
        return b;
    }

    private void fill() {
        cloud.refresh();
        body.removeAll();
        text("Each time you save, EDX Quill puts a dated copy of the document in every place that's ticked here. Nothing is uploaded until you tick something.", Theme.INK);
        heading("Synced folders on this computer");
        List<SyncedFolders.Synced> found = cloud.synced();
        if (found.isEmpty()) {
            text("No Google Drive, OneDrive, Dropbox or iCloud Drive folder was found. Install the service's own app and sign in there, and it shows up here.", Theme.DIM);
        }
        for (SyncedFolders.Synced s : found) row(s.id(), s.label(), s.path().toString(), null);
        Settings settings = Settings.get();
        row("folder", "Another folder", settings.backupFolder.isBlank() ? "Any folder: a USB drive, a network drive, or another sync app's" : settings.backupFolder,
                button(settings.backupFolder.isBlank() ? "Choose…" : "Change…", this::chooseFolder));
        heading("Your own drive");
        WebDavStore drive = cloud.drive();
        row(drive == null ? null : WebDavStore.ID, drive == null ? "EDX Drive, NAS or Nextcloud" : drive.label(),
                drive == null ? "Any drive with a WebDAV address" : "Connected", drive == null ? button("Connect…", this::connectDrive) : button("Disconnect", () -> {
                    try {
                        WebDavStore.save(Settings.folder(), null);
                    } catch (java.io.IOException e) {
                        JOptionPane.showMessageDialog(this, e.getMessage(), "Couldn't disconnect", JOptionPane.WARNING_MESSAGE);
                    }
                    cloud.set(WebDavStore.ID, false);
                    fill();
                }));
        heading("Connected directly");
        text("Without the service's app on this computer. You sign in on the service's own web page, and EDX Quill can only reach the folder it makes.", Theme.DIM);
        for (OnlineStore o : cloud.online()) {
            boolean ready = o.auth().configured();
            boolean in = ready && o.auth().signedIn();
            JButton b = !ready ? button("Set up…", () -> keys(o)) : in ? button("Disconnect", () -> {
                o.auth().signOut();
                cloud.set(o.id(), false);
                fill();
            }) : button("Connect…", () -> connect(o));
            row(in ? o.id() : null, o.label(), !ready ? "Needs an app key of your own first" : in ? "Connected" : "Not connected", b);
        }
        text("iCloud Drive has no way in for other makers' apps on Windows and Linux, so it works through its synced folder above.", Theme.DIM);
        heading("How many");
        JPanel keep = line();
        JSpinner n = new JSpinner(new SpinnerNumberModel(settings.backupKeep, 1, 500, 1));
        n.addChangeListener(e -> {
            settings.backupKeep = (Integer) n.getValue();
            settings.save();
        });
        keep.add(new JLabel("Keep the newest"));
        keep.add(n);
        keep.add(new JLabel("copies of each document (counts from the next start)"));
        body.add(keep);
        body.add(Box.createVerticalGlue());
        body.revalidate();
        body.repaint();
    }

    private void heading(String s) {
        JLabel l = new JLabel(s);
        l.setFont(new Font(Theme.HEADING_FONT, Font.BOLD, 17));
        l.setForeground(Theme.ROSE);
        l.setAlignmentX(LEFT_ALIGNMENT);
        l.setBorder(BorderFactory.createEmptyBorder(16, 0, 4, 0));
        body.add(l);
    }

    private void text(String s, java.awt.Color c) {
        JLabel l = new JLabel("<html><div style='width:420px'>" + s + "</div></html>");
        l.setForeground(c);
        l.setAlignmentX(LEFT_ALIGNMENT);
        l.setBorder(BorderFactory.createEmptyBorder(2, 0, 4, 0));
        body.add(l);
    }

    private static JPanel line() {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        p.setOpaque(false);
        p.setAlignmentX(LEFT_ALIGNMENT);
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
        return p;
    }

    /** One place: a tick box (unless it isn't ready), what it is, what last happened there, and a button. */
    private void row(String id, String label, String detail, JButton b) {
        JPanel p = new JPanel(new BorderLayout(10, 0));
        p.setOpaque(false);
        p.setAlignmentX(LEFT_ALIGNMENT);
        p.setBorder(BorderFactory.createEmptyBorder(5, 0, 5, 0));
        JPanel words = new JPanel(new GridLayout(0, 1));
        words.setOpaque(false);
        boolean usable = id != null && !(id.equals("folder") && Settings.get().backupFolder.isBlank());
        if (usable) {
            JCheckBox c = new JCheckBox(label, cloud.on(id));
            c.setOpaque(false);
            c.addActionListener(e -> cloud.set(id, c.isSelected()));
            words.add(c);
        } else {
            JLabel l = new JLabel(label);
            l.setBorder(BorderFactory.createEmptyBorder(0, 4, 0, 0));
            words.add(l);
        }
        for (String s : new String[]{detail, id == null ? "" : cloud.news(id)}) {
            if (s.isEmpty()) continue;
            JLabel l = new JLabel(s.length() > 80 ? s.substring(0, 79) + "…" : s);
            l.setToolTipText(s);
            l.setFont(Theme.ui(Font.PLAIN, 12));
            l.setForeground(s.startsWith("Couldn't") ? Theme.THUNDER : Theme.DIM);
            l.setBorder(BorderFactory.createEmptyBorder(0, usable ? 24 : 4, 0, 0));
            words.add(l);
        }
        p.add(words, BorderLayout.CENTER);
        if (b != null) {
            JPanel e = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
            e.setOpaque(false);
            e.add(b);
            p.add(e, BorderLayout.EAST);
        }
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, p.getPreferredSize().height));
        body.add(p);
    }

    private void chooseFolder() {
        JFileChooser c = new JFileChooser(Settings.get().backupFolder.isBlank() ? null : new File(Settings.get().backupFolder));
        c.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        c.setDialogTitle("Choose a backup folder");
        if (c.showDialog(this, "Use this folder") != JFileChooser.APPROVE_OPTION) return;
        Settings.get().backupFolder = c.getSelectedFile().getAbsolutePath();
        cloud.set("folder", true);
        fill();
    }

    /** Asks for an EDX Drive's or other WebDAV drive's address, and tries it. */
    private void connectDrive() {
        JTextField url = new JTextField("https://", 30);
        JTextField user = new JTextField(30);
        javax.swing.JPasswordField pass = new javax.swing.JPasswordField(30);
        JPanel p = new JPanel(new GridLayout(0, 1, 0, 6));
        p.add(new JLabel("<html><div style='width:360px'>In EDX Drive, the address is in Settings, under \u201cOn your other devices\u201d. It ends in /dav/. If you use two-step sign-in there, make an app password for EDX Quill.</div></html>"));
        p.add(new JLabel("Address"));
        p.add(url);
        p.add(new JLabel("Name"));
        p.add(user);
        p.add(new JLabel("Password"));
        p.add(pass);
        while (Dialogs.ask(this, "Connect your own drive", p, "Connect")) {
            if (tryDrive(new WebDavStore.Account(url.getText().strip(), user.getText().strip(), new String(pass.getPassword()), ""))) return;
        }
    }

    private boolean tryDrive(WebDavStore.Account a) {
        JDialog d = new JOptionPane("Connecting\u2026", JOptionPane.INFORMATION_MESSAGE, JOptionPane.DEFAULT_OPTION, null, new Object[]{"Cancel"}).createDialog(this, "Your own drive");
        SwingWorker<WebDavStore.Account, Void> w = new SwingWorker<>() {
            @Override
            protected WebDavStore.Account doInBackground() throws Exception {
                return WebDavStore.connect(a);
            }

            @Override
            protected void done() {
                d.dispose();
            }
        };
        w.execute();
        d.setVisible(true);
        if (!w.isDone()) {
            w.cancel(true);
            return false;
        }
        try {
            WebDavStore.save(Settings.folder(), w.get());
            cloud.set(WebDavStore.ID, true);
            fill();
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException e) {
            if (e.getCause() instanceof WebDavStore.Stranger s) {
                Object[] options = {"It matches", "Cancel"};
                int r = JOptionPane.showOptionDialog(this, "<html><div style='width:400px'>Nobody vouches for this drive's certificate, which is normal at home. Check that EDX Drive's Settings show the same fingerprint:<br><br><code>"
                        + s.fingerprint.replace(":", ":\u200b") + "</code><br><br>It's remembered, so you'll be told if it ever changes.</div></html>", "Is this your drive?",
                        JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, options, options[1]);
                return r == 0 && tryDrive(new WebDavStore.Account(a.url(), a.user(), a.password(), s.fingerprint));
            }
            JOptionPane.showMessageDialog(this, e.getCause().getMessage(), "Couldn't connect", JOptionPane.WARNING_MESSAGE);
        } catch (java.io.IOException e) {
            JOptionPane.showMessageDialog(this, e.getMessage(), "Couldn't save that", JOptionPane.WARNING_MESSAGE);
        }
        return false;
    }

    /** Asks for the person's own app key, for services this copy came without one for. */
    private void keys(OnlineStore o) {
        if (askKeys(this, o)) fill();
    }

    /** Asks for a key and keeps it; false if none was given. */
    static boolean askKeys(Component parent, OnlineStore o) {
        String service = o.id().replace("-online", "");
        JPanel p = new JPanel(new GridLayout(0, 1, 0, 6));
        p.add(new JLabel("<html><div style='width:360px'>To connect directly, " + o.label() + " wants to know which app is asking. You make a free app key on its developer site once, and paste it here. "
                + "The wiki shows each step.</div></html>"));
        JTextField id = new JTextField(Settings.get().cloudKeys.getOrDefault(service + ".id", ""), 30);
        p.add(new JLabel(service.equals("dropbox") ? "App key" : "Client ID"));
        p.add(id);
        JTextField secret = new JTextField(Settings.get().cloudKeys.getOrDefault("google.secret", ""), 30);
        if (service.equals("google")) {
            p.add(new JLabel("Client secret"));
            p.add(secret);
        }
        p.add(button("Show me how", () -> Dialogs.browse(HELP + "#connecting-directly")));
        if (!Dialogs.ask(parent, "Set up " + o.label(), p, "Save key") || id.getText().isBlank()) return false;
        Map<String, String> k = Settings.get().cloudKeys;
        k.put(service + ".id", id.getText().strip());
        if (service.equals("google")) k.put("google.secret", secret.getText().strip());
        Settings.get().save();
        Cloud.get().refresh();
        return true;
    }

    private void connect(OnlineStore o) {
        if (signIn(this, o)) cloud.set(o.id(), true);
        fill();
    }

    /** Waits while the person signs in on the service's own page. True once they have. */
    static boolean signIn(Component parent, OnlineStore o) {
        boolean[] in = {false};
        JOptionPane waiting = new JOptionPane("Finish signing in to " + o.label() + " in your web browser.\nThis closes by itself when you're connected.", JOptionPane.INFORMATION_MESSAGE,
                JOptionPane.DEFAULT_OPTION, null, new Object[]{"Cancel"});
        JDialog d = waiting.createDialog(parent, "Connecting to " + o.label());
        SwingWorker<Void, Void> w = new SwingWorker<>() {
            @Override
            protected Void doInBackground() throws Exception {
                o.signIn(u -> SwingUtilities.invokeLater(() -> Dialogs.browse(u.toString())));
                return null;
            }

            @Override
            protected void done() {
                d.dispose();
                if (isCancelled()) return;
                try {
                    get();
                    in[0] = true;
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException e) {
                    JOptionPane.showMessageDialog(parent, e.getCause().getMessage(), "Couldn't connect to " + o.label(), JOptionPane.WARNING_MESSAGE);
                }
            }
        };
        w.execute();
        d.setVisible(true);
        if (!w.isDone()) w.cancel(true);
        return in[0];
    }

    // --------------------------------------------------------------------------------- version history

    /** Lists a document's saved versions, here and in the cloud, and opens the chosen one as a copy. */
    static void history(DocTab window, Path file) {
        JDialog d = new JDialog(window.window(), "Version history: " + file.getFileName(), ModalityType.APPLICATION_MODAL);
        List<CloudStore> stores = new ArrayList<>(List.of(Cloud.get().history()));
        stores.addAll(Cloud.get().stores());
        JComboBox<String> where = new JComboBox<>(stores.stream().map(CloudStore::label).toArray(String[]::new));
        DefaultListModel<CloudStore.Item> model = new DefaultListModel<>();
        JList<CloudStore.Item> list = new JList<>(model);
        JLabel note = new JLabel(" ");
        note.setForeground(Theme.DIM);
        DateTimeFormatter f = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.FULL, FormatStyle.MEDIUM);
        list.setCellRenderer(new javax.swing.DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> l, Object v, int i, boolean sel, boolean focus) {
                super.getListCellRendererComponent(l, v, i, sel, focus);
                CloudStore.Item it = (CloudStore.Item) v;
                LocalDateTime t = Backups.when(it.name());
                setText((t == null ? it.name() : f.format(t)) + "    " + Math.max(1, it.size() / 1024) + " KB");
                setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
                return this;
            }
        });
        JButton open = new JButton("Open as a copy");
        open.setEnabled(false);
        list.addListSelectionListener(e -> open.setEnabled(list.getSelectedValue() != null));
        Runnable load = () -> {
            CloudStore s = stores.get(where.getSelectedIndex());
            model.clear();
            note.setText("Looking…");
            new SwingWorker<List<CloudStore.Item>, Void>() {
                @Override
                protected List<CloudStore.Item> doInBackground() throws Exception {
                    return Backups.copies(s == Cloud.get().history() ? Cloud.key(file) : DocTab.stripExtension(file.getFileName().toString()), s);
                }

                @Override
                protected void done() {
                    try {
                        model.addAll(get());
                        note.setText(model.isEmpty() ? "No versions here yet: one is kept each time you save." : " ");
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } catch (ExecutionException e) {
                        note.setText("Couldn't look: " + e.getCause().getMessage());
                    }
                }
            }.execute();
        };
        where.addActionListener(e -> load.run());
        Runnable show = () -> {
            CloudStore.Item it = list.getSelectedValue();
            if (it == null) return;
            CloudStore s = stores.get(where.getSelectedIndex());
            note.setText("Opening…");
            new SwingWorker<Formats.Opened, Void>() {
                @Override
                protected Formats.Opened doInBackground() throws Exception {
                    byte[] data = s.get(it);
                    Formats.Kind k = Formats.sniff(data, it.name());
                    return new Formats.Opened(Formats.read(data, k), k);
                }

                @Override
                protected void done() {
                    try {
                        Formats.Opened o = get();
                        d.dispose();
                        LocalDateTime t = Backups.when(it.name());
                        String name = DocTab.stripExtension(file.getFileName().toString()) + (t == null ? "" : " (" + t.toLocalDate() + " " + String.format("%02d.%02d", t.getHour(), t.getMinute()) + ")");
                        QuillApp.newWindow().showDownloaded(o.doc(), name, "An earlier version: save it to keep it");
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } catch (ExecutionException e) {
                        note.setText("Couldn't open it: " + e.getCause().getMessage());
                    }
                }
            }.execute();
        };
        open.addActionListener(e -> show.run());
        list.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2) show.run();
            }
        });
        JPanel root = new JPanel(new BorderLayout(0, 10));
        root.setBackground(Theme.NIGHT2);
        root.setBorder(BorderFactory.createEmptyBorder(16, 18, 14, 18));
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        top.setOpaque(false);
        top.add(new JLabel("Versions kept on"));
        top.add(where);
        root.add(top, BorderLayout.NORTH);
        root.add(new JScrollPane(list), BorderLayout.CENTER);
        JPanel bottom = new JPanel(new BorderLayout());
        bottom.setOpaque(false);
        bottom.add(note, BorderLayout.CENTER);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        JButton close = new JButton("Close");
        close.addActionListener(e -> d.dispose());
        open.setBackground(Theme.DEEP_ROSE);
        open.setForeground(Theme.ON_ACCENT);
        buttons.add(close);
        buttons.add(open);
        bottom.add(buttons, BorderLayout.EAST);
        root.add(bottom, BorderLayout.SOUTH);
        d.setContentPane(root);
        d.getRootPane().registerKeyboardAction(e -> d.dispose(), KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW);
        d.setSize(560, 460);
        d.setLocationRelativeTo(window.window());
        load.run();
        d.setVisible(true);
    }

}
