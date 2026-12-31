package com.cristalteclado.android;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.net.ssl.HttpsURLConnection;

final class UpdateChannel {
    private static final String SOURCE = "update_source";
    private static final String PROFILE_REVISION = "profile_revision";
    private static final long PROFILE_INTERVAL_MS = 300_000;
    private static long nextProfileCheck;
    static final int MAX_APK_SIZE = 80 * 1024 * 1024;
    static final ExecutorService IO = Executors.newSingleThreadExecutor();

    static String source(Context context) {
        return Ui.settings(context).getString(SOURCE, context.getString(R.string.default_feed));
    }

    static synchronized void setSource(Context context, String source) {
        if (source.equals(source(context))) return;
        Ui.settings(context).edit().putString(SOURCE, source).remove(PROFILE_REVISION).apply();
        nextProfileCheck = 0;
    }

    static URL secureUrl(String address) throws IOException {
        URL url = new URL(address);
        if (!"https".equalsIgnoreCase(url.getProtocol()) || url.getHost().isEmpty()
                || url.getUserInfo() != null || url.getRef() != null) {
            throw new IOException("Introduce un enlace HTTPS válido.");
        }
        return url;
    }

    static HttpsURLConnection open(URL url) throws IOException {
        for (int redirects = 0; redirects <= 5; redirects++) {
            HttpsURLConnection connection = (HttpsURLConnection) url.openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setUseCaches(false);
            connection.setConnectTimeout(12_000);
            connection.setReadTimeout(15_000);
            try {
                int status = connection.getResponseCode();
                if (status == 200) return connection;
                String location = connection.getHeaderField("Location");
                if (status >= 300 && status < 400 && location != null) {
                    url = secureUrl(new URL(url, location).toExternalForm());
                    connection.disconnect();
                    continue;
                }
                if (status == 401 || status == 403) {
                    throw new IOException("La fuente exige acceso. Usa un enlace accesible desde la app.");
                }
                throw new IOException("La fuente respondió con el código " + status + ".");
            } catch (IOException | RuntimeException error) {
                connection.disconnect();
                throw error;
            }
        }
        throw new IOException("El enlace tiene demasiadas redirecciones.");
    }

    static JSONObject read(String source) throws IOException, JSONException {
        HttpsURLConnection connection = open(secureUrl(source));
        try (InputStream stream = connection.getInputStream();
                ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int count;
            while ((count = stream.read(buffer)) != -1) {
                if (bytes.size() + count > 32_768) throw new IOException("El índice es demasiado grande.");
                bytes.write(buffer, 0, count);
            }
            return new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
        } finally {
            connection.disconnect();
        }
    }

    static boolean syncProfile(Context context, String source, JSONObject feed)
            throws IOException, JSONException {
        JSONObject config = feed.has("profileUrl") ? read(feed.getString("profileUrl")) : feed;
        return applyProfile(context, source, config);
    }

    private static synchronized boolean applyProfile(Context context, String source, JSONObject feed)
            throws JSONException {
        if (!source.equals(source(context)) || !feed.has("profile")) return false;
        JSONObject profile = feed.getJSONObject("profile");
        long revision = profile.getLong("revision");
        SharedPreferences prefs = Ui.settings(context);
        if (revision <= prefs.getLong(PROFILE_REVISION, 0)) return false;

        SharedPreferences.Editor change = prefs.edit();
        boolean hasHeight = profile.has("keyHeightDp");
        boolean hasPunctuation = profile.has("sidePunctuation");
        if (hasHeight) {
            Object value = profile.get("keyHeightDp");
            if (!(value instanceof Integer height) || !Ui.validHeight(height)) {
                throw new JSONException("El ajuste de altura no es válido.");
            }
            change.putInt(Ui.KEY_HEIGHT, height);
        }
        if (hasPunctuation) {
            Object value = profile.get("sidePunctuation");
            if (!(value instanceof Boolean enabled)) {
                throw new JSONException("El ajuste de puntuación no es válido.");
            }
            change.putBoolean(Ui.SIDE_PUNCTUATION, enabled);
        }
        if (!hasHeight && !hasPunctuation) return false;
        change.putLong(PROFILE_REVISION, revision).apply();
        return true;
    }

    static synchronized void refreshProfile(Context context) {
        String source = source(context);
        long now = SystemClock.elapsedRealtime();
        if (source.isEmpty() || now < nextProfileCheck) return;
        nextProfileCheck = now + PROFILE_INTERVAL_MS;
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            try {
                syncProfile(app, source, read(source));
            } catch (IOException | JSONException ignored) {
                // Keep the last valid height when the update server is unavailable.
            }
        });
    }

    private UpdateChannel() {}
}
