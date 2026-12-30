package dev.customcolors.cit;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The right side of an {@code nbt.*} line.
 *
 * <p>This is plain text or starts with {@code pattern:}, {@code ipattern:}, {@code regex:}, {@code iregex:} or
 * {@code exists:}, with an optional {@code !} in front.
 */
public final class CitValue {
    private static final int EXACT = 0, WILDCARD = 1, REGEX = 2, EXISTS = 3;

    private final boolean not;
    private final boolean ignoreCase;
    private final int kind;
    private final String text;
    private final Pattern regex;

    private CitValue(boolean not, boolean ignoreCase, int kind, String text) {
        this.not = not;
        this.ignoreCase = ignoreCase;
        this.kind = kind;
        this.text = ignoreCase && kind == WILDCARD ? text.toLowerCase(Locale.ROOT) : text;
        this.regex = kind == REGEX ? Pattern.compile(text, ignoreCase ? Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE : 0) : null;
    }

    public static CitValue parse(String value) {
        boolean not = value.startsWith("!");
        String v = not ? value.substring(1) : value;
        if (v.startsWith("pattern:")) return new CitValue(not, false, WILDCARD, v.substring(8));
        if (v.startsWith("ipattern:")) return new CitValue(not, true, WILDCARD, v.substring(9));
        if (v.startsWith("regex:")) return new CitValue(not, false, REGEX, v.substring(6));
        if (v.startsWith("iregex:")) return new CitValue(not, true, REGEX, v.substring(7));
        if (v.startsWith("exists:")) return new CitValue(not == "true".equals(v.substring(7).trim()), false, EXISTS, "");
        return new CitValue(not, false, EXACT, v.trim());
    }

    /**
     * Whether any of the values match, or none of them with {@code !}.
     */
    public boolean matches(List<String> values) {
        if (kind == EXISTS) {
            return values.isEmpty() == not;
        }
        for (int i = 0; i < values.size(); i++) {
            if (fits(values.get(i))) {
                return !not;
            }
        }
        return not;
    }

    private boolean fits(String value) {
        if (kind == WILDCARD) return wildcard(text, ignoreCase ? value.toLowerCase(Locale.ROOT) : value);
        if (kind == REGEX) return regex.matcher(value).matches();
        return text.equals(value) || text.equals(value.trim());
    }

    /**
     * Whether a value matches a pattern, where {@code *} is any number of characters and {@code ?} is exactly one.
     */
    static boolean wildcard(String pattern, String value) {
        int p = 0;
        int v = 0;
        int star = -1;
        int mark = 0;
        while (v < value.length()) {
            if (p < pattern.length() && pattern.charAt(p) == '*') {
                star = p++;
                mark = v;
            } else if (p < pattern.length() && (pattern.charAt(p) == '?' || pattern.charAt(p) == value.charAt(v))) {
                p++;
                v++;
            } else if (star >= 0) {
                p = star + 1;
                v = ++mark;
            } else {
                return false;
            }
        }
        while (p < pattern.length() && pattern.charAt(p) == '*') {
            p++;
        }
        return p == pattern.length();
    }
}
