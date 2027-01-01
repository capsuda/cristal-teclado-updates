package com.cristalteclado.android;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static com.cristalteclado.android.KeyboardPrefs.Flag.*;

final class Predictions {
    private static final String[] ENGLISH = ("hello hi hey thanks thank good morning night yes no okay "
            + "sure please welcome sorry great nice how are you doing today tomorrow yesterday the "
            + "this these those that there here their them they we have had has can could should "
            + "would will want need love like know think see look work working worked time times "
            + "day days happy friend friends family message messages text call phone number house "
            + "home school play game games weather wait come going go done ready new old first last "
            + "next now later soon again and or but because when while which what why where who with "
            + "from about after before at for of on in by is it its an a am as to be was were not "
            + "some any more much many take make made say said tell told get got give gave find found "
            + "something everything anything nothing problem answer question people person want wanted "
            + "meeting meet lunch dinner breakfast birthday congratulations best better fine feel just "
            + "really very also back forward book read write typing keyboard android send sent help "
            + "busy free available check let talk speak see seen use using learn try test testing "
            + "internet photo photos beautiful amazing perfect sounds remember forget day place "
            + "around away movie music travel trip plan plans money food water coffee team "
            + "office address email schedule between together different understand right left open "
            + "close mobile example there these into your our my me her him his hers mine yours").split(" ");
    private static final Set<String> OFFENSIVE = new LinkedHashSet<>(Arrays.asList(
            "puta", "puto", "mierda", "joder", "coño", "fuck", "fucking", "shit", "bitch", "asshole"));
    private final KeyboardPrefs prefs;

    Predictions(KeyboardPrefs prefs) { this.prefs = prefs; }

    boolean spanish() { return prefs.language() == KeyboardPrefs.Language.ES; }

    private Set<String> words() {
        Set<String> words = prefs.dictionary(prefs.language());
        words.addAll(Arrays.asList(spanish() ? SpanishWords.words() : ENGLISH));
        if (!prefs.on(FILTER)) words.addAll(OFFENSIVE);
        return words;
    }

    List<String> complete(String prefix, boolean includeWords) {
        List<String> values = new ArrayList<>();
        String key = SpanishWords.normalize(prefix);
        if (key.isEmpty() || !includeWords) return values;
        for (String word : words()) {
            if (allowed(word) && !word.equalsIgnoreCase(prefix)
                    && SpanishWords.normalize(word).startsWith(key)) {
                values.add(matchCase(word, prefix));
                if (values.size() == 3) break;
            }
        }
        return values;
    }

    List<String> next(String last) {
        String key = SpanishWords.normalize(last);
        if (spanish()) {
            return switch (key) {
                case "buenos" -> Arrays.asList("días");
                case "muchas" -> Arrays.asList("gracias");
                case "por" -> Arrays.asList("favor", "eso", "aquí");
                case "como", "hola" -> Arrays.asList("estás", "va");
                case "que" -> Arrays.asList("sí", "no", "tal");
                case "te" -> Arrays.asList("quiero", "escribo", "veo");
                default -> Arrays.asList("que", "y", "también");
            };
        }
        return switch (key) {
            case "thank" -> Arrays.asList("you");
            case "good" -> Arrays.asList("morning", "night", "luck");
            case "how" -> Arrays.asList("are", "was", "about");
            case "see" -> Arrays.asList("you");
            case "i" -> Arrays.asList("am", "can", "will");
            default -> Arrays.asList("the", "and", "you");
        };
    }

    String phrase(String last) {
        String key = SpanishWords.normalize(last);
        return spanish() ? switch (key) {
            case "hola" -> "¿cómo estás?";
            case "muchas" -> "gracias por todo";
            case "hasta" -> "luego, cuídate";
            default -> "";
        } : switch (key) {
            case "hello", "hi" -> "how are you?";
            case "thanks" -> "for your help";
            case "see" -> "you later";
            default -> "";
        };
    }

    List<String> replies() {
        return spanish() ? Arrays.asList("Sí", "Gracias", "De acuerdo")
                : Arrays.asList("Yes", "Thanks", "Sounds good");
    }

    boolean allowed(String word) {
        return !prefs.on(FILTER) || !OFFENSIVE.contains(SpanishWords.normalize(word));
    }

    String correction(String input) {
        if (input.length() < 3 || input.length() > 30) return input;
        Set<String> words = words();
        String normalized = SpanishWords.normalize(input);
        String replacement = null;
        String accented = null;
        for (String candidate : words) {
            if (candidate.equalsIgnoreCase(input)) return input;
            if (!allowed(candidate)) continue;
            String plain = SpanishWords.normalize(candidate);
            if (plain.equals(normalized)) {
                if (accented == null) accented = candidate;
                continue;
            }
            if (!near(normalized, plain)) continue;
            if (replacement != null) replacement = "";
            else replacement = candidate;
        }
        if (accented != null) return matchCase(accented, input);
        return replacement == null || replacement.isEmpty() ? input : matchCase(replacement, input);
    }

    private boolean near(String first, String second) {
        if (first.length() != second.length()) return false;
        int mismatch = 0;
        int index = -1;
        for (int i = 0; i < first.length(); i++) {
            if (first.charAt(i) != second.charAt(i)) {
                if (++mismatch > 2) return false;
                if (index < 0) index = i;
            }
        }
        if (mismatch == 1) {
            String[] rows = {"qwertyuiop", "asdfghjklñ", "zxcvbnm"};
            for (String row : rows) {
                int left = row.indexOf(first.charAt(index));
                int right = row.indexOf(second.charAt(index));
                if (left >= 0 && right >= 0 && Math.abs(left - right) == 1) return true;
            }
            return false;
        }
        return mismatch == 2 && index + 1 < first.length()
                && first.charAt(index) == second.charAt(index + 1)
                && first.charAt(index + 1) == second.charAt(index);
    }

    String glide(String path) {
        String best = "";
        int limit = Math.max(2, path.length() / 2);
        for (String candidate : words()) {
            if (!allowed(candidate)) continue;
            String plain = SpanishWords.normalize(candidate).replaceAll("(.)\\1+", "$1");
            if (plain.length() < 2 || path.charAt(0) != plain.charAt(0)
                    || path.charAt(path.length() - 1) != plain.charAt(plain.length() - 1)) continue;
            int cursor = 0;
            for (int i = 0; i < path.length() && cursor < plain.length(); i++) {
                if (path.charAt(i) == plain.charAt(cursor)) cursor++;
            }
            int score = path.length() - plain.length();
            if (cursor == plain.length() && score <= limit) {
                best = candidate;
                limit = score - 1;
            }
        }
        return best;
    }

    private String matchCase(String word, String input) {
        if (input.length() > 1 && input.equals(input.toUpperCase(Locale.ROOT))) {
            return word.toUpperCase(Locale.ROOT);
        }
        return Character.isUpperCase(input.codePointAt(0)) && !word.isEmpty()
                ? word.substring(0, 1).toUpperCase(Locale.ROOT) + word.substring(1) : word;
    }
}
