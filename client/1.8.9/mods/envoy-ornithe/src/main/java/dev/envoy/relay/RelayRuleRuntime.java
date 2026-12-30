package dev.envoy.relay;

import dev.sapphire.text.T;
import dev.envoy.Envoy;
import dev.envoy.rules.ServerRules;
import java.lang.reflect.Method;
import net.minecraft.client.Minecraft;
import net.minecraft.client.stream.IStream;

/**
 * Applies the rules for the client without changing the player's saved settings.
 */
public final class RelayRuleRuntime {
    private static long revision = -1;
    private static Method refreshRules;
    private static Method syncFeatures;
    private static boolean lookedUp;
    private static boolean shadersBlocked;
    private static final java.util.concurrent.atomic.AtomicReference<Prompt> PROMPT = new java.util.concurrent.atomic.AtomicReference<>();
    private static String confirmedCommand;

    private RelayRuleRuntime() { }

    public static boolean interceptChat(String message) {
        if (!RelayBridge.isActive() || !RelayRules.competitiveCommand(message)) return false;
        if (message.equals(confirmedCommand)) {
            confirmedCommand = null;
            return false;
        }
        PROMPT.compareAndSet(null, new Prompt(message, RelayServices.generation()));
        return true;
    }

    private static void showPrompt(final Prompt prompt) {
        final Minecraft client = Minecraft.getMinecraft();
        if (prompt.generation != RelayServices.generation() || !RelayBridge.isActive()) {
            PROMPT.compareAndSet(prompt, null);
            return;
        }
        prompt.shown = true;
        final net.minecraft.client.gui.GuiScreen previous = client.currentScreen;
        client.displayGuiScreen(new net.minecraft.client.gui.GuiYesNo(new net.minecraft.client.gui.GuiYesNoCallback() {
            @Override public void confirmClicked(boolean leave, int id) {
                if (!PROMPT.compareAndSet(prompt, null)) return;
                client.displayGuiScreen(previous);
                if (leave && prompt.generation == RelayServices.generation()
                        && RelayBridge.isActive() && client.thePlayer != null) {
                    confirmedCommand = prompt.message;
                    try { client.thePlayer.sendChatMessage(prompt.message); }
                    finally { confirmedCommand = null; }
                }
            }
        }, T.t("Leave the current match?"), T.t("This server asks you to confirm before leaving."), T.t("Leave"), T.t("Stay"), 0) {
            @Override public void onGuiClosed() {
                PROMPT.compareAndSet(prompt, null);
                super.onGuiClosed();
            }
        });
    }

    public static void tick() {
        if (!RelayRules.active()) return;
        if (revision != ServerRules.version()) rulesChanged();
        Prompt prompt = PROMPT.get();
        if (prompt != null && !prompt.shown) showPrompt(prompt);
        if (RelayRules.broadcastingBlocked()) {
            IStream stream = Minecraft.getMinecraft().getTwitchStream();
            if (stream != null && stream.isBroadcasting()) stream.stopBroadcasting();
        }
    }

    public static void rulesChanged() {
        if (!lookedUp) {
            lookedUp = true;
            try {
                refreshRules = Class.forName("dev.sui.server.ServerRulesBridge").getMethod("refresh");
                syncFeatures = Class.forName("dev.sui.feature.Features").getMethod("syncAll");
            } catch (ReflectiveOperationException absent) {
                refreshRules = null;
                syncFeatures = null;
            }
        }
        try {
            if (refreshRules != null) refreshRules.invoke(null);
            if (syncFeatures != null) syncFeatures.invoke(null);
        } catch (ReflectiveOperationException failure) {
            Envoy.problem("Elevate rules", failure);
            RelayBridge.abort(T.t("The server's required settings could not be applied. Reconnect to try again."));
        }
        boolean blockShaders = RelayRules.flag("disable-shaders");
        if (blockShaders != shadersBlocked) {
            shadersBlocked = blockShaders;
            reloadShaders(blockShaders);
        }
        revision = ServerRules.version();
    }

    private static void reloadShaders(boolean required) {
        try {
            Class<?> iris = Class.forName("net.irisshaders.iris.Iris", false, Envoy.class.getClassLoader());
            iris.getMethod("reload").invoke(null);
        } catch (ClassNotFoundException absent) {
            // there are no shader packs of Iris
        } catch (ReflectiveOperationException failure) {
            Envoy.problem("Elevate shader rule", failure);
            if (required) RelayBridge.abort(T.t("The server requires shaders to be disabled. Turn shaders off and reconnect."));
        }
    }

    public static void reset() {
        PROMPT.set(null);
        confirmedCommand = null;
        rulesChanged();
        revision = -1;
    }

    private static final class Prompt {
        final String message;
        final long generation;
        boolean shown;
        Prompt(String message, long generation) { this.message = message; this.generation = generation; }
    }
}
