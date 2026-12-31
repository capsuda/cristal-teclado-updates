package com.cristalteclado.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

public final class SetupActivity extends Activity {
    private static final int BLUE = 0xffc9d8f7;
    private static final int WHITE = 0xfff7f6f8;
    private static final String[] THEMES = { "Sistema", "Claro", "Oscuro" };
    private InputMethodManager inputMethods;
    private TextView status;
    private TextView enable;
    private TextView pick;
    private TextView appearance;
    private String imeId;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        inputMethods = getSystemService(InputMethodManager.class);
        imeId = new ComponentName(this, CristalIme.class).flattenToShortString();

        FrameLayout root = new FrameLayout(this);
        root.addView(new Backdrop(), new FrameLayout.LayoutParams(-1, -1));
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        root.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            int top = insets.getSystemWindowInsetTop();
            int bottom = insets.getStableInsetBottom();
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsetsIgnoringVisibility(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                top = bars.top;
                bottom = bars.bottom;
            }
            view.setPadding(0, top, 0, bottom);
            return insets;
        });

        FrameLayout centering = new FrameLayout(this);
        centering.setFocusableInTouchMode(true);
        scroll.addView(centering, new ScrollView.LayoutParams(-1, -2));
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(24), dp(28), dp(24), dp(24));
        int width = Math.min(getResources().getDisplayMetrics().widthPixels, dp(510));
        centering.addView(content, new FrameLayout.LayoutParams(width, -2,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL));

        TextView title = Ui.label(this, "Cristal Teclado", 34, WHITE);
        title.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        content.addView(title);
        status = Ui.label(this, "", 15, 0xffcecdd6);
        status.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        add(content, status, 10, -2);

        enable = action("Activar teclado", true, () ->
                startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)));
        add(content, enable, 22, dp(46));
        pick = action("Elegir Cristal Teclado", false, inputMethods::showInputMethodPicker);
        add(content, pick, 8, dp(44));
        appearance = action("", false, this::chooseTheme);
        add(content, appearance, 8, dp(44));

        EditText test = new EditText(this);
        test.setHint("Toca aquí para probar el teclado");
        test.setContentDescription("Campo de prueba del teclado");
        test.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        test.setGravity(Gravity.TOP | Gravity.START);
        test.setTextColor(WHITE);
        test.setHintTextColor(0xffd9d8df);
        test.setTextSize(16);
        test.setPadding(dp(16), dp(13), dp(16), dp(13));
        test.setBackground(Ui.surface(this, 0xa0292831, 18, 0x66d8d7e4));
        add(content, test, 17, dp(79));
        add(content, action("Altura de teclas", false, this::chooseHeight), 14, dp(44));
        Switch punctuation = new Switch(this);
        punctuation.setText("Coma y punto junto al espacio");
        punctuation.setTextSize(15);
        punctuation.setTextColor(WHITE);
        punctuation.setPadding(dp(12), 0, dp(12), 0);
        punctuation.setChecked(Ui.settings(this).getBoolean(Ui.SIDE_PUNCTUATION, false));
        punctuation.setOnCheckedChangeListener((button, checked) ->
                Ui.settings(this).edit().putBoolean(Ui.SIDE_PUNCTUATION, checked).apply());
        add(content, punctuation, 8, dp(48));
        add(content, action("Actualizaciones", false,
                () -> startActivity(new Intent(this, UpdatesActivity.class))), 8, dp(44));
        centering.requestFocus();
        setContentView(root);
        refresh();
    }

    @Override public void onResume() {
        super.onResume();
        if (status != null) refresh();
        UpdateChannel.refreshProfile(this);
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && status != null) refresh();
    }

    private void refresh() {
        boolean enabled = false;
        for (InputMethodInfo info : inputMethods.getEnabledInputMethodList()) {
            if (imeId.equals(info.getId())) {
                enabled = true;
                break;
            }
        }
        String selected = Settings.Secure.getString(getContentResolver(),
                Settings.Secure.DEFAULT_INPUT_METHOD);
        boolean active = imeId.equals(selected);
        status.setText(active ? "Listo para escribir" : enabled
                ? "Elige Cristal Teclado para empezar." : "Actívalo para usarlo en tus apps.");
        enable.setVisibility(enabled ? View.GONE : View.VISIBLE);
        pick.setVisibility(enabled ? View.VISIBLE : View.GONE);
        pick.setText(active ? "Cambiar teclado" : "Elegir Cristal Teclado");
        appearance.setText("Apariencia · " + THEMES[Ui.settings(this).getInt(Ui.THEME, 0)]);
    }

    private void chooseTheme() {
        new AlertDialog.Builder(this).setTitle("Apariencia del teclado")
                .setSingleChoiceItems(THEMES, Ui.settings(this).getInt(Ui.THEME, 0),
                        (dialog, selection) -> {
                            Ui.settings(this).edit().putInt(Ui.THEME, selection).apply();
                            dialog.dismiss();
                            refresh();
                        })
                .setNegativeButton("Cerrar", null)
                .show();
    }

    private void chooseHeight() {
        int current = Ui.keyHeight(this);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(24), dp(8), dp(24), 0);
        TextView value = Ui.label(this, current + " dp", 16, WHITE);
        panel.addView(value);
        SeekBar height = new SeekBar(this);
        height.setContentDescription("Altura de las teclas");
        height.setMax(Ui.MAX_HEIGHT - Ui.MIN_HEIGHT);
        height.setProgress(current - Ui.MIN_HEIGHT);
        height.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                value.setText((Ui.MIN_HEIGHT + progress) + " dp");
            }

            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        panel.addView(height);
        new AlertDialog.Builder(this).setTitle("Altura de teclas")
                .setView(panel)
                .setPositiveButton("Aplicar", (dialog, button) -> Ui.settings(this).edit()
                        .putInt(Ui.KEY_HEIGHT, Ui.MIN_HEIGHT + height.getProgress()).apply())
                .setNeutralButton("Restablecer", (dialog, button) -> Ui.settings(this).edit()
                        .putInt(Ui.KEY_HEIGHT, Ui.DEFAULT_HEIGHT).apply())
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private TextView action(String label, boolean primary, Runnable click) {
        TextView button = Ui.label(this, label, 15, primary ? 0xff202c46 : WHITE);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setBackground(Ui.touchSurface(this, primary ? BLUE : 0x43656e87,
                primary ? 0xffe2e9fc : 0x867581a0, 14,
                primary ? Color.TRANSPARENT : 0x64bbc7df));
        button.setOnClickListener(view -> click.run());
        button.setFocusable(true);
        return button;
    }

    private void add(LinearLayout group, View view, int top, int height) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, height);
        params.topMargin = dp(top);
        group.addView(view, params);
    }

    private int dp(int value) {
        return Ui.dp(this, value);
    }

    private final class Backdrop extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Backdrop() {
            super(SetupActivity.this);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override protected void onDraw(Canvas canvas) {
            canvas.drawColor(0xff25232c);
            glow(canvas, .04f, .52f, 1.0f, 0xff686477);
            glow(canvas, .98f, .73f, .87f, 0xff535c8e);
            glow(canvas, .48f, 1.04f, .80f, 0xffbb795e);
            glow(canvas, .91f, .36f, .53f, 0xff3f465f);

            float width = getWidth();
            float height = getHeight();
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(12));
            paint.setColor(0x66edab9b);
            canvas.drawOval(-width * .33f, height * .59f, width * .81f, height * 1.17f, paint);
            paint.setColor(0x65a7acdb);
            canvas.drawOval(width * .28f, height * .45f, width * 1.29f, height * .95f, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        private void glow(Canvas canvas, float x, float y, float radius, int color) {
            paint.setShader(new RadialGradient(getWidth() * x, getHeight() * y,
                    Math.max(1, getWidth() * radius), color, Ui.tint(color, 0),
                    Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, getWidth(), getHeight(), paint);
            paint.setShader(null);
        }
    }
}
