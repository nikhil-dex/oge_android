package in.noyau.oge;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;

final class OgeSession {
    static final String SITE = "https://oge.noyau.in";
    private String token;
    static final class RateLimited extends IOException {}

    JSONObject request(String method, String route, JSONObject data) throws Exception {
        HttpsURLConnection connection = (HttpsURLConnection) new URL(SITE + route).openConnection();
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setUseCaches(false);
            connection.setConnectTimeout(12000);
            connection.setReadTimeout(route.startsWith("/api/android/notes") ? 45000 : 15000);
            connection.setRequestMethod(method);
            connection.setRequestProperty("Accept", "application/json");
            if (token != null) connection.setRequestProperty("Authorization", "Bearer " + token);
            if (data != null) {
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json");
                try (OutputStream body = connection.getOutputStream()) {
                    body.write(data.toString().getBytes(StandardCharsets.UTF_8));
                }
            }
            int status = connection.getResponseCode();
            if (status == 429) throw new RateLimited();
            if (status == 401) return null;
            if (status != 200) {
                String message = "Request failed (" + status + ").";
                try (InputStream stream = connection.getErrorStream()) {
                    if (stream != null) message = readJson(stream, 4096).optString("error", message);
                } catch (Exception ignored) { /* Keep the HTTP status for non-JSON responses. */ }
                throw new IOException(message);
            }
            try (InputStream stream = connection.getInputStream()) {
                return readJson(stream, 512 * 1024);
            }
        } finally { connection.disconnect(); }
    }

    private JSONObject readJson(InputStream stream, int limit) throws Exception {
        ByteArrayOutputStream result = new ByteArrayOutputStream();
        byte[] part = new byte[2048];
        int count;
        while ((count = stream.read(part)) != -1) {
            if (result.size() + count > limit) throw new IOException("Response too large");
            result.write(part, 0, count);
        }
        return new JSONObject(result.toString("UTF-8"));
    }

    boolean exchange(String code, String verifier) throws Exception {
        JSONObject reply = request("POST", "/api/android/exchange",
            new JSONObject().put("code", code).put("verifier", verifier));
        return acceptToken(reply);
    }

    boolean signIn(String email, String password) throws Exception {
        return acceptToken(request("POST", "/api/android/password",
            new JSONObject().put("email", email).put("password", password)));
    }

    private boolean acceptToken(JSONObject reply) throws Exception {
        if (reply == null) return false;
        token = reply.getString("token");
        return true;
    }

    JSONObject profile() throws Exception { return request("GET", "/api/android/session", null); }

    JSONObject changeModule(String id, boolean enabled) throws Exception {
        return request("PATCH", "/api/android/session", new JSONObject().put("id", id).put("enabled", enabled));
    }

    void close() {
        try { if (token != null) request("DELETE", "/api/android/session", null); }
        catch (Exception offline) { /* Local sign-out still completes. The server grant expires. */ }
        finally { token = null; }
    }
}
