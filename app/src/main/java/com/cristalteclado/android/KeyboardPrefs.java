package com.cristalteclado.android;

import android.content.SharedPreferences;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

final class KeyboardPrefs {
    enum Flag {
        NUMBERS(false), PASSWORD_NUMBERS(true), EMOJI_KEY(true), LANGUAGE_KEY(false),
        COMMA(false), PERIOD(false), STRIP(true), ACCESSIBLE(false), DOUBLE_SPACE(false),
        AUTO_SPACE(false), HOLD_NUMBERS(true), HOLD_SYMBOLS(true), FLICK(true), SOUND(true),
        VIBRATE(false), POPUP(true), CORRECT(true), SPELLING(true), GRAMMAR(true), CAPS(false), COMPOSE(true), FILTER(true),
        WORDS(true), NEXT_WORD(true), CONTACTS(false), REPLIES(true), GLIDE(true), TRAIL(true),
        GLIDE_DELETE(true), GLIDE_CURSOR(true), VOICE(true), BLUETOOTH(true), CLIPBOARD(true),
        CLIP_DETAILS(true), SCREENSHOTS(true), QUICK_EMOJI(false), SYMBOL_EMOJI(false),
        GIFS(true), SUGGEST_EMOJI(true), STICKERS(true);

        final boolean initial;
        Flag(boolean initial) { this.initial = initial; }
    }

    enum Value {
        ACCENT(0), FONT(0), FONT_SIZE(0), EMOJI_SIZE(1), HAND(0), FLICK_SENSITIVITY(1),
        VOLUME(10), VIBRATION(0), HOLD_MS(200);

        final int initial;
        Value(int initial) { this.initial = initial; }
    }

    enum Language {
        EN("English (US)", "en-US"), ES("Español (EE. UU.)", "es-US");
        final String label;
        final String tag;
        Language(String label, String tag) { this.label = label; this.tag = tag; }
    }

    private final SharedPreferences preferences;
    KeyboardPrefs(android.content.Context context) { preferences = Ui.settings(context); }

    boolean on(Flag flag) {
        boolean initial = flag == Flag.COMMA || flag == Flag.PERIOD
                ? preferences.getBoolean(Ui.SIDE_PUNCTUATION, false) : flag.initial;
        return preferences.getBoolean(flag.name(), initial);
    }
    void set(Flag flag, boolean on) { preferences.edit().putBoolean(flag.name(), on).apply(); }
    int get(Value setting) { return preferences.getInt(setting.name(), setting.initial); }
    void set(Value setting, int value) { preferences.edit().putInt(setting.name(), value).apply(); }

    List<Language> languages() {
        int mask = preferences.getInt("languages", 3);
        if ((mask & 3) == 3) return java.util.Arrays.asList(Language.EN, Language.ES);
        return java.util.Collections.singletonList((mask & 1) != 0 ? Language.EN : Language.ES);
    }

    void enable(Language language, boolean enabled) {
        int mask = 0;
        for (Language current : languages()) {
            if (current != language) mask |= 1 << current.ordinal();
        }
        if (enabled) mask |= 1 << language.ordinal();
        if (mask != 0) preferences.edit().putInt("languages", mask).apply();
    }

    Language language() {
        Language wanted = preferences.getInt("active_language", 1) == 0
                ? Language.EN : Language.ES;
        List<Language> enabled = languages();
        return enabled.contains(wanted) ? wanted : enabled.get(0);
    }

    void select(Language language) {
        if (languages().contains(language)) {
            preferences.edit().putInt("active_language", language.ordinal()).apply();
        }
    }

    private String replyKey(Language language, int index) {
        return "reply_" + language.name() + "_" + index;
    }

    List<String> replies(Language language, boolean defaultsOnly) {
        String[] result = language == Language.ES ? new String[]{"Sí", "Gracias", "De acuerdo"}
                : new String[]{"Yes", "Thanks", "Sounds good"};
        if (!defaultsOnly) {
            for (int i = 0; i < result.length; i++) {
                result[i] = preferences.getString(replyKey(language, i), result[i]);
            }
        }
        return java.util.Arrays.asList(result);
    }

    void saveReply(Language language, int index, String value) {
        String key = replyKey(language, index);
        if (value.isEmpty()) preferences.edit().remove(key).apply();
        else preferences.edit().putString(key, value).apply();
    }

    Set<String> dictionary(Language language) {
        return new LinkedHashSet<>(preferences.getStringSet("dictionary_" + language.name(),
                java.util.Collections.emptySet()));
    }

    void saveWord(Language language, String word, boolean add) {
        Set<String> words = dictionary(language);
        if (add) words.add(word); else words.remove(word);
        preferences.edit().putStringSet("dictionary_" + language.name(), words).apply();
    }
}
