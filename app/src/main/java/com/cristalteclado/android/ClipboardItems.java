package com.cristalteclado.android;

import android.Manifest;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentUris;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class ClipboardItems {
    private static final Pattern DETAILS = Pattern.compile(
            "(?i)https?://[^\\s]+|[\\w.+-]+@[\\w.-]+\\.[a-z]{2,}|\\+?\\d[\\d ().-]{6,}\\d"
            + "|\\b\\d{1,6} +[\\p{L} .'-]{2,40} +(?:street|st|ave|avenue|rd|road)\\b"
            + "|\\b(?:calle|avenida|paseo) +[\\p{L} .'-]{2,40} +\\d{1,6}\\b");
    static String imagePermission() {
        return Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_IMAGES
                : Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    static ClipData.Item copied(Context context) {
        try {
            ClipData clip = context.getSystemService(ClipboardManager.class).getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0) return null;
            android.os.PersistableBundle extras = clip.getDescription().getExtras();
            if (extras != null && extras.getBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, false))
                return null;
            return clip.getItemAt(0);
        } catch (SecurityException blocked) {
            return null;
        }
    }

    static String extracted(CharSequence value) {
        Matcher match = DETAILS.matcher(value);
        return match.find() ? match.group().trim() : "";
    }

    static Uri latestScreenshot(Context context) {
        if (context.checkSelfPermission(imagePermission()) != PackageManager.PERMISSION_GRANTED
                && (Build.VERSION.SDK_INT < 34 || context.checkSelfPermission(
                        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                        != PackageManager.PERMISSION_GRANTED)) return null;
        Uri images = MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
        String name = MediaStore.Images.Media.DISPLAY_NAME;
        String date = MediaStore.Images.Media.DATE_ADDED;
        long cutoff = System.currentTimeMillis() / 1000 - 86400;
        String condition = date + " > ? AND (lower(" + name + ") LIKE ? OR lower(" + name
                + ") LIKE ? OR lower(" + name + ") LIKE ?)";
        try (Cursor cursor = context.getContentResolver().query(images,
                new String[]{MediaStore.Images.Media._ID}, condition,
                new String[]{Long.toString(cutoff), "%screenshot%", "%captura%", "%screen_shot%"},
                date + " DESC")) {
            return cursor != null && cursor.moveToFirst()
                    ? ContentUris.withAppendedId(images, cursor.getLong(0)) : null;
        } catch (RuntimeException unavailable) {
            return null;
        }
    }

    private ClipboardItems() {}
}
