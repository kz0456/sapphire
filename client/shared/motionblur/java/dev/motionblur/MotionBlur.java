package dev.motionblur;

import dev.sapphire.text.T;
import java.io.File;
import java.util.Arrays;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.util.ChatComponentText;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.input.Keyboard;

public final class MotionBlur implements ClientModInitializer {
    public static final Logger LOG = LogManager.getLogger("MotionBlur");
    private static int lastKey;
    private static final KeyBinding TOGGLE = new KeyBinding("Toggle Motion Blur", Keyboard.KEY_NONE, "Motion Blur");
    private static File configFile;
    private static boolean keyRegistered;
    private static boolean reported;
    private static int lastLook = look();

    @Override
    public void onInitializeClient() {
        try {
            configFile = FabricLoader.getInstance().getConfigDir().resolve("motionblur.json").toFile();
            MotionBlurSettings.apply(MotionBlurConfig.load(configFile));
            TOGGLE.setKeyCode(MotionBlurSettings.toggleKey);
            LOG.info("MotionBlur initialized ({})", MotionBlurSettings.enabled ? "enabled" : "disabled");
        } catch (Throwable t) {
            report("initialization", t);
        }
    }

    public static void tick(Minecraft mc) {
        try {
            if (mc.gameSettings == null) return;
            if (!keyRegistered) registerKey(mc);
            int code = TOGGLE.getKeyCode();
            if (code != lastKey) {
                // the key was changed in the game's controls, which is the new setting
                lastKey = code;
                if (MotionBlurSettings.toggleKey != code) {
                    MotionBlurSettings.toggleKey = code;
                    save();
                }
            } else if (MotionBlurSettings.toggleKey != lastKey) {
                // the key was changed in the settings of this mod
                lastKey = MotionBlurSettings.toggleKey;
                TOGGLE.setKeyCode(lastKey);
                KeyBinding.resetKeyBindingArrayAndHash();
                mc.gameSettings.saveOptions();
            }
            while (TOGGLE.isPressed()) {
                setEnabled(!MotionBlurSettings.enabled);
                save();
                if (mc.thePlayer != null) {
                    mc.ingameGUI.getChatGUI().printChatMessage(new ChatComponentText(
                        T.t(MotionBlurSettings.enabled ? "\u00a77Motion blur: \u00a7aon" : "\u00a77Motion blur: \u00a7coff")));
                }
            }
        } catch (Throwable t) {
            report("tick", t);
        }
    }

    public static void setEnabled(boolean enabled) {
        if (MotionBlurSettings.enabled == enabled) return;
        MotionBlurSettings.enabled = enabled;
        try { BlurRenderer.enabledChanged(enabled); }
        catch (Throwable t) { report("toggle", t); }
    }

    public static void settingsChanged() {
        try {
            MotionBlurSettings.level = AlphaMath.clamp(MotionBlurSettings.level, 0, 10);
            MotionBlurSettings.frameSkip = AlphaMath.clamp(MotionBlurSettings.frameSkip, 1, 10);
            MotionBlurSettings.unityStrength = AlphaMath.clamp(MotionBlurSettings.unityStrength, 1, 10);
            MotionBlurSettings.samples = AlphaMath.clamp(MotionBlurSettings.samples, 4, 32);
            if (look() != lastLook) {
                // the history of the old settings would show for a frame, so start anew and release what is no longer
                // needed
                lastLook = look();
                BlurRenderer.reset();
            }
            save();
        } catch (Throwable t) {
            report("settings", t);
        }
    }

    /**
     * Returns the settings that decide what the history contains, as one number.
     */
    private static int look() {
        return MotionBlurSettings.type * 4 + (MotionBlurSettings.handOnly ? 2 : 0) + (MotionBlurSettings.blurHand ? 1 : 0);
    }

    public static void save() {
        try {
            if (configFile != null) MotionBlurConfig.save(configFile, MotionBlurSettings.snapshot());
        } catch (Throwable t) {
            report("config save", t);
        }
    }

    private static void registerKey(Minecraft mc) {
        KeyBinding[] old = mc.gameSettings.keyBindings;
        KeyBinding[] all = Arrays.copyOf(old, old.length + 1);
        all[old.length] = TOGGLE;
        mc.gameSettings.keyBindings = all;
        TOGGLE.setKeyCode(MotionBlurSettings.toggleKey);
        lastKey = TOGGLE.getKeyCode();
        KeyBinding.resetKeyBindingArrayAndHash();
        keyRegistered = true;
    }

    public static void report(String where, Throwable t) {
        if (!reported) {
            reported = true;
            LOG.error("MotionBlur failed in {}; disabling the effect and carrying on", where, t);
        }
        MotionBlurSettings.enabled = false;
        try { BlurRenderer.release(); } catch (Throwable ignored) { }
    }
}
