package in.noyau.oge;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.webkit.*;
import android.widget.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

/** Render the same responsive Notes route and editor as the mobile website. */
public final class WebNotesActivity extends Activity {
    private static final String SITE = OgeSession.SITE;
    private static final String PATH = "/vault/notes";
    private static final String COOKIE = "__Host-oge-notes-view";
    private final ExecutorService network = Executors.newSingleThreadExecutor();
    private LinearLayout root;
    private WebView web;
    private OgeSession session;
    private ValueCallback<Uri[]> fileCallback;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        session = ProfileActivity.activeSession();
        if (session == null) { finish(); return; }
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setFitsSystemWindows(true);
        setContentView(root);
        connect();
    }

    static void clearCredential() {
        CookieManager.getInstance().setCookie(SITE, COOKIE + "=; Path=/; Max-Age=0; Secure; HttpOnly; SameSite=Strict");
    }
    private boolean active() { return !isFinishing() && !isDestroyed() && session == ProfileActivity.activeSession(); }

    private void connect() {
        root.removeAllViews();
        root.addView(new ProgressBar(this));
        network.execute(() -> {
            try {
                JSONObject reply = session.request("POST", "/api/android/notes-view", new JSONObject());
                if (reply == null) { runOnUiThread(this::finish); return; }
                String credential = reply.getString("credential");
                if (!credential.matches("[a-f0-9]{64}\\.[A-Za-z0-9_-]{43}")) throw new IllegalStateException();
                SharedPreferences drafts = getSharedPreferences("notes_drafts", MODE_PRIVATE);
                boolean hasDraft = false;
                if (!drafts.getAll().isEmpty()) {
                    JSONObject workspace = session.request("GET", "/api/android/notes", null);
                    if (workspace != null) {
                        String prefix = workspace.getString("draftScope") + "/";
                        for (String key : drafts.getAll().keySet()) if (key.startsWith(prefix)) { hasDraft = true; break; }
                    }
                }
                final boolean recover = hasDraft;
                runOnUiThread(() -> {
                    if (!active()) return;
                    CookieManager.getInstance().setCookie(SITE, COOKIE + "=" + credential
                        + "; Path=/; Secure; HttpOnly; SameSite=Strict", ok -> {
                        if (!active()) return;
                        if (!ok) { unavailable(); return; }
                        if (recover) new AlertDialog.Builder(this).setMessage("You have an edit from the previous Android editor on this device.")
                            .setPositiveButton("Review existing edit", (d, w) -> openNative())
                            .setNegativeButton("Open Notes", (d, w) -> openWeb())
                            .setOnCancelListener(d -> finish()).show();
                        else openWeb();
                    });
                });
            } catch (Exception failure) { runOnUiThread(() -> { if (active()) unavailable(); }); }
        });
    }
    private void openNative() {
        startActivity(new Intent(this, NotesActivity.class)); finish();
    }
    private void unavailable() {
        destroyPage();
        root.removeAllViews();
        TextView message = new TextView(this);
        message.setText("Couldn’t open the mobile Notes page.");
        root.addView(message);
        Button retry = new Button(this);
        retry.setText("Try again");
        retry.setOnClickListener(v -> connect());
        root.addView(retry);
        Button fallback = new Button(this);
        fallback.setText("Open Android editor");
        fallback.setOnClickListener(v -> openNative());
        root.addView(fallback);
    }
    private boolean isSite(Uri uri) {
        return "https".equals(uri.getScheme()) && "oge.noyau.in".equals(uri.getEncodedAuthority());
    }
    private void openWeb() {
        root.removeAllViews();
        web = new WebView(this);
        root.addView(web, new LinearLayout.LayoutParams(-1, -1));
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, false);
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = callback;
                Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
                try { startActivityForResult(pick, 1); }
                catch (ActivityNotFoundException unavailable) { callback.onReceiveValue(null); fileCallback = null; }
                return true;
            }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (!request.isForMainFrame()) return false;
                Uri uri = request.getUrl();
                if (isSite(uri) && PATH.equals(uri.getEncodedPath())) return false;
                if (isSite(uri) && "/register".equals(uri.getPath())) { unavailable(); return true; }
                if (isSite(uri) && ("/".equals(uri.getPath()) || "/settings".equals(uri.getPath()) || "/profile".equals(uri.getPath()))) {
                    setResult(RESULT_OK, new Intent().putExtra("path", uri.getPath()));
                    finish(); return true;
                }
                if ("https".equals(uri.getScheme()) && request.hasGesture()) {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, uri)); }
                    catch (ActivityNotFoundException missing) { Toast.makeText(WebNotesActivity.this, "No browser available.", Toast.LENGTH_SHORT).show(); }
                }
                return true;
            }
            @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame() && active()) unavailable();
            }
            @Override public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse error) {
                if (request.isForMainFrame() && active()) unavailable();
            }
            @Override public void onPageFinished(WebView view, String url) {
                if (!isSite(Uri.parse(url)) || !PATH.equals(Uri.parse(url).getPath())) return;
                // Send non-Notes navigation through the Activity, including React links.
                view.evaluateJavascript("if (!window.ogeNativeLinks) {window.ogeNativeLinks=true;document.addEventListener('click',e=>{const a=e.target.closest('a[href]');if(!a)return;const u=new URL(a.href);if(u.protocol==='https:'&&(u.origin!==location.origin||u.pathname!=='/vault/notes')&&!u.pathname.startsWith('/api/')){e.preventDefault();e.stopImmediatePropagation();location.assign(u.href)}},true)}", null);
            }
        });
        web.loadUrl(SITE + PATH);
    }
    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code == 1 && fileCallback != null) {
            Uri selected = result == RESULT_OK && data != null ? data.getData() : null;
            fileCallback.onReceiveValue(selected != null && "content".equals(selected.getScheme()) ? new Uri[]{ selected } : null);
            fileCallback = null;
        }
    }
    @Override public void onBackPressed() {
        if (web == null) { finish(); return; }
        web.evaluateJavascript("(()=>{const b=document.querySelector('.editor-dialog .close-button,.reader-panel .reader-close');if(b){b.click();return true}return false})()", closed -> {
            if (!"true".equals(closed) && active()) finish();
        });
    }
    private void destroyPage() {
        if (web != null) { root.removeView(web); web.stopLoading(); web.destroy(); web = null; }
    }
    @Override protected void onDestroy() {
        network.shutdown();
        if (fileCallback != null) fileCallback.onReceiveValue(null);
        destroyPage();
        super.onDestroy();
    }
}
