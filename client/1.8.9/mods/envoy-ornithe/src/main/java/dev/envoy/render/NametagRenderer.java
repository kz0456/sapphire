package dev.envoy.render;

import java.util.List;

import org.lwjgl.opengl.GL11;

import dev.envoy.EnvoySettings;
import dev.envoy.module.nametag.AdventureText;
import dev.envoy.module.nametag.NametagState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import dev.envoy.platform.RenderLivingEvent;

/**
 * Draws the Apollo nametags above players instead of the vanilla ones.
 *
 * <p>Lines from {@link NametagState} are stacked above the head, each run in its RGB color.
 */
public final class NametagRenderer {

    private static final float TEXT_SCALE = 0.02666667F;

    public void onRenderName(RenderLivingEvent.Specials.Pre<EntityLivingBase> event) {
        if (!(event.entity instanceof EntityPlayer)) {
            queueOtherEntity(event);
            return;
        }
        EntityPlayer player = (EntityPlayer) event.entity;
        Minecraft mc = Minecraft.getMinecraft();

        List<List<AdventureText.Run>> lines = NametagState.get(player.getUniqueID());
        boolean hasLines = lines != null && !lines.isEmpty();
        // "Remove nametags" also removes the server's tags
        if (EnvoySettings.nametagsHidden && hasLines) {
            event.setCanceled(true);
            return;
        }
        // in Staff Mode every other player gets a tag through walls and from far away, drawn by stickyPass()
        if (sticky() && player != mc.thePlayer) {
            event.setCanceled(true);
            return;
        }
        if (!hasLines) {
            return;
        }
        // the server's tags are only left alone when asked, as the Nametags card is Apollo compatible
        if (EnvoySettings.nametagsOnlyStaff && !dev.envoy.module.staff.StaffState.active()) {
            return;
        }
        if (player == mc.thePlayer && mc.gameSettings.thirdPersonView == 0 && !EnvoySettings.renderSelf) {
            return;
        }
        if (player.getDistanceSqToEntity(mc.getRenderViewEntity()) > (double) serverRange() * serverRange()) {
            return;
        }

        event.setCanceled(true);
        // drawn at the end of the world pass (see renderQueued), after translucent blocks, so glass cannot tint the tag
        if (PENDING.size() > 512) PENDING.clear();
        PENDING.add(new PendingTag(player, lines, event.x, event.y, event.z));
    }

    /**
     * Queues the server tag of a living entity that is not a player, such as an NPC that is a mob.
     */
    private void queueOtherEntity(RenderLivingEvent.Specials.Pre<EntityLivingBase> event) {
        EntityLivingBase entity = event.entity;
        List<List<AdventureText.Run>> lines = NametagState.get(entity.getUniqueID());
        if (lines == null || lines.isEmpty()) {
            return;
        }
        if (EnvoySettings.nametagsHidden) {
            event.setCanceled(true);
            return;
        }
        if (EnvoySettings.nametagsOnlyStaff && !dev.envoy.module.staff.StaffState.active()) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.getRenderViewEntity() == null || entity.getDistanceSqToEntity(mc.getRenderViewEntity()) > (double) serverRange() * serverRange()) {
            return;
        }
        event.setCanceled(true);
        if (PENDING.size() > 512) PENDING.clear();
        PENDING.add(new PendingTag(entity, lines, event.x, event.y, event.z));
    }

    private static boolean sticky() {
        return EnvoySettings.staffSticky && dev.envoy.module.staff.StaffState.allowsNametags();
    }

    private static float serverRange() {
        return dev.envoy.relay.RelayRules.nametagDistance(EnvoySettings.nametagMaxDistance);
    }

    /**
     * Draws a tag over every other player, through walls and up to the chosen distance.
     *
     * <p>Uses the Apollo lines when the server sent them.
     */
    private void renderStaffTags(float partialTicks) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld == null || mc.thePlayer == null) {
            return;
        }
        net.minecraft.client.renderer.entity.RenderManager rm = mc.getRenderManager();
        double max = dev.envoy.relay.RelayRules.nametagDistance(EnvoySettings.staffStickyDistance);
        equipmentBudget = EQUIPMENT_PLAYERS;
        for (Object o : new java.util.ArrayList<Object>(mc.theWorld.playerEntities)) {
            EntityPlayer p = (EntityPlayer) o;
            if (p == mc.thePlayer || p.isDead || p == mc.getRenderViewEntity()) {
                continue;
            }
            double x = p.lastTickPosX + (p.posX - p.lastTickPosX) * partialTicks - rm.viewerPosX;
            double y = p.lastTickPosY + (p.posY - p.lastTickPosY) * partialTicks - rm.viewerPosY;
            double z = p.lastTickPosZ + (p.posZ - p.lastTickPosZ) * partialTicks - rm.viewerPosZ;
            if (x * x + y * y + z * z > max * max) {
                continue;
            }
            List<List<AdventureText.Run>> lines = NametagState.get(p.getUniqueID());
            if (lines == null || lines.isEmpty()) {
                if (EnvoySettings.nametagsHidden) {
                    continue;
                }
                List<AdventureText.Run> name = new java.util.ArrayList<AdventureText.Run>();
                name.add(new AdventureText.Run(p.getDisplayName().getFormattedText(), 0xFFFFFF));
                lines = new java.util.ArrayList<List<AdventureText.Run>>();
                lines.add(name);
            } else if (EnvoySettings.nametagsHidden) {
                continue;
            }
            // item icons are the costly part of a tag, so only the nearest few players get them
            drawGear = x * x + y * y + z * z <= EQUIPMENT_RANGE * EQUIPMENT_RANGE && equipmentBudget > 0;
            if (drawGear) {
                equipmentBudget--;
            }
            paintTag(p, lines, x, y, z, true);
        }
        drawGear = true;
    }

    private static final int EQUIPMENT_PLAYERS = 10;
    private static final double EQUIPMENT_RANGE = 48.0D;
    private int equipmentBudget;
    private boolean drawGear = true;

    /**
     * Adds a line under the tag with the health and absorption, colored by how low it is, and the distance in blocks.
     */
    private static List<List<AdventureText.Run>> decorateStaffLines(EntityPlayer p, List<List<AdventureText.Run>> lines, double distance) {
        StringBuilder text = new StringBuilder();
        if (EnvoySettings.staffTagHealth) {
            float health = p.getHealth();
            String color = health >= 12.0F ? "§a" : health >= 6.0F ? "§e" : "§c";
            text.append(color).append(Math.round(health));
            if (p.getAbsorptionAmount() > 0.0F) {
                text.append("§6+").append(Math.round(p.getAbsorptionAmount()));
            }
        }
        if (EnvoySettings.staffTagDistance) {
            if (text.length() > 0) {
                text.append(" §7| ");
            }
            text.append("§7").append(Math.round(distance)).append('m');
        }
        List<List<AdventureText.Run>> out = new java.util.ArrayList<List<AdventureText.Run>>();
        String status = EnvoySettings.staffTagStatus ? statusText(p) : "";
        if (status.length() > 0) {
            List<AdventureText.Run> line = new java.util.ArrayList<AdventureText.Run>();
            line.add(new AdventureText.Run(status, 0xFFFFFF));
            out.add(line);
        }
        if (text.length() > 0) {
            List<AdventureText.Run> line = new java.util.ArrayList<AdventureText.Run>();
            line.add(new AdventureText.Run(text.toString(), 0xFFFFFF));
            out.add(line);
        }
        out.addAll(lines);
        return out;
    }

    /**
     * Returns what the player is doing right now: crouching, invisible, sprinting, blocking, burning or riding.
     */
    private static String statusText(EntityPlayer p) {
        StringBuilder out = new StringBuilder();
        if (p.isSneaking()) out.append("§bSneaking ");
        if (p.isInvisible()) out.append("§dInvisible ");
        if (p.isSprinting()) out.append("§aSprinting ");
        if (p.isBlocking()) out.append("§eBlocking ");
        if (p.isBurning()) out.append("§6Burning ");
        if (p.isRiding()) out.append("§7Riding ");
        if (p.isEating()) out.append("§2Eating ");
        return out.toString().trim();
    }

    private static final String[] ENCHANT_LABELS = new String[64];

    static {
        String[][] pairs = {{"0", "P"}, {"1", "FP"}, {"2", "FF"}, {"3", "BP"}, {"4", "PP"}, {"5", "R"}, {"6", "A"}, {"7", "Th"},
            {"16", "S"}, {"17", "Sm"}, {"18", "Ba"}, {"19", "K"}, {"20", "FA"}, {"21", "L"}, {"32", "E"}, {"33", "Si"},
            {"34", "U"}, {"35", "F"}, {"48", "Pw"}, {"49", "Pu"}, {"50", "Fl"}, {"51", "I"}, {"61", "LS"}, {"62", "Lu"}};
        for (String[] pair : pairs) {
            ENCHANT_LABELS[Integer.parseInt(pair[0])] = pair[1];
        }
    }

    /**
     * Draws the held item and armor as small icons above the tag, with the enchant labels (P4 U3 ...) stacked above
     * each icon.
     */
    private static void drawEquipment(Minecraft mc, FontRenderer font, EntityPlayer p, int baseY, int lineHeight) {
        net.minecraft.item.ItemStack[] stacks = new net.minecraft.item.ItemStack[5];
        int present = 0;
        for (int slot = 0; slot < 5; slot++) {
            stacks[slot] = p.getEquipmentInSlot(slot);
            if (stacks[slot] != null) {
                present++;
            }
        }
        if (present == 0) {
            return;
        }
        int x = -(present * 8);
        for (net.minecraft.item.ItemStack stack : stacks) {
            if (stack == null) {
                continue;
            }
            if (!drawFlatIcon(mc, stack, x, baseY)) {
                GL11.glPushMatrix();
                GL11.glScalef(1.0F, 1.0F, 0.01F);
                net.minecraft.client.renderer.RenderHelper.enableGUIStandardItemLighting();
                GlStateManager.enableRescaleNormal();
                GlStateManager.disableDepth();
                mc.getRenderItem().renderItemAndEffectIntoGUI(stack, x, baseY);
                net.minecraft.client.renderer.RenderHelper.disableStandardItemLighting();
                GlStateManager.disableRescaleNormal();
                GL11.glPopMatrix();
            }
            GlStateManager.disableLighting();
            GlStateManager.enableBlend();
            GlStateManager.blendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
            if (EnvoySettings.staffTagEnchants) {
                int row = 0;
                java.util.Map<Integer, Integer> enchants = net.minecraft.enchantment.EnchantmentHelper.getEnchantments(stack);
                for (java.util.Map.Entry<Integer, Integer> e : enchants.entrySet()) {
                    if (row >= 4) {
                        break;
                    }
                    int id = e.getKey();
                    String label = (id >= 0 && id < ENCHANT_LABELS.length && ENCHANT_LABELS[id] != null ? ENCHANT_LABELS[id] : "#" + id) + levelText(e.getValue());
                    GL11.glPushMatrix();
                    GL11.glScalef(0.5F, 0.5F, 0.5F);
                    font.drawString(label, (x + 8) * 2 - font.getStringWidth(label) / 2, (baseY - 8 - row * 6) * 2, 0xFFFFFFFF, true);
                    GL11.glPopMatrix();
                    row++;
                }
            }
            x += 16;
        }
    }

    /**
     * Returns the text of an enchant level.
     *
     * <p>Servers fake unbreakable gear with levels like 32767 (shown as -32768), which become a star.
     */
    private static String levelText(int level) {
        return level < 0 || level >= 100 ? "*" : Integer.toString(level);
    }

    /**
     * Draws a flat item, such as a tool or armor, as its atlas sprite in one quad.
     *
     * <p>The full item renderer costs far more than the icon is worth when a dozen tags are on screen.
     *
     * @return False for blocks.
     */
    private static boolean drawFlatIcon(Minecraft mc, net.minecraft.item.ItemStack stack, int x, int y) {
        try {
            if (stack.getItem() instanceof net.minecraft.item.ItemBlock) {
                return false;
            }
            net.minecraft.client.renderer.texture.TextureAtlasSprite sprite = mc.getRenderItem().getItemModelMesher().getItemModel(stack).getParticleTexture();
            if (sprite == null) {
                return false;
            }
            mc.getTextureManager().bindTexture(net.minecraft.client.renderer.texture.TextureMap.locationBlocksTexture);
            GlStateManager.disableDepth();
            GlStateManager.disableLighting();
            GlStateManager.enableTexture2D();
            GlStateManager.enableBlend();
            GlStateManager.blendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
            net.minecraft.client.renderer.Tessellator tess = net.minecraft.client.renderer.Tessellator.getInstance();
            net.minecraft.client.renderer.WorldRenderer wr = tess.getWorldRenderer();
            wr.begin(7, net.minecraft.client.renderer.vertex.DefaultVertexFormats.POSITION_TEX);
            wr.pos(x, y + 16, 0).tex(sprite.getMinU(), sprite.getMaxV()).endVertex();
            wr.pos(x + 16, y + 16, 0).tex(sprite.getMaxU(), sprite.getMaxV()).endVertex();
            wr.pos(x + 16, y, 0).tex(sprite.getMaxU(), sprite.getMinV()).endVertex();
            wr.pos(x, y, 0).tex(sprite.getMinU(), sprite.getMinV()).endVertex();
            tess.draw();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static final class PendingTag {
        final EntityLivingBase player;
        final List<List<AdventureText.Run>> lines;
        final double x, y, z;

        PendingTag(EntityLivingBase player, List<List<AdventureText.Run>> lines, double x, double y, double z) {
            this.player = player;
            this.lines = lines;
            this.x = x;
            this.y = y;
            this.z = z;
        }
    }

    private static final List<PendingTag> PENDING = new java.util.ArrayList<PendingTag>();

    private static final class PreparedLine {
        final List<AdventureText.Run> runs;
        final int width;

        PreparedLine(List<AdventureText.Run> runs, FontRenderer font) {
            this.runs = runs;
            int measured = 0;
            for (AdventureText.Run run : runs) {
                measured += font.getStringWidth(run.display);
            }
            this.width = measured;
        }

        /**
         * Draws the dark box behind the text and the mark.
         */
        void background(FontRenderer font, int y, int badge) {
            int left = -width / 2 + badge / 2;
            drawBackground(left - badge - 1, y - 1, left + width + 1, y + font.FONT_HEIGHT);
        }

        /**
         * Draws the line's text.
         *
         * @param alpha 255 for the normal tag, a low value for the faint copy seen through blocks, which has no shadow
         *     like in vanilla.
         * @param badge The room left for the Sapphire mark beside the text, or 0 for none.
         */
        void draw(FontRenderer font, int y, int alpha, int badge) {
            int cursor = -width / 2 + badge / 2;
            for (AdventureText.Run run : runs) {
                font.drawString(run.display, cursor, y, (alpha << 24) | (run.rgb & 0xFFFFFF), EnvoySettings.nametagShadow && alpha == 255);
                cursor += font.getStringWidth(run.display);
            }
        }
    }

    /**
     * Whether {@link #renderQueued} would draw something this frame.
     */
    public boolean hasWork() {
        return sticky() || !PENDING.isEmpty();
    }

    /**
     * Draws the tags collected while the entities were rendered.
     *
     * <p>Invoked once per frame from the world-last hook.
     */
    public void renderQueued(float partialTicks) {
        NametagColors.mark(true);
        try {
            renderAll(partialTicks);
        } finally {
            NametagColors.mark(false);
        }
    }

    private void renderAll(float partialTicks) {
        if (sticky()) {
            try {
                renderStaffTags(partialTicks);
            } catch (Throwable t) {
                dev.envoy.Envoy.problem("sticky nametags", t);
            }
        }
        if (PENDING.isEmpty()) {
            return;
        }
        List<PendingTag> batch = new java.util.ArrayList<PendingTag>(PENDING);
        PENDING.clear();
        for (PendingTag q : batch) {
            paintTag(q.player, q.lines, q.x, q.y, q.z, false);
        }
    }

    /**
     * Draws one tag.
     *
     * @param detailed Whether to show the staff view: health and distance, gear icons with enchants, and an optional
     *     constant size.
     */
    private void paintTag(EntityLivingBase player, List<List<AdventureText.Run>> lines, double x, double y, double z, boolean detailed) {
        Minecraft mc = Minecraft.getMinecraft();
        FontRenderer font = mc.fontRendererObj;
        double distance = Math.sqrt(x * x + y * y + z * z);
        int badge = SapphireBadge.line(player, lines);
        if (detailed) {
            int before = lines.size();
            lines = decorateStaffLines((EntityPlayer) player, lines, distance);
            if (badge >= 0) badge += lines.size() - before;
        }

        float baseOffset = player.height + 0.5F + EnvoySettings.nametagHeight;
        int lineHeight = font.FONT_HEIGHT + 1;
        int count = lines.size();
        List<PreparedLine> prepared = new java.util.ArrayList<PreparedLine>(count);
        for (List<AdventureText.Run> line : lines) {
            prepared.add(new PreparedLine(line, font));
        }

        GL11.glPushMatrix();
        GL11.glTranslated(x, y + baseOffset, z);
        GL11.glNormal3f(0.0F, 1.0F, 0.0F);
        GL11.glRotatef(-mc.getRenderManager().playerViewY, 0.0F, 1.0F, 0.0F);
        GL11.glRotatef(mc.getRenderManager().playerViewX, 1.0F, 0.0F, 0.0F);
        float size = TEXT_SCALE * EnvoySettings.nametagScale;
        if (detailed) {
            size *= Math.max(0.25F, Math.min(3.0F, EnvoySettings.staffTagScale));
        }
        if (detailed && distance < 5.0D) {
            // right next to the player a tag in world units would fill the screen
            size *= (float) Math.max(0.3D, distance / 5.0D);
        }
        if (detailed && EnvoySettings.staffTagConstantSize) {
            size *= (float) Math.max(1.0D, Math.min(8.0D, distance / 8.0D));
        }
        GL11.glScalef(-size, -size, size);

        GlStateManager.disableLighting();
        GlStateManager.depthMask(false);
        GlStateManager.enableBlend();
        GlStateManager.blendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        if (detailed || sticky()) {
            // in the staff view every tag stays fully readable through walls
            GlStateManager.disableDepth();
            for (int i = 0; i < prepared.size(); i++) {
                drawLine(player, prepared.get(i), font, -i * lineHeight, 255, true, i == badge);
            }
        } else {
            // like in vanilla, only a faint copy shows behind blocks (none for a crouching player)
            // the tag is drawn in full only where the player can be seen, or tags would stack unreadably over each
            // other
            boolean faint = EnvoySettings.nametagThroughWalls && !player.isSneaking();
            if (faint) {
                GlStateManager.disableDepth();
                for (int i = 0; i < prepared.size(); i++) {
                    drawLine(player, prepared.get(i), font, -i * lineHeight, 0x20, true, i == badge);
                }
            }
            GlStateManager.enableDepth();
            for (int i = 0; i < prepared.size(); i++) {
                drawLine(player, prepared.get(i), font, -i * lineHeight, 255, !faint, i == badge);
            }
        }

        if (detailed && drawGear && EnvoySettings.staffTagEquipment) {
            drawEquipment(mc, font, (EntityPlayer) player, -count * lineHeight - 18, lineHeight);
        }

        GlStateManager.enableDepth();
        GlStateManager.depthMask(true);
        GlStateManager.enableLighting();
        GlStateManager.disableBlend();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        GL11.glPopMatrix();
    }

    /**
     * Draws one line, with the Sapphire mark beside it when {@code badge} is set.
     */
    private static void drawLine(EntityLivingBase owner, PreparedLine line, FontRenderer font, int y, int alpha,
            boolean withBackground, boolean badge) {
        int space = badge ? SapphireBadge.SPACE : 0;
        float textX = -line.width / 2 + space / 2;
        // the box must come before the mark, which it would otherwise darken
        if (withBackground && EnvoySettings.nametagBackground) {
            line.background(font, y, space);
        }
        if (badge && alpha == 255) {
            SapphireBadge.draw(owner, textX, y, true);
        }
        line.draw(font, y, alpha, space);
        if (badge && alpha != 255) {
            SapphireBadge.draw(owner, textX, y, false);
        }
        GlStateManager.enableBlend();
        GlStateManager.blendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
    }

    private static void drawBackground(int x1, int y1, int x2, int y2) {
        GlStateManager.disableTexture2D();
        int bg = EnvoySettings.nametagBackgroundColor;
        GlStateManager.color(((bg >> 16) & 0xFF) / 255.0F, ((bg >> 8) & 0xFF) / 255.0F, (bg & 0xFF) / 255.0F, EnvoySettings.nametagBackgroundOpacity);
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glVertex2f(x1, y2);
        GL11.glVertex2f(x2, y2);
        GL11.glVertex2f(x2, y1);
        GL11.glVertex2f(x1, y1);
        GL11.glEnd();
        GlStateManager.enableTexture2D();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
    }
}
