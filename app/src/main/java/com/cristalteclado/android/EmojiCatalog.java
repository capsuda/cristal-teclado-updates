package com.cristalteclado.android;

import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Log;
import android.util.LruCache;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class EmojiCatalog {
    private static final String[] ICONS = { "😀", "👋", "🐱", "🍉", "🚲", "⚽", "💡", "💜", "🏁" };
    private static final int CELL = 72;
    private static final int COLUMNS = 10;
    private static final int PAGE_SIZE = COLUMNS * COLUMNS;

    final List<Group> groups = new ArrayList<>();
    private final Map<String, Entry> entries = new HashMap<>();
    private final Map<String, List<Entry>> variants = new HashMap<>();
    private final AssetManager assets;
    private final LruCache<Integer, Bitmap> pages = new LruCache<>(3);
    private final LruCache<Integer, Bitmap> pictures = new LruCache<>(96);

    static final class Entry {
        final String glyph;
        final String description;
        final int index;

        Entry(String glyph, String description, int index) {
            this.glyph = glyph;
            this.description = description;
            this.index = index;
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
        assets = context.getAssets();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                assets.open("emoji.tsv"), StandardCharsets.UTF_8))) {
            Group group = null;
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.startsWith("[")) {
                    group = new Group(line.substring(1, line.length() - 1), ICONS[groups.size()]);
                    groups.add(group);
                } else if (group != null) {
                    int first = line.indexOf('\t');
                    int last = line.lastIndexOf('\t');
                    if (first < 1 || last <= first) continue;
                    String glyph = line.substring(0, first);
                    Entry entry = new Entry(glyph, line.substring(first + 1, last),
                            Integer.parseInt(line.substring(last + 1)));
                    entries.put(glyph, entry);
                    if (containsTone(glyph)) {
                        variants.computeIfAbsent(withoutTones(glyph), key -> new ArrayList<>())
                                .add(entry);
                    } else {
                        group.entries.add(entry);
                    }
                }
            }
        } catch (IOException error) {
            Log.e("Cristal", "No se pudo leer el catálogo de emojis", error);
        }
    }

    Entry get(String glyph) {
        return entries.get(glyph);
    }

    Bitmap picture(Entry entry) {
        Bitmap cached = pictures.get(entry.index);
        if (cached != null) return cached;

        int pageNumber = entry.index / PAGE_SIZE;
        Bitmap page = pages.get(pageNumber);
        if (page == null) {
            try (InputStream input = assets.open("emoji-" + pageNumber + ".webp")) {
                page = BitmapFactory.decodeStream(input);
            } catch (IOException error) {
                Log.e("Cristal", "No se pudo leer la hoja de emojis", error);
            }
            if (page == null || page.getWidth() < CELL * COLUMNS
                    || page.getHeight() < CELL * COLUMNS) return null;
            pages.put(pageNumber, page);
        }

        int cell = entry.index % PAGE_SIZE;
        Bitmap image = Bitmap.createBitmap(page, (cell % COLUMNS) * CELL,
                (cell / COLUMNS) * CELL, CELL, CELL);
        pictures.put(entry.index, image);
        return image;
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
