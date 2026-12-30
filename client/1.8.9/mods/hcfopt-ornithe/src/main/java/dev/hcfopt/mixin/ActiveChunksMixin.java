package dev.hcfopt.mixin;

import dev.hcfopt.ActiveChunkWindow;
import dev.hcfopt.HcfOptHooks;
import dev.hcfopt.HcfOptMod;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.profiler.Profiler;
import net.minecraft.util.BlockPos;
import net.minecraft.util.MathHelper;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Keeps the client's active chunk list until the local player changes chunk (see {@link ActiveChunkWindow}).
 *
 * <p>The cave sound countdown and the random light check next to a player run as in the game. Server worlds are left
 * alone, and Sarcio's version is used when it is loaded.
 */
@Mixin(World.class)
abstract class ActiveChunksMixin {
    @Shadow protected Set<ChunkCoordIntPair> activeChunkSet;
    @Shadow private int ambientTickCountdown;
    @Shadow @Final public boolean isRemote;
    @Shadow @Final public Random rand;
    @Shadow @Final public Profiler theProfiler;
    @Shadow @Final public List<EntityPlayer> playerEntities;

    @Shadow protected abstract int getRenderDistanceChunks();

    @Shadow public abstract boolean checkLight(BlockPos pos);

    @Unique private ActiveChunkWindow hcfopt$window;

    @Inject(method = "setActivePlayerChunksAndCheckLight", at = @At("HEAD"), cancellable = true, require = 0)
    private void hcfopt$localActiveChunks(CallbackInfo ci) {
        if (!isRemote || !HcfOptHooks.activeChunkCache()) return;
        EntityPlayer local = Minecraft.getMinecraft().thePlayer;
        if (local == null || local.worldObj != (Object) this) return;
        try {
            if (hcfopt$window == null) hcfopt$window = new ActiveChunkWindow();
            int chunkX = ActiveChunkWindow.chunk(local.posX);
            int chunkZ = ActiveChunkWindow.chunk(local.posZ);
            int radius = ActiveChunkWindow.radius(getRenderDistanceChunks());
            if (hcfopt$window.stale(chunkX, chunkZ, radius, activeChunkSet.size())) {
                theProfiler.startSection("buildList");
                activeChunkSet.clear();
                for (int x = -radius; x <= radius; x++) {
                    for (int z = -radius; z <= radius; z++) activeChunkSet.add(new ChunkCoordIntPair(chunkX + x, chunkZ + z));
                }
                hcfopt$window.rebuilt(chunkX, chunkZ, radius);
                theProfiler.endSection();
            }
        } catch (Throwable t) {
            HcfOptMod.problemOnce("active-chunks", t);
            hcfopt$window = null;
            // the game's own method runs and rebuilds the list in full
            return;
        }
        if (ambientTickCountdown > 0) ambientTickCountdown--;
        theProfiler.startSection("playerCheckLight");
        if (!playerEntities.isEmpty()) {
            EntityPlayer player = playerEntities.get(rand.nextInt(playerEntities.size()));
            int x = MathHelper.floor_double(player.posX) + rand.nextInt(11) - 5;
            int y = MathHelper.floor_double(player.posY) + rand.nextInt(11) - 5;
            int z = MathHelper.floor_double(player.posZ) + rand.nextInt(11) - 5;
            checkLight(new BlockPos(x, y, z));
        }
        theProfiler.endSection();
        ci.cancel();
    }
}
