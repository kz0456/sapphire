package yt.ren.astatine.mixin.geometry;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import net.minecraft.client.render.vertex.BufferBuilder;
import net.minecraft.client.render.vertex.DefaultVertexFormat;
import net.minecraft.client.render.vertex.VertexFormat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import yt.ren.astatine.compat.PositionTexSink;

/**
 * Implements {@link PositionTexSink} on the vertex buffer.
 */
@Mixin(BufferBuilder.class)
public abstract class BufferBuilderPositionTexMixin implements PositionTexSink {
	@Shadow private ByteBuffer byteBuffer;
	@Shadow private int vertexCount;
	@Shadow private int elementIndex;
	@Shadow private double offsetX;
	@Shadow private double offsetY;
	@Shadow private double offsetZ;
	@Shadow private VertexFormat format;

	@Shadow
	public abstract void nextVertex();

	@Override
	public boolean astatine$positionTexReady() {
		// POSITION_TEX: three floats at 0, two floats at 12, 20 bytes a vertex
		return this.elementIndex == 0 && this.format == DefaultVertexFormat.POSITION_TEX && this.format.getVertexSize() == 20
			&& this.byteBuffer.order() == ByteOrder.LITTLE_ENDIAN;
	}

	@Override
	public void astatine$positionTex(float x, float y, float z, float u, float v) {
		ByteBuffer buffer = this.byteBuffer;
		int at = this.vertexCount * 20;
		// the same conversions as vertex(double, double, double) and texture(double, double)
		buffer.putFloat(at, (float) ((double) x + this.offsetX));
		buffer.putFloat(at + 4, (float) ((double) y + this.offsetY));
		buffer.putFloat(at + 8, (float) ((double) z + this.offsetZ));
		buffer.putFloat(at + 12, (float) (double) u);
		buffer.putFloat(at + 16, (float) (double) v);
		this.nextVertex();
	}
}
