package com.cristalteclado.android;

import android.content.Context;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.util.Log;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class EmojiCatalog {
    private static final String[] ICONS = { "😀", "👋", "🐱", "🍉", "🚲", "⚽", "💡", "💜", "🏁" };
    final Typeface typeface;
    final List<Group> groups = new ArrayList<>();
    private final Map<String, List<Entry>> variants = new LinkedHashMap<>();

    static final class Entry {
        final String glyph;
        final String description;

        Entry(String glyph, String description) {
            this.glyph = glyph;
            this.description = description;
        }
    }

    static final class Group {
        final String name;
        final String icon;
        final List<Entry> entries = new ArrayList<>();

        Group(String name, String icon) {
            this.name = name;
            this.icon = icon;
        }
    }

    EmojiCatalog(Context context) {
        typeface = loadTypeface(context);
        Paint font = new Paint();
        font.setTypeface(typeface);
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                context.getAssets().open("emoji.tsv"), StandardCharsets.UTF_8))) {
            Group group = null;
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.startsWith("[")) {
                    group = new Group(line.substring(1, line.length() - 1), ICONS[groups.size()]);
                    groups.add(group);
                } else if (group != null) {
                    int tab = line.indexOf('\t');
                    if (tab < 1) continue;
                    String glyph = line.substring(0, tab);
                    if (!font.hasGlyph(glyph)) continue;
                    Entry entry = new Entry(glyph, line.substring(tab + 1));
                    String base = withoutTones(glyph);
                    if (!containsTone(glyph)) {
                        group.entries.add(entry);
                    } else {
                        List<Entry> tones = variants.get(base);
                        if (tones == null) {
                            tones = new ArrayList<>();
                            variants.put(base, tones);
                        }
                        tones.add(entry);
                    }
                }
            }
        } catch (IOException error) {
            Log.e("Cristal", "No se pudo leer el catálogo de emojis", error);
        }
    }

    private static Typeface loadTypeface(Context context) {
        try {
            return Typeface.createFromAsset(context.getAssets(), "NotoColorEmoji.ttf");
        } catch (RuntimeException error) {
            Log.w("Cristal", "Se usará la fuente de emojis del dispositivo", error);
            return Typeface.DEFAULT;
        }
    }

    List<Entry> variants(String glyph) {
        return variants.get(withoutTones(glyph));
    }

    private static boolean containsTone(String glyph) {
        for (int index = 0; index < glyph.length();) {
            int cp = glyph.codePointAt(index);
            if (cp >= 0x1f3fb && cp <= 0x1f3ff) return true;
            index += Character.charCount(cp);
        }
        return false;
    }

    private static String withoutTones(String glyph) {
        StringBuilder base = new StringBuilder();
        for (int index = 0; index < glyph.length();) {
            int cp = glyph.codePointAt(index);
            if (cp != 0xfe0f && (cp < 0x1f3fb || cp > 0x1f3ff)) base.appendCodePoint(cp);
            index += Character.charCount(cp);
        }
        return base.toString();
    }
}
