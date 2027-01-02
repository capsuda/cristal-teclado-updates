package com.cristalteclado.android;

import java.util.*;

public final class KeyboardTest {
    private static int checks;
    private static void equal(Object expected, Object actual) {
        checks++;
        if (!Objects.equals(expected, actual))
            throw new AssertionError("Expected " + expected + ", got " + actual);
    }

    public static void main(String[] args) {
        Predictions es = new Predictions(true, true, Set.of("Cristal", "hola", "mierda"));
        Predictions en = new Predictions(false, true, Set.of());
        equal("niño", SpanishWords.normalize("NIN\u0303O"));
        equal("año", SpanishWords.normalize("AÑO"));
        equal("ano", SpanishWords.normalize("ano"));
        equal("día", SpanishWords.prefix("¡Buen día"));
        equal("di\u0301a", SpanishWords.prefix("¡Buen di\u0301a"));
        equal("", SpanishWords.prefix(null));
        equal("", SpanishWords.prefix("hola👩🏽‍💻"));
        equal("hola", es.correction("hloa"));
        equal("Hola", es.correction("Holla"));
        equal("teléfono", es.correction("telefono"));
        equal("Días", es.correction("Dias"));
        equal("el", es.correction("el"));
        equal("como", es.correction("como"));
        equal("hOla", es.correction("hOla"));
        equal("HLOA", es.correction("HLOA"));
        equal("hello", en.correction("hlelo"));
        equal("hello", en.correction("helllo"));
        equal("hello", en.glide("helo"));
        equal("hola", es.glide("hola"));
        equal("", es.glide(""));
        equal("Cristal", es.complete("cri", true, true).get(0));
        equal("TELÉFONO", es.complete("TELE", true, true).get(0));
        equal("hola", es.complete("hloa", true, true).get(0));
        equal(List.of("miércoles"), es.complete("mier", true, true));
        equal(true, es.complete("ho", false, false).isEmpty());
        equal("noches", es.agreement("¡Buenas noche", "noche"));
        equal("are", en.agreement("They is", "is"));
        equal("", en.agreement("They. is", "is"));
        equal("", es.agreement("Buenas noches", "noches"));
        equal(List.of("hola"), es.complete("hloa", false, true));
        equal(List.of(), es.complete("hloa", true, false));
        equal("mañana", es.next("hasta").get(0));
        equal("birthday", en.next("happy").get(0));
        equal("❤️", Predictions.emoji("Corazón"));
        equal("☕", Predictions.emoji("Coffee"));
        equal("", Predictions.emoji("abc"));
        equal("how are you?", en.phrase("hello"));
        equal("¿cómo estás?", es.phrase("Hola"));
        for (String before : List.of("a@hola", "123hola", "#hola", "/hola", "www.hola", "_hola"))
            equal(false, Editing.plainWord(before, "hola"));
        for (String before : List.of("hola", "¿hola", "¡hola", "x hola", "(hola"))
            equal(true, Editing.plainWord(before, "hola"));
        for (String after : List.of("s", "9", "_", "’", "@", "\u0301")) equal(false, Editing.boundary(after));
        equal(false, Editing.boundary(null));
        equal(true, Editing.boundary(" "));
        equal(true, Editing.boundary(""));
        equal(" ", Editing.suffix(""));
        equal("", Editing.suffix("."));
        equal("", Editing.suffix(" "));
        for (String word : SpanishWords.words()) {
            equal(word, es.correction(word));
            for (int end = 1; end <= word.length(); end++) {
                String prefix = word.substring(0, end);
                List<String> result = es.complete(prefix, true, true);
                equal(true, result.size() <= 3);
                equal(result.size(), new HashSet<>(result).size());
                equal(false, result.contains(prefix));
            }
        }
        System.out.println(checks + " checks passed");
    }
}
