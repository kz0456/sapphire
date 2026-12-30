package dev.customcolors.core;

/**
 * Knows which character is in which cell of vanilla's 16x16 font sheet.
 */
public final class GlyphTable {
    private static final String LOW =
        "ÀÁÂÈÊËÍÓÔÕÚßãõğİ"
        + "ıŒœŞşŴŵžȇ";
    private static final String HIGH =
        "ÇüéâäàåçêëèïîìÄÅ"
        + "ÉæÆôöòûùÿÖÜø£Ø×ƒ"
        + "áíóúñÑªº¿®¬½¼¡«»"
        + "░▒▓│┤╡╢╖╕╣║╗╝╜╛┐"
        + "└┴┬├─┼╞╟╚╔╩╦╠═╬╧"
        + "╨╤╥╙╘╒╓╫╪┘┌█▄▌▐▀"
        + "αβΓπΣσμτΦΘΩδ∞∅∈∩"
        + "≡±≥≤⌠⌡÷≈°∙·√ⁿ²■\u0000";

    private static final char[] CELLS = new char[256];
    private static final short[] CELL_OF = new short[65536];

    static {
        for (int i = 0; i < LOW.length(); i++) {
            CELLS[i] = LOW.charAt(i);
        }
        for (int i = 32; i < 127; i++) {
            CELLS[i] = (char) i;
        }
        for (int i = 0; i < HIGH.length() && 128 + i < 256; i++) {
            CELLS[128 + i] = HIGH.charAt(i);
        }
        java.util.Arrays.fill(CELL_OF, (short) -1);
        for (int i = 0; i < 256; i++) {
            char c = CELLS[i];
            if (c != 0 && CELL_OF[c] < 0) {
                CELL_OF[c] = (short) i;
            }
        }
    }

    private GlyphTable() {
    }

    /**
     * Returns the cell of a character from 0 to 255, or -1 if the sheet has none for it.
     */
    public static int cellOf(char c) {
        return CELL_OF[c];
    }

    public static char charAt(int cell) {
        return CELLS[cell & 255];
    }

    /**
     * Returns the length of the upper half of the table, which is 128 if it is complete.
     *
     * <p>Used by the plain Java check.
     */
    public static int highCount() {
        return HIGH.length();
    }
}
