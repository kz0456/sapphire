package dev.customcolors.cit;

/**
 * Whole numbers and ranges as packs write them, such as {@code 1 5 10-20 100-}.
 */
public final class CitRanges {
    private final int[] from;
    private final int[] to;

    private CitRanges(int[] from, int[] to) {
        this.from = from;
        this.to = to;
    }

    /**
     * Parse a list of ranges.
     *
     * <p>Returns null for null and throws an {@link IllegalArgumentException} if the text is not valid.
     */
    public static CitRanges parse(String text) {
        if (text == null) {
            return null;
        }
        String[] parts = text.trim().split("[\\s,]+");
        int[] from = new int[parts.length];
        int[] to = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            String part = parts[i];
            int dash = part.indexOf('-', 1);
            from[i] = number(dash < 0 ? part : part.substring(0, dash), text);
            to[i] = dash < 0 ? from[i] : dash == part.length() - 1 ? Integer.MAX_VALUE : number(part.substring(dash + 1), text);
        }
        return new CitRanges(from, to);
    }

    private static int number(String part, String text) {
        try {
            return Integer.parseInt(part);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("not a number or range: " + text);
        }
    }

    public boolean has(int value) {
        for (int i = 0; i < from.length; i++) {
            if (value >= from[i] && value <= to[i]) {
                return true;
            }
        }
        return false;
    }
}
