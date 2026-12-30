package dev.customcolors.core;

/**
 * Reads the hex colors used in property files of packs.
 */
public final class Hex {
    private Hex() {
    }

    /**
     * Returns the RGB value of one to six hex digits such as "FF8800" with an optional '#', or -1 if the text is
     * missing or not valid.
     */
    public static int rgb(String text) {
        if (text == null) {
            return -1;
        }
        String s = text.trim();
        if (s.startsWith("#")) {
            s = s.substring(1);
        }
        if (s.isEmpty() || s.length() > 6) {
            return -1;
        }
        int value = 0;
        for (int i = 0; i < s.length(); i++) {
            int digit = Character.digit(s.charAt(i), 16);
            if (digit < 0) {
                return -1;
            }
            value = (value << 4) | digit;
        }
        return value;
    }
}
