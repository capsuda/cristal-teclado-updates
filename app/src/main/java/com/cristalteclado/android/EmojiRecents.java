package com.cristalteclado.android;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

final class EmojiRecents {
    private static final String KEY = "recent_emojis";
    private static final int LIMIT = 48;

    static List<String> read(SharedPreferences settings) {
        Set<String> unique = new LinkedHashSet<>();
        try {
            JSONArray saved = new JSONArray(settings.getString(KEY, "[]"));
            for (int i = 0; i < saved.length() && unique.size() < LIMIT; i++) {
                Object value = saved.opt(i);
                if (value instanceof String glyph && !glyph.isEmpty()) unique.add(glyph);
            }
        } catch (JSONException ignored) {
            // A damaged history can be rebuilt from the next emoji selection.
        }
        return new ArrayList<>(unique);
    }

    static boolean remember(SharedPreferences settings, String glyph) {
        List<String> recent = read(settings);
        if (!recent.isEmpty() && glyph.equals(recent.get(0))) return false;
        recent.remove(glyph);
        recent.add(0, glyph);
        settings.edit().putString(KEY,
                new JSONArray(recent.subList(0, Math.min(recent.size(), LIMIT))).toString()).apply();
        return true;
    }

    static void clear(SharedPreferences settings) {
        settings.edit().remove(KEY).apply();
    }

    private EmojiRecents() {}
}
