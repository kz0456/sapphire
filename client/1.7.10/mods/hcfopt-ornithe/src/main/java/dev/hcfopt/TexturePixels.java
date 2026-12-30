package dev.hcfopt;

import java.awt.image.BufferedImage;
import java.awt.image.ComponentSampleModel;
import java.awt.image.DataBuffer;
import java.awt.image.DataBufferByte;
import java.awt.image.DataBufferInt;
import java.awt.image.SampleModel;
import java.awt.image.SinglePixelPackedSampleModel;
import java.awt.image.WritableRaster;

/**
 * Reads the pixels of an image as packed ARGB, like {@code BufferedImage.getRGB}.
 *
 * <p>Vanilla reads every pixel through the color model. The three standard layouts of PNGs are read straight from the
 * raster here, and anything else goes through getRGB.
 */
public final class TexturePixels {
    private TexturePixels() {
    }

    public static int[] argb(BufferedImage image) {
        int width = image.getWidth();
        int height = image.getHeight();
        int count = width * height;
        int[] direct = fast(image, width, height, count);
        if (direct != null) return direct;
        int[] out = new int[count];
        image.getRGB(0, 0, width, height, out, 0, width);
        return out;
    }

    private static int[] fast(BufferedImage image, int width, int height, int count) {
        int type = image.getType();
        if (type != BufferedImage.TYPE_INT_ARGB && type != BufferedImage.TYPE_4BYTE_ABGR && type != BufferedImage.TYPE_3BYTE_BGR) {
            return null;
        }
        WritableRaster raster = image.getRaster();
        if (raster.getParent() != null || raster.getSampleModelTranslateX() != 0 || raster.getSampleModelTranslateY() != 0
                || raster.getMinX() != 0 || raster.getMinY() != 0) {
            return null;
        }
        SampleModel model = raster.getSampleModel();
        DataBuffer buffer = raster.getDataBuffer();
        if (buffer.getNumBanks() != 1 || buffer.getOffset() != 0 || model.getWidth() != width || model.getHeight() != height) {
            return null;
        }
        if (type == BufferedImage.TYPE_INT_ARGB) {
            if (!(model instanceof SinglePixelPackedSampleModel) || !(buffer instanceof DataBufferInt)) return null;
            if (((SinglePixelPackedSampleModel) model).getScanlineStride() != width) return null;
            int[] data = ((DataBufferInt) buffer).getData();
            if (data.length < count) return null;
            // callers only read the result, so the image's own array can be handed out when it is exactly the pixels
            if (data.length == count) return data;
            int[] out = new int[count];
            System.arraycopy(data, 0, out, 0, count);
            return out;
        }
        if (!(model instanceof ComponentSampleModel) || !(buffer instanceof DataBufferByte)) return null;
        ComponentSampleModel component = (ComponentSampleModel) model;
        byte[] data = ((DataBufferByte) buffer).getData();
        int[] bands = component.getBandOffsets();
        int[] banks = component.getBankIndices();
        int stride = component.getPixelStride();
        int scanline = component.getScanlineStride();
        for (int bank : banks) {
            if (bank != 0) return null;
        }
        int[] out = new int[count];
        if (type == BufferedImage.TYPE_4BYTE_ABGR) {
            // bytes per pixel: A, B, G, R
            if (stride != 4 || scanline != width * 4 || bands.length != 4 || bands[0] != 3 || bands[1] != 2 || bands[2] != 1 || bands[3] != 0) return null;
            if (data.length < count * 4) return null;
            for (int i = 0, p = 0; i < count; i++, p += 4) {
                out[i] = (data[p] & 255) << 24 | (data[p + 3] & 255) << 16 | (data[p + 2] & 255) << 8 | (data[p + 1] & 255);
            }
            return out;
        }
        // TYPE_3BYTE_BGR, bytes per pixel: B, G, R
        if (stride != 3 || scanline != width * 3 || bands.length != 3 || bands[0] != 2 || bands[1] != 1 || bands[2] != 0) return null;
        if (data.length < count * 3) return null;
        for (int i = 0, p = 0; i < count; i++, p += 3) {
            out[i] = 0xFF000000 | (data[p + 2] & 255) << 16 | (data[p + 1] & 255) << 8 | (data[p] & 255);
        }
        return out;
    }
}
