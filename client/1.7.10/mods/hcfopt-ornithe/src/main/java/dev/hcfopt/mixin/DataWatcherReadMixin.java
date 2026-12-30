package dev.hcfopt.mixin;

import dev.hcfopt.HcfOptHooks;
import net.minecraft.client.particle.EntityFX;
import net.minecraft.entity.DataWatcher;
import net.minecraft.entity.DataWatcher$WatchableObject;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

/**
 * Reads the synced data of a client entity on the game thread without the read lock and the boxed map lookup.
 *
 * <p>Every getter (health, flags, potion color) takes the lock and looks the id up in a {@code HashMap<Integer, ...>},
 * dozens of times per entity per tick. A client entity's data only changes on the game thread, so a read there cannot
 * overlap a write.
 *
 * <p>Entries never change once added, so each data object keeps them in an array by id. Reads from any other thread, of
 * server entities or of ids not added through {@code addObject} take the game's own path.
 *
 * <p>{@code -Dsapphire.watchercheck=true} compares every fast read with the game's lookup.
 */
@Mixin(DataWatcher.class)
abstract class DataWatcherReadMixin {
    @Shadow private Map watchedObjects;
    /**
     * The entity this data belongs to, or null for a detached copy.
     */
    @Shadow private Entity f_08112890;

    @Unique private DataWatcher$WatchableObject[] hcfopt$byId;

    @Inject(method = "addObject", at = @At("RETURN"), require = 0)
    private void hcfopt$rememberAdded(int id, Object value, CallbackInfo ci) {
        hcfopt$remember(id);
    }

    @Inject(method = "addObjectByDataType", at = @At("RETURN"), require = 0)
    private void hcfopt$rememberAddedByType(int id, int type, CallbackInfo ci) {
        hcfopt$remember(id);
    }

    @Unique
    private void hcfopt$remember(int id) {
        if (id < 0 || id >= 32) return;
        DataWatcher$WatchableObject[] byId = hcfopt$byId;
        // particles only use the two base entries of Entity, and any other id uses the original map
        if (byId == null) hcfopt$byId = byId = new DataWatcher$WatchableObject[f_08112890 instanceof EntityFX ? 2 : 32];
        if (id < byId.length) byId[id] = (DataWatcher$WatchableObject) watchedObjects.get(id);
    }

    @Shadow
    private DataWatcher$WatchableObject getWatchedObject(int id) {
        throw new AssertionError();
    }

    // a cancellable injection into getWatchedObject itself would allocate a callback for every read
    @Redirect(method = {
        "getWatchableObjectByte", "getWatchableObjectShort", "getWatchableObjectInt",
        "getWatchableObjectFloat", "getWatchableObjectString", "getWatchableObjectItemStack",
        "updateObject", "setObjectWatched"
    }, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/entity/DataWatcher;getWatchedObject(I)Lnet/minecraft/entity/DataWatcher$WatchableObject;"),
        require = 8)
    private DataWatcher$WatchableObject hcfopt$fastRead(DataWatcher watcher, int id) {
        DataWatcher$WatchableObject[] byId = hcfopt$byId;
        if (byId == null || id < 0 || id >= byId.length || !HcfOptHooks.fastWatcherReads) return getWatchedObject(id);
        Entity owner = f_08112890;
        if (owner == null || owner.worldObj == null || !owner.worldObj.isRemote || Thread.currentThread() != HcfOptHooks.clientThread) return getWatchedObject(id);
        DataWatcher$WatchableObject found = byId[id];
        if (found == null) return getWatchedObject(id);
        if (HcfOptHooks.WATCHER_CHECK) HcfOptHooks.checkWatcherRead(found, watchedObjects.get(id));
        return found;
    }
}
