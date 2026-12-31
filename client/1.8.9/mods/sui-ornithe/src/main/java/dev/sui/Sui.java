package dev.sui;

import dev.sapphire.replay.ReplayState;
import dev.sui.gui.SapphireMainMenu;
import dev.sui.hud.HudManager;
import dev.sui.config.ConfigStore;
import dev.sui.gui.ModuleMenu;
import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import org.lwjgl.input.Keyboard;

import java.util.Arrays;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.gui.GuiScreen;

import java.util.HashSet;
import java.util.Set;

public final class Sui implements ClientModInitializer {
    public static final String VERSION = "1.7.4";
    private static final Set<String> REPORTED = new HashSet<>();
    private static boolean vanillaMenuOnce;
    private static HudManager hud;
    private static ConfigStore config;
    private static KeyBinding menuKey, profileKey, chatKey;
    private static long noticedRulesVersion = Long.MIN_VALUE;

    @Override public void onInitializeClient() {
        dev.sui.terrain.TerrainPreload.register();
        dev.sui.report.DriverWarning.register();
        System.out.println("[SUI] Initializing private offline UI");
        try { dev.sui.config.LegacyNames.migrate(Minecraft.getMinecraft().mcDataDir); }
        catch (Throwable error) { reportOnce("old file names", error); }
        try {
            hud = new HudManager();
            config = new ConfigStore(new java.io.File(Minecraft.getMinecraft().mcDataDir,"config/sui.json"));
            dev.sui.config.Defaults.apply(hud);
            config.load(hud);
            dev.sui.config.VideoOptions.packFeatureDefaults();
        }
        catch (Throwable error) { reportOnce("HUD initialization", error); }
    }

    public static HudManager hud() { return hud; }

    /**
     * Adds the keys on the first tick, as the settings object does not exist while the mod initializes.
     */
    private static void ensureKeys() {
        if (menuKey != null) return;
        try {
            Minecraft mc = Minecraft.getMinecraft();
            if (mc.gameSettings == null) return;
            KeyBinding menu = new KeyBinding(dev.sui.gui.MenuKey.DESCRIPTION, Keyboard.KEY_RSHIFT, "Sapphire");
            KeyBinding profile = new KeyBinding("Toggle FPS profiler", Keyboard.KEY_NONE, "FPS Profiler");
            chatKey = new KeyBinding("Show or hide chat", Keyboard.KEY_NONE, "Sapphire");
            // once only, as every try would add another copy of the keys
            menuKey = menu;
            profileKey = profile;
            dev.sui.gui.MenuKey.register(mc.gameSettings, new java.io.File(mc.mcDataDir, "options.txt"), menu, profile, chatKey);
            dev.sui.gui.MenuKey.use(menu);
        } catch (Throwable error) { reportOnce("key registration", error); }
    }

    public static KeyBinding chatKey() { return chatKey; }

    private static boolean priorityApplied;

    /**
     * Updates what belongs to a replay's picture.
     *
     * <p>A replay ticks at its own speed or not at all, and the rest of {@link #tick} looks at the player's own keys,
     * settings and server.
     */
    private static void replayTick() {
        dev.sui.render.EntityCull.tick();
        try {
            dev.sui.feature.saturation.SaturationModule saturation = dev.sui.feature.Features.get(dev.sui.feature.saturation.SaturationModule.class);
            if (saturation != null) saturation.sync();
        } catch (Throwable error) { reportOnce("saturation in a replay", error); }
        if (hud != null) try { hud.tick(); } catch (Throwable error) { reportOnce("HUD tick", error); }
    }

    private static long nextBackground = System.nanoTime();

    /**
     * Invoked every frame of a replay, as the connections that stay up go on in real time.
     */
    public static void duringReplay() {
        long now = System.nanoTime();
        if (now - nextBackground < 0) return;
        nextBackground = now + 50_000_000L;
        try {
            dev.sui.social.ServerTable.tick();
            dev.sui.social.SapphireNet.tick();
            dev.sui.feature.discord.DiscordStatusModule discord = dev.sui.feature.Features.get(dev.sui.feature.discord.DiscordStatusModule.class);
            if (discord != null) discord.sync();
        } catch (Throwable error) { reportOnce("background work in a replay", error); }
    }

    public static void tick() { if (ReplayState.active) { replayTick(); return; } if (!priorityApplied) { priorityApplied = true; dev.sui.render.GamePriority.apply(dev.sui.config.GlobalOptions.highPriority); dev.sui.config.VideoOptions.startup(); } dev.sui.server.ServerRulesBridge.refresh(); dev.sui.render.EntityCull.tick(); ensureKeys(); keepOurMenuSafely(); noticeServerRules(); try { dev.sui.feature.Features.syncAll(); } catch (Throwable error) { reportOnce("feature sync", error); } if (profileKey != null) try { if (dev.sui.feature.Features.on(dev.sui.feature.profiler.FpsProfilerModule.class)) Profiler.poll(profileKey.getKeyCode(), profileKey.isKeyDown()); } catch (Throwable error) { reportOnce("profiler", error); } if (hud != null) try { hud.tick(); } catch(Throwable error) { reportOnce("HUD tick", error); } if (hud != null) try { dev.sui.gui.MenuKey.tick(Minecraft.getMinecraft()); } catch(Throwable error) { reportOnce("menu key", error); } }

    private static void noticeServerRules() {
        try {
            Minecraft mc = Minecraft.getMinecraft();
            if (mc.theWorld == null || mc.thePlayer == null) return;
            long version = dev.sui.server.ServerRulesBridge.version();
            if (version == noticedRulesVersion) return;
            noticedRulesVersion = version;
            java.util.List<String> items = dev.sui.server.ServerRulesBridge.summary();
            if (!items.isEmpty()) org.apache.logging.log4j.LogManager.getLogger("Sapphire")
                    .debug("Server restrictions: {}", String.join(", ", items));
        } catch (Throwable ignored) { }
    }
    public static void keyPress(int keyCode) { if (hud != null) try { hud.keyPress(keyCode); } catch(Throwable error) { reportOnce("key press", error); } }
    public static void leftClick() { if (hud != null) try { hud.leftClick(); } catch(Throwable error) { reportOnce("CPS click", error); } }
    public static void guiBegin() { if (hud != null) hud.guiBegin(); }
    public static void guiEnd() { if (hud != null) hud.guiEnd(); }
    public static void overlay(float partialTicks) { try { dev.sui.config.Borderless.tick(); } catch (Throwable ignored) { } if (!ReplayState.active) Profiler.indicator(); dev.sui.render.Shapes.captureOverlayState(); if (hud != null) try { hud.render(partialTicks); } catch(Throwable error) { reportOnce("HUD overlay", error); } }
    public static ConfigStore config(){return config;}

    public static GuiScreen replaceScreen(GuiScreen screen) {
        if (!(screen instanceof GuiMainMenu) || screen instanceof SapphireMainMenu) return screen;
        if (vanillaMenuOnce) { vanillaMenuOnce = false; deliberateVanilla = screen; return screen; }
        try { return new SapphireMainMenu(); }
        catch (Throwable error) { reportOnce("main-menu construction", error); return screen; }
    }

    public static void openVanillaMenuOnce() { vanillaMenuOnce = true; }

    /**
     * The vanilla title screen opened with the VANILLA button.
     *
     * <p>Any other vanilla title screen is replaced.
     */
    private static GuiScreen deliberateVanilla;

    /**
     * Replaces a vanilla title screen, however it was reached.
     */
    private static void keepOurMenuSafely() { try { keepOurMenu(); } catch (Throwable error) { reportOnce("menu guard", error); } }

    private static void keepOurMenu() {
        Minecraft mc = Minecraft.getMinecraft();
        GuiScreen cur = mc.currentScreen;
        if (cur instanceof GuiMainMenu && !(cur instanceof SapphireMainMenu) && cur != deliberateVanilla && mc.theWorld == null)
            mc.displayGuiScreen(cur);
    }

    public static synchronized void reportOnce(String area, Throwable error) {
        if (!REPORTED.add(area)) return;
        System.err.println("[SUI] Disabled failing " + area + "; vanilla behavior remains available.");
        error.printStackTrace();
        dev.sui.report.CrashReporter.report(area, error);
    }

    public Sui() { }
}
