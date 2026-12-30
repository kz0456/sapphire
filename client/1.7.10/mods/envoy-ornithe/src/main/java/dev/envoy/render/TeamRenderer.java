package dev.envoy.render;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import dev.envoy.EnvoySettings;
import dev.envoy.module.team.TeamState;
import dev.envoy.module.team.HypixelTeam;
import dev.envoy.module.team.HypixelTeamClient;
import dev.envoy.platform.RenderWorldLastEvent;
import dev.sapphire.replay.HudValues;
import dev.sapphire.replay.ReplayState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiPlayerInfo;
import net.minecraft.client.gui.ScaledResolution;
import dev.sapphire.compat.GlStateManager;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.scoreboard.ScorePlayerTeam;
import net.minecraft.util.Vec3;
import org.lwjgl.opengl.GL11;

public final class TeamRenderer {
    private static final double ABOVE_PLAYER = 2.6D, NAME_AIM_COSINE = 0.99D;
    private Set<String> hypixelNames = java.util.Collections.emptySet();
    private WeakReference<WorldClient> hypixelWorld = new WeakReference<>(null);
    private int hypixelUpdatedTick = -20;

    public boolean hasWork() {
        if (!EnvoySettings.teamView) return false;
        if (EnvoySettings.teamViewVesper && !TeamState.members().isEmpty()) return true;
        if (!EnvoySettings.teamViewHypixel) return false;
        Minecraft game = Minecraft.getMinecraft();
        return game.theWorld != null && game.thePlayer != null
            && (HypixelTeamClient.hasPartyMembers() || !hypixelMembers(game).isEmpty());
    }

    public void onRenderWorld(RenderWorldLastEvent event) {
        Minecraft game = Minecraft.getMinecraft();
        EntityLivingBase viewer = game.renderViewEntity;
        if (viewer == null || game.thePlayer == null || game.theWorld == null) return;
        ScaledResolution screen = new ScaledResolution(game, game.displayWidth, game.displayHeight);
        List<TeamPin> pins = locate(game, viewer, event.partialTicks, screen);
        if (pins.isEmpty()) return;
        beginOverlay(screen);
        try {
            WaypointRenderer.beginShapes();
            try {
                for (TeamPin pin : pins) MarkerOverlay.chevron(pin.x, pin.y, pin.color);
            } finally {
                WaypointRenderer.endShapes();
            }
            for (TeamPin pin : pins) renderPin(game.fontRendererObj, pin);
        }
        finally { finishOverlay(); }
    }

    private List<TeamPin> locate(Minecraft game, EntityLivingBase viewer, float delta, ScaledResolution screen) {
        List<TeamPin> pins = new ArrayList<TeamPin>();
        RenderManager camera = RenderManager.instance;
        Vec3 eye = viewer.getPosition(delta), gaze = viewer.getLook(delta);
        double lookSign = game.gameSettings.thirdPersonView == 2 ? -1 : 1;
        long now = HudValues.gameNanos();
        UUID self = game.thePlayer.getUniqueID();
        Set<UUID> marked = new HashSet<>();
        if (EnvoySettings.teamViewVesper) for (TeamState.Member member : TeamState.members()) {
            if (self.equals(member.uuid)) continue;
            EntityPlayer player = player(game, member.uuid);
            boolean remote = player == null;
            if (remote && !member.hasLocationInCurrentWorld()) continue;
            double x = remote ? member.x(now) : interpolate(player.lastTickPosX, player.posX, delta);
            double y = remote ? member.y(now) : interpolate(player.lastTickPosY, player.posY, delta);
            double z = remote ? member.z(now) : interpolate(player.lastTickPosZ, player.posZ, delta);
            double distance = remote ? viewer.getDistance(x, y, z) : viewer.getDistanceToEntity(player);
            int color = MarkerOverlay.teamColor(member.markerArgb, distance);
            marked.add(member.uuid);
            if ((color >>> 24) == 0) continue;
            CompassMarkers.teammate(x - camera.viewerPosX, z - camera.viewerPosZ, color);
            double[] point = Projection.marker(x - camera.viewerPosX, y + ABOVE_PLAYER - camera.viewerPosY,
                z - camera.viewerPosZ, screen);
            if (!inside(point, screen)) continue;
            String label = null;
            if (remote) {
                Vec3 direction = Vec3.createVectorHelper(x - eye.xCoord, y + ABOVE_PLAYER - eye.yCoord, z - eye.zCoord).normalize();
                if (gaze.dotProduct(direction) * lookSign > NAME_AIM_COSINE) label = name(game, member);
            }
            int metres = remote ? (int) distance : -1;
            pins.add(new TeamPin(point[0], point[1], color, metres, label));
        }
        Set<String> names = hypixelMembers(game);
        boolean partyMarkers = EnvoySettings.teamViewHypixel && HypixelTeamClient.hasPartyMembers();
        if (partyMarkers || !names.isEmpty()) for (Object entry : game.theWorld.playerEntities) {
            EntityPlayer player = (EntityPlayer) entry;
            if (marked.contains(player.getUniqueID()) || player == game.thePlayer || player.isSneaking()
                || player.isInvisible() || player.isInvisibleToPlayer(game.thePlayer)) continue;
            String name = player.getCommandSenderName();
            boolean teammate = names.contains(name);
            if (!teammate && !(partyMarkers && HypixelTeamClient.isPartyMember(name))) continue;
            double x = interpolate(player.lastTickPosX, player.posX, delta) - camera.viewerPosX;
            double y = interpolate(player.lastTickPosY, player.posY, delta) + ABOVE_PLAYER - camera.viewerPosY;
            double z = interpolate(player.lastTickPosZ, player.posZ, delta) - camera.viewerPosZ;
            double[] point = Projection.marker(x, y, z, screen);
            int color = teammate ? EnvoySettings.teamViewHypixelColor : EnvoySettings.teamViewHypixelPartyColor;
            color = MarkerOverlay.teamColor(color, viewer.getDistanceToEntity(player));
            if ((color >>> 24) == 0) continue;
            CompassMarkers.teammate(x, z, color);
            if (inside(point, screen)) pins.add(new TeamPin(point[0], point[1], color, -1, null));
        }
        return pins;
    }

    private Set<String> hypixelMembers(Minecraft game) {
        return ReplayState.active ? HypixelTeamClient.replayedMatch() : HypixelTeamClient.matchTeam(matchMembers(game));
    }

    private Set<String> matchMembers(Minecraft game) {
        if (!EnvoySettings.teamViewHypixel || !HypixelTeamClient.useMatchTeams() || game.getCurrentServerData() == null
            || !HypixelTeam.server(game.getCurrentServerData().serverIP)) return java.util.Collections.emptySet();
        int tick = game.thePlayer.ticksExisted;
        if (hypixelWorld.get() != game.theWorld || tick < hypixelUpdatedTick || tick - hypixelUpdatedTick >= 10) {
            hypixelWorld = new WeakReference<>(game.theWorld);
            hypixelUpdatedTick = tick;
            Scoreboard board = game.theWorld.getScoreboard();
            hypixelNames = HypixelTeam.activeMatch(board) ? HypixelTeam.members(game.thePlayer.getCommandSenderName(), tabNames(game, board))
                : java.util.Collections.<String>emptySet();
        }
        return hypixelNames;
    }

    private static Map<String, String> tabNames(Minecraft game, Scoreboard board) {
        Map<String, String> names = new HashMap<>();
        if (game.thePlayer.sendQueue == null) return names;
        for (Object entry : game.thePlayer.sendQueue.playerInfoList) {
            GuiPlayerInfo info = (GuiPlayerInfo) entry;
            names.put(info.name, ScorePlayerTeam.formatPlayerName(board.getPlayersTeam(info.name), info.name));
        }
        return names;
    }

    private static boolean inside(double[] point, ScaledResolution screen) {
        return point != null && point[0] >= 0 && point[0] <= screen.getScaledWidth()
            && point[1] >= 0 && point[1] <= screen.getScaledHeight();
    }

    private static double interpolate(double previous, double current, float delta) {
        return previous + (current - previous) * delta;
    }

    private static EntityPlayer player(Minecraft game, UUID id) {
        if (game.theWorld != null) for (Object entity : game.theWorld.playerEntities) {
            EntityPlayer candidate = (EntityPlayer) entity;
            if (id.equals(candidate.getUniqueID())) return candidate;
        }
        return null;
    }

    private static String name(Minecraft game, TeamState.Member member) {
        if (!member.name.isEmpty()) {
            StringBuilder text = new StringBuilder();
            for (dev.envoy.module.nametag.AdventureText.Run run : member.name) text.append(run.display);
            return text.toString();
        }
        return null;
    }

    private static void renderPin(FontRenderer font, TeamPin pin) {
        if (pin.metres < 0 || (pin.color >>> 24) < 4) return;
        String text = (pin.name == null ? "" : pin.name + "  ") + pin.metres + "m";
        float scale = 0.625F;
        WaypointRenderer.text(font, text, (float) pin.x - font.getStringWidth(text) * scale / 2,
            (float) pin.y + 2, scale, pin.color | 0xFFFFFF);
    }

    private static void beginOverlay(ScaledResolution screen) {
        GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPushMatrix(); GL11.glLoadIdentity();
        GL11.glOrtho(0, screen.getScaledWidth(), screen.getScaledHeight(), 0, -1, 1);
        GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glPushMatrix(); GL11.glLoadIdentity();
        GlStateManager.disableDepth(); GlStateManager.disableLighting();
    }

    private static void finishOverlay() {
        GlStateManager.enableDepth(); GlStateManager.color(1, 1, 1, 1);
        GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPopMatrix();
        GL11.glMatrixMode(GL11.GL_MODELVIEW); GL11.glPopMatrix();
    }

    private static final class TeamPin {
        final double x, y; final int color, metres; final String name;
        TeamPin(double x, double y, int color, int metres, String name) {
            this.x = x; this.y = y; this.color = color; this.metres = metres; this.name = name;
        }
    }
}
