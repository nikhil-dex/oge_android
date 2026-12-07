package in.noyau.oge;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.*;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

/** Subject picker, newest-first note pages and a version-checked body editor. */
public final class NotesActivity extends Activity {
    private final ExecutorService network = Executors.newSingleThreadExecutor();
    private LinearLayout panel;
    private OgeSession session;
    private String repo = "", subject = "", subjectName = "", id = "";
    private String draftScope = "";
    private int page, generation;
    private SharedPreferences drafts;
    private interface Work { JSONObject run() throws Exception; }
    private interface Result { void show(JSONObject value) throws Exception; }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        session = ProfileActivity.activeSession();
        if (session == null) { finish(); return; }
        setContentView(R.layout.activity_profile);
        panel = findViewById(R.id.screen_content);
        drafts = getSharedPreferences("notes_drafts", MODE_PRIVATE);
        if (state != null) {
            draftScope = state.getString("scope", "");
            repo = state.getString("repo", "");
            subject = state.getString("subject", "");
            subjectName = state.getString("name", "");
            id = state.getString("id", "");
            page = state.getInt("page");
        }
        reload();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("repo", repo);
        state.putString("scope", draftScope);
        state.putString("subject", subject);
        state.putString("name", subjectName);
        state.putString("id", id);
        state.putInt("page", page);
    }
    @Override public void onDestroy() { generation++; network.shutdown(); super.onDestroy(); }
    @Override public void onBackPressed() {
        generation++;
        if (!id.isEmpty()) { id = ""; reload(); }
        else if (!subject.isEmpty()) { subject = ""; page = 0; reload(); }
        else super.onBackPressed();
    }

    private void screen(String title) {
        ((TextView)findViewById(R.id.screen_title)).setText(title);
        panel.removeAllViews();
    }
    private TextView text(String value) {
        TextView v = new TextView(this);
        v.setTextSize(17);
        v.setText(value);
        panel.addView(v);
        return v;
    }
    private void button(String title, Runnable run) {
        Button v = new Button(this);
        v.setAllCaps(false);
        v.setText(title);
        v.setOnClickListener(view -> run.run());
        panel.addView(v);
    }
    private String route() {
        Uri.Builder url = Uri.parse("/api/android/notes").buildUpon();
        if (!subject.isEmpty()) url.appendQueryParameter("repo", repo).appendQueryParameter("subject", subject);
        if (!id.isEmpty()) url.appendQueryParameter("id", id);
        else if (page > 0) url.appendQueryParameter("offset", String.valueOf(page * 5));
        return url.build().toString();
    }
    private void request(String title, Work work, Result result) {
        int ticket = ++generation;
        screen(title);
        panel.addView(new ProgressBar(this));
        network.execute(() -> {
            try {
                JSONObject value = work.run();
                runOnUiThread(() -> {
                    if (ticket != generation || isFinishing()) return;
                    if (value == null) { finish(); return; }
                    try { result.show(value); }
                    catch (Exception e) { failed("Unexpected response from Oge."); }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (ticket == generation && !isFinishing()) failed(e instanceof OgeSession.RateLimited
                        ? "Too many requests. Try again later." : e.getLocalizedMessage());
                });
            }
        });
    }
    private void failed(String message) {
        screen(id.isEmpty() ? "Couldn’t load Notes" : "Review note");
        text(message == null ? "Check your connection." : message);
        if (!id.isEmpty() && drafts.contains(key())) text("Your edit is kept on this device.");
        button("Check again", this::reload);
        button("Back", this::onBackPressed);
    }
    private void reload() {
        String path = route();
        request("Loading Notes…", () -> session.request("GET", path, null), value -> {
            if (!id.isEmpty()) { editor(value, ""); return; }
            boolean picking = subject.isEmpty();
            screen(picking ? "Subjects" : subjectName);
            JSONArray rows = value.getJSONArray(picking ? "subjects" : "notes");
            if (picking) {
                repo = value.getString("repo");
                draftScope = value.getString("draftScope");
            }
            if (rows.length() == 0) text(picking ? "No subjects yet." : "No notes on this page.");
            for (int i = 0; i < rows.length(); i++) {
                JSONObject row = rows.getJSONObject(i);
                String identifier = row.getString(picking ? "slug" : "id");
                String title = row.getString(picking ? "name" : "heading");
                button(title, () -> {
                    if (picking) { subject = identifier; subjectName = title; page = 0; }
                    else id = identifier;
                    reload();
                });
            }
            if (!picking && page > 0) button("Previous", () -> { page--; reload(); });
            if (value.optBoolean("hasMore")) button("Next", () -> { page++; reload(); });
        });
    }

    private String key() { return draftScope + "/" + subject + "/" + id; }
    private void editor(JSONObject note, String status) throws Exception {
        String key = key(), remote = note.getString("answer"), latest = note.getString("version");
        String local = drafts.getString(key, remote);
        String base = drafts.getString(key + "/base", latest);
        if (local.equals(remote)) {
            clearDraft(key);
            base = latest;
        }
        final String baseVersion = base;
        screen(note.getString("heading"));
        if (!status.isEmpty()) text(status);
        EditText body = new EditText(this);
        body.setGravity(android.view.Gravity.TOP);
        body.setMinLines(6);
        body.setText(local);
        panel.addView(body);
        body.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int st, int count, int after) {}
            public void onTextChanged(CharSequence s, int st, int before, int count) {
                drafts.edit().putString(key, s.toString()).putString(key + "/base", baseVersion).apply();
            }
            public void afterTextChanged(Editable e) {}
        });
        if (!latest.equals(baseVersion)) {
            text("The website version changed while you were editing. Review both before saving.");
            text("Current saved version").setTextIsSelectable(true);
            text(remote).setTextIsSelectable(true);
            button("Use my edited text", () -> new AlertDialog.Builder(this)
                .setMessage("Replace the displayed website version with your edited text?")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save my edit", (dialog, which) -> save(body, latest)).show());
            button("Use website version", () -> new AlertDialog.Builder(this)
                .setMessage("Discard this device’s draft and load the saved text?")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Discard draft", (dialog, which) -> { clearDraft(key); reload(); }).show());
        } else button("Save", () -> save(body, latest));
    }
    private void clearDraft(String key) { drafts.edit().remove(key).remove(key + "/base").apply(); }

    private void save(EditText body, String version) {
        String answer = body.getText().toString();
        if (answer.trim().isEmpty() || answer.length() > 20000) {
            body.setError("Enter 1–20,000 characters."); return;
        }
        String path = route(), key = key();
        drafts.edit().putString(key, answer).putString(key + "/base", version).apply();
        request("Saving note…", () -> {
            try { return session.request("PUT", path, new JSONObject().put("answer", answer).put("version", version)); }
            catch (Exception failure) {
                // A connection can drop after GitHub commits. Read before offering a retry.
                JSONObject saved;
                try { saved = session.request("GET", path, null); }
                catch (Exception offline) { throw new IOException("Save unconfirmed. Check again when connected."); }
                if (saved == null) return null;
                if (!answer.trim().equals(saved.getString("answer"))) throw failure;
                return saved;
            }
        }, saved -> { clearDraft(key); editor(saved, "Saved"); });
    }
}
