package dev.hcfopt.mixin;

import dev.hcfopt.ParticleVertices;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.VertexFormat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Writes whole particle vertices in one call (see {@link ParticleVertices}).
 */
@Mixin(WorldRenderer.class)
abstract class WorldRendererParticleMixin implements ParticleVertices.Sink {
    @Shadow private ByteBuffer byteBuffer;
    @Shadow private int vertexCount;
    @Shadow private int vertexFormatIndex;
    @Shadow private boolean noColor;
    @Shadow private double xOffset;
    @Shadow private double yOffset;
    @Shadow private double zOffset;
    @Shadow private VertexFormat vertexFormat;

    @Shadow
    public abstract void endVertex();

    @Override
    public boolean hcfopt$particleReady() {
        // the color call does nothing after noColor(), so that case is left to vanilla
        return vertexFormatIndex == 0 && !noColor && ParticleVertices.plain(vertexFormat) && byteBuffer.order() == ByteOrder.LITTLE_ENDIAN;
    }

    @Override
    public void hcfopt$particleVertex(double x, double y, double z, double u, double v, int color, int light) {
        ByteBuffer buffer = byteBuffer;
        int at = vertexCount * 28;
        buffer.putFloat(at, (float) (x + xOffset));
        buffer.putFloat(at + 4, (float) (y + yOffset));
        buffer.putFloat(at + 8, (float) (z + zOffset));
        buffer.putFloat(at + 12, (float) u);
        buffer.putFloat(at + 16, (float) v);
        buffer.putInt(at + 20, color);
        buffer.putInt(at + 24, light);
        endVertex();
    }
}
