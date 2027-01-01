package com.cristalteclado.android;

import android.content.SharedPreferences;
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
import android.widget.GridView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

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
                } else if (Ui.KEY_HEIGHT.equals(key) || Ui.SIDE_PUNCTUATION.equals(key)) {
                    closePopup();
                    render();
                }
            };
    private Layer layer = Layer.LETTERS;
    private Shift shift = Shift.LOWER;
    private long lastShiftTap;
    private boolean manualLower;
    private boolean blurAvailable;
    private boolean deleteRepeating;
    private boolean returnToLettersOnSpace;
    private int emojiGroup;
    private EmojiCatalog emojiCatalog;
    private LinearLayout surface;
    private LinearLayout strip;
    private List<String> visibleSuggestions;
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

    @Override public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        UpdateChannel.refreshProfile(this);
        if (!restarting) {
            layer = usesNumericLayout(info) ? Layer.NUMBERS : Layer.LETTERS;
            returnToLettersOnSpace = false;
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
        handler.removeCallbacks(refreshSuggestions);
        surface.removeAllViews();
        letterKeys.clear();
        shiftKey = null;
        strip = null;
        visibleSuggestions = null;
        if (layer == Layer.EMOJI) {
            renderEmojis();
            return;
        }
        if (allowsEmoji()) renderTopStrip();
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        surface.addView(body, new LinearLayout.LayoutParams(-1, -2));
        renderKeys();
        updateSuggestions();
    }

    private void renderKeys() {
        boolean letters = layer == Layer.LETTERS;
        if (letters) {
            letters("qwertyuiop");
            letters("asdfghjklñ");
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
        addKey(row, textKey(letters ? "123" : "ABC", letters ? "Números" : "Letras", 15,
                false, true, () -> setLayer(letters ? Layer.NUMBERS : Layer.LETTERS)), 2.05f);
        boolean sidePunctuation = letters
                && Ui.settings(this).getBoolean(Ui.SIDE_PUNCTUATION, false);
        if (sidePunctuation) {
            addKey(row, textKey(",", "Coma", 20, false, false, () -> insert(",")), 1);
        }
        addKey(row, textKey("espacio", "Espacio", 15, false, false,
                this::insertSpace), sidePunctuation ? 3.65f : 4.65f);
        if (sidePunctuation) {
            addKey(row, textKey(".", "Punto", 20, false, false, () -> insert(".")), 1);
        }
        addKey(row, enterKey(), 2.05f);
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
        if (!accents.isEmpty()) {
            key.setOnLongClickListener(view -> {
                List<String> options = new ArrayList<>();
                for (char alternate : accents.toCharArray()) {
                    options.add(letterLabel(alternate));
                }
                showAlternatives(key, options);
                return true;
            });
        }
        addKey(row, key, 1);
    }

    private TextView characterKey(String value) {
        return textKey(value, value, compact() ? 20 : 23, false, false, () -> {
            if (insert(value) && (layer == Layer.NUMBERS || layer == Layer.SYMBOLS)
                    && !Character.isDigit(value.codePointAt(0))
                    && !usesNumericLayout(getCurrentInputEditorInfo())) {
                returnToLettersOnSpace = true;
            }
        });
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
            default -> textKey("intro", "Intro", 15, !Ui.dark(this), Ui.dark(this), this::enter);
        };
    }

    private void renderTopStrip() {
        LinearLayout toolbar = horizontal();
        View picker = new KeyIcon(this, KeyIcon.Type.EMOJI, ink(), compact() ? 21 : 24);
        bind(picker, "Emojis", () -> setLayer(Layer.EMOJI));
        toolbar.addView(picker, new LinearLayout.LayoutParams(dp(38), -1));
        strip = horizontal();
        toolbar.addView(strip, new LinearLayout.LayoutParams(0, -1, 1));
        addBlock(surface, toolbar, compact() ? 32 : 40);
        if (layer != Layer.LETTERS) {
            String[] shortcuts = Ui.dark(this) ? DARK_EMOJI : LIGHT_EMOJI;
            for (String glyph : shortcuts) {
                EmojiCatalog.Entry entry = catalog().get(glyph);
                if (entry == null) continue;
                EmojiArt emoji = emojiArt(entry, compact() ? 23 : 31);
                bind(emoji, entry.description, () -> insertEmoji(entry));
                strip.addView(emoji, new LinearLayout.LayoutParams(0, -1, 1));
            }
        }
    }

    private EmojiCatalog catalog() {
        if (emojiCatalog == null) emojiCatalog = new EmojiCatalog(this);
        return emojiCatalog;
    }

    private EmojiArt emojiArt(EmojiCatalog.Entry entry, int size) {
        EmojiArt view = new EmojiArt(this, size);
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
        addKey(actions, category, 6);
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
            EmojiArt item = recycled == null ? new EmojiArt(CristalIme.this, compact() ? 26 : 33)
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
                if (entry == null) insert(value);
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

    private void insertSpace() {
        boolean returnToLetters = returnToLettersOnSpace;
        if (insert(" ") && returnToLetters) setLayer(Layer.LETTERS);
    }

    private boolean insert(String value) {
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
        if (accepted) returnToLettersOnSpace = false;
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
        if (!sendDefaultEditorAction(true)) insert("\n");
        refreshTyping();
    }

    private void delete() {
        returnToLettersOnSpace = false;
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
            handler.removeCallbacks(refreshSuggestions);
            handler.postDelayed(refreshSuggestions, 32);
        }
    }

    private String currentPrefix(InputConnection connection) {
        return SpanishWords.prefix(connection.getTextBeforeCursor(80, 0));
    }

    private void updateSuggestions() {
        if (strip == null || layer != Layer.LETTERS) return;
        InputConnection connection = getCurrentInputConnection();
        String prefix = connection != null && suggestionsAllowed()
                ? currentPrefix(connection) : "";
        List<String> values = prefix.isEmpty()
                ? Collections.emptyList() : SpanishWords.suggest(prefix);
        if (values.equals(visibleSuggestions)) return;
        visibleSuggestions = values;
        strip.removeAllViews();
        for (String value : values) {
            TextView suggestion = Ui.label(this, value, 14, ink());
            suggestion.setSingleLine(true);
            suggestion.setEllipsize(TextUtils.TruncateAt.END);
            suggestion.setPadding(dp(3), 0, dp(3), 0);
            suggestion.setBackground(Ui.touchSurface(this,
                    Ui.dark(this) ? 0x486c6c72 : 0x68ffffff,
                    Ui.dark(this) ? 0x997a7a82 : 0xaafafafa, 8, Color.TRANSPARENT));
            bind(suggestion, value, () -> suggest(value));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -1, 1);
            params.setMargins(dp(2), dp(3), dp(2), dp(3));
            strip.addView(suggestion, params);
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
        key.setBackground(keyBackground(primary, control));
        bind(key, name, action);
    }

    private Drawable keyBackground(boolean primary, boolean control) {
        boolean night = Ui.dark(this);
        int base = primary ? 0xff176cce : control
                ? (night ? 0xf0464649 : 0xffa9afbd)
                : (night ? 0xf0666669 : 0xfffcfcfd);
        int pressed = primary ? 0xff1856a4 : night ? 0xff83838a : 0xffd3d7df;
        return Ui.touchSurface(this, base, pressed, 7, Color.TRANSPARENT);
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
        Drawable background = key.getBackground();
        if (background != null) {
            int horizontal = dp(3);
            int vertical = dp(compact() ? 3 : 4);
            key.setBackground(new InsetDrawable(background, horizontal, vertical,
                    horizontal, vertical));
        }
        row.addView(key, new LinearLayout.LayoutParams(0, -1, weight));
    }

    private boolean compact() {
        Configuration configuration = getResources().getConfiguration();
        return configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
                || configuration.screenHeightDp < 420;
    }

    private int rowHeight() {
        int height = Ui.keyHeight(this);
        return compact() ? Math.max(34, height - 2) : height + 8;
    }
    private int dp(int value) { return Ui.dp(this, value); }
    private int ink() { return Ui.dark(this) ? 0xfff8f8fa : 0xff18181b; }
    private int muted() { return Ui.dark(this) ? 0xffe4e4e8 : 0xff414147; }
}
