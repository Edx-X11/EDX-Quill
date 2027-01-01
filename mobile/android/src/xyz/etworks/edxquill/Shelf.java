package xyz.etworks.edxquill;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.UUID;

/** Where a file waits for the app it was shared with. Only that app can read it, and only that file. */
public class Shelf extends ContentProvider {
    private static File root(Context c) {
        return new File(c.getCacheDir(), "shelf");
    }

    /** A new file on the shelf. Ones over a day old are cleared away. */
    static File place(Context c, String name) throws IOException {
        File[] old = root(c).listFiles();
        if (old != null) for (File d : old) if (System.currentTimeMillis() - d.lastModified() > 86_400_000L) {
            File[] in = d.listFiles();
            if (in != null) for (File f : in) f.delete();
            d.delete();
        }
        File d = new File(root(c), UUID.randomUUID().toString());
        Files.createDirectories(d.toPath());
        return new File(d, name);
    }

    static Uri uri(File f) {
        return new Uri.Builder().scheme("content").authority("xyz.etworks.edxquill.shelf").appendPath(f.getParentFile().getName()).appendPath(f.getName()).build();
    }

    private File find(Uri u) throws FileNotFoundException {
        List<String> p = u.getPathSegments();
        if (p.size() != 2 || !p.get(0).matches("[0-9a-f-]{36}") || p.get(1).contains("/") || p.get(1).equals("..")) throw new FileNotFoundException();
        File f = new File(new File(root(getContext()), p.get(0)), p.get(1));
        if (!f.isFile()) throw new FileNotFoundException();
        return f;
    }

    static String type(String name) {
        String e = name.substring(name.lastIndexOf('.') + 1).toLowerCase(java.util.Locale.ROOT);
        if (e.equals("docx")) return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
        if (e.equals("odt")) return "application/vnd.oasis.opendocument.text";
        if (e.equals("md")) return "text/markdown";
        String t = MimeTypeMap.getSingleton().getMimeTypeFromExtension(e);
        return t == null ? "application/octet-stream" : t;
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public String getType(Uri u) {
        return type(String.valueOf(u.getLastPathSegment()));
    }

    @Override
    public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
        return ParcelFileDescriptor.open(find(u), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Cursor query(Uri u, String[] want, String s, String[] a, String o) {
        String[] c = want == null ? new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE} : want;
        MatrixCursor m = new MatrixCursor(c);
        try {
            File f = find(u);
            Object[] r = new Object[c.length];
            for (int i = 0; i < c.length; i++) r[i] = OpenableColumns.DISPLAY_NAME.equals(c[i]) ? f.getName() : OpenableColumns.SIZE.equals(c[i]) ? (Object) f.length() : null;
            m.addRow(r);
        } catch (FileNotFoundException e) {
            // an empty answer
        }
        return m;
    }

    @Override
    public Uri insert(Uri u, ContentValues v) {
        return null;
    }

    @Override
    public int delete(Uri u, String s, String[] a) {
        return 0;
    }

    @Override
    public int update(Uri u, ContentValues v, String s, String[] a) {
        return 0;
    }
}
