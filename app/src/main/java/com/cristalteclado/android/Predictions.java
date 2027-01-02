package com.cristalteclado.android;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.LinkedHashMap;
import java.util.Map;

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
    private final boolean spanish;
    private final boolean filter;
    private final Map<String, String> index = new LinkedHashMap<>();
    private final Map<String, String> paths = new LinkedHashMap<>();
    private final java.util.HashSet<String> exact = new java.util.HashSet<>();

    Predictions(boolean spanish, boolean filter, Set<String> personal) {
        this.spanish = spanish;
        this.filter = filter;
        Set<String> words = new LinkedHashSet<>(personal);
        words.addAll(Arrays.asList(spanish ? SpanishWords.words() : ENGLISH));
        if (!filter) words.addAll(OFFENSIVE);
        for (String word : words) {
            if (word.isEmpty() || !allowed(word) || !exact.add(word.toLowerCase(Locale.ROOT))) continue;
            String key = SpanishWords.normalize(word);
            index.put(word, key);
            paths.put(word, key.replaceAll("(.)\\1+", "$1"));
        }
    }

    boolean spanish() { return spanish; }

    List<String> complete(String prefix, boolean includeWords, boolean spelling) {
        List<String> values = new ArrayList<>(3);
        if (prefix.isEmpty() || !includeWords && !spelling) return values;
        String key = SpanishWords.normalize(prefix);
        if (key.isEmpty()) return values;
        String fixed = spelling ? correction(prefix) : prefix;
        if (!fixed.equals(prefix)) values.add(fixed);
        if (!includeWords) return values;
        for (String word : index.keySet()) {
            if (word.equalsIgnoreCase(prefix) || !index.get(word).startsWith(key)) continue;
            String label = matchCase(word, prefix);
            if (!values.contains(label)) values.add(label);
            if (values.size() == 3) break;
        }
        return values;
    }

    // Offer a local correction for the last word only. Never apply these on space.
    String agreement(CharSequence before, String prefix) {
        if (before == null || prefix.isEmpty()) return "";
        int separator = before.length() - prefix.length() - 1;
        if (separator <= 0 || before.charAt(separator) != ' ') return "";
        String previous = SpanishWords.prefix(before.subSequence(0, separator));
        String pair = (previous + " " + prefix).toLowerCase(Locale.ROOT);
        String suggestion = spanish ? switch (pair) {
            case "yo es", "yo somos" -> "soy";
            case "yo esta", "yo está", "yo estas", "yo estás" -> "estoy";
            case "tú es", "tú soy" -> "eres";
            case "tú está", "tú esta" -> "estás";
            case "ella esta", "él esta", "usted esta" -> "está";
            case "nosotros es", "nosotros soy", "nosotras es" -> "somos";
            case "nosotros está", "nosotras está" -> "estamos";
            case "ellos es", "ellas es", "ustedes es" -> "son";
            case "ellos esta", "ellas esta", "ustedes esta" -> "están";
            case "buenos día", "buenos dia" -> "días";
            case "buenas noche" -> "noches";
            case "buenas tarde" -> "tardes";
            case "muchas gracia" -> "gracias";
            default -> "";
        } : switch (pair) {
            case "i is", "i are" -> "am";
            case "she are", "he are", "it are" -> "is";
            case "we is", "they is", "you is" -> "are";
            case "she have", "he have", "it have" -> "has";
            case "they has", "we has", "you has", "i has" -> "have";
            case "he do", "she do", "it do" -> "does";
            default -> "";
        };
        return suggestion.isEmpty() ? "" : matchCase(suggestion, prefix);
    }

    static String emoji(String word) {
        return switch (SpanishWords.normalize(word)) {
            case "hola", "hello", "adios", "bye" -> "👋";
            case "amor", "love", "corazon", "heart" -> "❤️";
            case "gracias", "thanks", "please" -> "🙏";
            case "cumpleaños", "birthday" -> "🎂";
            case "feliz", "happy", "sonrisa", "smile" -> "😊";
            case "risa", "jaja", "jajaja", "haha", "lol" -> "😂";
            case "fuego", "fire" -> "🔥";
            case "fiesta", "party", "felicidades", "congratulations" -> "🎉";
            case "cafe", "coffee" -> "☕";
            case "perro", "dog" -> "🐶";
            case "gato", "cat" -> "🐱";
            case "sol", "sun" -> "☀️";
            case "luna", "moon" -> "🌙";
            case "pizza" -> "🍕";
            case "futbol", "soccer" -> "⚽";
            case "avion", "plane" -> "✈️";
            case "triste", "sad" -> "😢";
            case "beso", "besos", "kiss" -> "😘";
            default -> "";
        };
    }

    List<String> next(String last) {
        String key = SpanishWords.normalize(last);
        if (spanish()) {
            return switch (key) {
                case "buenas" -> Arrays.asList("tardes", "noches", "noticias");
                case "nos" -> Arrays.asList("vemos", "hablamos", "vamos");
                case "hasta" -> Arrays.asList("mañana", "luego", "pronto");
                case "feliz" -> Arrays.asList("cumpleaños", "día", "año");
                case "me" -> Arrays.asList("gusta", "puedes", "voy");
                case "estoy" -> Arrays.asList("bien", "en", "llegando");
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
            case "happy" -> Arrays.asList("birthday", "holidays", "new");
            case "you" -> Arrays.asList("are", "can", "have");
            case "on" -> Arrays.asList("my", "the", "your");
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

    boolean allowed(String word) {
        return !filter || !OFFENSIVE.contains(SpanishWords.normalize(word));
    }

    String correction(String input) {
        if (input.length() < 3 || input.length() > 30) return input;
        if (exact.contains(input.toLowerCase(Locale.ROOT))) return input;
        // Preserve identifiers, uppercase abbreviations and mixed-case names.
        String tail = input.substring(1);
        if (!tail.equals(tail.toLowerCase(Locale.ROOT))) return input;
        String normalized = SpanishWords.normalize(input);
        String replacement = null;
        String accented = null;
        for (String candidate : index.keySet()) {
            String plain = index.get(candidate);
            if (plain.equals(normalized)) {
                if (accented == null) accented = candidate;
                continue;
            }
            if (normalized.length() < 4 || !near(normalized, plain)) continue;
            if (replacement != null) replacement = "";
            else replacement = candidate;
        }
        if (accented != null) return matchCase(accented, input);
        return replacement == null || replacement.isEmpty() ? input : matchCase(replacement, input);
    }

    private boolean near(String first, String second) {
        if (first.length() != second.length()) {
            // Only collapse an accidental repeated key, never guess a missing letter.
            if (first.length() < 5 || first.length() != second.length() + 1) return false;
            for (int i = 1; i < first.length(); i++) {
                if (first.charAt(i) == first.charAt(i - 1)
                        && first.regionMatches(0, second, 0, i)
                        && first.regionMatches(i + 1, second, i, second.length() - i)) return true;
            }
            return false;
        }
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
        if (path.length() < 2) return best;
        for (String candidate : paths.keySet()) {
            String plain = paths.get(candidate);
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
