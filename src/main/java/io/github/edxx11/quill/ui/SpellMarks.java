package io.github.edxx11.quill.ui;

import io.github.edxx11.quill.model.Style;
import io.github.edxx11.quill.model.Mark;
import io.github.edxx11.quill.spell.Spelling;

import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.text.BadLocationException;
import javax.swing.text.DefaultHighlighter;
import javax.swing.text.Element;
import javax.swing.text.Highlighter;
import javax.swing.text.JTextComponent;
import javax.swing.text.View;
import java.awt.BasicStroke;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Wavy lines under words that look misspelled, kept up to date shortly after typing stops. */
final class SpellMarks {

    private static Spelling shared;
    private static final List<Runnable> WAITING = new ArrayList<>();
    /** Far more than anyone will fix one by one: a document in another language, most likely. */
    private static final int MOST = 1500;

    private final EditorPane editor;
    private final Timer timer = new Timer(400, e -> check());
    private final List<Object> tags = new ArrayList<>();
    private List<Spelling.Mistake> shown = List.of();
    private final Map<String, List<Spelling.Mistake>> known = new LinkedHashMap<>(256, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, List<Spelling.Mistake>> e) {
            return size() > 5000;
        }
    };

    static synchronized Spelling spelling() {
        if (shared == null) shared = new Spelling(Settings.folder());
        return shared;
    }

    /** Loads the chosen dictionary in the background, then checks every open document again. */
    static void load() {
        Spelling s = spelling();
        String name = Settings.get().dictionary;
        Thread t = new Thread(() -> {
            try {
                s.use(name);
            } catch (IOException | RuntimeException e) {
                return;   // no dictionary, no wavy lines
            }
            SwingUtilities.invokeLater(SpellMarks::everywhere);
        }, "EDX Quill dictionary");
        t.setDaemon(true);
        t.start();
    }

    /** Forgets what was found and checks again: after a new dictionary, or a word added to it. */
    static void everywhere() {
        for (Runnable r : List.copyOf(WAITING)) r.run();
    }

    private final Runnable again = () -> {
        known.clear();
        shown = List.of();
        check();
    };

    SpellMarks(EditorPane editor) {
        this.editor = editor;
        timer.setRepeats(false);
        WAITING.add(again);
        editor.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override
            public void insertUpdate(javax.swing.event.DocumentEvent e) {
                timer.restart();
            }

            @Override
            public void removeUpdate(javax.swing.event.DocumentEvent e) {
                timer.restart();
            }

            @Override
            public void changedUpdate(javax.swing.event.DocumentEvent e) {
                timer.restart();
            }
        });
    }

    boolean watches(EditorPane e) {
        return e == editor;
    }

    void close() {
        timer.stop();
        WAITING.remove(again);
    }

    /** Every mistake in the document, by position. */
    List<Spelling.Mistake> mistakes(boolean typing) {
        List<Spelling.Mistake> out = new ArrayList<>();
        QuillDocument doc = editor.quillDocument();
        Element root = doc.getDefaultRootElement();
        String all;
        try {
            all = doc.standing();   // words that were taken out needn't be right
        } catch (BadLocationException e) {
            return out;
        }
        int caret = typing && editor.isFocusOwner() ? editor.getCaretPosition() : -1;
        for (int i = 0; i < root.getElementCount() && out.size() < MOST; i++) {
            Element p = root.getElement(i);
            if (QuillDocument.isBlock(p) || Look.styleOf(p.getAttributes()) == Style.CODE) continue;
            String text = all.substring(Math.min(all.length(), p.getStartOffset()), Math.min(p.getEndOffset(), all.length()));
            if (text.isBlank()) continue;
            for (Spelling.Mistake m : known.computeIfAbsent(text, spelling()::check)) {
                int s = p.getStartOffset() + m.start();
                int e = p.getStartOffset() + m.end();
                if (e == caret) continue;   // still being typed
                if (QuillDocument.runOf(doc.getCharacterElement(s).getAttributes(), "x").has(Mark.CODE)) continue;
                out.add(new Spelling.Mistake(s, e, m.word()));
            }
        }
        return out;
    }

    private void check() {
        List<Spelling.Mistake> now = Settings.get().spelling && spelling().ready() ? mistakes(true) : List.of();
        if (now.equals(shown)) return;
        shown = now;
        Highlighter h = editor.getHighlighter();
        for (Object t : tags) h.removeHighlight(t);
        tags.clear();
        for (Spelling.Mistake m : now) {
            try {
                tags.add(h.addHighlight(m.start(), m.end(), WAVE));
            } catch (BadLocationException e) {
                // changed since: the next check puts it right
            }
        }
    }

    /** The mistake at a place in the text, or null. */
    Spelling.Mistake at(int pos) {
        if (!Settings.get().spelling || !spelling().ready()) return null;
        for (Spelling.Mistake m : mistakes(false)) if (pos >= m.start() && pos <= m.end()) return m;
        return null;
    }

    private static final Highlighter.HighlightPainter WAVE = new DefaultHighlighter.DefaultHighlightPainter(null) {
        @Override
        public Shape paintLayer(Graphics g, int from, int to, Shape bounds, JTextComponent c, View view) {
            if (Blocks.printing) return null;
            Rectangle r;
            if (from == view.getStartOffset() && to == view.getEndOffset()) {
                r = bounds.getBounds();
            } else {
                try {
                    Shape s = view.modelToView(from, javax.swing.text.Position.Bias.Forward, to, javax.swing.text.Position.Bias.Backward, bounds);
                    r = s instanceof Rectangle rect ? rect : s.getBounds();
                } catch (BadLocationException e) {
                    return null;
                }
            }
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g2.setColor(Theme.THUNDER);
            g2.setStroke(new BasicStroke(1.1f));
            Path2D wave = new Path2D.Float();
            float y = r.y + r.height - 2.5f;
            wave.moveTo(r.x, y);
            for (int i = 1; r.x + i * 2 <= r.x + r.width; i++) wave.lineTo(r.x + i * 2, y + (i % 2 == 0 ? 0 : -2));
            g2.draw(wave);
            g2.dispose();
            return r;
        }

        @Override
        public void paint(Graphics g, int from, int to, Shape bounds, JTextComponent c) {
            // Swing's text views always use paintLayer
        }
    };

    /** Where a mistake is on screen, for a menu beside it. */
    static Rectangle place(EditorPane e, int pos) {
        try {
            Rectangle2D r = e.modelToView2D(pos);
            return r == null ? null : r.getBounds();
        } catch (BadLocationException ex) {
            return null;
        }
    }
}
