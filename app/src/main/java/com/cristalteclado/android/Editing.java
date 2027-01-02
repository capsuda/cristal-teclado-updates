package com.cristalteclado.android;

final class Editing {
    static boolean boundary(CharSequence after) {
        if (after == null) return false;
        if (after.length() == 0) return true;
        int cp = Character.codePointAt(after, 0);
        return !Character.isLetterOrDigit(cp) && Character.getType(cp) != Character.NON_SPACING_MARK
                && "_@’'".indexOf(cp) < 0;
    }

    static boolean plainWord(CharSequence before, String word) {
        if (before == null || word.isEmpty()) return false;
        int start = before.length() - word.length();
        if (start == 0) return before.length() < 80;
        if (start < 0) return false;
        int cp = Character.codePointBefore(before, start);
        return Character.isWhitespace(cp) || "¿¡(“«[{\"".indexOf(cp) >= 0;
    }

    static String suffix(CharSequence after) {
        return after != null && after.length() == 0 ? " " : "";
    }

    // Older Android ICU versions split emoji modifiers and family sequences.
    // Extend only recognized emoji runs, leaving other scripts to ICU.
    static int emojiStart(CharSequence text, int start) {
        int end = text.length();
        if (end == 0) return 0;
        int cp = Character.codePointBefore(text, end);
        if (cp >= 0x1f1e6 && cp <= 0x1f1ff) {
            int flags = 0;
            while (end > 0) {
                cp = Character.codePointBefore(text, end);
                if (cp < 0x1f1e6 || cp > 0x1f1ff) break;
                flags++;
                end -= 2;
            }
            return text.length() - (flags % 2 == 0 ? 4 : 2);
        }
        while (end > 0) {
            cp = Character.codePointBefore(text, end);
            end -= Character.charCount(cp);
            if (cp == 0xfe0f || cp >= 0x1f3fb && cp <= 0x1f3ff
                    || cp >= 0xe0020 && cp <= 0xe007f) continue;
            if (!(cp >= 0x1f000 && cp <= 0x1faff || cp >= 0x2600 && cp <= 0x27bf)) break;
            start = Math.min(start, end);
            if (end == 0 || text.charAt(end - 1) != 0x200d) break;
            end--;
        }
        return start;
    }

    private Editing() {}
}
