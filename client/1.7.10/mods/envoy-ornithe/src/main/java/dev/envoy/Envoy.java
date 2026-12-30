package dev.envoy;

import dev.envoy.gui.EnvoyGuiController;
import dev.envoy.module.beam.BeamModule;
import dev.envoy.module.border.BorderModule;
import dev.envoy.module.coloredfire.ColoredFireModule;
import dev.envoy.module.combat.CombatModule;
import dev.envoy.module.combat.CombatState;
import dev.envoy.module.cooldown.CooldownModule;
import dev.envoy.module.events.EnvoyEvents;
import dev.envoy.module.hologram.HologramModule;
import dev.envoy.module.icon.IconRegistry;
import dev.envoy.module.model.ModelRegistry;
import dev.envoy.module.nametag.NametagModule;
import dev.envoy.module.notification.NotificationModule;
import dev.envoy.module.team.TeamModule;
import dev.envoy.module.title.TitleModule;
import dev.envoy.module.tntcountdown.TntCountdownModule;
import dev.envoy.module.tntcountdown.TntCountdownState;
import dev.envoy.module.waypoint.LocalWaypoints;
import dev.envoy.module.waypoint.WaypointController;
import dev.envoy.module.waypoint.WaypointModule;
import dev.envoy.net.VesperNetwork;
import dev.envoy.platform.RenderGameOverlayEvent;
import dev.envoy.platform.RenderLivingEvent;
import dev.envoy.platform.RenderWorldLastEvent;
import dev.envoy.platform.TickEvent;
import dev.envoy.render.BeamRenderer;
import dev.envoy.render.BorderRenderer;
import dev.envoy.render.BossBarRenderer;
import dev.envoy.render.CooldownRenderer;
import dev.envoy.render.HologramRenderer;
import dev.envoy.render.LightmapGuard;
import dev.envoy.render.NametagRenderer;
import dev.envoy.render.NotificationRenderer;
import dev.envoy.render.Projection;
import dev.envoy.render.TeamRenderer;
import dev.envoy.render.TitleRenderer;
import dev.envoy.render.TntCountdownRenderer;
import dev.envoy.render.WaypointRenderer;
import dev.sapphire.replay.HudValues;
import dev.sapphire.replay.ReplayState;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.network.NetworkManager;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

/**
 * The client entry point, which also catches the failures of game callbacks.
 */
public final class Envoy implements ClientModInitializer {
    public static final String MOD_ID = "envoy";
    public static final String MOD_NAME = "Envoy";
    public static final String VERSION = "0.1.0";
    public static final Logger LOGGER = LogManager.getLogger(MOD_NAME);

    private interface Task { void run(); }
    private interface Toggle { boolean enabled(); }

    private static final Map<String, Integer> FAILURE_COUNTS = new HashMap<String, Integer>();
    private static final EnvoyGuiController GUI_CONTROLLER = new EnvoyGuiController();
    private static final EnvoyEvents GUI_LISTENER = new EnvoyEvents();
    private static final BeamRenderer BEAM_RENDERER = new BeamRenderer();
    private static final BorderRenderer BORDER_RENDERER = new BorderRenderer();
    private static final BossBarRenderer BOSS_RENDERER = new BossBarRenderer();
    private static final CooldownRenderer COOLDOWN_RENDERER = new CooldownRenderer();
    private static final HologramRenderer HOLOGRAM_RENDERER = new HologramRenderer();
    private static final TntCountdownRenderer TNT_RENDERER = new TntCountdownRenderer();
    private static final NametagRenderer NAMETAG_RENDERER = new NametagRenderer();
    private static final NotificationRenderer NOTIFICATION_RENDERER = new NotificationRenderer();
    private static final TeamRenderer TEAM_RENDERER = new TeamRenderer();
    private static final TitleRenderer TITLE_RENDERER = new TitleRenderer();
    private static final WaypointRenderer WAYPOINT_RENDERER = new WaypointRenderer();

    @Override
    public void onInitializeClient() {
        VesperNetwork network = bootstrap();
        if (network == null) return;
        registerModules(network);
        attempt("mixin audit", MixinAudit::report);
        LOGGER.info("[Envoy] Ornithe client initialized");
    }

    public static void problem(String hook, Throwable failure) {
        int occurrence;
        synchronized (FAILURE_COUNTS) {
            Integer previous = FAILURE_COUNTS.get(hook);
            occurrence = previous == null ? 1 : previous.intValue() + 1;
            FAILURE_COUNTS.put(hook, Integer.valueOf(occurrence));
        }
        if (occurrence <= 3) {
            LOGGER.error("[Envoy] error in " + hook + " (occurrence " + occurrence + "), carrying on", failure);
        }
    }

    public static void onConnect(final NetworkManager manager) {
        attempt("connect", () -> VesperNetwork.getInstance().onConnect(manager));
    }

    public static void onJoinGame(final NetworkManager manager) {
        attempt("join game", () -> VesperNetwork.getInstance().onJoinGame(manager));
    }

    public static void onDisconnect() {
        attempt("disconnect", () -> VesperNetwork.getInstance().onDisconnect());
        attempt("Hypixel team clear", dev.envoy.module.team.HypixelTeamClient::disconnect);
        attempt("tnt countdown clear", TntCountdownState::clear);
    }

    public static void onClientTickEnd() {
        attempt("replay scene", ReplayScene::follow);
        // there is no server to talk to and no input of the player
        if (ReplayState.active) return;
        attempt("Hypixel teams", dev.envoy.module.team.HypixelTeamClient::tick);
        attempt("client tick", () -> {
            dev.envoy.relay.RelayServices.tick();
            TickEvent.ClientTickEvent tick = new TickEvent.ClientTickEvent(TickEvent.Phase.END);
            ModelRegistry.ensureLoaded();
            GUI_CONTROLLER.onClientTick(tick);
            WaypointController.tick();
            TITLE_RENDERER.tick();
        });
        if (HudValues.recording) attempt("replay record", ReplayScene::record);
    }

    public static void onRenderWorld(float partialTicks) {
        final RenderWorldLastEvent event = new RenderWorldLastEvent(partialTicks);
        attempt("replay scene", ReplayScene::follow);
        Projection.newFrame();
        dev.envoy.render.CompassMarkers.newFrame();
        // there is nothing to draw in this frame, so skip saving the render state
        if (dev.envoy.module.beam.BeamState.isEmpty() && dev.envoy.module.border.BorderState.isEmpty()
                && dev.envoy.module.hologram.HologramState.isEmpty() && TntCountdownState.isEmpty()
                && !TEAM_RENDERER.hasWork() && dev.envoy.module.waypoint.WaypointState.all().isEmpty()
                && dev.envoy.module.waypoint.VesperMarkers.isEmpty()
                && !LocalWaypoints.hasCurrent() && !NAMETAG_RENDERER.hasWork()) return;
        LightmapGuard.begin();
        try {
            when(() -> EnvoySettings.beams, "beam render", () -> BEAM_RENDERER.onRenderWorld(event));
            when(() -> EnvoySettings.border, "border render", () -> BORDER_RENDERER.onRenderWorld(event));
            when(() -> EnvoySettings.holograms, "hologram render", () -> HOLOGRAM_RENDERER.onRenderWorld(event));
            when(() -> EnvoySettings.nametags, "nametag render", () -> NAMETAG_RENDERER.renderQueued(event.partialTicks));
            when(() -> EnvoySettings.tntCountdown, "tnt countdown render", () -> TNT_RENDERER.onRenderWorld(event));
            when(() -> EnvoySettings.teamView, "team render", () -> TEAM_RENDERER.onRenderWorld(event));
            when(() -> EnvoySettings.waypoints, "waypoint render", () -> WAYPOINT_RENDERER.onRenderWorld(event));
        } finally {
            LightmapGuard.end();
        }
    }

    public static void onOverlay(final float partialTicks) {
        final RenderGameOverlayEvent.Post event = new RenderGameOverlayEvent.Post(RenderGameOverlayEvent.ElementType.ALL);
        when(() -> EnvoySettings.cooldowns && !EnvoySettings.cooldownsHosted, "cooldown overlay", () -> COOLDOWN_RENDERER.onRenderOverlay(event));
        when(() -> EnvoySettings.notifications, "notification overlay", () -> NOTIFICATION_RENDERER.onRenderOverlay(event));
        when(() -> EnvoySettings.titles, "title overlay", () -> TITLE_RENDERER.render(partialTicks));
    }

    public static boolean onBossOverlay() {
        final RenderGameOverlayEvent.Pre event = new RenderGameOverlayEvent.Pre(RenderGameOverlayEvent.ElementType.BOSSHEALTH);
        when(() -> EnvoySettings.bossBars, "boss overlay", () -> BOSS_RENDERER.onRenderOverlay(event));
        return event.isCanceled();
    }

    public static boolean onRenderName(EntityLivingBase entity, double x, double y, double z) {
        attempt("replay scene", ReplayScene::follow);
        if (dev.envoy.relay.RelayRules.flag("override-nametag-render-distance")) {
            double range = dev.envoy.relay.RelayRules.nametagDistance(64);
            if (x * x + y * y + z * z > range * range) return true;
        }
        final RenderLivingEvent.Specials.Pre<EntityLivingBase> event = new RenderLivingEvent.Specials.Pre<EntityLivingBase>(entity, x, y, z);
        when(() -> EnvoySettings.nametags, "nametag render", () -> NAMETAG_RENDERER.onRenderName(event));
        return event.isCanceled();
    }

    public static void onGuiOpen(final GuiScreen screen) {
        attempt("gui open", () -> GUI_LISTENER.onGuiOpen(screen));
    }

    private static VesperNetwork bootstrap() {
        try {
            File directory = FabricLoader.getInstance().getConfigDir().toFile();
            EnvoyConfig.init(directory);
            LocalWaypoints.init(directory);
            VesperNetwork network = VesperNetwork.getInstance();
            CombatState.localSettingsChanged();
            return network;
        } catch (Throwable failure) {
            problem("initialize", failure);
            return null;
        }
    }

    private static void registerModules(final VesperNetwork network) {
        attempt("combat module", () -> CombatModule.register(network));
        attempt("model registry", ModelRegistry::init);
        attempt("icon registry", IconRegistry::init);
        if (SapphireHost.isSapphire()) return;
        attempt("nametag module", () -> NametagModule.register(network));
        attempt("cooldown module", () -> CooldownModule.register(network));
        attempt("team module", () -> TeamModule.register(network));
        attempt("waypoint module", () -> WaypointModule.register(network));
        attempt("beam module", () -> BeamModule.register(network));
        attempt("notification module", () -> NotificationModule.register(network));
        attempt("border module", () -> BorderModule.register(network));
        attempt("hologram module", () -> HologramModule.register(network));
        attempt("colored fire module", () -> ColoredFireModule.register(network));
        attempt("title module", () -> TitleModule.register(network));
        attempt("tnt countdown module", () -> TntCountdownModule.register(network));
        attempt("staff module", () -> dev.envoy.module.staff.StaffModule.register(network));
    }

    private static void when(Toggle toggle, String label, Task task) {
        if (toggle.enabled()) attempt(label, task);
    }

    private static void attempt(String label, Task task) {
        try {
            task.run();
        } catch (Throwable failure) {
            problem(label, failure);
        }
    }
}
