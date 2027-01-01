package io.github.edxx11.quill.ui;

import io.github.edxx11.quill.model.Change;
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
            case AbstractDocument.ContentElementName -> new QuillLabelView(elem);
            case AbstractDocument.ParagraphElementName -> new QuillParagraphView(elem);
            case AbstractDocument.SectionElementName -> new BoxView(elem, View.Y_AXIS);
            case StyleConstants.ComponentElementName -> new ComponentView(elem);
            case StyleConstants.IconElementName -> Inlines.of(elem.getAttributes()) instanceof io.github.edxx11.quill.model.Break ? new BreakView(elem) : new ObjectView(elem);
            default -> new QuillLabelView(elem);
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
        set.removeAttribute(Look.COMMENT);
        set.removeAttribute(Look.CHANGE);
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

    /** A picture or footnote: one that was added or taken out has a line round it. */
    static final class ObjectView extends IconView {
        ObjectView(Element elem) {
            super(elem);
        }

        // IconView keeps the icon it started with: these look again, as an equation or a picture's size can change

        private javax.swing.Icon icon() {
            return StyleConstants.getIcon(getElement().getAttributes());
        }

        @Override
        public float getPreferredSpan(int axis) {
            javax.swing.Icon i = icon();
            return i == null ? super.getPreferredSpan(axis) : axis == X_AXIS ? i.getIconWidth() : i.getIconHeight();
        }

        @Override
        public void changedUpdate(javax.swing.event.DocumentEvent e, Shape a, javax.swing.text.ViewFactory f) {
            super.changedUpdate(e, a, f);
            preferenceChanged(null, true, true);
        }

        /** An equation stands on the line like text does, with part of it below; everything else sits on top of it. */
        @Override
        public float getAlignment(int axis) {
            if (axis == Y_AXIS && StyleConstants.getIcon(getElement().getAttributes()) instanceof Inlines.FormulaIcon f) return (float) f.ascent() / Math.max(1, f.getIconHeight());
            return super.getAlignment(axis);
        }

        @Override
        public void paint(Graphics g, Shape a) {
            if (!Blocks.printing && getContainer() instanceof javax.swing.text.JTextComponent t && t.getSelectionStart() <= getStartOffset() && t.getSelectionEnd() >= getEndOffset()
                    && Inlines.of(getElement().getAttributes()) instanceof io.github.edxx11.quill.model.Formula) {
                Rectangle r = a.getBounds();
                g.setColor(t.getSelectionColor());
                g.fillRect(r.x, r.y, r.width, r.height);
            }
            Rectangle at = a.getBounds();
            if (icon() != null) icon().paintIcon(getContainer(), g, at.x, at.y);
            Change c = Look.changeOf(getElement().getAttributes());
            if (c == null || !(getDocument() instanceof QuillDocument doc)) return;
            Rectangle r = a.getBounds();
            g.setColor(Look.changeColor(c, doc.paper()));
            g.drawRect(r.x, r.y, r.width - 1, r.height - 1);
            if (!c.added()) g.drawLine(r.x, r.y + r.height / 2, r.x + r.width - 1, r.y + r.height / 2);
        }
    }

    /** A line break: as tall as the text around it, next to no width, and nothing fits on the line after it. */
    static final class BreakView extends LabelView {
        BreakView(Element elem) {
            super(elem);
        }

        @Override
        public int getBreakWeight(int axis, float pos, float len) {
            return axis == X_AXIS ? ForcedBreakWeight : super.getBreakWeight(axis, pos, len);
        }

        @Override
        public View breakView(int axis, int p0, float pos, float len) {
            return this;
        }

        @Override
        public View createFragment(int p0, int p1) {
            return this;
        }

        @Override
        public float getPreferredSpan(int axis) {
            return axis == X_AXIS ? 1f : super.getPreferredSpan(axis);
        }

        @Override
        public float getMinimumSpan(int axis) {
            return getPreferredSpan(axis);
        }

        @Override
        public float getMaximumSpan(int axis) {
            return getPreferredSpan(axis);
        }

        @Override
        public void paint(java.awt.Graphics g, java.awt.Shape a) {
            // nothing to see
        }

        @Override
        public java.awt.Shape modelToView(int pos, java.awt.Shape a, javax.swing.text.Position.Bias b) {
            java.awt.Rectangle r = a.getBounds();
            return new java.awt.Rectangle(pos > getStartOffset() ? r.x + r.width : r.x, r.y, 0, r.height);
        }

        @Override
        public int viewToModel(float x, float y, java.awt.Shape a, javax.swing.text.Position.Bias[] bias) {
            bias[0] = javax.swing.text.Position.Bias.Forward;
            return getStartOffset();
        }
    }

    /** Text: raised and lowered text is two thirds size, and commented text has a tint and a line under it. */
    static final class QuillLabelView extends LabelView {
        QuillLabelView(Element elem) {
            super(elem);
        }

        @Override
        public Font getFont() {
            Font f = super.getFont();
            if (!(getDocument() instanceof QuillDocument doc)) return f;
            // Swing's sizes are whole pixels: 11 points would come out as 11.25, and lines would break elsewhere at each zoom
            float points = Look.pointsOf(getAttributes());
            if (points <= 0) points = Look.sizeOf(Look.styleOf(getElement().getParentElement().getAttributes()));
            float size = Math.max(1f, Look.px(points, doc.zoom()));
            // and it only takes two pixels off raised text; Word sets it at about two thirds
            if (isSuperscript() || isSubscript()) size *= 0.67f;
            if (f != rounded || exact == null || exact.getSize2D() != size) {
                rounded = f;
                exact = f.deriveFont(size);
            }
            return exact;
        }

        private Font rounded;
        private Font exact;

        private Change change() {
            return Look.changeOf(getElement().getAttributes());
        }

        @Override
        public java.awt.Color getForeground() {
            Change c = change();
            return c != null && getDocument() instanceof QuillDocument doc ? Look.changeColor(c, doc.paper()) : super.getForeground();
        }

        @Override
        public boolean isUnderline() {
            Change c = change();
            return c != null && c.added() || super.isUnderline();
        }

        @Override
        public boolean isStrikeThrough() {
            Change c = change();
            return c != null && !c.added() || super.isStrikeThrough();
        }

        @Override
        public void paint(Graphics g, Shape a) {
            boolean noted = !Blocks.printing && getElement().getAttributes().isDefined(Look.COMMENT);
            Rectangle r = a.getBounds();
            if (noted) {
                g.setColor(Icons.withAlpha(Theme.SUNSET, 45));
                g.fillRect(r.x, r.y, r.width, r.height);
            }
            super.paint(g, a);
            if (noted) {
                g.setColor(Theme.SUNSET);
                g.fillRect(r.x, r.y + r.height - 2, r.width, 2);
            }
        }
    }

    /** The checkbox of a checklist paragraph, relative to the paragraph's box. */
    static Rectangle checkbox(Element para, QuillDocument doc, Rectangle paraBox) {
        int size = Math.round(Look.px(9.5f, doc.zoom()));
        int left = Math.round(StyleConstants.getLeftIndent(para.getAttributes()));
        int line = Math.round(Look.px(Look.BASE_SIZE * 1.25f, doc.zoom()));
        return new Rectangle(paraBox.x + left - size - Math.round(Look.px(6f, doc.zoom())),
                paraBox.y + Math.round(StyleConstants.getSpaceAbove(para.getAttributes())) + Math.max(0, (line - size) / 2), size, size);
    }

    private static void paintCheckbox(Graphics2D g, Rectangle b, boolean on, Theme.Paper paper) {
        g.setStroke(new java.awt.BasicStroke(Math.max(1f, b.width / 10f), java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
        g.setColor(on ? paper.quoteBar : paper.faint);
        if (on) g.fillRoundRect(b.x, b.y, b.width, b.height, 4, 4);
        else g.drawRoundRect(b.x, b.y, b.width - 1, b.height - 1, 4, 4);
        if (on) {
            g.setColor(paper.page);
            g.drawPolyline(new int[]{b.x + b.width / 4, b.x + b.width * 9 / 20, b.x + b.width * 4 / 5},
                    new int[]{b.y + b.height * 11 / 20, b.y + b.height * 3 / 4, b.y + b.height * 3 / 10}, 3);
        }
    }

    /** A paragraph that paints its list marker, quote bar or code panel. */
    static final class QuillParagraphView extends ParagraphView {

        QuillParagraphView(Element elem) {
            super(elem);
        }

        /**
         * Line spacing is a share of a line's height. For a line holding a big picture that would be a big gap, so
         * those paragraphs get only as much as a line of text would.
         */
        @Override
        protected void layout(int width, int height) {
            float line = StyleConstants.getLineSpacing(getElement().getAttributes());
            if (getDocument() instanceof QuillDocument doc) {
                float text = Look.px(Look.BASE_SIZE * 1.25f, doc.zoom());
                float tallest = 0;
                for (int i = 0; i < getElement().getElementCount(); i++) {
                    AttributeSet a = getElement().getElement(i).getAttributes();
                    if (Inlines.of(a) instanceof io.github.edxx11.quill.model.Picture || Inlines.of(a) instanceof io.github.edxx11.quill.model.Formula) tallest = Math.max(tallest, StyleConstants.getIcon(a).getIconHeight());
                }
                if (tallest > text * 1.5f) line *= text / tallest;
            }
            setLineSpacing(line);
            super.layout(width, height);
        }

        /** In columns, the rest of the page's width isn't for this text. */
        private int beside() {
            return getDocument() instanceof QuillDocument doc && doc.hasColumns() && !(QuillDocument.blockOf(getElement()) instanceof Blocks.Marker) ? Math.max(0, doc.contentWidth() - doc.widthAt(getStartOffset())) : 0;
        }

        @Override
        protected short getRightInset() {
            return (short) Math.min(Short.MAX_VALUE, super.getRightInset() + beside());
        }

        /** Set once the first line has been drawn: Swing draws a hanging one twice, which makes it look bold. */
        private boolean firstDrawn;

        @Override
        protected void paintChild(Graphics g, Rectangle alloc, int index) {
            if (index == 0 && firstDrawn) return;
            super.paintChild(g, alloc, index);
            if (index == 0) firstDrawn = true;
        }

        @Override
        public void paint(Graphics g, Shape allocation) {
            firstDrawn = false;
            Rectangle r = new Rectangle(allocation.getBounds());
            r.width -= beside();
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
            Change end = Look.endOf(a);
            if (end != null) {   // a paragraph's end that was added or taken out shows as the sign for one
                try {
                    Rectangle at = modelToView(getEndOffset() - 1, allocation, javax.swing.text.Position.Bias.Forward).getBounds();
                    Graphics2D ge = (Graphics2D) g.create();
                    ge.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                    ge.setFont(new Font(Theme.BODY_FONT, Font.PLAIN, Math.round(Look.px(Look.BASE_SIZE, zoom))));
                    ge.setColor(Look.changeColor(end, paper));
                    FontMetrics fm = ge.getFontMetrics();
                    int y = at.y + Math.min(at.height, fm.getHeight()) - fm.getDescent();
                    ge.drawString("\u00B6", at.x + 2, y);
                    if (!end.added()) ge.drawLine(at.x + 1, y - fm.getAscent() / 3, at.x + 3 + fm.charWidth('\u00B6'), y - fm.getAscent() / 3);
                    ge.dispose();
                } catch (javax.swing.text.BadLocationException e) {
                    // not laid out yet
                }
            }
            if (style == Style.CHECKLIST) {
                Graphics2D gc = (Graphics2D) g.create();
                gc.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                paintCheckbox(gc, checkbox(getElement(), doc, r), Look.formatOf(a).checked(), paper);
                gc.dispose();
            }
            String marker = style.isList() ? marker(doc, getElement()) : null;
            if (marker != null && getViewCount() > 0) {
                Graphics2D gm = (Graphics2D) g.create();
                gm.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                gm.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                Font f = new Font(Theme.BODY_FONT, Font.PLAIN, 1).deriveFont(Look.px(Look.BASE_SIZE, zoom));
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
