package dev.sui.mixin;

import dev.sapphire.text.T;
import dev.sui.chat.ChatAccess;
import dev.sui.feature.chat.ChatModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.gui.GuiNewChat;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.util.ChatComponentText;
import org.lwjgl.input.Mouse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Copies the text of the chat message under the mouse with a button or key.
 */
@Mixin(GuiChat.class)
public abstract class GuiChatMixin {
  @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true, require = 0)
  private void sui$click(int mouseX, int mouseY, int button, CallbackInfo ci) {
    if (button == 0 && dev.sui.Sui.hud() != null && dev.sui.Sui.hud().chatClick() || sui$copy(button - 100)) ci.cancel();
  }

  @Inject(method = "handleMouseInput", at = @At("HEAD"), cancellable = true, require = 0)
  private void sui$wheel(CallbackInfo ci) {
    int wheel = Mouse.getEventDWheel();
    if (wheel != 0 && dev.sui.Sui.hud() != null && dev.sui.Sui.hud().chatWheel(Integer.signum(wheel))) ci.cancel();
  }

  /**
   * Handles a press before it is typed, but only on a message, as the key may be a letter.
   */
  @Inject(method = "keyTyped", at = @At("HEAD"), cancellable = true, require = 0)
  private void sui$key(char typed, int key, CallbackInfo ci) {
    if (key != 0 && sui$copy(key)) ci.cancel();
  }

  /**
   * Returns whether a message was copied.
   */
  @Unique
  private static boolean sui$copy(int code) {
    ChatModule module = ChatModule.active();
    if (module == null || module.copy.code() != code) return false;
    try {
      Minecraft mc = Minecraft.getMinecraft();
      GuiNewChat chat = mc.ingameGUI.getChatGUI();
      String text = ((ChatAccess) chat).sui$messageAt(Mouse.getX(), Mouse.getY());
      if (text == null || text.isEmpty()) return false;
      GuiScreen.setClipboardString(text);
      mc.ingameGUI.setRecordPlaying(new ChatComponentText(T.t("Copied chat message")), false);
      return true;
    } catch (Throwable ignored) {
      // the press behaves like in vanilla
      return false;
    }
  }
}
