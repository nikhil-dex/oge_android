package in.noyau.oge;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.content.Intent;
import android.content.ActivityNotFoundException;
import android.content.SharedPreferences;
import android.net.Uri;
import android.util.Base64;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.nio.charset.StandardCharsets;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

public final class ProfileActivity extends Activity {
    private static final ExecutorService NETWORK = Executors.newSingleThreadExecutor();
    // Process memory only. Each grant belongs to one device sign-in.
    private static OgeSession session;
    private static final int INK = 0xff173b31, MUTED = 0xff53675e;
    private LinearLayout panel;
    private int generation;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_profile);
        panel = findViewById(R.id.screen_content);
        login("");
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }

    @Override public void onStart() {
        super.onStart();
        if (!consumeCallback() && session != null) refresh(session);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        consumeCallback();
    }

    @Override public void onStop() { generation++; super.onStop(); }

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }

    private void screen(String heading) {
        TextView title = findViewById(R.id.screen_title);
        title.setText(heading);
        panel.removeAllViews();
    }

    private TextView label(String value, int size) {
        TextView text = new TextView(this);
        text.setTextColor(INK);
        text.setTextSize(size);
        text.setText(value);
        panel.addView(text);
        return text;
    }

    private Button action(String name, Runnable run) {
        Button button = new Button(this);
        button.setText(name);
        button.setAllCaps(false);
        button.setTextColor(0xffffffff);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(INK);
        shape.setCornerRadius(dp(10));
        button.setBackground(shape);
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1, dp(48));
        layout.topMargin = dp(16);
        panel.addView(button, layout);
        button.setOnClickListener(view -> run.run());
        return button;
    }

    private void login(String message) {
        screen("Sign in");
        label("Continue with Google, GitHub, or your linked Oge password.", 17);
        if (!message.isEmpty()) label(message, 15);
        action("Continue to sign in", this::startLogin);
    }

    private SharedPreferences pending() { return getSharedPreferences("pending_login", MODE_PRIVATE); }

    private static String base64(byte[] bytes) {
        return Base64.encodeToString(bytes, Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING);
    }

    private static String nonce() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return base64(bytes);
    }

    private void startLogin() {
        try {
            String verifier = nonce(), state = nonce();
            String challenge = base64(MessageDigest.getInstance("SHA-256")
                .digest(verifier.getBytes(StandardCharsets.US_ASCII)));
            pending().edit().putString("state", state).putString("verifier", verifier)
                .putLong("at", System.currentTimeMillis()).apply();
            Uri uri = Uri.parse(OgeSession.SITE + "/android/authorize").buildUpon()
                .appendQueryParameter("state", state).appendQueryParameter("challenge", challenge).build();
            startActivity(new Intent(Intent.ACTION_VIEW, uri));
        } catch (ActivityNotFoundException error) {
            login("Open or enable a browser on this phone, then try again.");
        } catch (java.security.NoSuchAlgorithmException error) {
            login("Sign-in could not start on this device.");
        }
    }

    private boolean consumeCallback() {
        Intent intent = getIntent();
        Uri link = intent.getData();
        if (!Intent.ACTION_VIEW.equals(intent.getAction()) || link == null) return false;
        setIntent(new Intent());
        if (!"https".equals(link.getScheme()) || !"oge.noyau.in".equals(link.getEncodedAuthority())
            || !"/android/open".equals(link.getEncodedPath()) || link.getEncodedFragment() == null) return false;
        Uri params = Uri.parse("https://oge.noyau.in/?" + link.getEncodedFragment());
        String expected = pending().getString("state", null);
        String verifier = pending().getString("verifier", null);
        String code = params.getQueryParameter("code");
        long age = System.currentTimeMillis() - pending().getLong("at", 0);
        if (expected == null || !expected.equals(params.getQueryParameter("state")) || verifier == null
            || code == null || !code.matches("[A-Za-z0-9_-]{43}") || age < 0 || age > 900000) {
            if (session == null) login("This sign-in link is no longer active. Start again.");
            return false;
        }
        pending().edit().clear().apply();
        OgeSession current = new OgeSession();
        session = current;
        load(current, code, verifier);
        return true;
    }

    private void refresh(OgeSession current) { load(current, null, null); }

    private void load(OgeSession current, String code, String verifier) {
        int request = ++generation;
        screen(code == null ? "Checking workspace…" : "Signing in…");
        panel.addView(new ProgressBar(this));
        NETWORK.execute(() -> {
            try {
                boolean authorized = code == null || current.exchange(code, verifier);
                JSONObject user = authorized ? current.profile() : null;
                runOnUiThread(() -> {
                    if (request != generation || session != current) return;
                    if (user == null) {
                        session = null;
                        login("Sign in again to open your workspace.");
                    } else if (user.optBoolean("setupRequired")) {
                        screen("Finish setup on your computer");
                        label(user.optString("email"), 17);
                        label("Open oge.noyau.in on your computer, sign in with this account, and finish workspace setup. Then come back here.", 16);
                        action("Check setup", () -> refresh(current));
                        action("Switch account", this::signOut);
                    } else {
                        screen("Profile");
                        label(user.optString("name"), 24);
                        label(user.optString("email"), 17);
                        action("Sign out", this::signOut);
                    }
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (request != generation || session != current) return;
                    screen("Connection unavailable");
                    if (code != null) action("Restart sign-in", this::signOut);
                    else action("Try again", () -> refresh(current));
                    action("Switch account", this::signOut);
                });
            }
        });
    }

    private void signOut() {
        ++generation;
        OgeSession previous = session;
        session = null;
        pending().edit().clear().apply();
        if (previous != null) NETWORK.execute(previous::close);
        login("Choose a different account in the browser to switch accounts.");
    }
}
