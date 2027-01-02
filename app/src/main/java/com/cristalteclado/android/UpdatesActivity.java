package com.cristalteclado.android;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.IOException;

public final class UpdatesActivity extends Activity {
    private static final int INSTALL_PERMISSION = 5;

    private TextView status;
    private Button check;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(content);
        int side = Ui.dp(this, 24);
        content.setPadding(side, side, side, side);
        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            int top = insets.getSystemWindowInsetTop();
            int bottom = insets.getStableInsetBottom();
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsetsIgnoringVisibility(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                top = bars.top;
                bottom = bars.bottom;
            }
            content.setPadding(side, side + top, side, side + bottom);
            return insets;
        });
        setContentView(scroll);

        TextView title = Ui.label(this, "Actualizaciones", 28, 0xfff7f6f8);
        title.setGravity(Gravity.START);
        content.addView(title);
        status = Ui.label(this, "", 15, 0xffdedde4);
        status.setGravity(Gravity.START);
        add(content, status);
        check = button(content, "Buscar actualización", this::checkForUpdate);
        showCurrent();
    }

    private void showCurrent() {
        try {
            String current = UpdateApk.installed(this).versionName;
            String channel = getPackageName().endsWith(".beta") ? "Beta" : "Estable";
            status.setText("Versión instalada " + current + " · " + channel);
        } catch (PackageManager.NameNotFoundException error) {
            status.setText("No se pudo leer la versión instalada.");
        }
    }

    private void checkForUpdate() {
        work("Buscando actualización…", () -> {
            JSONObject feed = UpdateChannel.readFeed(this);
            long current = UpdateApk.version(UpdateApk.installed(this));
            JSONObject release = feed.getJSONObject("release");
            long version = release.getLong("versionCode");
            String profileStatus = syncSettings(feed);
            if (version <= current) {
                return () -> status.setText(profileStatus + "Ya tienes la última versión.");
            }

            String name = release.getString("versionName");
            runOnUiThread(() -> status.setText("Descargando la versión " + name + "…"));
            PackageInfo candidate = UpdateApk.download(this,
                    UpdateChannel.secureUrl(release.getString("apkUrl")),
                    release.getString("sha256"), version);
            return () -> {
                status.setText(profileStatus + "Versión " + candidate.versionName + " lista para instalar.");
                install();
            };
        });
    }

    private String syncSettings(JSONObject feed) {
        try {
            return UpdateChannel.syncProfile(this, feed) ? "Ajustes del teclado aplicados.\n" : "";
        } catch (IOException | org.json.JSONException error) {
            return "No se pudieron consultar los ajustes del teclado.\n";
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != INSTALL_PERMISSION || Build.VERSION.SDK_INT < 26) return;
        if (getPackageManager().canRequestPackageInstalls()) {
            work("Verificando la APK…", () -> {
                UpdateApk.verify(this, UpdateApk.file(this));
                return this::install;
            });
        } else {
            status.setText("Android requiere autorizar la instalación desde esta app.");
        }
    }

    private void install() {
        if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
            Intent permissions = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + getPackageName()));
            try {
                startActivityForResult(permissions, INSTALL_PERMISSION);
            } catch (ActivityNotFoundException error) {
                status.setText("Android no ofrece la autorización de instalación.");
            }
            return;
        }
        Uri apk = UpdateApk.uri(this);
        Intent installer = new Intent(Intent.ACTION_VIEW)
                .setDataAndType(apk, UpdateApk.TYPE)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        installer.setClipData(ClipData.newRawUri(UpdateApk.NAME, apk));
        try {
            startActivity(installer);
        } catch (ActivityNotFoundException error) {
            status.setText("Android no encontró el instalador de aplicaciones.");
        }
    }

    private void work(String message, Operation operation) {
        status.setText(message);
        check.setEnabled(false);
        UpdateChannel.IO.execute(() -> {
            try {
                Runnable result = operation.run();
                finishWork(result);
            } catch (Exception error) {
                finishWork(() -> status.setText(error instanceof IOException && error.getMessage() != null
                        ? error.getMessage() : "No se pudo completar la actualización. Inténtalo de nuevo."));
            }
        });
    }

    private void finishWork(Runnable result) {
        runOnUiThread(() -> {
            if (!isFinishing() && !isDestroyed()) {
                check.setEnabled(true);
                result.run();
            }
        });
    }

    private Button button(LinearLayout content, String label, Runnable click) {
        Button button = new Button(this);
        button.setAllCaps(false);
        button.setText(label);
        button.setOnClickListener(view -> click.run());
        add(content, button);
        return button;
    }

    private void add(LinearLayout content, android.view.View child) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = Ui.dp(this, 10);
        content.addView(child, params);
    }

    private interface Operation {
        Runnable run() throws Exception;
    }
}
