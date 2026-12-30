package yt.ren.astatine.terrain;

/**
 * Gives connected textures a slot for the rules of a face without a map lookup.
 *
 * <p>Added by mixin to every Block, which holds a CtmBlockRules, and every sprite of the block atlas, which holds a
 * CtmTextureRules. Null when there are no rules.
 */
public interface CtmSlot {
	Object astatine$ctm();

	void astatine$setCtm(Object value);
}
