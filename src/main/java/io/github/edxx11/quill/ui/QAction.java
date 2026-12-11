package io.github.edxx11.quill.ui;

import javax.swing.AbstractAction;
import javax.swing.Icon;
import javax.swing.KeyStroke;
import java.awt.event.ActionEvent;

/** One thing EDX Quill can do, shared by the menus, the toolbar and the command palette. */
public final class QAction extends AbstractAction {

    private final Runnable run;
    public final String id;
    /** Extra words the command palette matches on. */
    public final String keywords;

    public QAction(String id, String name, KeyStroke key, Icon icon, String keywords, Runnable run) {
        super(name, icon);
        this.id = id;
        this.run = run;
        this.keywords = keywords == null ? "" : keywords;
        if (key != null) putValue(ACCELERATOR_KEY, key);
        putValue(SHORT_DESCRIPTION, key == null ? name : name + "  (" + keyText(key) + ")");
    }

    public String name() {
        return String.valueOf(getValue(NAME));
    }

    public KeyStroke key() {
        return (KeyStroke) getValue(ACCELERATOR_KEY);
    }

    @Override
    public void actionPerformed(ActionEvent e) {
        if (isEnabled()) run.run();
    }

    public void run() {
        if (isEnabled()) run.run();
    }

    /** "Ctrl+Shift+P" style text for a key. */
    public static String keyText(KeyStroke k) {
        if (k == null) return "";
        String mods = java.awt.event.InputEvent.getModifiersExText(k.getModifiers());
        String key = java.awt.event.KeyEvent.getKeyText(k.getKeyCode());
        return mods.isEmpty() ? key : mods + "+" + key;
    }
}
