package dev.envoy.relay;

import com.google.protobuf.ByteString;
import com.google.protobuf.Value;
import dev.envoy.Envoy;
import java.util.Map;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.MovingObjectPosition;
import net.fabricmc.loader.api.FabricLoader;

/**
 * What an add-on does on the current Elevate play connection. This one does nothing.
 *
 * <p>Sapphire's releases include an add-on whose source is not public. It registers itself under the {@link #KEY}
 * entrypoint. Without one, Elevate is joined like any other server.
 */
public class RelayLink {
    public static final String KEY = "envoy:relay";

    private static volatile RelayLink current;

    public static RelayLink get() {
        RelayLink link = current;
        if (link == null) current = link = find();
        return link;
    }

    private static RelayLink find() {
        try {
            for (RelayLink link : FabricLoader.getInstance().getEntrypoints(KEY, RelayLink.class)) return link;
        } catch (RuntimeException | LinkageError failure) {
            Envoy.problem("Elevate add-on", failure);
        }
        return new RelayLink();
    }

    /**
     * Whether an add-on takes care of Elevate.
     */
    public boolean present() { return false; }

    /**
     * The client brand to send to the server.
     */
    public String brand() { throw new UnsupportedOperationException(); }

    /**
     * The body of the message that introduces the client to the server.
     */
    public ByteString handshake() { throw new UnsupportedOperationException(); }

    /**
     * Invoked on the game thread when the connection is ready.
     */
    public void connected(String host) { }

    /**
     * Invoked on the game thread after the connection has ended.
     */
    public void disconnected() { }

    /**
     * Stop outstanding requests of the connection. This can be invoked from any thread.
     */
    public void stop() { }

    /**
     * Handle a message from the server.
     *
     * @return Whether the message was handled.
     */
    public boolean receive(String type, ByteString value) { return false; }

    /**
     * Invoked when the server changes one of its settings.
     */
    public void configure(String module, boolean enabled, Map<String, Value> properties) { }

    /**
     * Invoked when a mod setting or a server rule may have changed.
     */
    public void settingsChanged() { }

    /**
     * Invoked every game tick of the connection.
     */
    public void tick() { }

    /**
     * Invoked when a screen opens, or with null when it closes.
     */
    public void onGuiOpen(GuiScreen screen) { }

    /**
     * Invoked after vanilla has chosen the hit result for this rendered frame.
     */
    public void captureAttackRay(float partialTicks) { }

    /**
     * Invoked for the attack packet, before the controller enqueues it.
     */
    public void onAttack(EntityPlayer attacker, Entity target) { }

    /**
     * Invoked for the controller's main-hand item-use packet.
     */
    public void onUseItem(EntityPlayer player) { }

    /**
     * Whether {@link #onBucketUse} is needed, as it costs a ray trace.
     */
    public boolean wantsBucketUse() { return false; }

    /**
     * Invoked with the result of the bucket's own ray trace, including a null result on a miss.
     */
    public void onBucketUse(EntityPlayer player, MovingObjectPosition hit) { }
}
