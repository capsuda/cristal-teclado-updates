package com.cristalteclado.android;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.ResultReceiver;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.ContactsContract;
import android.view.HapticFeedbackConstants;
import android.view.inputmethod.InputContentInfo;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.StateListDrawable;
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
import android.view.WindowMetrics;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static com.cristalteclado.android.KeyboardPrefs.Flag.*;
import static com.cristalteclado.android.KeyboardPrefs.Value.*;

public final class CristalIme extends InputMethodService {
    private static final int RECENT_EMOJI_GROUP = -1;
    private static final String[] LIGHT_EMOJI = { "😀", "😘", "😂", "😍", "🥹", "🤣", "😎", "🥳", "😉" };
    private static final String[] DARK_EMOJI = { "😂", "🫣", "🫠", "🥳", "🥹", "☺️" };

    private enum Layer { LETTERS, NUMBERS, SYMBOLS, EMOJI }
    private enum Shift { LOWER, UPPER, LOCKED }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refreshSuggestions = this::updateSuggestions;
    private final Map<Character, TextView> letterKeys = new LinkedHashMap<>();
    private KeyIcon shiftKey;
    private final Runnable repeatDelete = new Runnable() {
        @Override public void run() {
            if (!deleteRepeating) return;
            delete();
            if (deleteRepeating) handler.postDelayed(this, 55);
        }
    };
    private final Consumer<Boolean> blurListener = enabled -> {
        blurAvailable = enabled;
        configureGlass();
    };
    private final SharedPreferences.OnSharedPreferenceChangeListener settingsListener =
            (settings, key) -> {
                if (key == null || key.startsWith("dictionary_") || "active_language".equals(key)
                        || "languages".equals(key) || FILTER.name().equals(key)) reloadDictionary();
                if (Ui.THEME.equals(key)) configureGlass();
                if (key == null || CAPS.name().equals(key)) applyAutoShift();
                if (key == null || (!"recent_emojis".equals(key) && !key.startsWith("profile"))) {
                    closePopup();
                    render();
                }
            };
    private KeyboardPrefs prefs;
    private Predictions predictions;
    private Predictions privatePredictions;
    private String undoOriginal;
    private String undoReplacement;
    private boolean skipCorrection;

    private void reloadDictionary() {
        KeyboardPrefs.Language language = prefs.language();
        privatePredictions = new Predictions(language == KeyboardPrefs.Language.ES,
                prefs.on(FILTER), java.util.Collections.emptySet());
        java.util.Set<String> personal = prefs.dictionary(language);
        predictions = personal.isEmpty() ? privatePredictions : new Predictions(
                language == KeyboardPrefs.Language.ES, prefs.on(FILTER), personal);
    }

    private Predictions activePredictions() {
        EditorInfo info = getCurrentInputEditorInfo();
        return info == null || (info.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0
                ? privatePredictions : predictions;
    }

    private void resetCorrection() {
        automaticSpace = false;
        undoOriginal = undoReplacement = null;
        skipCorrection = false;
    }
    private GestureSurface touchSurface;
    private PopupWindow keyPreview;
    private View previewAnchor;
    private int editorGeneration;
    private int previousInputType = -1;
    private long lastSpace;
    private boolean automaticSpace;
    private boolean smartReplies;
    private boolean mediaPanel;
    private EmojiCatalog.Entry stickerBase;
    private long clipboardRefresh;
    private boolean clipboardDismissed;
    private Runnable clipboardAction;
    private String clipboardDescription;
    private String clipboardDetail;
    private InputConnection pendingVoiceConnection;
    private String pendingVoice;
    private long voiceDeadline;
    private final List<Suggestion> suggestions = new ArrayList<>();
    private static final class Suggestion {
        final String label;
        final Runnable action;
        Suggestion(String label, Runnable action) { this.label = label; this.action = action; }
    }
    private Layer layer = Layer.LETTERS;
    private Shift shift = Shift.LOWER;
    private long lastShiftTap;
    private boolean manualLower;
    private boolean blurAvailable;
    private boolean deleteRepeating;
    private boolean returnToLettersOnSpace;
    private boolean symbolAddedSpace;
    private int emojiGroup;
    private EmojiCatalog emojiCatalog;
    private LinearLayout surface;
    private LinearLayout strip;
    private View pasteButton;
    private View replyButton;
    private List<String> visibleSuggestions;
    private LinearLayout body;
    private PopupWindow popup;

    @Override public void onCreate() {
        setTheme(R.style.CristalIme);
        super.onCreate();
        getWindow().getWindow().setFormat(PixelFormat.TRANSLUCENT);
        prefs = new KeyboardPrefs(this);
        reloadDictionary();
        Ui.settings(this).registerOnSharedPreferenceChangeListener(settingsListener);
        if (Build.VERSION.SDK_INT >= 31) {
            WindowManager manager = getSystemService(WindowManager.class);
            blurAvailable = manager.isCrossWindowBlurEnabled();
            manager.addCrossWindowBlurEnabledListener(getMainExecutor(), blurListener);
        }
    }

    @Override public void onDestroy() {
        closePopup();
        handler.removeCallbacksAndMessages(null);
        mediaExecutor.shutdownNow();
        stopClipboardListener();
        Ui.settings(this).unregisterOnSharedPreferenceChangeListener(settingsListener);
        if (Build.VERSION.SDK_INT >= 31) {
            getSystemService(WindowManager.class).removeCrossWindowBlurEnabledListener(blurListener);
        }
        super.onDestroy();
    }

    @Override public boolean onEvaluateFullscreenMode() {
        return false;
    }

    @Override public View onCreateInputView() {
        touchSurface = new GestureSurface();
        surface = touchSurface;
        surface.setOrientation(LinearLayout.VERTICAL);
        surface.setPadding(dp(6), dp(6), dp(6), minimumBottomPadding());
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

    @Override public void onStartInput(EditorInfo info, boolean restarting) {
        super.onStartInput(info, restarting);
        clearContact();
        resetCorrection();
        lastSpace = 0;
        if (!restarting) {
            pendingVoice = null;
            pendingVoiceConnection = null;
        }
        if (!restarting) {
            editorGeneration++;
            clipboardDismissed = false;
        }
    }

    @Override public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        if (!clipboardListening) {
            getSystemService(android.content.ClipboardManager.class)
                    .addPrimaryClipChangedListener(clipChange);
            clipboardListening = true;
        }
        UpdateChannel.refreshProfile(this);
        int inputType = info == null ? InputType.TYPE_NULL : info.inputType;
        if (!restarting || previousInputType != inputType || info == null || sensitive(info)) {
            layer = usesNumericLayout(info) ? Layer.NUMBERS : Layer.LETTERS;
            returnToLettersOnSpace = false;
            shift = Shift.LOWER;
            manualLower = false;
            lastShiftTap = 0;
            emojiGroup = 0;
            mediaPanel = false;
            smartReplies = false;
            stickerBase = null;
            lastSpace = 0;
        }
        previousInputType = inputType;
        applyAutoShift();
        configureGlass();
        render();
        if (pendingVoice != null && pendingVoiceConnection == getCurrentInputConnection()
                && SystemClock.uptimeMillis() < voiceDeadline && allowsEmoji()) {
            insert(pendingVoice);
        }
        pendingVoice = null;
        pendingVoiceConnection = null;
    }

    @Override public void onFinishInputView(boolean finishingInput) {
        resetCorrection();
        clearContact();
        stopClipboardListener();
        hideKeyPreview();
        clearClipboardSuggestion();
        handler.removeCallbacks(repeatDelete);
        handler.removeCallbacks(refreshSuggestions);
        deleteRepeating = false;
        closePopup();
        returnToLettersOnSpace = false;
        super.onFinishInputView(finishingInput);
    }

    @Override public void onUpdateSelection(int oldStart, int oldEnd, int newStart, int newEnd,
            int candidatesStart, int candidatesEnd) {
        super.onUpdateSelection(oldStart, oldEnd, newStart, newEnd, candidatesStart, candidatesEnd);
        if (oldStart != newStart || oldEnd != newEnd) refreshTyping();
    }

    @Override public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (isInputViewShown() && !event.isCtrlPressed() && !event.isMetaPressed()
                && (event.isPrintingKey() || keyCode == KeyEvent.KEYCODE_DEL)) {
            dismissClipboardSuggestion();
            refreshTyping();
        }
        return super.onKeyDown(keyCode, event);
    }

    private void updateNavigationPadding(View view) {
        WindowInsets insets = view.getRootWindowInsets();
        if (insets == null || view.getDisplay() == null) return;
        int navBottom = Build.VERSION.SDK_INT >= 30
                ? insets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom
                : insets.getStableInsetBottom();
        int displayBottom;
        if (Build.VERSION.SDK_INT >= 30) {
            WindowMetrics display = getSystemService(WindowManager.class)
                    .getMaximumWindowMetrics();
            displayBottom = display.getBounds().bottom;
            if (navBottom == 0) {
                navBottom = display.getWindowInsets().getInsetsIgnoringVisibility(
                        WindowInsets.Type.navigationBars()).bottom;
            }
        } else {
            Point display = new Point();
            view.getDisplay().getRealSize(display);
            displayBottom = display.y;
        }
        int[] position = new int[2];
        view.getLocationOnScreen(position);
        int overlap = Math.min(navBottom, Math.max(0,
                position[1] + view.getHeight() - (displayBottom - navBottom)));
        int padding = Math.max(minimumBottomPadding(), overlap + dp(6));
        if (view.getPaddingBottom() != padding) {
            view.setPadding(view.getPaddingLeft(), view.getPaddingTop(), view.getPaddingRight(),
                    padding);
        }
    }

    private int minimumBottomPadding() {
        // Some devices draw the system buttons over the IME without reporting a bottom inset.
        return dp(compact() ? 44 : 52);
    }

    private void configureGlass() {
        Window window = getWindow().getWindow();
        boolean night = Ui.dark(this);
        int color = night ? 0xff29292c : 0xffd6d9e0;
        int opacity = blurAvailable ? (night ? 198 : 202) : (night ? 223 : 230);
        window.setBackgroundDrawable(Ui.surface(this, Ui.tint(color, opacity), 24,
                Color.TRANSPARENT));
        window.setNavigationBarColor(night ? 0xff29292c : 0xffd4d7df);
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
        clearContact();
        handler.removeCallbacks(repeatDelete);
        deleteRepeating = false;
        hideKeyPreview();
        touchSurface.paint.setColor(Ui.tint(accent(), 188));
        touchSurface.resetGesture();
        handler.removeCallbacks(refreshSuggestions);
        surface.removeAllViews();
        letterKeys.clear();
        shiftKey = null;
        strip = null;
        pasteButton = null;
        replyButton = null;
        visibleSuggestions = null;
        suggestions.clear();
        clipboardRefresh = 0;
        if (layer == Layer.EMOJI) {
            renderEmojis();
            return;
        }
        boolean quickEmoji = prefs.on(QUICK_EMOJI)
                || layer != Layer.LETTERS && prefs.on(SYMBOL_EMOJI);
        if (allowsEmoji() && (prefs.on(STRIP) || prefs.on(VOICE))) renderTopStrip();
        if (allowsEmoji() && quickEmoji) renderEmojiShortcuts();
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams bodyParams = new LinearLayout.LayoutParams(-1, -2);
        if (!compact() && prefs.get(HAND) != 0) {
            int inset = Math.min(dp(70), getResources().getDisplayMetrics().widthPixels / 6);
            if (prefs.get(HAND) == 1) bodyParams.rightMargin = inset;
            else bodyParams.leftMargin = inset;
        }
        surface.addView(body, bodyParams);
        renderKeys();
        updateSuggestions();
    }

    private View cursorKey(boolean right) {
        return icon(right ? KeyIcon.Type.RIGHT : KeyIcon.Type.LEFT,
                right ? "Cursor a la derecha" : "Cursor a la izquierda", false, true, () -> {
                    resetCorrection();
                    lastSpace = 0;
                    sendDownUpKeyEvents(right ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT);
                });
    }

    private void renderNumberPad(EditorInfo info) {
        boolean phone = (info.inputType & InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_PHONE;
        boolean decimal = (info.inputType & InputType.TYPE_NUMBER_FLAG_DECIMAL) != 0;
        boolean signed = (info.inputType & InputType.TYPE_NUMBER_FLAG_SIGNED) != 0;
        for (int i = 0; i < 4; i++) {
            LinearLayout row = row();
            if (i < 3) {
                for (int n = 1; n <= 3; n++) addKey(row, characterKey(String.valueOf(i * 3 + n)), 1);
            } else {
                addKey(row, phone ? characterKey("*") : signed ? characterKey("-") : cursorKey(false), 1);
                addKey(row, characterKey("0"), 1);
                addKey(row, phone ? characterKey("#") : decimal ? characterKey(".") : cursorKey(true), 1);
            }
            View action = switch (i) {
                case 0 -> deleteKey();
                case 1 -> phone ? characterKey("+") : decimal ? characterKey(",") :
                        icon(KeyIcon.Type.HIDE, "Ocultar teclado", false, true, () -> requestHideSelf(0));
                case 2 -> textKey("#+=", "Más símbolos", 15, false, true, () -> setLayer(Layer.SYMBOLS));
                default -> enterKey();
            };
            addKey(row, action, 1);
        }
    }

    private void renderKeys() {
        EditorInfo editor = getCurrentInputEditorInfo();
        if (layer == Layer.NUMBERS && editor != null) {
            int kind = editor.inputType & InputType.TYPE_MASK_CLASS;
            if (kind == InputType.TYPE_CLASS_NUMBER || kind == InputType.TYPE_CLASS_PHONE) {
                renderNumberPad(editor);
                return;
            }
        }
        boolean letters = layer == Layer.LETTERS;
        if (letters) {
            EditorInfo info = getCurrentInputEditorInfo();
            if (info != null && sensitive(info) ? prefs.on(PASSWORD_NUMBERS) : prefs.on(NUMBERS)) {
                characters(new String[]{"1", "2", "3", "4", "5", "6", "7", "8", "9", "0"});
            }
            letters("qwertyuiop");
            letters(predictions.spanish() ? "asdfghjklñ" : "asdfghjkl");
            LinearLayout row = row();
            shiftKey = new KeyIcon(this, shiftIcon(), ink(), compact() ? 19 : 23);
            StateListDrawable shiftBackground = new StateListDrawable();
            shiftBackground.addState(new int[]{android.R.attr.state_selected}, keyBackground(false, false));
            shiftBackground.addState(new int[]{}, keyBackground(false, true));
            shiftKey.setBackground(shiftBackground);
            shiftKey.setSelected(shift != Shift.LOWER);
            bind(shiftKey, "Mayúsculas", this::toggleShift);
            addKey(row, shiftKey, 1.24f);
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
        View switcher = textKey(letters ? "123" : "ABC", letters ? "Números" : "Letras", 15,
                false, true, () -> setLayer(letters ? Layer.NUMBERS : Layer.LETTERS));
        if (allowsEmoji()) {
            switcher.setOnLongClickListener(anchor -> {
                showEditingMenu(anchor);
                return true;
            });
        }
        addKey(row, switcher, 2.05f);
        if (allowsEmoji() && prefs.on(EMOJI_KEY) && (letters || prefs.on(SYMBOL_EMOJI))) {
            addKey(row, icon(KeyIcon.Type.EMOJI, "Emojis", false, true,
                    () -> setLayer(Layer.EMOJI)), 1.25f);
        }
        if (prefs.on(LANGUAGE_KEY) && prefs.languages().size() > 1) {
            View language = icon(KeyIcon.Type.GLOBE, "Cambiar idioma", false, true, this::nextLanguage);
            language.setOnLongClickListener(view -> { showLanguages(view); return true; });
            addKey(row, language, 1.15f);
        }
        if (letters && prefs.on(COMMA)) addKey(row, characterKey(","), 1);
        String spaceName = predictions.spanish() ? "espacio" : "space";
        View space = textKey(spaceName, "Espacio", 15, false, false, this::insertSpace);
        bindGesture(space, this::insertSpace, this::showLanguages, Gesture.SPACE);
        addKey(row, space, 4.65f);
        if (letters && prefs.on(PERIOD)) addKey(row, characterKey("."), 1);
        addKey(row, enterKey(), 2.05f);
    }

    private void letters(String values) {
        LinearLayout row = row();
        if (values.length() == 9) row.setPadding(dp(15), 0, dp(15), 0);
        for (char letter : values.toCharArray()) addLetter(row, letter);
    }

    private void characters(String[] values) {
        LinearLayout row = row();
        for (String value : values) addKey(row, characterKey(value), 1);
    }

    private void addLetter(LinearLayout row, char letter) {
        String value = letterLabel(letter);
        TextView key = textKey(value, value, compact() ? 20 : 23, false, false,
                () -> insert(letterLabel(letter)));
        letterKeys.put(letter, key);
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
        String symbol = symbolFor(letter);
        int digitIndex = "qwertyuiop".indexOf(letter);
        java.util.function.Consumer<View> hold = anchor -> {
            List<String> options = new ArrayList<>();
            if (prefs.on(HOLD_NUMBERS) && digitIndex >= 0) {
                options.add(String.valueOf("1234567890".charAt(digitIndex)));
            }
            if (prefs.on(HOLD_SYMBOLS) && !symbol.isEmpty()) options.add(symbol);
            for (char alternate : accents.toCharArray()) options.add(letterLabel(alternate));
            if (options.size() == 1 && accents.isEmpty()) insertPunctuation(options.get(0));
            else if (!options.isEmpty()) showAlternatives(anchor, options);
        };
        boolean alternatives = !accents.isEmpty() || prefs.on(HOLD_NUMBERS) && digitIndex >= 0
                || prefs.on(HOLD_SYMBOLS) && !symbol.isEmpty();
        key.setTag(letter);
        bindGesture(key, () -> insert(letterLabel(letter)), alternatives ? hold : null,
                Gesture.LETTER);
        addKey(row, key, 1);
    }

    private TextView characterKey(String value) {
        return textKey(value, value, compact() ? 20 : 23, false, false, () -> {
            if (insertPunctuation(value) && (layer == Layer.NUMBERS || layer == Layer.SYMBOLS)
                    && !Character.isDigit(value.codePointAt(0))
                    && !usesNumericLayout(getCurrentInputEditorInfo())) {
                returnToLettersOnSpace = true;
                symbolAddedSpace = autoSpace(value);
            }
        });
    }

    private View deleteKey() {
        View key = icon(KeyIcon.Type.DELETE, "Borrar", false, true, this::delete);
        bindGesture(key, this::delete, view -> {
            deleteRepeating = true;
            repeatDelete.run();
        }, Gesture.DELETE);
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
            default -> textKey(predictions.spanish() ? "intro" : "return", "Intro", 15,
                    !Ui.dark(this), Ui.dark(this), this::enter);
        };
    }

    private void toolbarButton(KeyIcon.Type type, String label, java.util.function.Consumer<View> action) {
        KeyIcon button = new KeyIcon(this, type, muted(), compact() ? 18 : 21);
        button.setBackground(Ui.touchSurface(this, Color.TRANSPARENT,
                Ui.dark(this) ? 0x55777777 : 0x66ffffff, 9, Color.TRANSPARENT));
        bind(button, label, () -> action.accept(button));
        strip.addView(button, new LinearLayout.LayoutParams(0, -1, 1));
    }

    private void toolbarShortcuts() {
        toolbarButton(KeyIcon.Type.SETTINGS, "Ajustes del teclado", anchor ->
                startActivity(new Intent(this, SetupActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP)));
        toolbarButton(KeyIcon.Type.EDIT, "Editar texto", this::showEditingMenu);
        if (!prefs.on(LANGUAGE_KEY) && prefs.languages().size() > 1) {
            toolbarButton(KeyIcon.Type.GLOBE, "Cambiar idioma", anchor -> nextLanguage());
        }
        toolbarButton(KeyIcon.Type.HIDE, "Ocultar teclado", anchor -> requestHideSelf(0));
    }

    private void renderTopStrip() {
        LinearLayout toolbar = horizontal();
        boolean voiceEnabled = prefs.on(VOICE);
        boolean repliesEnabled = prefs.on(STRIP) && prefs.on(REPLIES) && layer == Layer.LETTERS;
        int actionWidth = dp(38);
        if (voiceEnabled || repliesEnabled) {
            View voice = voiceEnabled
                    ? icon(KeyIcon.Type.MICROPHONE, "Dictar", false, true, this::startVoice)
                    : new View(this);
            toolbar.addView(voice, new LinearLayout.LayoutParams(actionWidth, -1));
        }
        if (prefs.on(STRIP)) {
            FrameLayout center = new FrameLayout(this);
            toolbar.addView(center, new LinearLayout.LayoutParams(0, -1, 1));
            strip = horizontal();
            center.addView(strip, new FrameLayout.LayoutParams(-1, -1));
            pasteButton = icon(KeyIcon.Type.PASTE, "Pegar", false, true, this::pasteClipboard);
            pasteButton.setVisibility(View.GONE);
            FrameLayout.LayoutParams paste = new FrameLayout.LayoutParams(dp(52), -1, Gravity.CENTER);
            paste.setMargins(0, dp(3), 0, dp(3));
            center.addView(pasteButton, paste);
        }
        if (voiceEnabled || repliesEnabled) {
            replyButton = repliesEnabled
                    ? icon(KeyIcon.Type.REPLY, "Respuestas", false, true, this::toggleReplies)
                    : new View(this);
            replyButton.setVisibility(View.INVISIBLE);
            toolbar.addView(replyButton, new LinearLayout.LayoutParams(actionWidth, -1));
        }
        addBlock(surface, toolbar, compact() ? 32 : 38);
    }

    private void toggleReplies() {
        smartReplies = !smartReplies;
        updateSuggestions();
    }

    private void renderEmojiShortcuts() {
        LinearLayout shortcutsRow = horizontal();
        String[] shortcuts = Ui.dark(this) ? DARK_EMOJI : LIGHT_EMOJI;
        for (String glyph : shortcuts) {
            EmojiCatalog.Entry entry = catalog().get(glyph);
            if (entry == null) continue;
            EmojiArt emoji = emojiArt(entry, compact() ? 23 : 31);
            bind(emoji, entry.description, () -> insertEmoji(entry));
            shortcutsRow.addView(emoji, new LinearLayout.LayoutParams(0, -1, 1));
        }
        addBlock(surface, shortcutsRow, compact() ? 32 : 38);
    }

    private void nextLanguage() {
        List<KeyboardPrefs.Language> enabled = prefs.languages();
        int next = (enabled.indexOf(prefs.language()) + 1) % enabled.size();
        prefs.select(enabled.get(next));
    }

    private void showEditingMenu(View anchor) {
        android.widget.PopupMenu menu = new android.widget.PopupMenu(this, anchor);
        menu.getMenu().add(0, android.R.id.selectAll, 0, "Seleccionar todo");
        menu.getMenu().add(0, android.R.id.copy, 1, "Copiar");
        menu.getMenu().add(0, android.R.id.cut, 2, "Cortar");
        menu.getMenu().add(0, android.R.id.paste, 3, "Pegar");
        menu.getMenu().add(0, android.R.id.pasteAsPlainText, 4, "Pegar sin formato");
        menu.getMenu().add(0, android.R.id.undo, 5, "Deshacer");
        menu.getMenu().add(0, android.R.id.redo, 6, "Rehacer");
        InputConnection target = getCurrentInputConnection();
        int generation = editorGeneration;
        menu.setOnMenuItemClickListener(item -> {
            if (target == null || generation != editorGeneration || !allowsEmoji()
                    || target != getCurrentInputConnection()) return false;
            resetCorrection();
            lastSpace = 0;
            boolean handled = target.performContextMenuAction(item.getItemId());
            if (!handled) android.widget.Toast.makeText(this, "Acción no disponible en esta aplicación",
                    android.widget.Toast.LENGTH_SHORT).show();
            refreshTyping();
            return true;
        });
        menu.show();
    }

    private void showLanguages(View anchor) {
        if (prefs.languages().size() < 2) return;
        android.widget.PopupMenu menu = new android.widget.PopupMenu(this, anchor);
        for (KeyboardPrefs.Language language : prefs.languages()) {
            menu.getMenu().add(0, language.ordinal(), 0, language.label)
                    .setCheckable(true).setChecked(language == prefs.language());
        }
        menu.setOnMenuItemClickListener(item -> {
            prefs.select(KeyboardPrefs.Language.values()[item.getItemId()]);
            return true;
        });
        menu.show();
    }

    private EmojiCatalog catalog() {
        if (emojiCatalog == null) emojiCatalog = new EmojiCatalog(this);
        return emojiCatalog;
    }

    private EmojiArt emojiArt(EmojiCatalog.Entry entry, int size) {
        EmojiArt view = new EmojiArt(this, emojiSize(size));
        if (entry != null) {
            view.show(catalog().picture(entry));
            view.setContentDescription(entry.description);
        }
        return view;
    }

    private void renderEmojis() {
        if (catalog().groups.isEmpty()) {
            layer = Layer.LETTERS;
            render();
            return;
        }
        if (mediaPanel) {
            renderMedia();
            return;
        }
        boolean recentSelected = emojiGroup == RECENT_EMOJI_GROUP;
        LinearLayout categories = horizontal();
        int clockColor = recentSelected ? (Ui.dark(this) ? 0xffafcbff : 0xff1856a4) : muted();
        View clock = new KeyIcon(this, KeyIcon.Type.RECENT, clockColor, compact() ? 19 : 23);
        bind(clock, "Emojis recientes", () -> {
            emojiGroup = RECENT_EMOJI_GROUP;
            render();
        });
        clock.setSelected(recentSelected);
        addKey(categories, clock, 1);
        for (int index = 0; index < emojiCatalog.groups.size(); index++) {
            EmojiCatalog.Group group = emojiCatalog.groups.get(index);
            int selection = index;
            EmojiArt tab = emojiArt(catalog().get(group.icon), compact() ? 19 : 23);
            style(tab, group.name, false, index == emojiGroup, () -> {
                emojiGroup = selection;
                render();
            });
            tab.setSelected(index == emojiGroup);
            addKey(categories, tab, 1);
        }
        addBlock(surface, categories, compact() ? 29 : 36);

        List<EmojiCatalog.Entry> entries;
        String categoryName;
        if (recentSelected) {
            entries = new ArrayList<>();
            for (String glyph : EmojiRecents.read(Ui.settings(this))) {
                EmojiCatalog.Entry entry = catalog().get(glyph);
                if (entry != null) entries.add(entry);
            }
            categoryName = "Recientes";
        } else {
            EmojiCatalog.Group group = emojiCatalog.groups.get(emojiGroup);
            entries = group.entries;
            categoryName = group.name;
        }

        View content = entries.isEmpty() && recentSelected
                ? Ui.label(this, "Tus emojis recientes aparecerán aquí.", 14, muted())
                : emojiGrid(entries);
        addBlock(surface, content, rowHeight() * 3);
        LinearLayout actions = rowOn(surface);
        addKey(actions, textKey("ABC", "Letras", 15, false, true,
                () -> setLayer(Layer.LETTERS)), 1.25f);
        TextView category = Ui.label(this, categoryName, 13, muted());
        category.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        addKey(actions, category, 4);
        if (prefs.on(STICKERS) || prefs.on(GIFS)) {
            addKey(actions, textKey("Explorar", "Explorar stickers y GIFs", 13, false, true,
                    () -> { mediaPanel = true; render(); }), 2.25f);
        }
        addKey(actions, deleteKey(), 1.25f);
    }

    private GridView emojiGrid(List<EmojiCatalog.Entry> entries) {
        GridView grid = new GridView(this);
        grid.setNumColumns(GridView.AUTO_FIT);
        grid.setColumnWidth(dp(compact() ? 43 : 42));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setVerticalSpacing(dp(2));
        grid.setHorizontalSpacing(dp(1));
        grid.setPadding(dp(2), dp(2), dp(2), dp(2));
        grid.setVerticalScrollBarEnabled(false);
        grid.setSelector(new ColorDrawable(Color.TRANSPARENT));
        grid.setAdapter(new EmojiAdapter(entries));
        grid.setOnItemClickListener((parent, view, position, id) ->
                insertEmoji((EmojiCatalog.Entry) parent.getItemAtPosition(position)));
        grid.setOnItemLongClickListener((parent, view, position, id) -> {
            String glyph = ((EmojiCatalog.Entry) parent.getItemAtPosition(position)).glyph;
            List<EmojiCatalog.Entry> choices = emojiCatalog.variants(glyph);
            if (choices == null || choices.isEmpty()) return false;
            List<String> variants = new ArrayList<>(6);
            variants.add(glyph);
            for (EmojiCatalog.Entry choice : choices) {
                if (!glyph.equals(choice.glyph)) variants.add(choice.glyph);
                if (variants.size() == 6) break;
            }
            showAlternatives(view, variants);
            return true;
        });
        return grid;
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
            EmojiArt item = recycled == null ? new EmojiArt(CristalIme.this, emojiSize(compact() ? 26 : 33))
                    : (EmojiArt) recycled;
            item.setLayoutParams(new GridView.LayoutParams(-1, dp(compact() ? 34 : 43)));
            EmojiCatalog.Entry entry = getItem(position);
            item.show(catalog().picture(entry));
            item.setContentDescription(entry.description);
            return item;
        }
    }

    private void showAlternatives(View anchor, List<String> options) {
        closePopup();
        LinearLayout tray = horizontal();
        boolean letterVariants = layer == Layer.LETTERS;
        int padding = dp(letterVariants ? 5 : 4);
        int gap = letterVariants ? dp(5) : 0;
        int edge = dp(4);
        int parentWidth = surface.getWidth();
        int spacing = 2 * padding + gap * (options.size() - 1);
        int keyWidth = Math.min(dp(39),
                Math.max(1, (parentWidth - 2 * edge - spacing) / options.size()));
        int keyHeight = dp(40);
        tray.setPadding(padding, padding, padding, padding);
        tray.setBackground(Ui.surface(this, Ui.dark(this) ? 0xff333336 : 0xffefedef,
                13, Color.TRANSPARENT));
        for (String value : options) {
            EmojiCatalog.Entry entry = layer == Layer.EMOJI ? catalog().get(value) : null;
            Runnable choose = () -> {
                closePopup();
                if (entry == null) insertPunctuation(value);
                else insertEmoji(entry);
            };
            View key;
            if (entry == null) {
                key = textKey(value, value, 21, false, false, choose);
            } else {
                key = emojiArt(entry, 27);
                style(key, entry.description, false, false, choose);
            }
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(keyWidth, keyHeight);
            if (tray.getChildCount() > 0) params.leftMargin = gap;
            tray.addView(key, params);
        }
        int width = keyWidth * options.size() + spacing;
        int height = keyHeight + 2 * padding;
        int[] location = new int[2];
        anchor.getLocationInWindow(location);
        int left = Math.max(edge,
                Math.min(parentWidth - width - edge, location[0] + (anchor.getWidth() - width) / 2));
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
        if (next != Layer.EMOJI) { mediaPanel = false; stickerBase = null; }
        returnToLettersOnSpace = false;
        manualLower = false;
        applyAutoShift();
        render();
    }

    private String letterLabel(char letter) {
        return String.valueOf(shift == Shift.LOWER ? letter : Character.toUpperCase(letter));
    }

    private KeyIcon.Type shiftIcon() {
        return switch (shift) {
            case LOWER -> KeyIcon.Type.SHIFT;
            case UPPER -> KeyIcon.Type.UPPER;
            case LOCKED -> KeyIcon.Type.LOCKED;
        };
    }

    private void setShift(Shift next) {
        if (shift == next) return;
        shift = next;
        // Keep the original views attached so an in-progress tap can finish on its key.
        for (Map.Entry<Character, TextView> entry : letterKeys.entrySet()) {
            String value = letterLabel(entry.getKey());
            TextView key = entry.getValue();
            key.setText(value);
            key.setContentDescription(value);
        }
        if (shiftKey != null) {
            shiftKey.setType(shiftIcon());
            shiftKey.setSelected(shift != Shift.LOWER);
        }
    }

    private void toggleShift() {
        long now = SystemClock.uptimeMillis();
        Shift next;
        if (shift == Shift.LOCKED) {
            next = Shift.LOWER;
            lastShiftTap = 0;
        } else if (lastShiftTap != 0 && now - lastShiftTap < 320) {
            next = Shift.LOCKED;
            lastShiftTap = 0;
        } else {
            next = shift == Shift.LOWER ? Shift.UPPER : Shift.LOWER;
            lastShiftTap = now;
        }
        manualLower = next == Shift.LOWER;
        setShift(next);
    }

    private boolean usesNumericLayout(EditorInfo info) {
        int kind = info == null ? InputType.TYPE_NULL : info.inputType & InputType.TYPE_MASK_CLASS;
        return kind == InputType.TYPE_CLASS_NUMBER || kind == InputType.TYPE_CLASS_PHONE
                || kind == InputType.TYPE_CLASS_DATETIME;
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
        if (layer != Layer.LETTERS || manualLower || shift == Shift.LOCKED
                || shift == Shift.UPPER && lastShiftTap != 0) return;
        if (!prefs.on(CAPS)) {
            setShift(Shift.LOWER);
            return;
        }
        InputConnection connection = getCurrentInputConnection();
        EditorInfo info = getCurrentInputEditorInfo();
        Shift wanted = Shift.LOWER;
        if (connection != null && info != null && !sensitive(info)
                && (info.inputType & InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_TEXT) {
            int modes = info.inputType & (InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                    | InputType.TYPE_TEXT_FLAG_CAP_WORDS | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
            if (modes != 0 && connection.getCursorCapsMode(modes) != 0) wanted = Shift.UPPER;
        }
        setShift(wanted);
    }

    private void insertEmoji(EmojiCatalog.Entry entry) {
        EditorInfo info = getCurrentInputEditorInfo();
        if (!insert(entry.glyph) || info == null || sensitive(info)
                || (info.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0) {
            return;
        }
        if (EmojiRecents.remember(Ui.settings(this), entry.glyph)
                && layer == Layer.EMOJI && emojiGroup == RECENT_EMOJI_GROUP) {
            render();
        }
    }

    private boolean insertPunctuation(String value) {
        boolean addSpace = autoSpace(value);
        InputConnection connection = getCurrentInputConnection();
        if (connection != null && value.length() == 1 && ".,;:?!".contains(value)
                && suggestionsAllowed() && TextUtils.isEmpty(connection.getSelectedText(0))) {
            CharSequence before = connection.getTextBeforeCursor(2, 0);
            CharSequence after = connection.getTextAfterCursor(2, 0);
            if (after != null && after.length() > 0) addSpace = false;
            if (before != null && before.length() == 2 && before.charAt(1) == ' '
                    && Character.isLetterOrDigit(before.charAt(0)) && automaticSpace) {
                connection.beginBatchEdit();
                try {
                    if (!connection.deleteSurroundingText(1, 0)) return false;
                    if (insert(addSpace ? value + " " : value)) return true;
                    connection.commitText(" ", 1);
                    return false;
                } finally { connection.endBatchEdit(); }
            }
        }
        return insert(addSpace ? value + " " : value);
    }

    private boolean autoSpace(String value) {
        return prefs.on(AUTO_SPACE) && suggestionsAllowed()
                && value.length() == 1 && ".,;:?!".contains(value);
    }

    private void insertSpace() {
        boolean returnToLetters = returnToLettersOnSpace;
        if (returnToLetters && symbolAddedSpace) {
            setLayer(Layer.LETTERS);
            return;
        }
        InputConnection connection = getCurrentInputConnection();
        long now = SystemClock.uptimeMillis();
        if (layer == Layer.LETTERS && connection != null && suggestionsAllowed()) {
            CharSequence before = connection.getTextBeforeCursor(80, 0);
            if (prefs.on(DOUBLE_SPACE) && lastSpace > 0 && now - lastSpace <= 500
                    && before != null && before.length() >= 2
                    && before.charAt(before.length() - 1) == ' '
                    && Character.isLetterOrDigit(before.charAt(before.length() - 2))
                    && TextUtils.isEmpty(connection.getSelectedText(0))) {
                connection.beginBatchEdit();
                try {
                    if (connection.deleteSurroundingText(1, 0)) {
                        insert(". ");
                        return;
                    }
                } finally { connection.endBatchEdit(); }
            }
            if (!skipCorrection && prefs.on(CORRECT) && TextUtils.isEmpty(connection.getSelectedText(0))
                    && Editing.boundary(connection.getTextAfterCursor(2, 0))) {
                String word = SpanishWords.prefix(before);
                String corrected = Editing.plainWord(before, word) ? activePredictions().correction(word) : word;
                if (!corrected.equals(word)) {
                    connection.beginBatchEdit();
                    try {
                        if (connection.deleteSurroundingText(word.length(), 0)) {
                            if (insert(corrected + " ")) {
                                lastSpace = now;
                                undoOriginal = word;
                                undoReplacement = corrected + " ";
                            } else connection.commitText(word, 1);
                            return;
                        }
                    } finally { connection.endBatchEdit(); }
                }
            }
        }
        if (insert(" ")) {
            lastSpace = now;
            if (returnToLetters) setLayer(Layer.LETTERS);
        }
    }

    private boolean insert(String value) {
        resetCorrection();
        InputConnection connection = getCurrentInputConnection();
        if (connection == null) return false;
        boolean accepted = true;
        if (value.length() == 1 && (value.charAt(0) == '\n'
                || getCurrentInputEditorInfo() != null
                && getCurrentInputEditorInfo().inputType == InputType.TYPE_NULL)) {
            sendKeyChar(value.charAt(0));
        } else {
            accepted = connection.commitText(value, 1);
        }
        if (accepted) {
            returnToLettersOnSpace = false;
            dismissClipboardSuggestion();
        }
        lastSpace = 0;
        smartReplies = false;
        lastShiftTap = 0;
        manualLower = false;
        if (accepted && shift == Shift.UPPER && layer == Layer.LETTERS) {
            setShift(Shift.LOWER);
        }
        refreshTyping();
        return accepted;
    }

    private void enter() {
        returnToLettersOnSpace = false;
        resetCorrection();
        EditorInfo editor = getCurrentInputEditorInfo();
        InputConnection connection = getCurrentInputConnection();
        if (editor != null && connection != null && !TextUtils.isEmpty(editor.actionLabel)
                && (editor.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) == 0) {
            connection.performEditorAction(editor.actionId);
        } else if (!sendDefaultEditorAction(true)) insert("\n");
        refreshTyping();
    }

    private void delete() {
        returnToLettersOnSpace = false;
        lastSpace = 0;
        InputConnection connection = getCurrentInputConnection();
        if (connection == null) return;
        dismissClipboardSuggestion();
        EditorInfo info = getCurrentInputEditorInfo();
        String original = undoOriginal;
        String replacement = undoReplacement;
        resetCorrection();
        if (replacement != null && suggestionsAllowed() && !deleteRepeating
                && TextUtils.isEmpty(connection.getSelectedText(0))
                && TextUtils.equals(replacement, connection.getTextBeforeCursor(replacement.length(), 0))) {
            connection.beginBatchEdit();
            try {
                if (connection.deleteSurroundingText(replacement.length(), 0)) {
                    if (connection.commitText(original, 1)) skipCorrection = true;
                    else connection.commitText(replacement, 1);
                }
            } finally { connection.endBatchEdit(); }
            refreshTyping();
            return;
        }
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
                    int start = Editing.emojiStart(before, graphemes.previous());
                    if (!connection.deleteSurroundingText(before.length() - Math.max(start, 0), 0)) {
                        sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
                    }
                }
            }
        }
        if (!deleteRepeating) refreshTyping();
    }

    private void refreshTyping() {
        if (layer != Layer.EMOJI) {
            if (!deleteRepeating) applyAutoShift();
            handler.removeCallbacks(refreshSuggestions);
            handler.postDelayed(refreshSuggestions, 32);
        }
    }

    private String currentPrefix(InputConnection connection) {
        return SpanishWords.prefix(connection.getTextBeforeCursor(80, 0));
    }

    private void updateSuggestions() {
        if (strip == null || !prefs.on(STRIP)) return;
        InputConnection connection = getCurrentInputConnection();
        if (connection == null || !suggestionsAllowed()) {
            clearContact();
            showToolbarActions(false, false);
            strip.removeAllViews();
            visibleSuggestions = null;
            return;
        }
        boolean privateEditor = (getCurrentInputEditorInfo().imeOptions
                & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0;
        if (layer == Layer.LETTERS && !privateEditor && !clipboardDismissed) {
            updateClipboardSuggestion();
            if (clipboardAction != null) {
                showToolbarActions(true, false);
                pasteButton.setContentDescription(clipboardDescription);
                pasteButton.setOnLongClickListener(clipboardDetail == null ? null
                        : view -> showClipboardDetail(view));
                pasteButton.setLongClickable(clipboardDetail != null);
                return;
            }
        }
        CharSequence before = connection.getTextBeforeCursor(80, 0);
        String prefix = layer == Layer.LETTERS ? SpanishWords.prefix(before) : "";
        if (prefix.length() < 2) clearContact();
        String previous = before == null ? "" : SpanishWords.prefix(before.toString().trim());
        showToolbarActions(false, layer == Layer.LETTERS && prefs.on(REPLIES)
                && prefix.isEmpty() && previous.isEmpty());
        List<Suggestion> values = new ArrayList<>();
        if (!prefix.isEmpty()) {
            String agreement = prefs.on(GRAMMAR) ? predictions.agreement(before, prefix) : "";
            if (!agreement.isEmpty()) {
                values.add(new Suggestion(agreement, () -> {
                    if (agreement.equals(predictions.agreement(connection.getTextBeforeCursor(80, 0), prefix)))
                        suggest(agreement, prefix);
                }));
            }
            for (String word : activePredictions().complete(prefix, prefs.on(WORDS), prefs.on(SPELLING))) {
                if (!word.equals(agreement)) values.add(new Suggestion(word, () -> suggest(word, prefix)));
            }
            if (prefs.on(SUGGEST_EMOJI)) {
                String glyph = Predictions.emoji(prefix);
                if (!glyph.isEmpty()) {
                    int at = Math.min(1, values.size());
                    values.add(at, new Suggestion(glyph, () -> suggest(glyph, prefix)));
                }
            }
            if (prefs.on(CONTACTS) && !privateEditor && prefix.length() >= 2) {
                String contact = contactSuggestion(prefix);
                if (!contact.isEmpty()) {
                    values.add(0, new Suggestion(contact, () -> suggest(contact, prefix)));
                }
            }
        } else if (layer == Layer.LETTERS) {
            if (prefs.on(COMPOSE)) {
                String phrase = predictions.phrase(previous);
                if (!phrase.isEmpty()) values.add(new Suggestion(phrase, () -> suggest(phrase, prefix)));
            }
            if (smartReplies && prefs.on(REPLIES) && prefix.isEmpty() && previous.isEmpty()) {
                for (String reply : prefs.replies(prefs.language(), privateEditor)) {
                    values.add(new Suggestion(reply, () -> suggest(reply, prefix)));
                }
            }
            if (prefs.on(NEXT_WORD) && !previous.isEmpty()) {
                for (String word : predictions.next(previous)) {
                    values.add(new Suggestion(word, () -> suggest(word, prefix)));
                }
            }
        }
        boolean onSymbols = layer == Layer.NUMBERS || layer == Layer.SYMBOLS;
        if (onSymbols && prefs.on(SUGGEST_EMOJI)) {
            for (String glyph : DARK_EMOJI) {
                EmojiCatalog.Entry emoji = catalog().get(glyph);
                if (emoji != null) values.add(0, new Suggestion(emoji.glyph, () -> insertEmoji(emoji)));
                if (values.size() >= 3) break;
            }
        }
        if (values.size() > 3) values.subList(3, values.size()).clear();
        List<String> labels = new ArrayList<>();
        for (Suggestion value : values) labels.add(value.label);
        suggestions.clear();
        suggestions.addAll(values);
        if (labels.equals(visibleSuggestions)) return;
        visibleSuggestions = labels;
        strip.removeAllViews();
        if (values.isEmpty() && layer == Layer.LETTERS) toolbarShortcuts();
        for (int i = 0; i < values.size(); i++) {
            final int index = i;
            String label = labels.get(i);
            EmojiCatalog.Entry entry = onSymbols && prefs.on(SUGGEST_EMOJI) ? catalog().get(label) : null;
            View suggestion;
            if (entry == null) {
                TextView word = Ui.label(this, label, 14, ink());
                word.setSingleLine(true);
                word.setEllipsize(TextUtils.TruncateAt.END);
                word.setPadding(dp(4), 0, dp(4), 0);
                suggestion = word;
            } else suggestion = emojiArt(entry, 24);
            suggestion.setBackground(Ui.touchSurface(this,
                    Ui.dark(this) ? 0x486c6c72 : 0x68ffffff,
                    Ui.dark(this) ? 0x997a7a82 : 0xaafafafa, 8, Color.TRANSPARENT));
            bind(suggestion, entry == null ? label : entry.description, () -> {
                if (index < suggestions.size()) suggestions.get(index).action.run();
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -1, 1);
            params.setMargins(dp(2), dp(3), dp(2), dp(3));
            strip.addView(suggestion, params);
        }
    }

    private String contactPrefix = "";
    private String contactResult = "";
    private int contactRequest;

    private void clearContact() {
        contactRequest++;
        contactPrefix = contactResult = "";
    }

    private String contactSuggestion(String prefix) {
        if (prefix.equals(contactPrefix)) return contactResult;
        clearContact();
        contactPrefix = prefix;
        int request = contactRequest;
        handler.postDelayed(() -> {
            if (request != contactRequest || !isInputViewShown() || !prefs.on(CONTACTS)) return;
            mediaExecutor.execute(() -> {
                String name = contact(prefix);
                handler.post(() -> {
                    if (request != contactRequest || !isInputViewShown() || !prefs.on(CONTACTS)) return;
                    contactResult = predictions.allowed(name) ? name : "";
                    if (!contactResult.isEmpty()) updateSuggestions();
                });
            });
        }, 120);
        return "";
    }

    private String contact(String prefix) {
        if (checkSelfPermission(android.Manifest.permission.READ_CONTACTS)
                != PackageManager.PERMISSION_GRANTED) return "";
        Uri filter = Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_FILTER_URI,
                Uri.encode(prefix));
        try (Cursor cursor = getContentResolver().query(filter,
                new String[]{ContactsContract.Contacts.DISPLAY_NAME_PRIMARY}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                String name = cursor.getString(0);
                if (name != null) return name;
            }
        } catch (RuntimeException unavailable) {}
        return "";
    }

    private void suggest(String word, String expected) {
        InputConnection connection = getCurrentInputConnection();
        if (connection == null || !suggestionsAllowed()) return;
        connection.beginBatchEdit();
        try {
            if (!TextUtils.isEmpty(connection.getSelectedText(0))) return;
            CharSequence after = connection.getTextAfterCursor(2, 0);
            if (!Editing.boundary(after)) return;
            String prefix = currentPrefix(connection);
            if (expected != null && !prefix.equals(expected)) return;
            // A glide starts a new word. Never remove previously typed text.
            if (expected == null) {
                String suffix = Editing.suffix(after);
                if (insert((prefix.isEmpty() ? "" : " ") + word + suffix)) automaticSpace = !suffix.isEmpty();
                return;
            }
            if (!prefix.isEmpty() && !connection.deleteSurroundingText(prefix.length(), 0)) return;
            String suffix = Editing.suffix(after);
            if (insert(word + suffix)) automaticSpace = !suffix.isEmpty();
            else if (!prefix.isEmpty()) connection.commitText(prefix, 1);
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
        int fontSize = prefs.get(FONT_SIZE);
        if (fontSize != 0) {
            float scale = fontSize == 1 ? .86f : fontSize == 3 ? 1.16f : 1;
            key.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, size * scale);
        }
        String family = switch (prefs.get(FONT)) {
            case 1 -> "sans-serif-condensed";
            case 2 -> "monospace";
            default -> primary || control ? "sans-serif-medium" : "sans-serif";
        };
        key.setTypeface(Typeface.create(family, Typeface.NORMAL));
        if (!control && !primary && value.codePointCount(0, value.length()) == 1) {
            bindGesture(key, action, null, Gesture.NORMAL);
        }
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
        key.setBackground(keyBackground(primary, control));
        bind(key, name, action);
    }

    private int accent() {
        return switch (prefs.get(ACCENT)) {
            case 1 -> 0xff6941bd;
            case 2 -> 0xff007568;
            case 3 -> 0xffad2967;
            case 4 -> 0xff424858;
            default -> 0xff176cce;
        };
    }

    private Drawable keyBackground(boolean primary, boolean control) {
        boolean night = Ui.dark(this);
        int base = primary ? accent() : control
                ? (night ? 0xf0464649 : 0xffa9afbd)
                : (night ? 0xf0666669 : 0xfffcfcfd);
        if (prefs.on(ACCESSIBLE) && !primary) {
            base = night ? (control ? 0xff33353f : 0xff555967)
                    : (control ? 0xffbcc4dc : Color.WHITE);
        }
        int pressed = primary ? Ui.tint(accent(), 184) : night ? 0xff83838a : 0xffd3d7df;
        return Ui.touchSurface(this, base, pressed, 7, Color.TRANSPARENT);
    }

    private void bind(View key, String name, Runnable action) {
        key.setContentDescription(name);
        key.setFocusable(true);
        key.setSoundEffectsEnabled(false);
        key.setOnClickListener(view -> {
            feedback(view);
            action.run();
        });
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
        Drawable background = key.getBackground();
        if (background != null) {
            int horizontal = dp(3);
            int vertical = dp(compact() ? 3 : 4);
            key.setBackground(new InsetDrawable(background, horizontal, vertical,
                    horizontal, vertical));
        }
        row.addView(key, new LinearLayout.LayoutParams(0, -1, weight));
    }

    private enum Gesture { NORMAL, LETTER, SPACE, DELETE }

    private String symbolFor(char letter) {
        String keys = "qwertyuiopasdfghjklñzxcvbnm";
        String symbols = "@#$_&-+()/*\"':;!?¡¿~^%,.<>=";
        int index = keys.indexOf(letter);
        return index < 0 ? "" : String.valueOf(symbols.charAt(index));
    }

    private int emojiSize(int base) {
        return Math.max(12, base + (prefs.get(EMOJI_SIZE) - 1) * 5);
    }

    private void feedback(View key) {
        if (prefs.on(SOUND) && prefs.get(VOLUME) > 0) {
            getSystemService(AudioManager.class).playSoundEffect(AudioManager.FX_KEYPRESS_STANDARD,
                    prefs.get(VOLUME) / 100f);
        }
        if (!prefs.on(VIBRATE)) return;
        int strength = prefs.get(VIBRATION);
        if (strength == 0) {
            key.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        } else {
            Vibrator vibrator = getSystemService(Vibrator.class);
            if (Build.VERSION.SDK_INT >= 26 && vibrator.hasAmplitudeControl()) {
                vibrator.vibrate(VibrationEffect.createOneShot(18, strength * 65));
            } else {
                vibrator.vibrate(9L + strength * 5L);
            }
        }
    }

    private void bindGesture(View key, Runnable tap, Consumer<View> hold, Gesture mode) {
        key.setOnClickListener(view -> {
            feedback(view);
            tap.run();
        });
        if (hold != null) key.setOnLongClickListener(view -> { hold.accept(view); return true; });
        key.setOnTouchListener(new View.OnTouchListener() {
            private int pointer = -1;
            private float startX;
            private float startY;
            private float cursorX;
            private boolean held;
            private boolean moved;
            private boolean cursorMoved;
            private boolean glide;
            private final Runnable longPress = () -> {
                if (hold == null || pointer == -1 || moved || !key.isAttachedToWindow()) return;
                held = true;
                hideKeyPreview();
                feedback(key);
                key.performLongClick();
            };

            @Override public boolean onTouch(View view, MotionEvent event) {
                int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    pointer = event.getPointerId(0);
                    startX = cursorX = event.getRawX();
                    startY = event.getRawY();
                    held = false;
                    moved = false;
                    cursorMoved = false;
                    glide = false;
                    key.setPressed(true);
                    if (mode == Gesture.LETTER || mode == Gesture.NORMAL) showKeyPreview(key);
                    if (hold != null) key.postDelayed(longPress, prefs.get(HOLD_MS));
                    return true;
                }
                if (pointer == -1) return true;
                if (action == MotionEvent.ACTION_POINTER_UP
                        && event.getPointerId(event.getActionIndex()) != pointer) return true;
                if (action == MotionEvent.ACTION_MOVE && !held) {
                    handleMove(event);
                    return true;
                }
                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL
                        || action == MotionEvent.ACTION_POINTER_UP) {
                    key.removeCallbacks(longPress);
                    key.setPressed(false);
                    if (previewAnchor == key) hideKeyPreview();
                    if (mode == Gesture.DELETE) {
                        handler.removeCallbacks(repeatDelete);
                        if (deleteRepeating) {
                            deleteRepeating = false;
                            refreshTyping();
                        }
                    }
                    if (action != MotionEvent.ACTION_CANCEL && !held && !cursorMoved) finish(event);
                    if (glide) touchSurface.resetGesture();
                    pointer = -1;
                }
                return true;
            }

            private void handleMove(MotionEvent event) {
                float dx = event.getRawX() - startX;
                float dy = event.getRawY() - startY;
                if (!moved && Math.max(Math.abs(dx), Math.abs(dy)) > dp(10)) {
                    moved = true;
                    key.removeCallbacks(longPress);
                    if (previewAnchor == key) hideKeyPreview();
                    key.setPressed(false);
                }
                if (mode == Gesture.SPACE && prefs.on(GLIDE_CURSOR) && (cursorMoved || Math.abs(dx) > dp(12))) {
                    float diff = event.getRawX() - cursorX;
                    int steps = (int) (diff / dp(13));
                    if (steps != 0) {
                        cursorMoved = true;
                        resetCorrection();
                        lastSpace = 0;
                    }
                    for (int i = 0; i < Math.min(10, Math.abs(steps)); i++) {
                        sendDownUpKeyEvents(steps > 0 ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT);
                    }
                    cursorX += steps * dp(13);
                }
                if (mode == Gesture.LETTER && suggestionsAllowed() && prefs.on(GLIDE)
                        && (glide || Math.abs(dx) > dp(19))) {
                    if (!glide) touchSurface.track(startX, startY);
                    glide = true;
                    touchSurface.track(event.getRawX(), event.getRawY());
                }
            }

            private void finish(MotionEvent event) {
                float dx = event.getRawX() - startX;
                float dy = event.getRawY() - startY;
                if (mode == Gesture.LETTER && prefs.on(FLICK)
                        && dy > dp(40 - prefs.get(FLICK_SENSITIVITY) * 8)
                        && Math.abs(dx) < dy * .48f) {
                    feedback(key);
                    insertPunctuation(symbolFor((Character) key.getTag()));
                } else if (mode == Gesture.DELETE && prefs.on(GLIDE_DELETE) && dx < -dp(22)) {
                    feedback(key);
                    deleteWord();
                } else if (glide && touchSurface.letters.length() >= 2) {
                    String word = activePredictions().glide(touchSurface.letters.toString());
                    if (!word.isEmpty()) {
                        if (shift == Shift.LOCKED) word = word.toUpperCase(java.util.Locale.ROOT);
                        else if (shift == Shift.UPPER) word = letterLabel(word.charAt(0)) + word.substring(1);
                        feedback(key);
                        suggest(word, null);
                    }
                } else if (!moved || Math.max(Math.abs(dx), Math.abs(dy)) < dp(17)) {
                    key.performClick();
                }
            }
        });
    }

    private final class GestureSurface extends LinearLayout {
        private final Path path = new Path();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Rect bounds = new Rect();
        private final int[] location = new int[2];
        private final StringBuilder letters = new StringBuilder();
        private boolean tracking;

        GestureSurface() {
            super(CristalIme.this);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(4));
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(Ui.tint(accent(), 188));
        }

        void track(float rawX, float rawY) {
            getLocationOnScreen(location);
            float x = rawX - location[0];
            float y = rawY - location[1];
            if (tracking) path.lineTo(x, y);
            else path.moveTo(x, y);
            tracking = true;
            for (Map.Entry<Character, TextView> entry : letterKeys.entrySet()) {
                TextView key = entry.getValue();
                key.getDrawingRect(bounds);
                offsetDescendantRectToMyCoords(key, bounds);
                if (bounds.contains((int) x, (int) y)) {
                    char letter = entry.getKey();
                    if (letters.length() < 40 && (letters.length() == 0
                            || letters.charAt(letters.length() - 1) != letter)) letters.append(letter);
                    break;
                }
            }
            if (prefs.on(TRAIL)) invalidate();
        }

        void resetGesture() {
            tracking = false;
            path.reset();
            letters.setLength(0);
            invalidate();
        }

        @Override protected void dispatchDraw(Canvas canvas) {
            super.dispatchDraw(canvas);
            if (tracking && prefs.on(TRAIL)) canvas.drawPath(path, paint);
        }
    }

    private void showKeyPreview(View anchor) {
        if (!prefs.on(POPUP) || !(anchor instanceof TextView key)) return;
        EditorInfo info = getCurrentInputEditorInfo();
        if (info != null && sensitive(info)) return;
        hideKeyPreview();
        TextView preview = Ui.label(this, key.getText().toString(), 28, ink());
        preview.setBackground(Ui.surface(this, Ui.dark(this) ? 0xff555762 : 0xfffcfcff,
                9, Color.TRANSPARENT));
        int width = Math.max(dp(36), key.getWidth());
        int height = dp(42);
        keyPreview = new PopupWindow(preview, width, height, false);
        keyPreview.setTouchable(false);
        keyPreview.setElevation(dp(5));
        previewAnchor = anchor;
        keyPreview.showAsDropDown(anchor, (key.getWidth() - width) / 2,
                -key.getHeight() - height + dp(1));
    }

    private void hideKeyPreview() {
        if (keyPreview != null) keyPreview.dismiss();
        keyPreview = null;
        previewAnchor = null;
    }

    private void deleteWord() {
        resetCorrection();
        InputConnection connection = getCurrentInputConnection();
        if (connection == null) return;
        if (!suggestionsAllowed() || !TextUtils.isEmpty(connection.getSelectedText(0))) {
            delete();
            return;
        }
        CharSequence before = connection.getTextBeforeCursor(128, 0);
        if (TextUtils.isEmpty(before)) return;
        int end = before.length();
        while (end > 0 && Character.isWhitespace(before.charAt(end - 1))) end--;
        int count = before.length() - end
                + SpanishWords.prefix(before.subSequence(0, end)).length();
        if (count > 0) {
            connection.deleteSurroundingText(count, 0);
            dismissClipboardSuggestion();
            lastSpace = 0;
            refreshTyping();
        } else delete();
    }

    private void startVoice() {
        InputConnection connection = getCurrentInputConnection();
        if (connection == null || !allowsEmoji()) return;
        int generation = editorGeneration;
        EditorInfo target = getCurrentInputEditorInfo();
        ResultReceiver result = new ResultReceiver(handler) {
            @Override protected void onReceiveResult(int code, Bundle data) {
                if (data == null) return;
                String text = data.getString("text");
                if (TextUtils.isEmpty(text)) return;
                EditorInfo current = getCurrentInputEditorInfo();
                if (generation == editorGeneration && (current == target
                        || getCurrentInputConnection() == connection) && allowsEmoji()) {
                    insert(text);
                    return;
                }
                if (generation != editorGeneration) return;
                pendingVoiceConnection = connection;
                pendingVoice = text;
                voiceDeadline = SystemClock.uptimeMillis() + 3000;
            }
        };
        startActivity(new Intent(this, VoiceActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra("language", prefs.language().tag)
                .putExtra("bluetooth", prefs.on(BLUETOOTH)).putExtra("receiver", result));
    }

    private void showToolbarActions(boolean paste, boolean reply) {
        strip.setVisibility(paste ? View.GONE : View.VISIBLE);
        pasteButton.setVisibility(paste ? View.VISIBLE : View.GONE);
        if (replyButton != null) {
            replyButton.setVisibility(reply ? View.VISIBLE : View.INVISIBLE);
            replyButton.setSelected(reply && smartReplies);
        }
    }

    private boolean clipboardListening;
    private final android.content.ClipboardManager.OnPrimaryClipChangedListener clipChange =
            () -> {
                clipboardDismissed = false;
                clearClipboardSuggestion();
                handler.removeCallbacks(refreshSuggestions);
                handler.post(refreshSuggestions);
            };

    private void stopClipboardListener() {
        if (!clipboardListening) return;
        getSystemService(android.content.ClipboardManager.class)
                .removePrimaryClipChangedListener(clipChange);
        clipboardListening = false;
    }

    private void clearClipboardSuggestion() {
        clipboardRefresh = 0;
        clipboardAction = null;
        clipboardDescription = null;
        clipboardDetail = null;
    }

    private void dismissClipboardSuggestion() {
        clipboardDismissed = true;
        clearClipboardSuggestion();
        if (pasteButton != null && pasteButton.getVisibility() == View.VISIBLE) {
            showToolbarActions(false, false);
        }
    }

    private void pasteClipboard() {
        Runnable action = clipboardAction;
        if (action == null || clipboardDismissed || !suggestionsAllowed()) return;
        dismissClipboardSuggestion();
        action.run();
        refreshTyping();
    }

    private boolean showClipboardDetail(View anchor) {
        String detail = clipboardDetail;
        if (detail == null || clipboardDismissed) return false;
        android.widget.PopupMenu menu = new android.widget.PopupMenu(this, anchor);
        menu.getMenu().add(detail);
        menu.setOnMenuItemClickListener(item -> {
            if (!detail.equals(clipboardDetail) || !suggestionsAllowed()) return false;
            insert(detail);
            return true;
        });
        menu.show();
        return true;
    }

    private void updateClipboardSuggestion() {
        long now = SystemClock.uptimeMillis();
        if (clipboardRefresh != 0 && now - clipboardRefresh <= 12000) return;
        clearClipboardSuggestion();
        clipboardRefresh = now;
        boolean copiedItems = prefs.on(CLIPBOARD);
        boolean details = copiedItems && prefs.on(CLIP_DETAILS);
        if (copiedItems) {
            ClipData.Item clip = ClipboardItems.copied(this);
            if (clip != null) {
                CharSequence text = clip.getText();
                if (!TextUtils.isEmpty(text)) {
                    String copied = text.toString();
                    String detail = details && text.length() <= 2048 ? ClipboardItems.extracted(text) : "";
                    String value = copied;
                    if (!value.isEmpty()) {
                        clipboardAction = () -> insert(value);
                        clipboardDescription = "Pegar texto";
                        if (!detail.isEmpty() && !detail.equals(copied)) {
                            clipboardDetail = detail;
                        }
                        return;
                    }
                } else if (clip.getUri() != null && acceptsMedia(clip.getUri())) {
                    Uri image = clip.getUri();
                    clipboardAction = () -> copyImage(image);
                    clipboardDescription = "Pegar imagen";
                    return;
                }
            }
        }
        if (prefs.on(SCREENSHOTS) && supportsType("image/png")) {
            Uri screenshot = ClipboardItems.latestScreenshot(this);
            if (screenshot != null) {
                clipboardAction = () -> copyImage(screenshot);
                clipboardDescription = "Pegar última captura";
            }
        }
    }

    private boolean acceptsMedia(Uri uri) {
        if (!"content".equals(uri.getScheme())) return false;
        try {
            String type = getContentResolver().getType(uri);
            return type != null && type.startsWith("image/") && supportsType(type);
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    private boolean supportsType(String type) {
        if (Build.VERSION.SDK_INT < 25) return false;
        EditorInfo info = getCurrentInputEditorInfo();
        if (info == null || info.contentMimeTypes == null) return false;
        for (String supported : info.contentMimeTypes) {
            if (ClipDescription.compareMimeTypes(type, supported)) return true;
        }
        return false;
    }

    private void copyImage(Uri uri) {
        if (!acceptsMedia(uri)) {
            mediaMessage("Esta aplicación no admite esa imagen");
            return;
        }
        try {
            String type = getContentResolver().getType(uri);
            sendMedia(type, stream -> {
                try (java.io.InputStream source = getContentResolver().openInputStream(uri)) {
                    KeyboardMediaProvider.copy(source, stream);
                }
            });
        } catch (RuntimeException unavailable) {
            mediaMessage("No se pudo leer la imagen");
        }
    }

    private void sendMedia(String type, KeyboardMediaProvider.Writer writer) {
        InputConnection connection = getCurrentInputConnection();
        if (connection == null || !supportsType(type)) {
            mediaMessage("Esta aplicación no admite este formato");
            return;
        }
        int generation = editorGeneration;
        mediaExecutor.execute(() -> {
            try {
                Uri uri = KeyboardMediaProvider.save(this, type, writer);
                handler.post(() -> {
                    if (generation != editorGeneration || connection != getCurrentInputConnection()) return;
                    InputContentInfo content = new InputContentInfo(uri,
                            new ClipDescription("Cristal Teclado", new String[]{type}), null);
                    if (!connection.commitContent(content,
                            InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null)) {
                        mediaMessage("La aplicación no aceptó el archivo");
                    }
                });
            } catch (java.io.IOException | RuntimeException unavailable) {
                handler.post(() -> mediaMessage("No se pudo preparar la imagen"));
            }
        });
    }

    private void mediaMessage(String text) {
        android.widget.Toast.makeText(this, text, android.widget.Toast.LENGTH_SHORT).show();
    }

    private final java.util.concurrent.ExecutorService mediaExecutor =
            java.util.concurrent.Executors.newSingleThreadExecutor();

    private void renderMedia() {
        LinearLayout tools = rowOn(surface);
        addKey(tools, textKey("‹ Emojis", "Volver a emojis", 14, false, true,
                () -> { mediaPanel = false; stickerBase = null; render(); }), 2);
        TextView title = Ui.label(this, stickerBase == null ? "Explorar" : "Elige otro emoji",
                15, ink());
        addKey(tools, title, 4);
        if (prefs.on(STICKERS)) {
            LinearLayout combinations = rowOn(surface);
            for (String glyph : new String[]{"😂", "😍", "🥳", "😎", "💜", "🔥"}) {
                EmojiCatalog.Entry entry = catalog().get(glyph);
                if (entry == null) continue;
                EmojiArt view = emojiArt(entry, 32);
                style(view, entry.description, false, entry == stickerBase, () -> {
                    if (stickerBase == null) {
                        stickerBase = entry;
                        render();
                    } else {
                        Bitmap first = catalog().picture(stickerBase);
                        Bitmap second = catalog().picture(entry);
                        if (first == null || second == null) return;
                        sendMedia("image/png", stream -> {
                            Bitmap image = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888);
                            Canvas canvas = new Canvas(image);
                            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
                            canvas.drawBitmap(first, null, new RectF(10, 15, 192, 197), paint);
                            canvas.drawBitmap(second, null, new RectF(106, 103, 243, 240), paint);
                            if (!image.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                                throw new java.io.IOException("No se pudo crear un sticker");
                            }
                        });
                        stickerBase = null;
                        render();
                    }
                });
                addKey(combinations, view, 1);
            }
        }
        if (prefs.on(GIFS)) {
            addBlock(surface, Ui.label(this, "GIFs por categoría", 14, muted()), 26);
            LinearLayout categories = rowOn(surface);
            for (String name : new String[]{"Saludos", "Reacciones", "Celebrar", "Amor"}) {
                addKey(categories, textKey(name, "GIF de " + name, 13, false, true, () -> {
                    String file = name.toLowerCase(java.util.Locale.ROOT);
                    sendMedia("image/gif", stream -> {
                        try (java.io.InputStream input = getAssets().open("gifs/" + file + ".gif")) {
                            KeyboardMediaProvider.copy(input, stream);
                        }
                    });
                }), 1);
            }
        }
    }

    private boolean compact() {
        Configuration configuration = getResources().getConfiguration();
        return configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
                || configuration.screenHeightDp < 420;
    }

    private int rowHeight() {
        int height = prefs.on(ACCESSIBLE) ? Math.max(50, Ui.keyHeight(this)) : Ui.keyHeight(this);
        return compact() ? Math.max(34, height - 2) : height + 8;
    }
    private int dp(int value) { return Ui.dp(this, value); }
    private int ink() { return Ui.dark(this) ? 0xfff8f8fa : 0xff18181b; }
    private int muted() { return Ui.dark(this) ? 0xffe4e4e8 : 0xff414147; }
}
