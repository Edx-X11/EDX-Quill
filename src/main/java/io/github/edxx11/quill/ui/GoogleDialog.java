package io.github.edxx11.quill.ui;

import io.github.edxx11.quill.cloud.OnlineStore.Google;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;

/** The windows for Google Docs: choosing one to open, connecting, and waiting for Google. */
final class GoogleDialog {

    private GoogleDialog() {
    }

    /** What to open: one of the person's own Google Docs, or a link. */
    record Choice(Google.Document mine, String link) {
    }

    /** Asks which Google Doc to open. Lists the ones EDX Quill made when it's connected. */
    static Choice choose(Component parent, String copied) {
        Google google = Cloud.get().google();
        JPanel p = new JPanel(new BorderLayout(0, 10));
        JPanel top = new JPanel(new BorderLayout(0, 6));
        top.setOpaque(false);
        top.add(new JLabel("<html><div style='width:400px'>Paste the link to a Google Doc that\u2019s shared with \u201cAnyone with the link\u201d."
                + (google == null ? " For a private one, use File \u2192 Download \u2192 Microsoft Word (.docx) in Google Docs." : "") + "</div></html>"), BorderLayout.NORTH);
        JTextField link = new JTextField(copied, 34);
        link.getAccessibleContext().setAccessibleName("Link to a Google Doc");
        top.add(link, BorderLayout.CENTER);
        p.add(top, BorderLayout.NORTH);
        JList<Google.Document> list = new JList<>(new DefaultListModel<>());
        SwingWorker<List<Google.Document>, Void> w = null;
        if (google != null) {
            JPanel mine = new JPanel(new BorderLayout(0, 6));
            mine.setOpaque(false);
            JLabel title = new JLabel("Or choose one that EDX Quill saved. Looking\u2026");
            mine.add(title, BorderLayout.NORTH);
            DateTimeFormatter f = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withZone(ZoneId.systemDefault());
            list.setCellRenderer(new javax.swing.DefaultListCellRenderer() {
                @Override
                public Component getListCellRendererComponent(JList<?> l, Object v, int i, boolean sel, boolean focus) {
                    super.getListCellRendererComponent(l, v, i, sel, focus);
                    Google.Document d = (Google.Document) v;
                    putClientProperty("html.disable", true);   // names come from the web
                    setText(d.name() + "    " + f.format(d.modified()) + (d.by().isEmpty() ? "" : ", " + d.by()));
                    setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
                    return this;
                }
            });
            list.addListSelectionListener(e -> {
                if (!list.isSelectionEmpty()) link.setText("");
            });
            list.addMouseListener(new java.awt.event.MouseAdapter() {
                @Override
                public void mouseClicked(java.awt.event.MouseEvent e) {
                    if (e.getClickCount() == 2 && !list.isSelectionEmpty() && javax.swing.SwingUtilities.getRootPane(list).getDefaultButton() != null) javax.swing.SwingUtilities.getRootPane(list).getDefaultButton().doClick();
                }
            });
            link.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
                @Override
                public void insertUpdate(javax.swing.event.DocumentEvent e) {
                    list.clearSelection();
                }

                @Override
                public void removeUpdate(javax.swing.event.DocumentEvent e) {
                }

                @Override
                public void changedUpdate(javax.swing.event.DocumentEvent e) {
                }
            });
            JScrollPane scroll = new JScrollPane(list);
            scroll.setPreferredSize(new Dimension(520, 240));
            mine.add(scroll, BorderLayout.CENTER);
            p.add(mine, BorderLayout.CENTER);
            w = new SwingWorker<>() {
                @Override
                protected List<Google.Document> doInBackground() throws Exception {
                    return google.documents();
                }

                @Override
                protected void done() {
                    if (isCancelled()) return;
                    try {
                        ((DefaultListModel<Google.Document>) list.getModel()).addAll(get());
                        title.setText(get().isEmpty() ? "EDX Quill hasn\u2019t saved any Google Docs yet: File \u2192 Save to Google Docs makes one." : "Or choose one that EDX Quill saved:");
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } catch (ExecutionException e) {
                        title.setText("Couldn\u2019t look in Google Docs");
                        title.setToolTipText(e.getCause().getMessage());
                    }
                }
            };
            w.execute();
        }
        boolean ok = Dialogs.ask(parent, "Open a Google Doc", p, "Open");
        if (w != null) w.cancel(true);
        if (!ok) return null;
        if (!list.isSelectionEmpty()) return new Choice(list.getSelectedValue(), null);
        return link.getText().isBlank() ? null : new Choice(null, link.getText().strip());
    }

    /** What to do when EDX Quill can't reach Google Docs by itself yet. */
    enum Way {
        COPY, CONNECTED, NOTHING
    }

    /** Offers to connect, or to copy the document so that it can be pasted into a new Google Doc. */
    static Way connect(Component parent) {
        boolean ready = Cloud.get().online().stream().anyMatch(o -> o instanceof Google g && g.auth().configured());
        Object[] options = {"Copy it and open Google Docs", ready ? "Connect\u2026" : "Set up\u2026", "Cancel"};
        int r = JOptionPane.showOptionDialog(parent, "<html><div style='width:400px'><b>Quick way:</b> EDX Quill copies the whole document and opens a new Google Doc in your browser, where you paste it. "
                        + "Headers, footers, footnotes and page setup don\u2019t come along, and pictures may not.<br><br><b>Connected:</b> EDX Quill sends it as it is, and each time after that updates the same Google Doc. "
                        + (ready ? "You sign in to Google once, in your browser." : "This needs a free app key from Google first, which takes about ten minutes, once.") + "</div></html>",
                "Save to Google Docs", JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, options, options[ready ? 1 : 0]);
        if (r == 0) return Way.COPY;
        if (r != 1) return Way.NOTHING;
        for (var o : Cloud.get().online()) {
            if (!(o instanceof Google)) continue;
            if (!ready && !CloudDialog.askKeys(parent, o)) return Way.NOTHING;
        }
        // the key may have just been added, so look it up again
        for (var o : Cloud.get().online()) if (o instanceof Google && o.auth().configured() && CloudDialog.signIn(parent, o)) return Way.CONNECTED;
        return Way.NOTHING;
    }

    /** Does something slow with a small window over it. Null if the person had enough of waiting. */
    static <T> T wait(Component parent, String what, Callable<T> work) throws Exception {
        JDialog d = new JOptionPane(what, JOptionPane.INFORMATION_MESSAGE, JOptionPane.DEFAULT_OPTION, null, new Object[]{"Stop"}).createDialog(parent, "Google Docs");
        SwingWorker<T, Void> w = new SwingWorker<>() {
            @Override
            protected T doInBackground() throws Exception {
                return work.call();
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
            return null;
        }
        try {
            return w.get();
        } catch (ExecutionException e) {
            throw e.getCause() instanceof Exception x ? x : e;
        }
    }
}
