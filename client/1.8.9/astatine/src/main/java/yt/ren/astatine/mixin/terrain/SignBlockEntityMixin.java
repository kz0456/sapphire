package yt.ren.astatine.mixin.terrain;

import java.util.List;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.SignBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.TextRenderUtils;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import yt.ren.astatine.extension.LidBaked;
import yt.ren.astatine.extension.SignLines;

@Mixin(SignBlockEntity.class)
public abstract class SignBlockEntityMixin extends BlockEntity implements LidBaked, SignLines {
	@Shadow @Final public Text[] lines;

	@Unique private volatile boolean astatine$boardBaked;
	@Unique private final Text[] astatine$sources = new Text[4];
	@Unique private final String[] astatine$drawn = new String[4];
	@Unique private boolean astatine$hasText;
	@Unique private long astatine$updated = Long.MIN_VALUE;

	@Override
	public void astatine$built(boolean baked) {
		this.astatine$boardBaked = baked;
	}

	@Override
	public boolean astatine$baked() {
		return this.astatine$boardBaked;
	}

	/**
	 * Updates the lines when they changed, as a new line is a new object.
	 *
	 * <p>They are also read again once a second, for another font.
	 */
	@Override
	public boolean astatine$update() {
		long age = this.world.getTime() - this.astatine$updated;
		boolean same = age >= 0 && age < 20;
		for (int i = 0; same && i < 4; i++) same = this.lines[i] == this.astatine$sources[i];
		if (same) return this.astatine$hasText;
		this.astatine$updated = this.world.getTime();
		this.astatine$hasText = false;
		for (int i = 0; i < 4; i++) {
			Text line = this.astatine$sources[i] = this.lines[i];
			if (line == null) continue;
			List<Text> parts = TextRenderUtils.wrapText(line, 90, Minecraft.getInstance().textRenderer, false, true);
			this.astatine$drawn[i] = parts.isEmpty() ? "" : parts.get(0).getFormattedString();
			this.astatine$hasText |= !line.getString().isEmpty();
		}
		return this.astatine$hasText;
	}

	@Override
	public String astatine$drawn(Text line) {
		for (int i = 0; i < 4; i++) if (this.astatine$sources[i] == line) return this.astatine$drawn[i];
		return "";
	}
}
