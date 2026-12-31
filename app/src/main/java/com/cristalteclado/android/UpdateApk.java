package com.cristalteclado.android;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HashSet;

import javax.net.ssl.HttpsURLConnection;

final class UpdateApk {
    static final String NAME = "cristal-actualizacion.apk";
    static final String TYPE = "application/vnd.android.package-archive";

    static File file(Context context) {
        return new File(context.getCacheDir(), NAME);
    }

    static Uri uri(Context context) {
        return Uri.parse("content://" + context.getPackageName() + ".update/" + NAME);
    }

    static PackageInfo installed(Context context) throws PackageManager.NameNotFoundException {
        return context.getPackageManager().getPackageInfo(context.getPackageName(), signingFlags());
    }

    static long version(PackageInfo info) {
        return Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
    }

    static PackageInfo download(Context context, URL url, String sha256, long version)
            throws IOException, PackageManager.NameNotFoundException {
        if (!sha256.matches("[0-9a-fA-F]{64}")) throw new IOException("La huella de la APK es inválida.");
        HttpsURLConnection connection = UpdateChannel.open(url);
        try (InputStream input = connection.getInputStream()) {
            return copyAndVerify(context, input, sha256, version);
        } finally {
            connection.disconnect();
        }
    }

    static PackageInfo importApk(Context context, Uri uri)
            throws IOException, PackageManager.NameNotFoundException {
        try (InputStream input = context.getContentResolver().openInputStream(uri)) {
            if (input == null) throw new IOException("No se pudo abrir el archivo.");
            return copyAndVerify(context, input, null, 0);
        }
    }

    private static PackageInfo copyAndVerify(Context context, InputStream input, String expectedSha,
            long expectedVersion) throws IOException, PackageManager.NameNotFoundException {
        File staging = File.createTempFile("update-", ".apk", context.getCacheDir());
        try {
            MessageDigest digest;
            try {
                digest = MessageDigest.getInstance("SHA-256");
            } catch (NoSuchAlgorithmException error) {
                throw new IOException(error);
            }

            try (FileOutputStream output = new FileOutputStream(staging)) {
                byte[] buffer = new byte[32_768];
                int count;
                long total = 0;
                while ((count = input.read(buffer)) != -1) {
                    total += count;
                    if (total > UpdateChannel.MAX_APK_SIZE) throw new IOException("La APK es demasiado grande.");
                    digest.update(buffer, 0, count);
                    output.write(buffer, 0, count);
                }
            }
            if (expectedSha != null && !hex(digest.digest()).equalsIgnoreCase(expectedSha)) {
                throw new IOException("La descarga no coincide con la huella del índice.");
            }
            PackageInfo candidate = verify(context, staging);
            if (expectedVersion != 0 && version(candidate) != expectedVersion) {
                throw new IOException("La APK no coincide con la versión anunciada.");
            }
            if (!staging.renameTo(file(context))) throw new IOException("No se pudo guardar la APK.");
            return candidate;
        } finally {
            staging.delete();
        }
    }

    static PackageInfo verify(Context context, File apk)
            throws IOException, PackageManager.NameNotFoundException {
        PackageInfo current = installed(context);
        PackageInfo candidate = context.getPackageManager().getPackageArchiveInfo(
                apk.getAbsolutePath(), signingFlags());
        if (candidate == null || !context.getPackageName().equals(candidate.packageName)) {
            throw new IOException("El archivo no es una APK de Cristal Teclado.");
        }
        Signature[] expected = signers(current);
        Signature[] actual = signers(candidate);
        if (expected == null || expected.length == 0 || actual == null
                || !new HashSet<>(Arrays.asList(expected)).equals(new HashSet<>(Arrays.asList(actual)))) {
            throw new IOException("La APK no está firmada con la clave de la app instalada.");
        }
        if (version(candidate) <= version(current)) {
            throw new IOException("La APK debe ser una versión más nueva que la instalada.");
        }
        return candidate;
    }

    private static int signingFlags() {
        return Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES
                : PackageManager.GET_SIGNATURES;
    }

    private static Signature[] signers(PackageInfo info) {
        return Build.VERSION.SDK_INT >= 28
                ? (info.signingInfo == null ? null : info.signingInfo.getApkContentsSigners())
                : info.signatures;
    }

    private static String hex(byte[] bytes) {
        StringBuilder result = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) {
            result.append(Character.forDigit((value & 0xff) >>> 4, 16));
            result.append(Character.forDigit(value & 0x0f, 16));
        }
        return result.toString();
    }

    private UpdateApk() {}
}
