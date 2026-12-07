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
import android.text.InputType;
import android.view.inputmethod.EditorInfo;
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
    private JSONObject account;

    // Register a module only when its Android screen ships.
    private interface HomeModule {
        String id();
        String title();
        void open(ProfileActivity activity);
    }
    private static final HomeModule[] MODULES = { new HomeModule() {
        public String id() { return "notes"; }
        public String title() { return "Notes"; }
        public void open(ProfileActivity activity) {
            activity.startActivityForResult(new Intent(activity, WebNotesActivity.class), 31);
        }
    } };

    static OgeSession activeSession() { return session; }

    private enum Destination { HOME, SETTINGS, PROFILE }
    private Destination destination = Destination.HOME;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_profile);
        panel = findViewById(R.id.screen_content);
        if (state != null && session != null) {
            destination = Destination.valueOf(state.getString("destination", Destination.HOME.name()));
        }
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

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("destination", destination.name());
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if (account != null && destination != Destination.HOME) {
            navigate(destination == Destination.PROFILE ? Destination.SETTINGS : Destination.HOME);
        } else {
            super.onBackPressed();
        }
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

    private String loginEmail = "";

    private EditText loginField(String title, int variation, String autofillHint) {
        TextView caption = label(title, 16);
        EditText field = new EditText(this);
        field.setId(View.generateViewId());
        caption.setLabelFor(field.getId());
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT | variation);
        field.setAutofillHints(autofillHint);
        field.setSaveEnabled(false);
        panel.addView(field);
        return field;
    }

    private void login(String message) {
        screen("Sign in");
        EditText email = loginField("Email address", InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, View.AUTOFILL_HINT_USERNAME);
        email.setText(loginEmail);
        EditText password = loginField("Oge password", InputType.TYPE_TEXT_VARIATION_PASSWORD, View.AUTOFILL_HINT_PASSWORD);
        password.setImeOptions(EditorInfo.IME_ACTION_DONE);
        if (!message.isEmpty()) label(message, 15).setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        Button submit = action("Sign in with email", () -> {
            String address = email.getText().toString().trim();
            if (!android.util.Patterns.EMAIL_ADDRESS.matcher(address).matches()) {
                email.setError("Enter your email address."); email.requestFocus(); return;
            }
            String secret = password.getText().toString();
            if (secret.isEmpty()) { password.setError("Enter your Oge password."); password.requestFocus(); return; }
            loginEmail = address;
            password.setText("");
            pending().edit().clear().apply();
            destination = Destination.HOME;
            OgeSession current = new OgeSession();
            session = current;
            load(current, () -> current.signIn(address, secret),
                "Check your email and linked Oge password.");
        });
        password.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId != EditorInfo.IME_ACTION_DONE) return false;
            submit.performClick();
            return true;
        });
        action("Continue with Google or GitHub", this::startLogin);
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
        destination = Destination.HOME;
        OgeSession current = new OgeSession();
        session = current;
        load(current, () -> current.exchange(code, verifier), "Sign in again to open your workspace.");
        return true;
    }

    private interface SignIn { boolean run() throws Exception; }

    private void refresh(OgeSession current) { load(current, null, null); }

    private void load(OgeSession current, SignIn authenticate, String rejected) {
        account = null;
        int request = ++generation;
        screen(authenticate == null ? "Checking workspace…" : "Signing in…");
        panel.addView(new ProgressBar(this));
        NETWORK.execute(() -> {
            try {
                boolean authorized = authenticate == null || authenticate.run();
                JSONObject user = authorized ? current.profile() : null;
                runOnUiThread(() -> {
                    if (request != generation || session != current) return;
                    if (user == null) {
                        session = null;
                        destination = Destination.HOME;
                        login(authorized ? "Sign in again to open your workspace." : rejected);
                    } else if (user.optBoolean("setupRequired")) {
                        destination = Destination.HOME;
                        screen("Finish setup on your computer");
                        label(user.optString("email"), 17);
                        label("Open oge.noyau.in on your computer, sign in with this account, and finish workspace setup. Then come back here.", 16);
                        action("Check setup", () -> refresh(current));
                        action("Switch account", this::signOut);
                    } else {
                        loginEmail = "";
                        account = user;
                        navigate(destination);
                    }
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (request != generation || session != current) return;
                    if (authenticate != null) {
                        session = null;
                        NETWORK.execute(current::close);
                        login(error instanceof OgeSession.RateLimited
                            ? "Too many attempts. Try again later."
                            : "Couldn’t complete sign-in. Check your connection and try again.");
                        return;
                    }
                    screen("Connection unavailable");
                    action("Try again", () -> refresh(current));
                    action("Switch account", this::signOut);
                });
            }
        });
    }

    private void navigate(Destination next) {
        ++generation;
        destination = next;
        switch (next) {
            case HOME:
                screen("Home");
                label("Your modules", 20);
                boolean hasCards = false;
                for (HomeModule module : MODULES) {
                    if (enabled(module)) {
                        action(module.title(), () -> module.open(this));
                        hasCards = true;
                    }
                }
                if (!hasCards) label(MODULES.length == 0 ? "No modules are available in this version yet."
                    : "Choose the modules you want on Home.", 16);
                action(hasCards ? "Settings" : "Choose modules", () -> navigate(Destination.SETTINGS));
                break;
            case SETTINGS:
                screen("Settings");
                label("Home modules", 20);
                if (MODULES.length == 0) label("Module switches will appear here as each module becomes available on Android.", 16);
                for (HomeModule module : MODULES) {
                    Switch toggle = new Switch(this);
                    toggle.setText(module.title());
                    toggle.setMinHeight(dp(48));
                    toggle.setChecked(enabled(module));
                    toggle.setOnCheckedChangeListener((button, checked) -> saveChoice(module, checked));
                    panel.addView(toggle);
                }
                action("Profile", () -> navigate(Destination.PROFILE));
                action("Sign out", this::signOut);
                break;
            case PROFILE:
                screen("Profile");
                label(account.optString("name"), 24);
                label(account.optString("email"), 17);
                break;
        }
    }

    private boolean enabled(HomeModule module) {
        JSONObject choices = account.optJSONObject("moduleChoices");
        return choices != null && choices.optBoolean(module.id());
    }

    private void saveChoice(HomeModule module, boolean enabled) {
        OgeSession current = session;
        int request = ++generation;
        screen("Saving settings…");
        NETWORK.execute(() -> {
            try {
                JSONObject updated = current.changeModule(module.id(), enabled);
                runOnUiThread(() -> {
                    if (request != generation || session != current) return;
                    if (updated == null) { signOut(); return; }
                    account = updated;
                    navigate(destination);
                });
            } catch (Exception unavailable) {
                runOnUiThread(() -> {
                    if (request != generation || session != current) return;
                    screen("Couldn’t confirm this change");
                    action("Reload settings", () -> refresh(current));
                });
            }
        });
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == 31 && result == RESULT_OK && data != null) {
            String path = data.getStringExtra("path");
            if ("/settings".equals(path)) destination = Destination.SETTINGS;
            if ("/profile".equals(path)) destination = Destination.PROFILE;
        }
    }

    private void signOut() {
        WebNotesActivity.clearCredential();
        ++generation;
        destination = Destination.HOME;
        account = null;
        OgeSession previous = session;
        session = null;
        pending().edit().clear().apply();
        if (previous != null) NETWORK.execute(previous::close);
        loginEmail = "";
        login("Signed out.");
    }
}
