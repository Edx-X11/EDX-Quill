package xyz.etworks.edxquill;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/** The app's documents: in its own folder, or in one the person chose for syncing. */
final class Docs {
    static final int MOST = 200 * 1024 * 1024;
    private final Context c;
    private final SharedPreferences set;

    Docs(Context c) {
        this.c = c;
        set = c.getSharedPreferences("docs", 0);
    }

    private File own() {
        File d = new File(c.getFilesDir(), "docs");
        d.mkdirs();
        return d;
    }

    static String clean(String n) {
        String s = String.valueOf(n).replaceAll("[\\\\/:*?\"<>|\\x00-\\x1f]", " ").trim();
        if (s.length() > 150) s = s.substring(s.length() - 150);
        return s.isEmpty() || s.equals(".") || s.equals("..") ? "Document.docx" : s;
    }

    private static boolean known(String n) {
        return n.toLowerCase(java.util.Locale.ROOT).matches("(?!~\\$)[^.].*\\.(docx?|odt|txt|md|markdown|rtf|html?)");
    }

    // ------------------------------------------------------------------------------------- the synced folder

    Uri tree() {
        String s = set.getString("tree", null);
        if (s == null) return null;
        Uri u = Uri.parse(s);
        for (android.content.UriPermission p : c.getContentResolver().getPersistedUriPermissions()) if (p.getUri().equals(u) && p.isWritePermission()) return u;
        return null; // the person took it back, or the folder's app is gone
    }

    String use(Uri u) {
        c.getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        set.edit().putString("tree", u.toString()).apply();
        return nameOf(DocumentsContract.buildDocumentUriUsingTree(u, DocumentsContract.getTreeDocumentId(u)), "folder");
    }

    void leave() {
        Uri u = tree();
        if (u != null) c.getContentResolver().releasePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        set.edit().remove("tree").apply();
    }

    String nameOf(Uri u, String or) {
        try (Cursor q = c.getContentResolver().query(u, new String[]{Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
            if (q != null && q.moveToFirst() && q.getString(0) != null) return q.getString(0);
        } catch (RuntimeException e) {
            // it needn't have one
        }
        return or;
    }

    private long whenOf(Uri u) {
        try (Cursor q = c.getContentResolver().query(u, new String[]{Document.COLUMN_LAST_MODIFIED}, null, null, null)) {
            if (q != null && q.moveToFirst()) return q.getLong(0);
        } catch (RuntimeException e) {
            // not every place says
        }
        return 0;
    }

    /** A document's address, if it really is in the folder. */
    private Uri inTree(String id) throws IOException {
        Uri t = tree();
        if (t == null) throw new IOException("EDX Quill can't reach the synced folder any more. Choose it again in Settings.");
        return DocumentsContract.buildDocumentUriUsingTree(t, id.substring(5));
    }

    private File file(String id) throws IOException {
        String n = id.startsWith("own:") ? id.substring(4) : "";
        if (n.isEmpty() || n.contains("/") || n.equals("..")) throw new IOException("That document isn't here.");
        return new File(own(), n);
    }

    // -------------------------------------------------------------------------------------------- the documents

    JSONObject list() throws JSONException {
        JSONArray l = new JSONArray();
        File[] all = own().listFiles();
        if (all != null) for (File f : all) if (f.isFile() && known(f.getName())) l.put(new JSONObject().put("id", "own:" + f.getName()).put("name", f.getName()).put("size", f.length()).put("when", f.lastModified()));
        JSONObject o = new JSONObject().put("docs", l);
        Uri t = tree();
        if (t == null) return o;
        String top = DocumentsContract.getTreeDocumentId(t);
        o.put("folder", nameOf(DocumentsContract.buildDocumentUriUsingTree(t, top), "Synced"));
        try (Cursor q = c.getContentResolver().query(DocumentsContract.buildChildDocumentsUriUsingTree(t, top),
                new String[]{Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_MIME_TYPE}, null, null, null)) {
            while (q != null && q.moveToNext()) {
                String n = q.getString(1);
                if (n != null && known(n) && !Document.MIME_TYPE_DIR.equals(q.getString(4))) l.put(new JSONObject().put("id", "tree:" + q.getString(0)).put("name", n).put("size", q.getLong(2)).put("when", q.getLong(3)));
            }
        } catch (RuntimeException e) {
            o.remove("folder");
        }
        return o;
    }

    byte[] read(String id, JSONObject about) throws IOException, JSONException {
        if (id.startsWith("tree:")) {
            Uri u = inTree(id);
            about.put("when", whenOf(u));
            return bytes(c.getContentResolver(), u);
        }
        File f = file(id);
        if (!f.isFile()) throw new IOException("That document isn't here any more.");
        about.put("when", f.lastModified());
        return Files.readAllBytes(f.toPath());
    }

    static byte[] bytes(ContentResolver r, Uri u) throws IOException {
        try (InputStream in = r.openInputStream(u)) {
            if (in == null) throw new IOException("That file can't be opened.");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[1 << 16];
            for (int n; (n = in.read(b)) > 0; ) {
                out.write(b, 0, n);
                if (out.size() > MOST) throw new IOException("That file is too big to open on a phone.");
            }
            return out.toByteArray();
        } catch (SecurityException e) {
            throw new IOException("EDX Quill isn't allowed to open that any more. Open it again from your files.");
        }
    }

    static void put(ContentResolver r, Uri u, byte[] b) throws IOException {
        OutputStream out;
        try {
            out = r.openOutputStream(u, "wt");
        } catch (IOException | RuntimeException e) {
            try {
                out = r.openOutputStream(u, "rwt"); // some places only know this one
            } catch (RuntimeException x) {
                throw new IOException("That place won't let EDX Quill save there.");
            }
        }
        if (out == null) throw new IOException("That place won't let EDX Quill save there.");
        try (OutputStream o = out) {
            o.write(b);
        }
    }

    JSONObject write(String id, String name, long seen, byte[] b) throws IOException, JSONException {
        name = clean(name);
        Uri t = tree();
        boolean hidden = name.startsWith(".");
        if (id != null && id.startsWith("tree:")) {
            Uri u = inTree(id);
            long now = whenOf(u);
            if (now == 0 || seen == 0 || now == seen) {
                put(c.getContentResolver(), u, b);
                return new JSONObject().put("id", id).put("name", nameOf(u, name)).put("when", whenOf(u));
            }
            int dot = name.lastIndexOf('.'); // it was changed elsewhere meanwhile: both are kept
            JSONObject o = make(t, name.substring(0, dot) + " (from this phone)" + name.substring(dot), b);
            return o.put("copy", true);
        }
        if (id == null && t != null && !hidden) return make(t, name, b);
        File f = id != null ? file(id) : free(name);
        File tmp = new File(own(), ".writing");
        Files.write(tmp.toPath(), b);
        Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        return new JSONObject().put("id", "own:" + f.getName()).put("name", f.getName()).put("when", f.lastModified());
    }

    private JSONObject make(Uri t, String name, byte[] b) throws IOException, JSONException {
        if (t == null) throw new IOException("EDX Quill can't reach the synced folder any more. Choose it again in Settings.");
        Uri u;
        try {
            u = DocumentsContract.createDocument(c.getContentResolver(), DocumentsContract.buildDocumentUriUsingTree(t, DocumentsContract.getTreeDocumentId(t)), Shelf.type(name), name);
        } catch (RuntimeException e) {
            u = null;
        }
        if (u == null) throw new IOException("The synced folder won't take new files.");
        put(c.getContentResolver(), u, b);
        return new JSONObject().put("id", "tree:" + DocumentsContract.getDocumentId(u)).put("name", nameOf(u, name)).put("when", whenOf(u));
    }

    private File free(String name) {
        File f = new File(own(), name);
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name, ext = dot > 0 ? name.substring(dot) : "";
        for (int i = 2; f.exists() && !name.startsWith("."); i++) f = new File(own(), stem + " (" + i + ")" + ext);
        return f;
    }

    JSONObject rename(String id, String name) throws IOException, JSONException {
        name = clean(name);
        if (id.startsWith("tree:")) {
            Uri u = DocumentsContract.renameDocument(c.getContentResolver(), inTree(id), name);
            if (u == null) u = inTree(id);
            return new JSONObject().put("id", "tree:" + DocumentsContract.getDocumentId(u)).put("name", nameOf(u, name));
        }
        File f = file(id), to = f.getName().equals(name) ? f : free(name);
        Files.move(f.toPath(), to.toPath());
        return new JSONObject().put("id", "own:" + to.getName()).put("name", to.getName());
    }

    void remove(String id) throws IOException {
        if (id.startsWith("tree:")) DocumentsContract.deleteDocument(c.getContentResolver(), inTree(id));
        else file(id).delete();
    }
}
