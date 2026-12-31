package com.cristalteclado.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.IOException;
import java.net.URL;

public final class UpdatesActivity extends Activity {
    private static final int SELECT_APK = 4;
    private static final int INSTALL_PERMISSION = 5;

    private TextView status;
    private Button check;
    private Button source;
    private Button importApk;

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
        source = button(content, "Configurar fuente HTTPS", this::editSource);
        importApk = button(content, "Instalar una APK descargada", this::pickApk);
        String privateChannel = getString(R.string.private_channel);
        if (!privateChannel.isEmpty()) {
            button(content, "Abrir canal privado", () ->
                    openActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(privateChannel))));
        }
        showCurrent();
    }

    private void showCurrent() {
        try {
            String current = UpdateApk.installed(this).versionName;
            status.setText("Versión instalada " + current + (UpdateChannel.source(this).isEmpty()
                    ? "\nConfigura una fuente HTTPS para buscar descargas y recibir ajustes." : ""));
        } catch (PackageManager.NameNotFoundException error) {
            status.setText("No se pudo leer la versión instalada.");
        }
    }

    private void editSource() {
        EditText address = new EditText(this);
        address.setSingleLine(true);
        address.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        address.setHint("https://…/cristal-feed.json");
        address.setText(UpdateChannel.source(this));
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Fuente de actualizaciones")
                .setView(address)
                .setMessage("Se consultará este enlace para buscar versiones y ajustes de altura.")
                .setNegativeButton("Cancelar", null)
                .setNeutralButton("Desconectar", (ignored, button) -> {
                    UpdateChannel.setSource(this, "");
                    showCurrent();
                })
                .setPositiveButton("Guardar", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(view -> {
                    try {
                        String url = UpdateChannel.secureUrl(address.getText().toString().trim())
                                .toExternalForm();
                        UpdateChannel.setSource(this, url);
                        dialog.dismiss();
                        checkForUpdate();
                    } catch (IOException error) {
                        address.setError("Introduce un enlace HTTPS válido.");
                    }
                }));
        dialog.show();
    }

    private void checkForUpdate() {
        String configured = UpdateChannel.source(this);
        if (configured.isEmpty()) {
            editSource();
            return;
        }
        work("Buscando actualización…", () -> {
            JSONObject feed = UpdateChannel.read(configured);
            long current = UpdateApk.version(UpdateApk.installed(this));
            JSONObject release = feed.has("release") ? feed.getJSONObject("release") : null;
            long version = release == null ? current : release.getLong("versionCode");
            String settingsStatus;
            try {
                settingsStatus = UpdateChannel.syncProfile(this, configured, feed)
                        ? "Ajustes del teclado aplicados.\n" : "";
            } catch (IOException | org.json.JSONException error) {
                settingsStatus = "No se pudieron consultar los ajustes del teclado.\n";
            }
            String profile = settingsStatus;
            if (release == null || version <= current) {
                return () -> status.setText(profile + "Ya tienes la última versión.");
            }

            URL url = UpdateChannel.secureUrl(release.getString("apkUrl"));
            String hash = release.getString("sha256");
            String name = release.getString("versionName");
            return () -> {
                status.setText(profile + "Disponible la versión " + name + ".");
                new AlertDialog.Builder(this).setTitle("Descargar la versión " + name)
                        .setPositiveButton("Descargar", (dialog, choice) ->
                                work("Descargando y verificando la APK…", () -> {
                                    PackageInfo candidate = UpdateApk.download(this, url, hash, version);
                                    return () -> offerInstall(candidate);
                                }))
                        .setNegativeButton("Cancelar", null).show();
            };
        });
    }

    private void pickApk() {
        Intent open = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        try {
            startActivityForResult(open, SELECT_APK);
        } catch (ActivityNotFoundException error) {
            status.setText("Android no encontró el selector de archivos.");
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == SELECT_APK && result == RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            work("Verificando la APK…", () -> {
                PackageInfo candidate = UpdateApk.importApk(this, uri);
                return () -> offerInstall(candidate);
            });
        } else if (request == INSTALL_PERMISSION && Build.VERSION.SDK_INT >= 26) {
            if (getPackageManager().canRequestPackageInstalls()) {
                work("Verificando la APK…", () -> {
                    UpdateApk.verify(this, UpdateApk.file(this));
                    return this::install;
                });
            } else {
                status.setText("Android requiere autorizar la instalación desde esta app.");
            }
        }
    }

    private void offerInstall(PackageInfo candidate) {
        status.setText("APK verificada. Versión " + candidate.versionName + " lista para instalar.");
        new AlertDialog.Builder(this).setTitle("Instalar " + candidate.versionName)
                .setMessage("Android te pedirá confirmar la actualización.")
                .setPositiveButton("Continuar", (dialog, choice) -> install())
                .setNegativeButton("Cancelar", null).show();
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
        openActivity(installer);
    }

    private void openActivity(Intent intent) {
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException error) {
            status.setText("Android no encontró una aplicación para abrir este enlace.");
        }
    }

    private void work(String message, Operation operation) {
        status.setText(message);
        setBusy(true);
        UpdateChannel.IO.execute(() -> {
            try {
                Runnable result = operation.run();
                finishWork(result);
            } catch (Exception error) {
                finishWork(() -> status.setText(error instanceof IOException && error.getMessage() != null
                        ? error.getMessage() : "No se pudo completar la actualización. Revisa la fuente."));
            }
        });
    }

    private void finishWork(Runnable result) {
        runOnUiThread(() -> {
            if (!isFinishing() && !isDestroyed()) {
                setBusy(false);
                result.run();
            }
        });
    }

    private void setBusy(boolean busy) {
        check.setEnabled(!busy);
        source.setEnabled(!busy);
        importApk.setEnabled(!busy);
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
