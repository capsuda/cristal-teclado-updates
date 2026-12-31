package com.cristalteclado.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

public final class ProfileActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Uri data = getIntent().getData();
        String height = data != null && data.isHierarchical()
                && "cristal-teclado".equals(data.getScheme()) && "ajustes".equals(data.getHost())
                ? data.getQueryParameter("altura") : null;
        if (!Intent.ACTION_VIEW.equals(getIntent().getAction())
                || height == null || !height.matches("[0-9]{2}")
                || !Ui.validHeight(Integer.parseInt(height))) {
            Toast.makeText(this, "El ajuste de altura no es válido.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        int value = Integer.parseInt(height);
        new AlertDialog.Builder(this).setTitle("Altura de las teclas")
                .setMessage("¿Aplicar " + value + " dp a las teclas?")
                .setPositiveButton("Aplicar", (dialog, button) -> {
                    Ui.settings(this).edit().putInt(Ui.KEY_HEIGHT, value).apply();
                    Toast.makeText(this, "Altura aplicada", Toast.LENGTH_SHORT).show();
                    finish();
                })
                .setNegativeButton("Cancelar", (dialog, button) -> finish())
                .setOnCancelListener(dialog -> finish())
                .show();
    }
}
