package xyz.etworks.edxquill;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.print.PdfFile;
import android.print.PrintAttributes;
import android.print.PrintManager;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.util.Base64;
import android.util.Log;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.TextView;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/** Shows the editor, and does for it what a page can't: files, sharing and printing. */
public class MainActivity extends Activity {
    private static final String TAG = "EDXQuill", HOME = "https://quill.local/";
    private static final String[] KINDS = {"application/vnd.openxmlformats-officedocument.wordprocessingml.document", "application/vnd.oasis.opendocument.text", "application/msword", "application/rtf", "text/*", "application/octet-stream"};
    private static final int OPEN = 1, SAVE = 2, IMAGE = 3, TREE = 4;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService work = Executors.newSingleThreadExecutor();
    private final Map<Integer, ByteArrayOutputStream> coming = new ConcurrentHashMap<>();
    private final Map<String, byte[]> going = new ConcurrentHashMap<>();
    private final AtomicInteger next = new AtomicInteger();
    private Docs docs;
    private FrameLayout frame;
    private WebView web;
    private boolean up;
    private Intent waiting;
    private int asking = -1;
    private byte[] toSave;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        docs = new Docs(this);
        frame = new FrameLayout(this);
        frame.setFitsSystemWindows(true);
        frame.setBackgroundColor(getColor(R.color.back));
        setContentView(frame);
        if (b == null) waiting = getIntent();
        back = b != null;
        show();
    }

    /** Whether Android is putting the app back as it was, and the page should open what was open. */
    private boolean back;

    private void show() {
        up = false;
        try {
            web = new WebView(this);
        } catch (RuntimeException e) { // it's being updated, or has been turned off
            TextView t = new TextView(this);
            t.setText("EDX Quill needs “Android System WebView”. Turn it on or update it in the Play Store, then open EDX Quill again.");
            t.setPadding(48, 200, 48, 48);
            frame.addView(t);
            return;
        }
        web.setBackgroundColor(getColor(R.color.back));
        frame.addView(web);
        if ((getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0) WebView.setWebContentsDebuggingEnabled(true);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setTextZoom(100);
        web.addJavascriptInterface(new Object() {
            @JavascriptInterface
            public void chunk(int id, String b64) {
                byte[] b = Base64.decode(b64, Base64.DEFAULT);
                coming.computeIfAbsent(id, k -> new ByteArrayOutputStream()).write(b, 0, b.length);
            }

            @JavascriptInterface
            public void call(int id, String op, String args) {
                ByteArrayOutputStream o = coming.remove(id);
                byte[] b = o == null ? null : o.toByteArray();
                work.execute(() -> run(id, op, args, b));
            }
        }, "QuillNative"); // only the app's own pages are ever shown here
        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                return serve(r.getUrl());
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                if (r.getUrl().toString().startsWith(HOME)) return false;
                link(r.getUrl());
                return true;
            }

            @Override
            public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
                Log.w(TAG, "the page's process went");
                frame.removeView(v);
                v.destroy();
                main.post(MainActivity.this::show); // what was being written comes back as a draft
                return true;
            }
        });
        web.loadUrl(HOME + "index.html" + ((getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0 && getIntent().getBooleanExtra("try", false) ? "?try" : back ? "?back" : ""));
        back = true;
    }

    private WebResourceResponse serve(Uri u) {
        String p = String.valueOf(u.getPath());
        try {
            if (!u.toString().startsWith(HOME)) throw new IOException("elsewhere");
            byte[] b = null;
            if (p.startsWith("/blob/")) b = going.remove(p.substring(6));
            WebResourceResponse r = new WebResourceResponse(p.endsWith(".js") ? "text/javascript" : p.endsWith(".css") ? "text/css" : p.endsWith(".html") ? "text/html" : p.endsWith(".png") ? "image/png" : p.endsWith(".webmanifest") ? "application/manifest+json" : "application/octet-stream",
                    "utf-8", b != null ? new ByteArrayInputStream(b) : getAssets().open(p.substring(1)));
            r.setResponseHeaders(Collections.singletonMap("Cache-Control", "no-store"));
            return r;
        } catch (IOException | RuntimeException e) {
            return new WebResourceResponse("text/plain", "utf-8", 404, "Not found", new HashMap<>(), new ByteArrayInputStream(new byte[0]));
        }
    }

    // ------------------------------------------------------------------------------------------------ answers

    private void answer(int id, JSONObject o) {
        js("window.quillReply(" + id + ",true," + o + ")");
    }

    private void refuse(int id, Throwable e) {
        Log.w(TAG, "refused", e);
        String s = e instanceof IOException && e.getMessage() != null && e.getMessage().endsWith(".") ? e.getMessage() : "That didn't work.";
        js("window.quillReply(" + id + ",false," + JSONObject.quote(s) + ")");
    }

    private void js(String s) {
        main.post(() -> {
            if (web != null) web.evaluateJavascript(s, null);
        });
    }

    private JSONObject with(JSONObject o, byte[] b) throws JSONException {
        String k = String.valueOf(next.incrementAndGet());
        going.put(k, b);
        return o.put("blob", HOME + "blob/" + k);
    }

    private void run(int id, String op, String json, byte[] b) {
        try {
            JSONObject a = new JSONObject(json), o = new JSONObject();
            switch (op) {
                case "list": answer(id, docs.list()); break;
                case "read": answer(id, with(o, docs.read(a.getString("id"), o))); break;
                case "write": answer(id, docs.write(a.isNull("id") ? null : a.optString("id", null), a.getString("name"), a.optLong("seen"), need(b))); break;
                case "rename": answer(id, docs.rename(a.getString("id"), a.getString("name"))); break;
                case "remove": docs.remove(a.getString("id")); answer(id, o); break;
                case "readUri": { Uri u = mine(a.getString("uri")); answer(id, with(o.put("locked", !canWrite(u)), Docs.bytes(getContentResolver(), u))); break; }
                case "writeUri": Docs.put(getContentResolver(), mine(a.getString("uri")), need(b)); answer(id, o); break;
                case "share": send(a.getString("name"), need(b)); answer(id, o); break;
                case "pending": pending(id); break;
                case "untree": docs.leave(); answer(id, o); break;
                case "look": main.post(() -> look(a.optBoolean("night"))); answer(id, o); break;
                case "link": link(Uri.parse(a.getString("href"))); answer(id, o); break;
                case "pdf": main.post(() -> pdf(id, a)); break;
                case "print": main.post(() -> print(id, a)); break;
                case "open": choose(id, OPEN, new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES, KINDS)); break;
                case "image": choose(id, IMAGE, new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")); break;
                case "tree": choose(id, TREE, new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)); break;
                case "saveAs": { byte[] c = need(b); String n = Docs.clean(a.getString("name")); main.post(() -> toSave = c); choose(id, SAVE, new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(a.optString("type", Shelf.type(n))).putExtra(Intent.EXTRA_TITLE, n)); break; }
                default: throw new IOException("This version can't do that.");
            }
        } catch (IOException | JSONException | RuntimeException e) {
            refuse(id, e);
        }
    }

    private static byte[] need(byte[] b) throws IOException {
        if (b == null) throw new IOException("There was nothing to save.");
        return b;
    }

    /** Only files the person chose or another app handed over: never this app's own insides. */
    private Uri mine(String s) throws IOException {
        Uri u = Uri.parse(s);
        if (!"content".equals(u.getScheme()) || "xyz.etworks.edxquill.shelf".equals(u.getAuthority())) throw new IOException("That can't be opened.");
        return u;
    }

    private boolean canWrite(Uri u) {
        if (checkUriPermission(u, android.os.Process.myPid(), android.os.Process.myUid(), Intent.FLAG_GRANT_WRITE_URI_PERMISSION) != android.content.pm.PackageManager.PERMISSION_GRANTED) return false;
        try (Cursor q = getContentResolver().query(u, new String[]{DocumentsContract.Document.COLUMN_FLAGS}, null, null, null)) {
            if (q != null && q.moveToFirst() && !q.isNull(0)) return (q.getInt(0) & DocumentsContract.Document.FLAG_SUPPORTS_WRITE) != 0;
        } catch (RuntimeException e) {
            // it isn't that kind of place
        }
        return true;
    }

    private String nameOf(Uri u) {
        String n = null;
        try (Cursor q = getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (q != null && q.moveToFirst()) n = q.getString(0);
        } catch (RuntimeException e) {
            // it needn't have one
        }
        if (n == null) n = u.getLastPathSegment();
        n = Docs.clean(n);
        if (n.lastIndexOf('.') < 1) {
            String t = getContentResolver().getType(u);
            n += t == null ? "" : t.contains("wordprocessingml") ? ".docx" : t.contains("msword") ? ".doc" : t.contains("opendocument.text") ? ".odt" : t.contains("rtf") ? ".rtf" : t.contains("html") ? ".html" : ".txt";
        }
        return n;
    }

    // ------------------------------------------------------------------------------------------- the phone's screens

    private void choose(int id, int what, Intent i) {
        main.post(() -> {
            if (asking >= 0) answer(asking, new JSONObject()); // an older question nobody will answer
            asking = id;
            try {
                startActivityForResult(i, what);
            } catch (RuntimeException e) {
                asking = -1;
                refuse(id, new IOException("This phone has no app for that."));
            }
        });
    }

    @Override
    protected void onActivityResult(int what, int how, Intent i) {
        int id = asking;
        asking = -1;
        byte[] b = toSave;
        toSave = null;
        if (id < 0) return;
        Uri u = how == RESULT_OK && i != null ? i.getData() : null;
        if (u == null) {
            answer(id, new JSONObject());
            return;
        }
        work.execute(() -> {
            try {
                JSONObject o = new JSONObject();
                switch (what) {
                    case OPEN: {
                        boolean w = canWrite(u);
                        try {
                            getContentResolver().takePersistableUriPermission(u, i.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION));
                        } catch (RuntimeException e) {
                            Log.i(TAG, "only for now", e);
                        }
                        answer(id, with(o.put("uri", u.toString()).put("name", nameOf(u)).put("locked", !w), Docs.bytes(getContentResolver(), u)));
                        break;
                    }
                    case IMAGE: answer(id, with(o.put("name", nameOf(u)), picture(Docs.bytes(getContentResolver(), u)))); break;
                    case TREE: answer(id, o.put("name", docs.use(u))); break;
                    default:
                        Docs.put(getContentResolver(), u, need(b));
                        try {
                            getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                        } catch (RuntimeException e) {
                            Log.i(TAG, "only for now", e);
                        }
                        answer(id, o.put("uri", u.toString()).put("name", nameOf(u)));
                }
            } catch (IOException | JSONException | RuntimeException e) {
                refuse(id, e);
            }
        });
    }

    /** Phones take photos in kinds that Word can't show. */
    private static byte[] picture(byte[] b) throws IOException {
        int a = b.length < 12 ? 0 : b[0] & 0xff;
        if (a == 0x89 || a == 0xff || a == 'G' || a == 'R' || a == 'B') return b;
        android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        android.graphics.BitmapFactory.decodeByteArray(b, 0, b.length, o);
        o.inSampleSize = Math.max(1, Integer.highestOneBit(Math.max(1, Math.max(o.outWidth, o.outHeight) / 2500)));
        o.inJustDecodeBounds = false;
        android.graphics.Bitmap m = android.graphics.BitmapFactory.decodeByteArray(b, 0, b.length, o);
        if (m == null) throw new IOException("This phone can't read that picture.");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        m.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, out);
        m.recycle();
        return out.toByteArray();
    }

    private void send(String name, byte[] b) throws IOException {
        File f = Shelf.place(this, Docs.clean(name));
        Files.write(f.toPath(), b);
        main.post(() -> send(f));
    }

    private void send(File f) {
        Uri u = Shelf.uri(f);
        Intent i = new Intent(Intent.ACTION_SEND).setType(Shelf.type(f.getName())).putExtra(Intent.EXTRA_STREAM, u).putExtra(Intent.EXTRA_SUBJECT, f.getName().replaceFirst("\\.[a-z]+$", "")).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        i.setClipData(ClipData.newRawUri(f.getName(), u));
        startActivity(Intent.createChooser(i, null).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
    }

    private static PrintAttributes paper(JSONObject a) {
        int w = Math.max(1000, a.optInt("w", 11906) * 1000 / 1440), h = Math.max(1000, a.optInt("h", 16838) * 1000 / 1440);
        return new PrintAttributes.Builder().setMediaSize(new PrintAttributes.MediaSize("quill", "Document", w, h)).setResolution(new PrintAttributes.Resolution("quill", "600", 600, 600)).setColorMode(PrintAttributes.COLOR_MODE_COLOR)
                .setMinMargins(new PrintAttributes.Margins(a.optInt("left") * 1000 / 1440, a.optInt("top") * 1000 / 1440, a.optInt("right") * 1000 / 1440, a.optInt("bottom") * 1000 / 1440)).build();
    }

    private void pdf(int id, JSONObject a) {
        try {
            File f = Shelf.place(this, Docs.clean(a.optString("name", "Document.pdf")));
            PdfFile.write(web.createPrintDocumentAdapter(a.optString("title", "Document")), paper(a), f, why -> {
                try {
                    if (why != null || f.length() == 0) throw new IOException("The PDF couldn't be made.");
                    if (a.optBoolean("quiet")) answer(id, with(new JSONObject(), Files.readAllBytes(f.toPath())));
                    else {
                        send(f);
                        answer(id, new JSONObject());
                    }
                } catch (IOException | JSONException | RuntimeException e) {
                    refuse(id, e);
                }
            });
        } catch (IOException | RuntimeException | LinkageError e) {
            Log.w(TAG, "pdf", e);
            print(id, a); // the print screen can save one too
        }
    }

    private void print(int id, JSONObject a) {
        try {
            ((PrintManager) getSystemService(PRINT_SERVICE)).print(a.optString("title", "Document"), web.createPrintDocumentAdapter(a.optString("title", "Document")), paper(a));
            answer(id, new JSONObject());
        } catch (RuntimeException e) {
            refuse(id, new IOException("This phone can't print."));
        }
    }

    private void link(Uri u) {
        if (!String.valueOf(u.getScheme()).matches("https?|mailto|tel")) return;
        try {
            startActivity(new Intent("tel".equals(u.getScheme()) ? Intent.ACTION_DIAL : Intent.ACTION_VIEW, u));
        } catch (ActivityNotFoundException e) {
            Log.i(TAG, "nothing opens that");
        }
    }

    private void look(boolean night) {
        int c = night ? 0xff160c12 : 0xfffbf4f5;
        frame.setBackgroundColor(c);
        getWindow().setStatusBarColor(c);
        getWindow().setNavigationBarColor(night ? 0xff24131b : 0xffffffff);
        View d = getWindow().getDecorView();
        int light = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        d.setSystemUiVisibility(night ? d.getSystemUiVisibility() & ~light : d.getSystemUiVisibility() | light);
    }

    // ------------------------------------------------------------------------------------- from other apps

    /** Hands over a file another app opened with this one, once the page is ready for it. */
    private void pending(int id) throws IOException, JSONException {
        up = true;
        Intent i = waiting;
        waiting = null;
        JSONObject o = new JSONObject();
        String a = i == null ? null : i.getAction();
        Uri u = null;
        CharSequence t = null;
        if (Intent.ACTION_VIEW.equals(a) || Intent.ACTION_EDIT.equals(a)) u = i.getData();
        else if (Intent.ACTION_SEND.equals(a)) {
            try {
                Object x = i.getParcelableExtra(Intent.EXTRA_STREAM);
                if (x instanceof Uri) u = (Uri) x;
                t = i.getCharSequenceExtra(Intent.EXTRA_TEXT);
            } catch (RuntimeException e) {
                Log.w(TAG, "odd intent", e);
            }
        }
        if (u != null) {
            u = mine(u.toString());
            boolean kept = false;
            try {
                getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                kept = true;
            } catch (RuntimeException e) {
                // most apps only lend it
            }
            boolean w = canWrite(u);
            answer(id, with((w ? o.put("uri", u.toString()) : o).put("name", nameOf(u)).put("locked", !w).put("lent", !kept), Docs.bytes(getContentResolver(), u)));
        } else if (t != null) answer(id, with(o.put("name", "Shared text.txt").put("locked", true), t.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        else answer(id, o);
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        if (Intent.ACTION_MAIN.equals(i.getAction())) return;
        if ((getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0 && i.getBooleanExtra("again", false)) {
            setIntent(new Intent(i).putExtra("try", false)); // for the test: what Android does when it rebuilds the app
            recreate();
            return;
        }
        waiting = i;
        if (up) js("window.quillPending()");
    }

    @Override
    protected void onPause() {
        super.onPause();
        // straight away: when Android rebuilds the app, onDestroy comes before anything posted would run
        if (web != null) web.evaluateJavascript("window.quillKeep&&window.quillKeep(" + isChangingConfigurations() + ")", null);
    }

    @Override
    public void onBackPressed() {
        if (web == null || !up) {
            super.onBackPressed();
            return;
        }
        web.evaluateJavascript("window.quillBack()", v -> {
            if (!"true".equals(v)) moveTaskToBack(true);
        });
    }

    @Override
    protected void onDestroy() {
        if (web != null) frame.removeView(web);
        // some changes of the phone's settings make Android build the app again: the old page first hands over what's open
        if (isChangingConfigurations()) main.postDelayed(this::end, 5000);
        else end();
        super.onDestroy();
    }

    private void end() {
        work.shutdown();
        if (web != null) web.destroy();
        web = null;
    }
}
