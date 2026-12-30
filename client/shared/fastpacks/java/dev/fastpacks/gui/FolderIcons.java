package dev.fastpacks.gui;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.GeneralPath;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.ResourceLocation;

/**
 * The icons of the pack list, which are a pale yellow folder and one with a green arrow for going back.
 *
 * <p>These are 64x64 and drawn here.
 */
final class FolderIcons {
    private static ResourceLocation folder, back;

    private FolderIcons() {}

    /**
     * Bind the icon of a row. Minecraft then draws it into the 32x32 square.
     */
    static void bind(boolean backRow) {
        Minecraft mc = Minecraft.getMinecraft();
        if (backRow && back == null) back = mc.getTextureManager().getDynamicTextureLocation("fastpacks_back", new DynamicTexture(paint(true)));
        if (!backRow && folder == null) folder = mc.getTextureManager().getDynamicTextureLocation("fastpacks_folder", new DynamicTexture(paint(false)));
        mc.getTextureManager().bindTexture(backRow ? back : folder);
    }

    private static BufferedImage paint(boolean arrow) {
        BufferedImage image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);

        GeneralPath rear = new GeneralPath();
        rear.moveTo(13, 17); rear.lineTo(27, 17); rear.lineTo(31, 21); rear.lineTo(51, 21);
        rear.quadTo(53, 21, 53, 23); rear.lineTo(53, 43); rear.lineTo(13, 43); rear.closePath();
        g.setColor(new Color(0xDDB81C));
        g.fill(rear);

        GeneralPath front = new GeneralPath();
        front.moveTo(10, 24); front.quadTo(10, 22, 12, 22); front.lineTo(25, 22); front.lineTo(29, 26); front.lineTo(48, 26);
        front.quadTo(50, 26, 50, 28); front.lineTo(50, 44); front.quadTo(50, 46, 48, 46); front.lineTo(12, 46);
        front.quadTo(10, 46, 10, 44); front.closePath();
        g.setColor(new Color(0xFFE896));
        g.fill(front);
        g.setColor(new Color(0xFFF1BE));
        g.fill(new RoundRectangle2D.Float(11, 27, 38, 1.5f, 1, 1));

        if (arrow) {
            GeneralPath up = new GeneralPath();
            up.moveTo(43, 31); up.lineTo(53, 42); up.lineTo(47, 42); up.lineTo(47, 55); up.lineTo(39, 55);
            up.lineTo(39, 42); up.lineTo(33, 42); up.closePath();
            g.setColor(new Color(0x3F9A00));
            g.fill(up);
            GeneralPath inner = new GeneralPath();
            inner.moveTo(43, 33.5f); inner.lineTo(50.5f, 41); inner.lineTo(46, 41); inner.lineTo(46, 54); inner.lineTo(40, 54);
            inner.lineTo(40, 41); inner.lineTo(35.5f, 41); inner.closePath();
            g.setColor(new Color(0x5BDE00));
            g.fill(inner);
        }
        g.dispose();
        return image;
    }
}
