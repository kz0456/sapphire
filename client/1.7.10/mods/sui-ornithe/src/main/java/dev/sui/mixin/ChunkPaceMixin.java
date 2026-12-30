package dev.sui.mixin;

import dev.sapphire.replay.ReplayState;
import dev.sui.config.GlobalOptions;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.entity.EntityLivingBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Runs chunk rebuilds only on every nth frame, for "Lazy chunk loading".
 *
 * <p>Returning true tells the render loop that there is nothing left to update. A block that changes near the player is
 * shown on the first frame it is ready.
 */
@Mixin(RenderGlobal.class)
public abstract class ChunkPaceMixin {
  private static final int NEAR = 24;

  /**
   * How long rebuilds run every frame after a block changed, which is enough for a worker to finish the section.
   */
  private static final long HURRY_NANOS = 100_000_000L;
  private static int sui$frame;
  private static boolean sui$hurry;
  private static long sui$changed;

  /**
   * Invoked for a single changed block.
   *
   * <p>A loading chunk comes through markBlockRangeForRenderUpdate.
   */
  @Inject(method = "markBlockForUpdate", at = @At("HEAD"), require = 0)
  private void sui$blockChanged(int x, int y, int z, CallbackInfo ci) {
    EntityLivingBase viewer = Minecraft.getMinecraft().renderViewEntity;
    if (viewer == null || Math.abs(viewer.posX - x) > NEAR || Math.abs(viewer.posZ - z) > NEAR) return;
    sui$hurry = true;
    sui$changed = System.nanoTime();
  }

  @Inject(method = "updateRenderers", at = @At("HEAD"), cancellable = true, require = 0)
  private void sui$pace(EntityLivingBase viewer, boolean fast, CallbackInfoReturnable<Boolean> cir) {
    int every = GlobalOptions.chunkPaceEvery();
    if (every <= 1 || ReplayState.exporting) return;
    if (sui$hurry && System.nanoTime() - sui$changed >= HURRY_NANOS) sui$hurry = false;
    if (!sui$hurry && ++sui$frame % every != 0) cir.setReturnValue(Boolean.TRUE);
  }
}
