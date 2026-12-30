package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sui.input.SlotOrder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.multiplayer.PlayerControllerMP;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.player.InventoryPlayer;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Applies the hotbar keys in the order they were pressed, see {@link SlotOrder}, and tells the server about a new slot
 * in the tick it was chosen.
 *
 * <p>The game only does the latter if a click follows in the same tick. The server applies a weapon's damage from the
 * movement packet after the change, so a hit in that tick would otherwise use the damage of the previous item.
 */
@Mixin(Minecraft.class)
public abstract class HeldItemMixin {
  @Shadow public PlayerControllerMP playerController;
  @Shadow public GameSettings gameSettings;
  /**
   * The slot before the hotbar keys of this tick, or -1 while none has changed it, which includes those of a spectator.
   */
  @Unique private int sui$slotBefore;

  @Inject(method = "runTick", at = @At("HEAD"), require = 1)
  private void sui$newTick(CallbackInfo ci) {
    sui$slotBefore = -1;
    SlotOrder.tick();
  }

  /**
   * Receives each press, which both input loops of the tick pass to its key binding here.
   */
  @WrapOperation(method = "runTick", at = @At(value = "INVOKE",
      target = "Lnet/minecraft/client/settings/KeyBinding;onTick(I)V"), require = 1)
  private void sui$press(int code, Operation<Void> original) {
    long time = code < 0 ? Mouse.getEventNanoseconds() : Keyboard.getEventNanoseconds();
    if (code == gameSettings.keyBindAttack.getKeyCode() || code == gameSettings.keyBindUseItem.getKeyCode()) {
      SlotOrder.click(time);
    } else if (code != 0) {
      KeyBinding[] hotbar = gameSettings.keyBindsHotbar;
      for (int i = 0; i < hotbar.length; i++) if (code == hotbar[i].getKeyCode()) SlotOrder.slot(i, time);
    }
    original.call(code);
  }

  @WrapOperation(method = "runTick", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD,
      target = "Lnet/minecraft/entity/player/InventoryPlayer;currentItem:I"), require = 1)
  private void sui$hotbarKey(InventoryPlayer inventory, int slot, Operation<Void> original) {
    if (sui$slotBefore < 0) sui$slotBefore = inventory.currentItem;
    original.call(inventory, slot);
  }

  /**
   * Runs right after the hotbar keys and the wheel, and before the drop key and the clicks.
   */
  @Inject(method = "runTick", at = @At(value = "FIELD", ordinal = 0,
      target = "Lnet/minecraft/client/settings/GameSettings;chatVisibility:Lnet/minecraft/entity/player/EntityPlayer$EnumChatVisibility;"),
      require = 1)
  private void sui$sendHeldItem(CallbackInfo ci) {
    EntityPlayerSP player = Minecraft.getMinecraft().thePlayer;
    if (player == null || playerController == null) return;
    if (sui$slotBefore >= 0 && SlotOrder.any()) player.inventory.currentItem = SlotOrder.forClicks(sui$slotBefore);
    ((HeldItemInvoker) playerController).sui$sendHeldItem();
  }

  /**
   * Changes the slot after the clicks.
   *
   * <p>The server is told in the next tick, as the click was still made with the other item.
   */
  @Inject(method = "runTick", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
      target = "Lnet/minecraft/client/Minecraft;sendClickBlockToController(Z)V"), require = 1)
  private void sui$slotAfterClicks(CallbackInfo ci) {
    EntityPlayerSP player = Minecraft.getMinecraft().thePlayer;
    int slot = sui$slotBefore < 0 ? -1 : SlotOrder.afterClicks();
    if (player != null && slot >= 0) player.inventory.currentItem = slot;
  }
}
