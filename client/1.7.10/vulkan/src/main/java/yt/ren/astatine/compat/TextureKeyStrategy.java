package yt.ren.astatine.compat;

import it.unimi.dsi.fastutil.Hash;
import java.util.Objects;
import net.minecraft.client.resource.Identifier;

/**
 * Compares the keys of textures without allocating a callback on every bind.
 *
 * <p>A preloaded texture and its renderer usually have distinct, equivalent identifiers. Custom identifiers keep their own
 * equality rules.
 */
public enum TextureKeyStrategy implements Hash.Strategy<Object> {
	INSTANCE;

	@Override
	public int hashCode(Object key) {
		return Objects.hashCode(key);
	}

	@Override
	public boolean equals(Object a, Object b) {
		if (a == b) return true;
		if (a == null || b == null) return false;
		if (a.getClass() != Identifier.class || b.getClass() != Identifier.class) return a.equals(b);
		Identifier left = (Identifier) a, right = (Identifier) b;
		return left.getNamespace().equals(right.getNamespace()) && left.getPath().equals(right.getPath());
	}
}
