package dev.envoy.relay;

import com.google.protobuf.ByteString;
import dev.envoy.Envoy;
import dev.envoy.module.combat.CombatModule;
import dev.envoy.module.combat.CombatProtocol;
import dev.envoy.module.combat.CombatState;
import dev.envoy.net.VesperNetwork;
import dev.envoy.net.RelayScope;
import dev.envoy.rules.ServerRules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.network.NetworkManager;

/**
 * Runs on the game thread after the connection was checked.
 */
public final class RelayServices {
    private static volatile long generation;
    private static final String CONFIG = "lunarclient.apollo.configurable.v1.ConfigurableSettings";
    private static final String OVERRIDE = "lunarclient.apollo.configurable.v1.OverrideConfigurableSettingsMessage";
    private static final String RESET = "lunarclient.apollo.configurable.v1.ResetConfigurableSettingsMessage";

    private RelayServices() { }

    public static long generation() { return generation; }

    /**
     * Returns the session.
     *
     * <p>Controls that depend on the server need the live connection, and never an entry remembered from the server list.
     */
    public static Object tempoSession() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || !mc.isCallingFromMinecraftThread() || mc.theWorld == null || mc.thePlayer == null
                || mc.thePlayer.worldObj != mc.theWorld || mc.isSingleplayer() || mc.isIntegratedServerRunning()) return null;
        NetHandlerPlayClient handler = mc.getNetHandler();
        if (handler == null) return null;
        NetworkManager manager = handler.getNetworkManager();
        if (manager == null || manager.getNetHandler() != handler || manager.isLocalChannel()
                || !VesperNetwork.getInstance().isCurrentConnection(manager)) return null;
        return RelayBridge.playSession(manager, mc.theWorld);
    }

    public static void onConnected(String host) {
        if (!RelayScope.matches(host) || !RelayBridge.isActive()) return;
        generation++;
        RelayLink.get().stop();
        RelayRules.begin();
        CombatModule.resetFeatures();
        RelayLink.get().connected(host);
    }

    public static void onDisconnected() {
        generation++;
        RelayLink.get().disconnected();
        RelayRules.end();
        CombatModule.resetFeatures();
        ServerRules.resetVesper();
        CombatState.clearServer();
        RelayRuleRuntime.reset();
    }

    public static boolean receive(String type, ByteString value) {
        if (!RelayBridge.isActive() || !RelayRules.active()) return false;
        try {
            if (CONFIG.equals(type)) {
                apply(CombatProtocol.parseConfigurable(value.toByteArray()));
                RelayRuleRuntime.rulesChanged();
                RelayLink.get().settingsChanged();
                return true;
            }
            if (OVERRIDE.equals(type)) {
                for (CombatProtocol.Configurable setting : CombatProtocol.parseOverride(value.toByteArray())) {
                    apply(setting);
                }
                RelayRuleRuntime.rulesChanged();
                RelayLink.get().settingsChanged();
                return true;
            }
            if (RESET.equals(type)) {
                ServerRules.resetVesper();
                CombatState.clearServer();
                CombatModule.resetFeatures();
                RelayLink.get().receive(type, value);
                RelayRuleRuntime.rulesChanged();
                RelayLink.get().settingsChanged();
                return true;
            }
            return RelayLink.get().receive(type, value);
        } catch (Exception failure) {
            Envoy.problem("Elevate message", failure);
            return true;
        }
    }

    private static void apply(CombatProtocol.Configurable setting) {
        CombatModule.apply(setting);
        RelayLink.get().configure(setting.module, setting.enable, setting.properties);
    }

    public static void onGuiOpen(GuiScreen screen) {
        if (RelayBridge.isActive()) RelayLink.get().onGuiOpen(screen);
    }

    public static void tick() {
        if (!RelayBridge.isActive()) {
            if (RelayRules.active()) onDisconnected();
            return;
        }
        RelayRuleRuntime.tick();
        RelayLink.get().tick();
    }
}
