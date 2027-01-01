package io.github.edxx11.quill.ui;

import io.github.edxx11.quill.Main;
import io.github.edxx11.quill.model.Doc;

import java.awt.geom.Rectangle2D;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import static io.github.edxx11.quill.ui.PdfFile.ascii;
import static io.github.edxx11.quill.ui.PdfFile.num;
import static io.github.edxx11.quill.ui.PdfFile.text;

/**
 * Writes a document as a PDF, page for page as it prints: the text is real text in the document's own fonts, so it's
 * sharp at any size and can be searched, selected and copied. Links can be clicked, the table of contents too, and the
 * headings are bookmarks.
 */
public final class PdfExport {

    private static final double PT = 0.75;   // points per 96-dpi pixel

    private PdfExport() {
    }

    public static void write(Doc doc, OutputStream out) throws IOException {
        PageLayout layout = PageLayout.of(doc);
        try {
            PdfFile pdf = new PdfFile(out);
            PageLayout.onSwing(() -> {
                try {
                    write(doc, layout, pdf);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }
    }

    private static void write(Doc doc, PageLayout layout, PdfFile pdf) throws IOException {
        int n = layout.pageCount();
        double wPt = layout.pageWidth() * PT;
        double hPt = layout.pageHeight() * PT;
        List<PageLayout.Heading> headings = layout.headings();
        int catalog = pdf.reserve();
        int tree = pdf.reserve();
        int[] pages = new int[n];
        for (int i = 0; i < n; i++) pages[i] = pdf.reserve();
        PdfGraphics.Book book = new PdfGraphics.Book(pdf);

        for (int i = 0; i < n; i++) {
            PdfGraphics g = new PdfGraphics(book, layout.pageWidth(), layout.pageHeight());
            layout.paint(g, i);
            int content = pdf.stream("", g.content(PT, hPt));
            StringBuilder links = new StringBuilder();
            for (PageLayout.Link l : layout.links(i)) {
                links.append(link(pdf, l.box(), hPt, "/A << /S /URI /URI " + ascii(l.url()) + " >>")).append(" 0 R ");
            }
            for (PageLayout.Jump j : layout.jumps(i)) {
                links.append(link(pdf, j.box(), hPt, "/Dest " + place(pages[j.page()], j.y(), hPt))).append(" 0 R ");
            }
            pdf.object(pages[i], "<< /Type /Page /Parent " + tree + " 0 R /MediaBox [0 0 " + num(wPt) + " " + num(hPt) + "] /Resources " + g.resources()
                    + " /Contents " + content + " 0 R" + (links.isEmpty() ? "" : " /Annots [" + links.toString().strip() + "]") + " >>");
            g.dispose();
        }
        book.finish();

        StringBuilder kids = new StringBuilder();
        for (int p : pages) kids.append(p).append(" 0 R ");
        pdf.object(tree, "<< /Type /Pages /Count " + n + " /Kids [" + kids.toString().strip() + "] >>");
        int marks = headings.isEmpty() ? 0 : bookmarks(pdf, headings, pages, hPt);
        pdf.object(catalog, "<< /Type /Catalog /Pages " + tree + " 0 R" + (marks == 0 ? "" : " /Outlines " + marks + " 0 R /PageMode /UseOutlines")
                + " /ViewerPreferences << /DisplayDocTitle " + !doc.meta().title().isBlank() + " >> >>");
        String now = DateTimeFormatter.ofPattern("yyyyMMddHHmmss").format(ZonedDateTime.now(ZoneOffset.UTC));
        Doc.Meta meta = doc.meta();
        int info = pdf.object("<< /Producer " + text("EDX Quill " + Main.VERSION) + " /Creator " + text("EDX Quill")
                + (meta.title().isBlank() ? "" : " /Title " + text(meta.title()))
                + (meta.author().isBlank() ? "" : " /Author " + text(meta.author()))
                + " /CreationDate (D:" + now + "Z) /ModDate (D:" + now + "Z) >>");
        pdf.finish(catalog, info);
    }

    private static int link(PdfFile pdf, Rectangle2D r, double hPt, String what) throws IOException {
        return pdf.object("<< /Type /Annot /Subtype /Link /Border [0 0 0] /Rect [" + num(r.getX() * PT) + " " + num(hPt - r.getMaxY() * PT) + " " + num(r.getMaxX() * PT) + " "
                + num(hPt - r.getY() * PT) + "] " + what + " >>");
    }

    /** Somewhere to go: a page, and how far down it, with a little room above. */
    private static String place(int page, double y, double hPt) {
        return "[" + page + " 0 R /XYZ 0 " + num(Math.min(hPt, hPt - y * PT + 6)) + " null]";
    }

    /** The headings as bookmarks, each under the bigger one before it. Returns the number of the whole list. */
    private static int bookmarks(PdfFile pdf, List<PageLayout.Heading> headings, int[] pages, double hPt) throws IOException {
        int n = headings.size();
        int root = pdf.reserve();
        int[] ids = new int[n];
        int[] parent = new int[n];
        List<List<Integer>> under = new ArrayList<>();
        List<Integer> top = new ArrayList<>();
        Deque<Integer> open = new ArrayDeque<>();
        for (int i = 0; i < n; i++) {
            ids[i] = pdf.reserve();
            under.add(new ArrayList<>());
            while (!open.isEmpty() && headings.get(open.peek()).level() >= headings.get(i).level()) open.pop();
            parent[i] = open.isEmpty() ? -1 : open.peek();
            (parent[i] < 0 ? top : under.get(parent[i])).add(i);
            open.push(i);
        }
        int[] inside = new int[n];
        for (int i = n - 1; i >= 0; i--) if (parent[i] >= 0) inside[parent[i]] += inside[i] + 1;
        for (int i = 0; i < n; i++) {
            List<Integer> beside = parent[i] < 0 ? top : under.get(parent[i]);
            int k = beside.indexOf(i);
            PageLayout.Heading h = headings.get(i);
            pdf.object(ids[i], "<< /Title " + text(h.text()) + " /Parent " + (parent[i] < 0 ? root : ids[parent[i]]) + " 0 R"
                    + (k > 0 ? " /Prev " + ids[beside.get(k - 1)] + " 0 R" : "") + (k < beside.size() - 1 ? " /Next " + ids[beside.get(k + 1)] + " 0 R" : "")
                    + (under.get(i).isEmpty() ? "" : " /First " + ids[under.get(i).getFirst()] + " 0 R /Last " + ids[under.get(i).getLast()] + " 0 R /Count " + inside[i])
                    + " /Dest " + place(pages[h.page()], h.y(), hPt) + " >>");
        }
        pdf.object(root, "<< /Type /Outlines /First " + ids[top.getFirst()] + " 0 R /Last " + ids[top.getLast()] + " 0 R /Count " + n + " >>");
        return root;
    }
}
