package dev.envoy;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiIngame;
import net.minecraft.client.gui.GuiNewChat;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.network.NetHandlerLoginClient;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.client.renderer.EntityRenderer;
import net.minecraft.client.renderer.ItemRenderer;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.client.renderer.entity.RenderItem;
import net.minecraft.client.renderer.entity.RendererLivingEntity;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.play.server.S3EPacketTeams;

/**
 * The classes targeted by Envoy's mixins, as class literals so that they stay right in the obfuscated build.
 *
 * <p>Loading a class applies its mixins. This is separate from MixinAudit, which is loaded by Mixin as its config plugin
 * before any game class can be.
 */
final class MixinAuditTargets {
    private MixinAuditTargets() { }

    static Class<?>[] load() {
        return new Class<?>[] {
            Minecraft.class, EntityRenderer.class, GuiIngame.class, NetHandlerLoginClient.class, NetworkManager.class,
            NetHandlerPlayClient.class,
            net.minecraft.client.multiplayer.GuiConnecting.class,
            net.minecraft.client.multiplayer.PlayerControllerMP.class,
            net.minecraft.client.entity.EntityPlayerSP.class,
            net.minecraft.client.gui.GuiChat.class, net.minecraft.network.play.client.C01PacketChatMessage.class,
            net.minecraft.client.stream.TwitchStream.class, net.minecraft.item.Item.class, net.minecraft.item.ItemBucket.class,
            net.minecraft.client.shader.ShaderGroup.class,
            RendererLivingEntity.class, RenderItem.class, Render.class, ItemRenderer.class, GuiContainer.class,
            GuiScreen.class, FontRenderer.class, GuiNewChat.class, S3EPacketTeams.class
        };
    }
}
