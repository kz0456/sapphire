package yt.ren.astatine.extension;

import net.minecraft.text.Text;

/**
 * Keeps the formatted lines of a sign, which vanilla splits and formats again for every frame.
 */
public interface SignLines {
	/**
	 * Updates the lines.
	 *
	 * @return False when they are all empty.
	 */
	boolean astatine$update();

	String astatine$drawn(Text line);
}
