package dev.envoy.platform;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiTextField;

public final class WaypointPlatform {
    private WaypointPlatform() { }

    public static double feetY(Minecraft minecraft) {
        return minecraft.thePlayer.getEntityBoundingBox().minY;
    }

    public static int dimension(Minecraft minecraft) {
        return minecraft.theWorld == null ? 0 : minecraft.theWorld.provider.getDimensionId();
    }

    public static GuiTextField textField(int id, FontRenderer font, int x, int y, int width) {
        return new GuiTextField(id, font, x, y, width, 20);
    }
}
