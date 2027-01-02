package com.cristalteclado.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.function.IntConsumer;

import static com.cristalteclado.android.KeyboardPrefs.Flag.*;
import static com.cristalteclado.android.KeyboardPrefs.Value.*;

public final class SetupActivity extends Activity {
    private static final String REPO = "https://github.com/capsuda/cristal-teclado-updates";
    private final ArrayDeque<String> pages = new ArrayDeque<>();
    private KeyboardPrefs prefs;
    private ScrollView scroll;
    private LinearLayout content;
    private LinearLayout card;
    private TextView status;
    private int paper, panel, ink, secondary, line, accent;
    private boolean night;

    @Override public void onCreate(Bundle state) {
        night = Ui.dark(this);
        setTheme(night ? android.R.style.Theme_Material_NoActionBar
                : android.R.style.Theme_Material_Light_NoActionBar);
        super.onCreate(state);
        prefs = new KeyboardPrefs(this);
        if (state != null && state.getStringArray("pages") != null) {
            pages.addAll(Arrays.asList(state.getStringArray("pages")));
        }
        draw();
        if (state != null) restoreScroll(state.getInt("scroll"));
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putStringArray("pages", pages.toArray(new String[0]));
        if (scroll != null) state.putInt("scroll", scroll.getScrollY());
        super.onSaveInstanceState(state);
    }

    @Override protected void onResume() {
        super.onResume();
        refreshStatus();
        UpdateChannel.refreshProfile(this);
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) refreshStatus();
    }

    @Override public void onBackPressed() {
        if (pages.isEmpty()) super.onBackPressed();
        else {
            pages.removeLast();
            draw();
        }
    }

    private void open(String page) {
        pages.addLast(page);
        draw();
    }

    private void draw() {
        paper = night ? 0xff111219 : 0xfff2f3f8;
        panel = night ? 0xff20212a : Color.WHITE;
        ink = night ? 0xfff7f7fb : 0xff171822;
        secondary = night ? 0xffb7b9c9 : 0xff575a70;
        line = night ? 0xff353644 : 0xffe9eaf1;
        accent = night ? 0xffaebdff : 0xff394fb2;
        status = null;
        LinearLayout root = column();
        root.setBackgroundColor(paper);
        root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | (night ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                        | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR));
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets area = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                int keyboard = insets.getInsets(WindowInsets.Type.ime()).bottom;
                view.setPadding(area.left, area.top, area.right, Math.max(area.bottom, keyboard));
            } else {
                view.setPadding(0, insets.getSystemWindowInsetTop(), 0,
                        insets.getSystemWindowInsetBottom());
            }
            return insets;
        });
        if (!pages.isEmpty()) {
            TextView back = label("‹  " + parent(), 16, accent);
            back.setPadding(dp(22), 0, dp(22), 0);
            root.addView(back, new LinearLayout.LayoutParams(-1, dp(43)));
            back.setOnClickListener(view -> onBackPressed());
        }
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        content = column();
        content.setFocusableInTouchMode(true);
        content.setPadding(dp(18), dp(10), dp(18), dp(30));
        scroll.addView(content);
        String page = pages.isEmpty() ? "" : pages.getLast();
        TextView title = label(page.isEmpty() ? getString(R.string.app_name) : page, 33, ink);
        title.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        if (android.os.Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        content.addView(title);
        switch (page) {
            case "" -> home();
            case "Idiomas" -> languages(false);
            case "Añadir teclado" -> languages(true);
            case "Preferencias" -> preferences();
            case "Correcciones y sugerencias" -> corrections();
            case "Escritura por deslizamiento" -> glide();
            case "Escritura por voz" -> voice();
            case "Portapapeles" -> clipboard();
            case "Diccionario" -> {
                group("");
                link("Diccionario personal", () -> open("Diccionario personal"));
                link("Respuestas rápidas", () -> open("Respuestas rápidas"));
            }
            case "Respuestas rápidas" -> quickReplies();
            case "Diccionario personal" -> dictionary();
            case "Emojis, stickers y GIFs" -> emoji();
            case "Acerca de" -> about();
            case "Ayuda y comentarios" -> help();
            default -> {}
        }
        content.requestFocus();
        setContentView(root);
        root.requestApplyInsets();
        refreshStatus();
    }

    private void redraw() {
        int position = scroll.getScrollY();
        draw();
        restoreScroll(position);
    }

    private void restoreScroll(int position) {
        ScrollView target = scroll;
        target.post(() -> target.scrollTo(0, position));
    }

    private String parent() {
        if (pages.size() < 2) return "Ajustes";
        java.util.Iterator<String> reverse = pages.descendingIterator();
        reverse.next();
        return reverse.next();
    }

    private void home() {
        group("TECLADO");
        status = label("", 14, secondary);
        row(status);
        link("Activar teclado", () -> launch(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)));
        link("Elegir teclado", () -> getSystemService(InputMethodManager.class).showInputMethodPicker());
        EditText test = new EditText(this);
        test.setHint("Escribe aquí para probar");
        test.setTextColor(ink);
        test.setHintTextColor(secondary);
        test.setSingleLine(true);
        test.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        test.setBackgroundColor(Color.TRANSPARENT);
        test.setTextSize(16);
        test.setMinHeight(dp(48));
        row(test);
        link("Cambiar campo de prueba", () -> {
            String[] labels = {"Texto", "Correo electrónico", "Teléfono", "Número decimal", "Varias líneas"};
            int[] types = {
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
                InputType.TYPE_CLASS_PHONE,
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL | InputType.TYPE_NUMBER_FLAG_SIGNED,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            };
            new AlertDialog.Builder(this).setTitle("Probar el teclado").setItems(labels, (dialog, index) -> {
                test.setSingleLine(index != 4);
                test.setMaxLines(index == 4 ? 5 : 1);
                test.setInputType(types[index]);
                test.setHint(labels[index]);
                test.requestFocus();
                test.post(() -> {
                    InputMethodManager manager = getSystemService(InputMethodManager.class);
                    manager.restartInput(test);
                    manager.showSoftInput(test, InputMethodManager.SHOW_IMPLICIT);
                });
            }).show();
        });
        group("CONFIGURACIÓN");
        for (String page : new String[] {"Idiomas", "Preferencias", "Correcciones y sugerencias",
                "Escritura por deslizamiento", "Escritura por voz", "Portapapeles", "Diccionario",
                "Emojis, stickers y GIFs"}) {
            link(page, () -> open(page));
        }
        group("APLICACIÓN");
        if (getPackageName().endsWith(".beta")) {
            link("Versiones de prueba en GitHub", () -> web(REPO + "/releases"));
        } else {
            link("Actualizaciones", () -> startActivity(new Intent(this, UpdatesActivity.class)));
        }
        link("Califícanos en GitHub", () -> web(REPO));
        link("Acerca de", () -> open("Acerca de"));
        link("Ayuda y comentarios", () -> open("Ayuda y comentarios"));
    }

    private void refreshStatus() {
        if (status == null) return;
        String id = new ComponentName(this, CristalIme.class).flattenToShortString();
        String active = Settings.Secure.getString(getContentResolver(),
                Settings.Secure.DEFAULT_INPUT_METHOD);
        status.setText(id.equals(active) ? "Cristal Teclado está activo"
                : "Activa y elige Cristal Teclado para empezar");
    }

    private void languages(boolean add) {
        group(add ? "DISTRIBUCIONES DISPONIBLES" : "TECLADOS ACTIVOS");
        for (KeyboardPrefs.Language language : KeyboardPrefs.Language.values()) {
            boolean enabled = prefs.languages().contains(language);
            String layout = language == KeyboardPrefs.Language.EN ? "QWERTY" : "QWERTY (Ñ)";
            if (add) {
                toggle(language.label + " · " + layout, enabled, checked -> {
                    prefs.enable(language, checked);
                    draw();
                });
            } else if (enabled) {
                link(language.label, prefs.language() == language ? layout + "  ✓" : layout,
                        () -> { prefs.select(language); draw(); });
            }
        }
        if (!add) link("Añadir teclado", () -> open("Añadir teclado"));
        if (add) note("Mantén activado al menos un idioma.");
    }

    private void preferences() {
        group("TECLAS");
        flag("Fila de números", NUMBERS);
        flag("Fila de números para contraseñas", PASSWORD_NUMBERS);
        flag("Tecla de emojis", EMOJI_KEY);
        flag("Tecla de cambio de idioma", LANGUAGE_KEY);
        flag("Tecla de coma", COMMA);
        flag("Tecla de punto", PERIOD);
        group("APARIENCIA");
        choice("Tema", new String[]{"Sistema", "Claro", "Oscuro"},
                Ui.settings(this).getInt(Ui.THEME, 0), value -> {
                    Ui.settings(this).edit().putInt(Ui.THEME, value).apply();
                    recreate();
                });
        choice("Fuente", new String[]{"Predeterminada de Android", "Condensada", "Monoespaciada"},
                FONT);
        choice("Tamaño de fuente", new String[]{"Igual al dispositivo", "Pequeño", "Mediano", "Grande"},
                FONT_SIZE);
        emojiSize();
        range("Altura de las teclas", Ui.MIN_HEIGHT, Ui.MAX_HEIGHT, Ui.keyHeight(this), " dp",
                height -> Ui.settings(this).edit().putInt(Ui.KEY_HEIGHT, height).apply());
        group("DISTRIBUCIÓN");
        flag("Barra de sugerencias", STRIP);
        choice("Teclado para una sola mano", new String[]{"Desactivado", "Izquierda", "Derecha"}, HAND);
        flag("Mostrar distribución de accesibilidad", ACCESSIBLE);
        group("ATAJOS");
        flag("Punto al pulsar dos veces el espacio", DOUBLE_SPACE);
        flag("Espacio automático después de puntuación", AUTO_SPACE);
        flag("Mantener pulsadas las teclas para números", HOLD_NUMBERS);
        flag("Mantener pulsadas las teclas para símbolos", HOLD_SYMBOLS);
        flag("Deslizar hacia abajo para símbolos", FLICK);
        choice("Sensibilidad del deslizamiento", new String[]{"Baja", "Normal", "Alta"},
                FLICK_SENSITIVITY);
        group("PULSACIÓN DE TECLAS");
        flag("Sonido al pulsar teclas", SOUND);
        range("Volumen", 0, 100, prefs.get(VOLUME), " %", value -> prefs.set(VOLUME, value));
        flag("Vibración del teclado", VIBRATE);
        choice("Intensidad de vibración", new String[]{"Sistema", "Suave", "Media", "Fuerte"},
                prefs.get(VIBRATION), value -> prefs.set(VIBRATION, value));
        flag("Vista emergente de la tecla pulsada", POPUP);
        range("Duración de pulsación prolongada", 150, 700, prefs.get(HOLD_MS), " ms",
                value -> prefs.set(HOLD_MS, value));
    }

    private void corrections() {
        group("CORRECCIONES AUTOMÁTICAS");
        flag("Autocorrección", CORRECT);
        flag("Mayúsculas automáticas", CAPS);
        group("ORTOGRAFÍA Y GRAMÁTICA");
        link("Cambiar el corrector ortográfico predeterminado", () -> {
            try { startActivity(new Intent("android.settings.TEXT_SERVICES_SETTINGS")); }
            catch (ActivityNotFoundException unavailable) {
                launch(new Intent(Settings.ACTION_SETTINGS));
            }
        });
        flag("Sugerir correcciones ortográficas", SPELLING);
        flag("Sugerir concordancia", GRAMMAR);
        note("La barra propone correcciones locales para errores frecuentes, como “buenas noche” o “they is”. Toca una propuesta para aplicarla.");
        group("SUGERENCIAS");
        flag("Redacción inteligente", COMPOSE);
        flag("No sugerir palabras ofensivas", FILTER);
        flag("Barra de sugerencias", STRIP);
        flag("Sugerencias de palabras", WORDS);
        flag("Sugerencias de la siguiente palabra", NEXT_WORD);
        toggle("Sugerir contactos", prefs.on(CONTACTS), checked -> {
            prefs.set(CONTACTS, checked);
            if (checked && checkSelfPermission(android.Manifest.permission.READ_CONTACTS)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{android.Manifest.permission.READ_CONTACTS}, 1);
            }
        });
        flag("Respuestas inteligentes", REPLIES);
        note("Las sugerencias y respuestas se generan en el dispositivo.");
    }

    private void glide() {
        group("GESTOS");
        flag("Escritura por deslizamiento", GLIDE);
        flag("Mostrar el rastro del deslizamiento", TRAIL);
        flag("Eliminar palabras deslizando desde borrar", GLIDE_DELETE);
        flag("Mover el cursor deslizando sobre el espacio", GLIDE_CURSOR);
    }

    private void voice() {
        group("DICTADO");
        flag("Utilizar escritura por voz", VOICE);
        flag("Utilizar micrófono Bluetooth", BLUETOOTH);
        note("El dictado usa el servicio de reconocimiento instalado en Android.");
    }

    private void clipboard() {
        group("CONTENIDO RECIENTE");
        flag("Mostrar textos e imágenes copiados", CLIPBOARD);
        flag("Extraer direcciones, teléfonos y otros datos", CLIP_DETAILS);
        flag("Guardar capturas de pantalla recientes", SCREENSHOTS);
        link("Permitir acceso a capturas de pantalla", this::requestPhotoAccess);
        note("El acceso a fotos permite sugerir la última captura del dispositivo. Las apps compatibles permiten pegar imágenes.");
    }

    private void requestPhotoAccess() {
        String permission = ClipboardItems.imagePermission();
        if (checkSelfPermission(permission) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "Acceso concedido", Toast.LENGTH_SHORT).show();
        } else if (android.os.Build.VERSION.SDK_INT >= 34) {
            requestPermissions(new String[]{permission,
                    android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED}, 2);
        } else requestPermissions(new String[]{permission}, 2);
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request == 1 && (results.length == 0
                || results[0] != android.content.pm.PackageManager.PERMISSION_GRANTED)) {
            prefs.set(CONTACTS, false);
            draw();
        }
    }

    private void quickReplies() {
        for (KeyboardPrefs.Language language : prefs.languages()) {
            group(language.label.toUpperCase(java.util.Locale.ROOT));
            java.util.List<String> replies = prefs.replies(language, false);
            for (int i = 0; i < replies.size(); i++) {
                int slot = i;
                String value = replies.get(i);
                link(value, "Editar", () -> {
                    EditText field = new EditText(this);
                    field.setSingleLine();
                    field.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(80)});
                    field.setText(value);
                    field.selectAll();
                    new AlertDialog.Builder(this).setTitle("Respuesta rápida").setView(field)
                            .setPositiveButton("Guardar", (dialog, which) -> {
                                prefs.saveReply(language, slot, field.getText().toString().trim());
                                redraw();
                            }).setNeutralButton("Restablecer", (dialog, which) -> {
                                prefs.saveReply(language, slot, "");
                                redraw();
                            }).setNegativeButton("Cancelar", null).show();
                });
            }
        }
        note("Activa las respuestas en Correcciones y sugerencias. Pulsa el icono de respuesta al empezar un mensaje. Se guardan en este dispositivo. Evita guardar datos sensibles.");
    }

    private void dictionary() {
        for (KeyboardPrefs.Language language : prefs.languages()) {
            group(language.label.toUpperCase(java.util.Locale.ROOT));
            link("Añadir palabra", () -> {
                EditText field = new EditText(this);
                field.setSingleLine();
                AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Añadir palabra").setView(field)
                        .setPositiveButton("Guardar", null).setNegativeButton("Cancelar", null).create();
                dialog.show();
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
                    String word = java.text.Normalizer.normalize(field.getText().toString().trim(),
                            java.text.Normalizer.Form.NFC);
                    if (!word.matches("\\p{L}[\\p{L}\\p{M}'’-]{0,47}")) {
                        field.setError("Usa de 1 a 48 caracteres y empieza con una letra.");
                        return;
                    }
                    for (String saved : prefs.dictionary(language)) {
                        if (saved.equalsIgnoreCase(word)) {
                            field.setError("Esta palabra ya está guardada.");
                            return;
                        }
                    }
                    prefs.saveWord(language, word, true);
                    dialog.dismiss();
                    redraw();
                });
            });
            for (String word : new java.util.TreeSet<>(prefs.dictionary(language))) {
                link(word, "Eliminar", () -> new AlertDialog.Builder(this).setMessage("¿Eliminar «" + word + "»?")
                        .setPositiveButton("Eliminar", (dialog, which) -> {
                            prefs.saveWord(language, word, false);
                            draw();
                        }).setNegativeButton("Cancelar", null).show());
            }
        }
    }

    private void emoji() {
        group("DISTRIBUCIÓN");
        flag("Fila de acceso rápido a emojis", QUICK_EMOJI);
        flag("Emojis en el teclado de símbolos", SYMBOL_EMOJI);
        emojiSize();
        group("SUGERENCIAS");
        flag("Sugerencias de categorías de GIFs", GIFS);
        flag("Mostrar emojis en la barra de sugerencias", SUGGEST_EMOJI);
        link("Borrar emojis recientes", () -> new AlertDialog.Builder(this)
                .setMessage("¿Borrar la lista de emojis recientes de este dispositivo?")
                .setPositiveButton("Borrar", (dialog, which) -> {
                    EmojiRecents.clear(Ui.settings(this));
                    Toast.makeText(this, "Lista borrada", Toast.LENGTH_SHORT).show();
                }).setNegativeButton("Cancelar", null).show());
        group("STICKERS Y EXPLORACIÓN");
        flag("Mostrar stickers y explorar al abrir emojis", STICKERS);
        note("Cristal crea combinaciones de emojis localmente.");
    }

    private void emojiSize() {
        choice("Tamaño de emojis", new String[]{"Pequeño", "Predeterminado", "Grande"}, EMOJI_SIZE);
    }

    private void about() {
        group("CRISTAL TECLADO");
        try {
            row(label("Versión " + getPackageManager().getPackageInfo(getPackageName(), 0).versionName,
                    16, ink));
        } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {}
        link("Código fuente y licencias", () -> web(REPO));
    }

    private void help() {
        group("USAR EL TECLADO");
        row(label("Activa Cristal Teclado y selecciónalo en los ajustes de Android. Puedes probarlo en la pantalla principal.", 15, ink));
        row(label("Mantén pulsada una letra para ver sus variantes. Mantén pulsado el espacio para elegir un idioma.", 15, ink));
        row(label("Mantén pulsado 123 o ABC para copiar, cortar, pegar sin formato, deshacer o rehacer. Las acciones dependen de la aplicación.", 15, ink));
        row(label("Si el teclado corrige una palabra al pulsar espacio, toca borrar una vez para recuperar el texto original.", 15, ink));
        link("Enviar comentarios o reportar un problema", () -> web(REPO + "/issues"));
    }

    private void launch(Intent intent) {
        try { startActivity(intent); }
        catch (ActivityNotFoundException unavailable) {
            Toast.makeText(this, "No hay una aplicación compatible", Toast.LENGTH_SHORT).show();
        }
    }

    private void web(String url) { launch(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }

    private void group(String name) {
        if (!name.isEmpty()) {
            TextView heading = label(name, 12, secondary);
            heading.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            heading.setLetterSpacing(.08f);
            heading.setPadding(dp(12), dp(20), 0, dp(7));
            if (android.os.Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
            content.addView(heading);
        }
        card = column();
        card.setBackground(Ui.surface(this, panel, 17, Color.TRANSPARENT));
        card.setClipToOutline(true);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        if (name.isEmpty()) params.topMargin = dp(15);
        content.addView(card, params);
    }

    private void note(String message) {
        TextView note = label(message, 13, secondary);
        note.setPadding(dp(12), dp(9), dp(12), 0);
        content.addView(note);
    }

    private void row(View view) {
        if (card.getChildCount() > 0) {
            View divider = new View(this);
            divider.setBackgroundColor(line);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(1));
            params.leftMargin = dp(14);
            card.addView(divider, params);
        }
        view.setMinimumHeight(dp(51));
        view.setPadding(dp(15), dp(10), dp(15), dp(10));
        card.addView(view, new LinearLayout.LayoutParams(-1, -2));
    }

    private void link(String label, Runnable action) { link(label, "›", action); }

    private void link(String name, String value, Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(label(name, 16, ink), new LinearLayout.LayoutParams(0, -2, 1));
        TextView detail = label(value, 14, action == null ? secondary : accent);
        detail.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        detail.setPadding(dp(10), 0, 0, 0);
        detail.setMaxWidth(dp(150));
        row.addView(detail);
        if (action != null) {
            row.setBackground(Ui.touchSurface(this, panel, line, 0, Color.TRANSPARENT));
            row.setOnClickListener(view -> action.run());
            row.setFocusable(true);
        }
        row(row);
    }


    private void flag(String name, KeyboardPrefs.Flag flag) {
        toggle(name, prefs.on(flag), checked -> prefs.set(flag, checked));
    }

    private void toggle(String name, boolean value, java.util.function.Consumer<Boolean> change) {
        Switch control = new Switch(this);
        control.setText(name);
        control.setTextSize(16);
        control.setTextColor(ink);
        control.setSwitchPadding(dp(12));
        control.setThumbTintList(ColorStateList.valueOf(Color.WHITE));
        control.setTrackTintList(new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}}, new int[]{accent, secondary}));
        control.setChecked(value);
        control.setOnCheckedChangeListener((button, checked) -> change.accept(checked));
        row(control);
    }

    private void choice(String title, String[] options, KeyboardPrefs.Value setting) {
        choice(title, options, prefs.get(setting), value -> prefs.set(setting, value));
    }

    private void choice(String title, String[] options, int selected, IntConsumer consumer) {
        int selection = Math.max(0, Math.min(options.length - 1, selected));
        link(title, options[selection], () -> new AlertDialog.Builder(this).setTitle(title)
                .setSingleChoiceItems(options, selection, (dialog, index) -> {
                    dialog.dismiss();
                    consumer.accept(index);
                    if (night == Ui.dark(this)) redraw();
                }).setNegativeButton("Cancelar", null).show());
    }

    private void range(String title, int min, int max, int selected, String unit, IntConsumer change) {
        link(title, selected + unit, () -> {
            LinearLayout box = column();
            box.setPadding(dp(22), dp(12), dp(22), 0);
            TextView current = label(selected + unit, 17, ink);
            box.addView(current);
            SeekBar slider = new SeekBar(this);
            slider.setContentDescription(title);
            slider.setMax(max - min);
            slider.setProgress(selected - min);
            slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar bar, int value, boolean byUser) {
                    current.setText((min + value) + unit);
                }
                @Override public void onStartTrackingTouch(SeekBar bar) {}
                @Override public void onStopTrackingTouch(SeekBar bar) {}
            });
            box.addView(slider);
            new AlertDialog.Builder(this).setTitle(title).setView(box)
                    .setPositiveButton("Aplicar", (dialog, button) -> {
                        change.accept(min + slider.getProgress());
                        redraw();
                    }).setNegativeButton("Cancelar", null).show();
        });
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private TextView label(String name, int size, int color) {
        TextView label = Ui.label(this, name, size, color);
        label.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        label.setLineSpacing(dp(2), 1);
        return label;
    }

    private int dp(int value) { return Ui.dp(this, value); }
}
