package dev.hcfopt;

import java.nio.ByteOrder;
import java.util.List;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.renderer.vertex.VertexFormat;
import net.minecraft.client.renderer.vertex.VertexFormatElement;

/**
 * Writes the vertices of particles straight into the buffer.
 *
 * <p>Vanilla writes each vertex through four element calls, which can take a third of a frame with a thousand particles on
 * screen. The bytes written are the same. Only the plain particle layout on a little-endian machine takes this path.
 */
public final class ParticleVertices {
    /**
     * The fast path of a vertex buffer, implemented on {@code WorldRenderer} by a mixin.
     */
    public interface Sink {
        /**
         * Whether the buffer is at the start of a vertex in the plain particle layout, so that
         * {@link #hcfopt$particleVertex} applies.
         */
        boolean hcfopt$particleReady();

        /**
         * Writes one whole vertex, like
         * {@code pos(x, y, z).tex(u, v).color(r, g, b, a).lightmap(sky, block).endVertex()}.
         *
         * @param color The four color bytes in memory order.
         * @param light The two light shorts.
         */
        void hcfopt$particleVertex(double x, double y, double z, double u, double v, int color, int light);
    }

    private static final boolean LITTLE_ENDIAN = ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN;
    private static VertexFormat checked;
    private static boolean plain;

    private ParticleVertices() {
    }

    /**
     * Whether {@code format} is the game's particle layout with the offsets this class writes.
     */
    public static boolean plain(VertexFormat format) {
        if (format != DefaultVertexFormats.PARTICLE_POSITION_TEX_COLOR_LMAP || !LITTLE_ENDIAN) return false;
        if (format != checked) {
            plain = matches(format);
            checked = format;
        }
        return plain;
    }

    private static boolean matches(VertexFormat format) {
        List<VertexFormatElement> elements = format.getElements();
        return format.getNextOffset() == 28 && elements.size() == 4
                && is(format, 0, VertexFormatElement.EnumUsage.POSITION, VertexFormatElement.EnumType.FLOAT, 3, 0)
                && is(format, 1, VertexFormatElement.EnumUsage.UV, VertexFormatElement.EnumType.FLOAT, 2, 12)
                && is(format, 2, VertexFormatElement.EnumUsage.COLOR, VertexFormatElement.EnumType.UBYTE, 4, 20)
                && is(format, 3, VertexFormatElement.EnumUsage.UV, VertexFormatElement.EnumType.SHORT, 2, 24);
    }

    private static boolean is(VertexFormat format, int index, VertexFormatElement.EnumUsage usage, VertexFormatElement.EnumType type, int count, int offset) {
        VertexFormatElement element = format.getElement(index);
        return element.getUsage() == usage && element.getType() == type && element.getElementCount() == count && format.getOffset(index) == offset;
    }

    /**
     * Returns the color bytes that {@code color(float, float, float, float)} writes (red first in memory) as one
     * little-endian int.
     */
    public static int color(float red, float green, float blue, float alpha) {
        return ((int) (red * 255.0F) & 0xFF) | ((int) (green * 255.0F) & 0xFF) << 8 | ((int) (blue * 255.0F) & 0xFF) << 16
                | ((int) (alpha * 255.0F) & 0xFF) << 24;
    }

    /**
     * Returns the two shorts that {@code lightmap(sky, block)} writes (block first in memory) as one little-endian int.
     */
    public static int light(int sky, int block) {
        return (block & 0xFFFF) | (sky & 0xFFFF) << 16;
    }
}
