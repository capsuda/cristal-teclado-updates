package com.cristalteclado.android;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;

public final class KeyboardMediaProvider extends ContentProvider {
    private static final String AUTHORITY = "com.cristalteclado.android.media";
    private static final int MAX_BYTES = 16 * 1024 * 1024;

    interface Writer { void write(FileOutputStream stream) throws IOException; }

    static Uri save(Context context, String type, Writer writer) throws IOException {
        String extension = switch (type) {
            case "image/gif" -> "gif";
            case "image/jpeg" -> "jpg";
            case "image/webp" -> "webp";
            case "image/png" -> "png";
            default -> throw new IOException("Formato de imagen no compatible");
        };
        File folder = new File(context.getCacheDir(), "keyboard-media");
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("Sin carpeta temporal");
        File[] old = folder.listFiles();
        if (old != null) {
            long cutoff = System.currentTimeMillis() - 86400000L;
            for (File file : old) if (file.lastModified() < cutoff) file.delete();
        }
        String name = UUID.randomUUID() + "." + extension;
        File file = new File(folder, name);
        try (FileOutputStream stream = new FileOutputStream(file)) {
            writer.write(stream);
        } catch (IOException | RuntimeException failure) {
            file.delete();
            throw failure;
        }
        return new Uri.Builder().scheme("content").authority(AUTHORITY).appendPath(name).build();
    }

    static void copy(InputStream source, FileOutputStream target) throws IOException {
        if (source == null) throw new IOException("Imagen vacía");
        byte[] buffer = new byte[8192];
        int total = 0;
        int read;
        while ((read = source.read(buffer)) != -1) {
            total += read;
            if (total > MAX_BYTES) throw new IOException("Imagen demasiado grande");
            target.write(buffer, 0, read);
        }
    }

    private File file(Uri uri) {
        String name = uri.getLastPathSegment();
        if (uri.getPathSegments().size() != 1 || name == null
                || !name.matches("[0-9a-f-]{36}\\.(png|gif|jpg|webp)")) return null;
        return new File(new File(getContext().getCacheDir(), "keyboard-media"), name);
    }

    @Override public boolean onCreate() { return true; }

    @Override public String getType(Uri uri) {
        File file = file(uri);
        if (file == null) return null;
        String name = file.getName();
        if (name.endsWith(".jpg")) return "image/jpeg";
        return "image/" + name.substring(name.lastIndexOf('.') + 1);
    }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File file = file(uri);
        if (!"r".equals(mode) || file == null) throw new FileNotFoundException();
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection,
            String[] arguments, String sortOrder) {
        String[] columns = projection == null
                ? new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE} : projection;
        MatrixCursor cursor = new MatrixCursor(columns);
        File file = file(uri);
        if (file != null && file.isFile()) {
            MatrixCursor.RowBuilder row = cursor.newRow();
            row.add(OpenableColumns.DISPLAY_NAME, file.getName());
            row.add(OpenableColumns.SIZE, file.length());
        }
        return cursor;
    }

    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String where, String[] args) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String where, String[] args) {
        throw new UnsupportedOperationException();
    }
}
