package io.github.edxx11.quill.ui;

import io.github.edxx11.quill.model.Style;

import javax.swing.text.AbstractDocument;
import javax.swing.text.AttributeSet;
import javax.swing.text.BoxView;
import javax.swing.text.ComponentView;
import javax.swing.text.Element;
import javax.swing.text.IconView;
import javax.swing.text.LabelView;
import javax.swing.text.ParagraphView;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyledEditorKit;
import javax.swing.text.View;
import javax.swing.text.ViewFactory;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;

/**
 * Styled text that knows EDX Quill's paragraphs: draws list bullets and numbers, the bar beside quotes and the
 * panel behind code. Everything else is Swing's own styled text.
 */
public final class QuillEditorKit extends StyledEditorKit {

    private static final String[] BULLETS = {"•", "◦", "▪"};

    @Override
    public ViewFactory getViewFactory() {
        return elem -> switch (String.valueOf(elem.getName())) {
            case AbstractDocument.ContentElementName -> new LabelView(elem);
            case AbstractDocument.ParagraphElementName -> new QuillParagraphView(elem);
            case AbstractDocument.SectionElementName -> new BoxView(elem, View.Y_AXIS);
            case StyleConstants.ComponentElementName -> new ComponentView(elem);
            case StyleConstants.IconElementName -> new IconView(elem);
            default -> new LabelView(elem);
        };
    }

    /**
     * What typing uses: the formatting of the text before the caret, but never its link. Like Word, text typed
     * after a link (or after Enter at the end of one) is plain; {@link EditorPane} adds the link back only when
     * typing inside one.
     */
    @Override
    protected void createInputAttributes(Element element, javax.swing.text.MutableAttributeSet set) {
        super.createInputAttributes(element, set);
        if (set.isDefined(Look.LINK)) Look.link(set, null, Theme.Paper.NIGHT);
    }

    /**
     * Re-reads what typing uses from the text at the caret. Swing only does this when the caret moves to another
     * run, so after formatting a selection in place, typing straight after it would use the old formatting.
     */
    void refreshInputAttributes(javax.swing.JTextPane pane) {
        javax.swing.text.StyledDocument d = pane.getStyledDocument();
        int dot = pane.getCaret().getDot();
        int mark = pane.getCaret().getMark();
        int start = Math.min(dot, mark);
        Element para = d.getParagraphElement(start);
        Element run = para.getStartOffset() == start || dot != mark ? d.getCharacterElement(start) : d.getCharacterElement(Math.max(start - 1, 0));
        createInputAttributes(run, getInputAttributes());
    }

    @Override
    public javax.swing.text.Document createDefaultDocument() {
        return new QuillDocument(Theme.Paper.NIGHT, 1f, 600);
    }

    /** List marker text for a paragraph, e.g. "•" or "3." or "b." */
    static String marker(QuillDocument doc, Element para) {
        AttributeSet a = para.getAttributes();
        Style s = Look.styleOf(a);
        int level = Look.levelOf(a);
        if (s == Style.BULLET) return BULLETS[level % 3];
        if (s != Style.NUMBERED) return null;
        int n = doc.listNumber(para);
        return switch (level % 3) {
            case 1 -> letters(n) + ".";
            case 2 -> roman(n) + ".";
            default -> n + ".";
        };
    }

    static String letters(int n) {
        StringBuilder sb = new StringBuilder();
        int v = Math.max(1, n);
        while (v > 0) {
            v--;
            sb.insert(0, (char) ('a' + v % 26));
            v /= 26;
        }
        return sb.toString();
    }

    static String roman(int n) {
        int[] vals = {1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1};
        String[] syms = {"m", "cm", "d", "cd", "c", "xc", "l", "xl", "x", "ix", "v", "iv", "i"};
        StringBuilder sb = new StringBuilder();
        int v = Math.max(1, Math.min(3999, n));
        for (int i = 0; i < vals.length; i++) {
            while (v >= vals[i]) {
                sb.append(syms[i]);
                v -= vals[i];
            }
        }
        return sb.toString();
    }

    /** A paragraph that paints its list marker, quote bar or code panel. */
    static final class QuillParagraphView extends ParagraphView {

        QuillParagraphView(Element elem) {
            super(elem);
        }

        @Override
        public void paint(Graphics g, Shape allocation) {
            Rectangle r = allocation instanceof Rectangle rect ? rect : allocation.getBounds();
            AttributeSet a = getElement().getAttributes();
            Style style = Look.styleOf(a);
            if (!(getDocument() instanceof QuillDocument doc)) {
                super.paint(g, allocation);
                return;
            }
            Theme.Paper paper = doc.paper();
            float zoom = doc.zoom();
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int top = r.y + getTopInset();
            int bottom = r.y + r.height - getBottomInset();
            if (style == Style.CODE) {
                g2.setColor(paper.codeBackground);
                g2.fillRect(r.x + Math.round(Look.px(2f, zoom)), r.y, r.width - Math.round(Look.px(2f, zoom)), r.height);
            } else if (style == Style.QUOTE) {
                g2.setColor(paper.quoteBar);
                int x = r.x + getLeftInset() - Math.round(Look.px(12f, zoom));
                g2.fillRoundRect(x, top, Math.max(2, Math.round(Look.px(3f, zoom))), Math.max(4, bottom - top), 3, 3);
            }
            g2.dispose();
            super.paint(g, allocation);
            String marker = style.isList() ? marker(doc, getElement()) : null;
            if (marker != null && getViewCount() > 0) {
                Graphics2D gm = (Graphics2D) g.create();
                gm.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                gm.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                Font f = new Font(Theme.BODY_FONT, Font.PLAIN, Math.round(Look.px(Look.BASE_SIZE, zoom)));
                gm.setFont(f);
                FontMetrics fm = gm.getFontMetrics();
                Shape first = getChildAllocation(0, allocation);
                Rectangle fr = first == null ? new Rectangle(r.x, top, r.width, fm.getHeight()) : first.getBounds();
                View row = getView(0);
                float rowAscent = fm.getAscent();
                if (row.getViewCount() > 0) {
                    View firstGlyphs = row.getView(0);
                    rowAscent = firstGlyphs.getPreferredSpan(View.Y_AXIS) * firstGlyphs.getAlignment(View.Y_AXIS);
                }
                int baseline = Math.round(fr.y + rowAscent);
                int indent = getLeftInset();
                int w = fm.stringWidth(marker);
                int x = r.x + indent - w - Math.round(Look.px(6f, zoom));
                Color c = paper == Theme.Paper.NIGHT ? Theme.ROSE : paper.heading;
                gm.setColor(c);
                gm.drawString(marker, x, baseline);
                gm.dispose();
            }
        }

    }
}
