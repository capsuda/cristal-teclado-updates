package com.cristalteclado.android;

import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.icu.text.BreakIterator;
import android.inputmethodservice.InputMethodService;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

public final class CristalIme extends InputMethodService {
    private enum Layer { LETTERS, NUMBERS, SYMBOLS, EMOJI }
    private enum Shift { LOWER, UPPER, LOCKED }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable repeatDelete = new Runnable() {
        @Override public void run() {
            delete();
            handler.postDelayed(this, 55);
        }
    };
    private final Consumer<Boolean> blurListener = enabled -> {
        blurAvailable = enabled;
        configureGlass();
    };
    private final SharedPreferences.OnSharedPreferenceChangeListener themeListener =
            (settings, key) -> {
                if (Ui.THEME.equals(key)) {
                    configureGlass();
                    render();
                }
            };
    private Layer layer = Layer.LETTERS;
    private Shift shift = Shift.LOWER;
    private long lastShiftTap;
    private boolean manualLower;
    private boolean blurAvailable;
    private boolean deleteRepeating;
    private int emojiGroup;
    private EmojiCatalog emojiCatalog;
    private LinearLayout surface;
    private LinearLayout suggestions;
    private LinearLayout body;
    private PopupWindow popup;

    @Override public void onCreate() {
        setTheme(R.style.CristalIme);
        super.onCreate();
        getWindow().getWindow().setFormat(PixelFormat.TRANSLUCENT);
        Ui.settings(this).registerOnSharedPreferenceChangeListener(themeListener);
        if (Build.VERSION.SDK_INT >= 31) {
            WindowManager manager = getSystemService(WindowManager.class);
            blurAvailable = manager.isCrossWindowBlurEnabled();
            manager.addCrossWindowBlurEnabledListener(getMainExecutor(), blurListener);
        }
    }

    @Override public void onDestroy() {
        closePopup();
        handler.removeCallbacksAndMessages(null);
        Ui.settings(this).unregisterOnSharedPreferenceChangeListener(themeListener);
        if (Build.VERSION.SDK_INT >= 31) {
            getSystemService(WindowManager.class).removeCrossWindowBlurEnabledListener(blurListener);
        }
        super.onDestroy();
    }

    @Override public boolean onEvaluateFullscreenMode() {
        return false;
    }

    @Override public View onCreateInputView() {
        surface = new LinearLayout(this);
        surface.setOrientation(LinearLayout.VERTICAL);
        surface.setPadding(dp(6), dp(6), dp(6), dp(2));
        surface.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        surface.setLayoutParams(new ViewGroup.LayoutParams(-1, -2));
        surface.setOnApplyWindowInsetsListener((view, insets) -> {
            view.post(() -> updateNavigationPadding(view));
            return insets;
        });
        surface.addOnLayoutChangeListener((view, left, top, right, bottom,
                oldLeft, oldTop, oldRight, oldBottom) -> updateNavigationPadding(view));
        configureGlass();
        render();
        return surface;
    }

    @Override public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        if (!restarting) {
            int kind = info.inputType & InputType.TYPE_MASK_CLASS;
            layer = kind == InputType.TYPE_CLASS_NUMBER || kind == InputType.TYPE_CLASS_PHONE
                    || kind == InputType.TYPE_CLASS_DATETIME ? Layer.NUMBERS : Layer.LETTERS;
            shift = Shift.LOWER;
            manualLower = false;
            lastShiftTap = 0;
            emojiGroup = 0;
        }
        applyAutoShift();
        configureGlass();
        render();
    }

    @Override public void onFinishInputView(boolean finishingInput) {
        handler.removeCallbacks(repeatDelete);
        deleteRepeating = false;
        closePopup();
        super.onFinishInputView(finishingInput);
    }

    @Override public void onUpdateSelection(int oldStart, int oldEnd, int newStart, int newEnd,
            int candidatesStart, int candidatesEnd) {
        super.onUpdateSelection(oldStart, oldEnd, newStart, newEnd, candidatesStart, candidatesEnd);
        if (oldStart != newStart || oldEnd != newEnd) refreshTyping();
    }

    private void updateNavigationPadding(View view) {
        WindowInsets insets = view.getRootWindowInsets();
        if (insets == null || view.getDisplay() == null) return;
        int navBottom = Build.VERSION.SDK_INT >= 30
                ? insets.getInsets(WindowInsets.Type.navigationBars()).bottom
                : insets.getStableInsetBottom();
        Point display = new Point();
        view.getDisplay().getRealSize(display);
        int[] position = new int[2];
        view.getLocationOnScreen(position);
        int overlap = Math.min(navBottom, Math.max(0,
                position[1] + view.getHeight() - (display.y - navBottom)));
        int padding = dp(2) + overlap;
        if (view.getPaddingBottom() != padding) {
            view.setPadding(view.getPaddingLeft(), view.getPaddingTop(), view.getPaddingRight(),
                    padding);
        }
    }

    private void configureGlass() {
        Window window = getWindow().getWindow();
        boolean night = Ui.dark(this);
        int color = night ? 0xff171719 : 0xffe6e3e4;
        int opacity = blurAvailable ? (night ? 166 : 156) : (night ? 208 : 210);
        window.setBackgroundDrawable(Ui.surface(this, Ui.tint(color, opacity), 24,
                Color.TRANSPARENT));
        window.setNavigationBarColor(night ? 0xff242426 : 0xffdfdddf);
        View decor = window.getDecorView();
        int flags = decor.getSystemUiVisibility();
        decor.setSystemUiVisibility(night
                ? flags & ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                : flags | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        if (Build.VERSION.SDK_INT >= 31) {
            window.setBackgroundBlurRadius(blurAvailable ? dp(40) : 0);
        }
    }

    private void render() {
        if (surface == null) return;
        surface.removeAllViews();
        if (layer == Layer.EMOJI) {
            renderEmojis();
        } else {
            suggestions = horizontal();
            addBlock(surface, suggestions, compact() ? 29 : 36);
            body = new LinearLayout(this);
            body.setOrientation(LinearLayout.VERTICAL);
            surface.addView(body, new LinearLayout.LayoutParams(-1, -2));
            renderKeys();
            updateSuggestions();
        }
        renderFooter();
    }

    private void renderKeys() {
        body.removeAllViews();
        boolean letters = layer == Layer.LETTERS;
        if (letters) {
            letters("qwertyuiop");
            letters("asdfghjklñ");
            LinearLayout row = row();
            row.setPadding(0, 0, 0, 0);
            KeyIcon.Type symbol = switch (shift) {
                case LOWER -> KeyIcon.Type.SHIFT;
                case UPPER -> KeyIcon.Type.UPPER;
                case LOCKED -> KeyIcon.Type.LOCKED;
            };
            addKey(row, icon(symbol, "Mayúsculas", false, shift != Shift.LOWER,
                    this::toggleShift), 1.24f);
            for (char letter : "zxcvbnm".toCharArray()) addLetter(row, letter);
            addKey(row, deleteKey(), 1.24f);
        } else {
            boolean symbols = layer == Layer.SYMBOLS;
            characters(symbols ? new String[] { "[", "]", "{", "}", "#", "%", "^", "*", "+", "=" }
                    : new String[] { "1", "2", "3", "4", "5", "6", "7", "8", "9", "0" });
            characters(symbols ? new String[] { "_", "\\", "|", "~", "<", ">", "€", "£", "¥", "•" }
                    : new String[] { "-", "/", ":", ";", "(", ")", "$", "&", "@", "\"" });
            LinearLayout row = row();
            addKey(row, textKey(symbols ? "123" : "#+=", "Más símbolos", 14, false, true,
                    () -> setLayer(symbols ? Layer.NUMBERS : Layer.SYMBOLS)), 1.35f);
            for (String value : new String[] { ".", ",", "¿", "?", "¡", "!", "'" }) {
                addKey(row, characterKey(value), 1);
            }
            addKey(row, deleteKey(), 1.35f);
        }

        LinearLayout row = row();
        addKey(row, textKey(letters ? "123" : "ABC", letters ? "Números" : "Letras", 15,
                false, true, () -> setLayer(letters ? Layer.NUMBERS : Layer.LETTERS)), 1.25f);
        if (allowsEmoji()) {
            addKey(row, icon(KeyIcon.Type.EMOJI, "Emojis", false, true,
                    () -> setLayer(Layer.EMOJI)), 1.08f);
        }
        addKey(row, textKey("español", "Espacio", 13, false, true,
                () -> insert(" ")), 4.55f);
        addKey(row, enterKey(), 1.85f);
    }

    private void letters(String values) {
        LinearLayout row = row();
        for (char letter : values.toCharArray()) addLetter(row, letter);
    }

    private void characters(String[] values) {
        LinearLayout row = row();
        for (String value : values) addKey(row, characterKey(value), 1);
    }

    private void addLetter(LinearLayout row, char letter) {
        boolean caps = shift != Shift.LOWER;
        String value = caps ? String.valueOf(Character.toUpperCase(letter)) : String.valueOf(letter);
        TextView key = characterKey(value);
        String accents = switch (letter) {
            case 'a' -> "áàäâã";
            case 'e' -> "éèëê";
            case 'i' -> "íìïî";
            case 'o' -> "óòöôõ";
            case 'u' -> "úüùû";
            case 'n' -> "ñ";
            case 'c' -> "ç";
            default -> "";
        };
        if (!accents.isEmpty()) {
            List<String> options = new ArrayList<>();
            for (char alternate : accents.toCharArray()) {
                options.add(String.valueOf(caps ? Character.toUpperCase(alternate) : alternate));
            }
            key.setOnLongClickListener(view -> {
                showAlternatives(key, options);
                return true;
            });
        }
        addKey(row, key, 1);
    }

    private TextView characterKey(String value) {
        return textKey(value, value, compact() ? 20 : 23, false, false, () -> insert(value));
    }

    private View deleteKey() {
        View key = icon(KeyIcon.Type.DELETE, "Borrar", false, true, this::delete);
        key.setOnLongClickListener(view -> {
            deleteRepeating = true;
            repeatDelete.run();
            return true;
        });
        key.setOnTouchListener((view, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_UP
                    || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                handler.removeCallbacks(repeatDelete);
                if (deleteRepeating) {
                    deleteRepeating = false;
                    handler.post(this::refreshTyping);
                }
            }
            return false;
        });
        return key;
    }

    private View enterKey() {
        EditorInfo info = getCurrentInputEditorInfo();
        if (info != null && !TextUtils.isEmpty(info.actionLabel)
                && (info.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) == 0) {
            return textKey(info.actionLabel.toString(), info.actionLabel.toString(), 13,
                    true, false, this::enter);
        }
        int action = info == null || (info.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
                ? EditorInfo.IME_ACTION_NONE : info.imeOptions & EditorInfo.IME_MASK_ACTION;
        return switch (action) {
            case EditorInfo.IME_ACTION_SEARCH ->
                    icon(KeyIcon.Type.SEARCH, "Buscar", true, false, this::enter);
            case EditorInfo.IME_ACTION_NEXT ->
                    icon(KeyIcon.Type.NEXT, "Siguiente", true, false, this::enter);
            case EditorInfo.IME_ACTION_GO -> textKey("Ir", "Ir", 15, true, false, this::enter);
            case EditorInfo.IME_ACTION_SEND ->
                    textKey("Enviar", "Enviar", 13, true, false, this::enter);
            case EditorInfo.IME_ACTION_DONE ->
                    textKey("Listo", "Listo", 13, true, false, this::enter);
            default -> icon(KeyIcon.Type.RETURN, "Intro", true, false, this::enter);
        };
    }

    private void renderFooter() {
        LinearLayout footer = horizontal();
        View switcher = new KeyIcon(this, KeyIcon.Type.KEYBOARD, muted(), 19);
        bind(switcher, "Cambiar teclado", () ->
                getSystemService(InputMethodManager.class).showInputMethodPicker());
        footer.addView(switcher, new LinearLayout.LayoutParams(dp(54), -1));
        View spacer = new View(this);
        footer.addView(spacer, new LinearLayout.LayoutParams(0, -1, 1));
        View hide = new KeyIcon(this, KeyIcon.Type.HIDE, muted(), 19);
        bind(hide, "Ocultar teclado", () -> requestHideSelf(0));
        footer.addView(hide, new LinearLayout.LayoutParams(dp(54), -1));
        addBlock(surface, footer, compact() ? 26 : 34);
    }

    private void renderEmojis() {
        if (emojiCatalog == null) emojiCatalog = new EmojiCatalog(this);
        if (emojiCatalog.groups.isEmpty()) {
            layer = Layer.LETTERS;
            render();
            return;
        }
        LinearLayout categories = horizontal();
        for (int index = 0; index < emojiCatalog.groups.size(); index++) {
            EmojiCatalog.Group group = emojiCatalog.groups.get(index);
            int selection = index;
            TextView tab = textKey(group.icon, group.name, 16, false, index == emojiGroup, () -> {
                emojiGroup = selection;
                render();
            });
            tab.setTypeface(emojiCatalog.typeface);
            tab.setSelected(index == emojiGroup);
            addKey(categories, tab, 1);
        }
        addBlock(surface, categories, compact() ? 29 : 36);

        GridView grid = new GridView(this);
        grid.setNumColumns(GridView.AUTO_FIT);
        grid.setColumnWidth(dp(compact() ? 43 : 42));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setVerticalSpacing(dp(2));
        grid.setHorizontalSpacing(dp(1));
        grid.setPadding(dp(2), dp(2), dp(2), dp(2));
        grid.setVerticalScrollBarEnabled(false);
        grid.setSelector(new ColorDrawable(Color.TRANSPARENT));
        grid.setAdapter(new EmojiAdapter(emojiCatalog.groups.get(emojiGroup).entries));
        grid.setOnItemClickListener((parent, view, position, id) ->
                insert(((EmojiCatalog.Entry) parent.getItemAtPosition(position)).glyph));
        grid.setOnItemLongClickListener((parent, view, position, id) -> {
            String glyph = ((EmojiCatalog.Entry) parent.getItemAtPosition(position)).glyph;
            List<EmojiCatalog.Entry> choices = emojiCatalog.variants(glyph);
            if (choices == null || choices.isEmpty()) return false;
            List<String> variants = new ArrayList<>(6);
            variants.add(glyph);
            for (EmojiCatalog.Entry choice : choices) {
                variants.add(choice.glyph);
                if (variants.size() == 6) break;
            }
            showAlternatives(view, variants);
            return true;
        });
        addBlock(surface, grid, rowHeight() * 3);
        LinearLayout actions = rowOn(surface);
        addKey(actions, textKey("ABC", "Letras", 15, false, true,
                () -> setLayer(Layer.LETTERS)), 1.25f);
        TextView category = Ui.label(this, emojiCatalog.groups.get(emojiGroup).name, 13, muted());
        category.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        addKey(actions, category, 6);
        addKey(actions, deleteKey(), 1.25f);
    }

    private final class EmojiAdapter extends BaseAdapter {
        private final List<EmojiCatalog.Entry> entries;

        EmojiAdapter(List<EmojiCatalog.Entry> entries) {
            this.entries = entries;
        }

        @Override public int getCount() { return entries.size(); }
        @Override public EmojiCatalog.Entry getItem(int position) { return entries.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override public View getView(int position, View recycled, ViewGroup parent) {
            TextView item = recycled == null ? Ui.label(CristalIme.this, "", 25, ink())
                    : (TextView) recycled;
            item.setLayoutParams(new GridView.LayoutParams(-1, dp(compact() ? 34 : 43)));
            EmojiCatalog.Entry entry = getItem(position);
            item.setTypeface(emojiCatalog.typeface);
            item.setText(entry.glyph);
            item.setContentDescription(entry.description);
            return item;
        }
    }

    private void showAlternatives(View anchor, List<String> options) {
        closePopup();
        LinearLayout tray = horizontal();
        tray.setPadding(dp(4), dp(4), dp(4), dp(4));
        tray.setBackground(Ui.surface(this, Ui.dark(this) ? 0xff333336 : 0xffefedef,
                13, Color.TRANSPARENT));
        int size = dp(39);
        for (String value : options) {
            TextView key = textKey(value, value, 21, false, false, () -> {
                closePopup();
                insert(value);
            });
            if (layer == Layer.EMOJI) key.setTypeface(emojiCatalog.typeface);
            tray.addView(key, new LinearLayout.LayoutParams(size, dp(40)));
        }
        int width = size * options.size() + dp(8);
        int height = dp(48);
        int[] location = new int[2];
        anchor.getLocationInWindow(location);
        int parentWidth = surface.getWidth();
        int left = Math.max(dp(4),
                Math.min(parentWidth - width - dp(4), location[0] + (anchor.getWidth() - width) / 2));
        popup = new PopupWindow(tray, width, height, true);
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setOutsideTouchable(true);
        popup.setElevation(dp(6));
        popup.showAsDropDown(anchor, left - location[0], -anchor.getHeight() - height - dp(3),
                Gravity.LEFT);
    }

    private void closePopup() {
        if (popup != null) {
            popup.dismiss();
            popup = null;
        }
    }

    private void setLayer(Layer next) {
        closePopup();
        layer = next;
        manualLower = false;
        applyAutoShift();
        render();
    }

    private void toggleShift() {
        long now = SystemClock.uptimeMillis();
        if (shift == Shift.LOCKED) {
            shift = Shift.LOWER;
            manualLower = true;
            lastShiftTap = 0;
        } else if (lastShiftTap != 0 && now - lastShiftTap < 320) {
            shift = Shift.LOCKED;
            manualLower = false;
            lastShiftTap = 0;
        } else {
            shift = shift == Shift.LOWER ? Shift.UPPER : Shift.LOWER;
            manualLower = shift == Shift.LOWER;
            lastShiftTap = now;
        }
        renderKeys();
    }

    private boolean allowsEmoji() {
        EditorInfo info = getCurrentInputEditorInfo();
        return info == null || (info.inputType & InputType.TYPE_MASK_CLASS)
                == InputType.TYPE_CLASS_TEXT && !sensitive(info);
    }

    private boolean sensitive(EditorInfo info) {
        int variation = info.inputType & InputType.TYPE_MASK_VARIATION;
        int kind = info.inputType & InputType.TYPE_MASK_CLASS;
        return kind == InputType.TYPE_CLASS_NUMBER
                && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
                || kind == InputType.TYPE_CLASS_TEXT && (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD
                || variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
                || variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
    }

    private boolean suggestionsAllowed() {
        EditorInfo info = getCurrentInputEditorInfo();
        if (info == null || !allowsEmoji()) return false;
        int variation = info.inputType & InputType.TYPE_MASK_VARIATION;
        return (info.inputType & InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) == 0
                && variation != InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                && variation != InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS
                && variation != InputType.TYPE_TEXT_VARIATION_URI;
    }

    private void applyAutoShift() {
        if (layer != Layer.LETTERS || manualLower || shift == Shift.LOCKED) return;
        InputConnection connection = getCurrentInputConnection();
        EditorInfo info = getCurrentInputEditorInfo();
        Shift wanted = Shift.LOWER;
        if (connection != null && info != null && !sensitive(info)
                && (info.inputType & InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_TEXT) {
            int modes = info.inputType & (InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                    | InputType.TYPE_TEXT_FLAG_CAP_WORDS | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
            if (modes != 0 && connection.getCursorCapsMode(modes) != 0) wanted = Shift.UPPER;
        }
        if (wanted != shift) {
            shift = wanted;
            if (body != null && body.getParent() == surface) renderKeys();
        }
    }

    private void insert(String value) {
        InputConnection connection = getCurrentInputConnection();
        if (connection == null) return;
        if (value.length() == 1 && (value.charAt(0) == '\n'
                || getCurrentInputEditorInfo() != null
                && getCurrentInputEditorInfo().inputType == InputType.TYPE_NULL)) {
            sendKeyChar(value.charAt(0));
        } else {
            connection.commitText(value, 1);
        }
        lastShiftTap = 0;
        manualLower = false;
        if (shift == Shift.UPPER && layer == Layer.LETTERS) {
            shift = Shift.LOWER;
            if (body != null && body.getParent() == surface) renderKeys();
        }
        refreshTyping();
    }

    private void enter() {
        if (!sendDefaultEditorAction(true)) insert("\n");
        refreshTyping();
    }

    private void delete() {
        InputConnection connection = getCurrentInputConnection();
        if (connection == null) return;
        EditorInfo info = getCurrentInputEditorInfo();
        if (info != null && sensitive(info)) {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
        } else {
            CharSequence selected = connection.getSelectedText(0);
            if (!TextUtils.isEmpty(selected)) {
                connection.commitText("", 1);
            } else {
                CharSequence before = connection.getTextBeforeCursor(128, 0);
                if (TextUtils.isEmpty(before)) {
                    sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
                } else {
                    BreakIterator graphemes = BreakIterator.getCharacterInstance();
                    graphemes.setText(before.toString());
                    graphemes.last();
                    int start = graphemes.previous();
                    connection.deleteSurroundingText(before.length() - Math.max(start, 0), 0);
                }
            }
        }
        if (!deleteRepeating) refreshTyping();
    }

    private void refreshTyping() {
        if (layer != Layer.EMOJI) {
            if (!deleteRepeating) applyAutoShift();
            updateSuggestions();
        }
    }

    private String currentPrefix(InputConnection connection) {
        return SpanishWords.prefix(connection.getTextBeforeCursor(80, 0));
    }

    private void updateSuggestions() {
        if (suggestions == null || suggestions.getParent() != surface) return;
        suggestions.removeAllViews();
        InputConnection connection = getCurrentInputConnection();
        List<String> values = layer == Layer.LETTERS && connection != null && suggestionsAllowed()
                ? SpanishWords.suggest(currentPrefix(connection)) : Collections.emptyList();
        if (values.isEmpty()) {
            View line = new View(this);
            line.setBackground(Ui.surface(this,
                    Ui.dark(this) ? 0x66d3d3d8 : 0x6686868d, 2, Color.TRANSPARENT));
            suggestions.addView(line, new LinearLayout.LayoutParams(dp(31), dp(3)));
            suggestions.setGravity(Gravity.CENTER);
        } else {
            for (String value : values) {
                TextView suggestion = Ui.label(this, value, 14, ink());
                suggestion.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                suggestion.setSingleLine(true);
                suggestion.setEllipsize(TextUtils.TruncateAt.END);
                suggestion.setPadding(dp(4), 0, dp(4), 0);
                suggestion.setBackground(Ui.touchSurface(this,
                        Ui.dark(this) ? 0x366c6c72 : 0x62ffffff,
                        Ui.dark(this) ? 0x997a7a82 : 0xaafafafa, 11, Color.TRANSPARENT));
                bind(suggestion, value, () -> suggest(value));
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -1, 1);
                params.setMargins(dp(3), dp(2), dp(3), dp(4));
                suggestions.addView(suggestion, params);
            }
        }
    }

    private void suggest(String word) {
        InputConnection connection = getCurrentInputConnection();
        if (connection == null || !suggestionsAllowed()) return;
        connection.beginBatchEdit();
        try {
            int length = currentPrefix(connection).length();
            if (length > 0) connection.deleteSurroundingText(length, 0);
            insert(word + " ");
        } finally {
            connection.endBatchEdit();
        }
    }

    private TextView textKey(String value, String name, int size, boolean primary, boolean control,
            Runnable action) {
        TextView key = Ui.label(this, value, size, primary ? Color.WHITE : control ? muted() : ink());
        key.setSingleLine(true);
        key.setEllipsize(TextUtils.TruncateAt.END);
        key.setMaxLines(1);
        key.setTypeface(Typeface.create(primary || control ? "sans-serif-medium" : "sans-serif",
                Typeface.NORMAL));
        style(key, name, primary, control, action);
        return key;
    }

    private View icon(KeyIcon.Type type, String name, boolean primary, boolean control,
            Runnable action) {
        KeyIcon key = new KeyIcon(this, type, primary ? Color.WHITE : ink(), compact() ? 19 : 23);
        style(key, name, primary, control, action);
        return key;
    }

    private void style(View key, String name, boolean primary, boolean control, Runnable action) {
        boolean night = Ui.dark(this);
        int base = primary ? 0xff286aca : control
                ? (night ? 0xef4b4b50 : 0xf5efedef)
                : (night ? 0xf0525256 : 0xf9fdfcfc);
        int pressed = primary ? 0xff1e53a3 : night ? 0xff737379 : 0xffd2d0d5;
        key.setBackground(Ui.touchSurface(this, base, pressed, 9, Color.TRANSPARENT));
        bind(key, name, action);
    }

    private void bind(View key, String name, Runnable action) {
        key.setContentDescription(name);
        key.setFocusable(true);
        key.setOnClickListener(view -> action.run());
    }

    private LinearLayout horizontal() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private LinearLayout row() {
        return rowOn(body);
    }

    private LinearLayout rowOn(LinearLayout container) {
        LinearLayout row = horizontal();
        addBlock(container, row, rowHeight());
        return row;
    }

    private void addBlock(LinearLayout container, View view, int height) {
        container.addView(view, new LinearLayout.LayoutParams(-1, dp(height)));
    }

    private void addKey(LinearLayout row, View key, float weight) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -1, weight);
        params.setMargins(dp(2), dp(3), dp(2), dp(3));
        row.addView(key, params);
    }

    private boolean compact() {
        Configuration configuration = getResources().getConfiguration();
        return configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
                || configuration.screenHeightDp < 420;
    }

    private int rowHeight() { return compact() ? 40 : 52; }
    private int dp(int value) { return Ui.dp(this, value); }
    private int ink() { return Ui.dark(this) ? 0xfff8f8fa : 0xff18181b; }
    private int muted() { return Ui.dark(this) ? 0xffe4e4e8 : 0xff414147; }
}
