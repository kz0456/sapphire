package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sapphire.replay.ReplayState;
import dev.sui.chat.ChatAccess;
import dev.sui.chat.ChatScale;
import dev.sui.chat.PlainText;
import dev.sui.chat.WholeMessage;
import dev.sui.feature.chat.ChatModule;
import dev.sui.render.WholePixels;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ChatLine;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiNewChat;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.IChatComponent;
import net.minecraft.util.MathHelper;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Applies the options of the {@link ChatModule}, and finds the message under the mouse for copying.
 */
@Mixin(GuiNewChat.class)
public abstract class ChatFeaturesMixin implements ChatAccess {
  @Shadow @Final private Minecraft mc;
  @Shadow @Final private List<ChatLine> chatLines;
  @Shadow @Final private List<ChatLine> drawnChatLines;
  @Shadow private int scrollPos;
  @Shadow public abstract boolean getChatOpen();

  @Unique private String sui$lastText;
  @Unique private int sui$count;
  /**
   * How many wrapped lines of drawnChatLines the last message took.
   *
   * <p>They are at the front, newest first.
   */
  @Unique private int sui$lastLines;
  @Unique private ChatLine sui$firstBefore;
  @Unique private boolean sui$reprinting;

  /**
   * Skips drawing hidden chat while playing.
   *
   * <p>An open chat is drawn as always, with all messages. The HUD editor draws the chat itself.
   */
  @Inject(method = "drawChat", at = @At("HEAD"), cancellable = true, require = 0)
  private void sui$hidden(int updateCounter, CallbackInfo ci) {
    if (ChatModule.hidden() && !getChatOpen() || dev.sui.Sui.hud() != null && dev.sui.Sui.hud().editorOpen()) ci.cancel();
  }

  @Unique
  private float sui$scaled(float vanilla) {
    ChatModule module = ChatModule.active();
    return module == null || vanilla <= 0 ? vanilla : vanilla * module.scale.get();
  }

  @ModifyReturnValue(method = "getChatScale", at = @At("RETURN"), require = 0)
  private float sui$scale(float vanilla) {
    return sui$scaled(vanilla);
  }

  @ModifyReturnValue(method = "getChatWidth", at = @At("RETURN"), require = 0)
  private int sui$width(int width) {
    float vanilla = this.mc.gameSettings.chatScale, scale = sui$scaled(vanilla);
    if (scale == vanilla) return width;
    return ChatScale.width(width, vanilla, scale, new net.minecraft.client.gui.ScaledResolution(this.mc).getScaledWidth());
  }

  @ModifyReturnValue(method = "getLineCount", at = @At("RETURN"), require = 0)
  private int sui$lines(int lines) {
    float vanilla = this.mc.gameSettings.chatScale, scale = sui$scaled(vanilla);
    float[] place = sui$place();
    if (scale <= 0 || scale == vanilla && place == null) return lines;
    return ChatScale.lines(lines, scale, place == null ? new net.minecraft.client.gui.ScaledResolution(this.mc).getScaledHeight() - ChatScale.UNDER : place[1]);
  }

  /**
   * Returns the left and bottom edge the player gave the chat, or null where the game puts it.
   */
  @Unique
  private float[] sui$place() {
    ChatModule module = ChatModule.active();
    return module == null ? null : module.place(getChatOpen());
  }

  /**
   * Returns how far the chat is from where the game puts it, to the right and down in GUI units.
   */
  @Unique
  private float[] sui$moved() {
    float[] place = sui$place();
    if (place == null) return new float[2];
    return new float[] {place[0] - ChatScale.LEFT, place[1] - (new net.minecraft.client.gui.ScaledResolution(this.mc).getScaledHeight() - ChatScale.UNDER)};
  }

  /**
   * Draws the chat where the player put it, and with even pixels at any scale.
   */
  @WrapMethod(method = "drawChat", require = 0)
  private void sui$placed(int updateCounter, Operation<Void> original) {
    boolean open = getChatOpen();
    // the lines are newest first, and the game hides them after 10 seconds
    if (this.drawnChatLines.isEmpty() || !open && updateCounter - this.drawnChatLines.get(0).getUpdatedCounter() >= 200) {
      original.call(updateCounter);
      return;
    }
    GuiNewChat chat = (GuiNewChat) (Object) this;
    ScaledResolution resolution = new net.minecraft.client.gui.ScaledResolution(this.mc);
    float[] moved = sui$moved();
    float scale = chat.getChatScale(), factor = WholePixels.factor(scale * resolution.getScaleFactor());
    if (factor == 1) {
      GlStateManager.pushMatrix();
      GlStateManager.translate(moved[0], moved[1], 0);
      original.call(updateCounter);
      GlStateManager.popMatrix();
      return;
    }
    int screen = resolution.getScaledHeight();
    float left = ChatScale.LEFT + moved[0], bottom = screen - ChatScale.UNDER + moved[1];
    // the scroll bar is left of the lines, and a line that slides in starts below them
    float side = 6 * scale, width = chat.getChatWidth() + 2 * side, height = (chat.getLineCount() + 1) * ChatScale.LINE * scale;
    GlStateManager.pushMatrix();
    // the game has moved everything to where the chat starts
    GlStateManager.translate(0, 48 - screen, 0);
    WholePixels.draw(left - side, bottom - height, width + side, height + side, left, bottom, factor, () -> {
      GlStateManager.pushMatrix();
      GlStateManager.translate(moved[0], screen - 48 + moved[1], 0);
      original.call(updateCounter);
      GlStateManager.popMatrix();
    });
    GlStateManager.popMatrix();
  }

  @ModifyVariable(method = "getChatComponent", at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 0)
  private int sui$mouseX(int x) {
    return x - Math.round(sui$moved()[0] * new net.minecraft.client.gui.ScaledResolution(this.mc).getScaleFactor());
  }

  @ModifyVariable(method = "getChatComponent", at = @At("HEAD"), argsOnly = true, ordinal = 1, require = 0)
  private int sui$mouseY(int y) {
    return y + Math.round(sui$moved()[1] * new net.minecraft.client.gui.ScaledResolution(this.mc).getScaleFactor());
  }

  /**
   * Changes the dark box behind each line, which is the first drawRect in drawChat.
   *
   * <p>The later ones are the scroll bar.
   */
  @WrapOperation(
      method = "drawChat",
      at = {
        @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiNewChat;drawRect(IIIII)V", ordinal = 0),
        @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Gui;drawRect(IIIII)V", ordinal = 0)
      },
      require = 0)
  private void sui$background(int left, int top, int right, int bottom, int color, Operation<Void> original) {
    ChatModule module = ChatModule.active();
    if (module == null || !module.noBackground.get()) original.call(left, top, right, bottom, color);
  }

  @WrapOperation(
      method = "drawChat",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/FontRenderer;drawStringWithShadow(Ljava/lang/String;FFI)I"),
      require = 0)
  private int sui$shadow(FontRenderer font, String text, float x, float y, int color, Operation<Integer> original) {
    ChatModule module = ChatModule.active();
    if (module == null || module.shadow.get()) return original.call(font, text, x, y, color);
    return font.drawString(text, x, y, color, false);
  }

  @Unique private static final float sui$SLIDE_MS = 160f;
  @Unique private float sui$slideFrom;
  @Unique private long sui$slideAt;
  @Unique private boolean sui$clipping;

  /**
   * Returns how far the lines still have to move, in chat pixels.
   */
  @Unique
  private float sui$slideLeft() {
    float t = (ReplayState.millis() - this.sui$slideAt) / sui$SLIDE_MS;
    if (t < 0f || t >= 1f || this.sui$slideFrom <= 0f) return 0f;
    float rest = 1f - t;
    return this.sui$slideFrom * rest * rest * rest;
  }

  /**
   * Moves new lines up into their place.
   *
   * <p>The area under the chat is clipped so that they do not cross the hotbar.
   */
  @Inject(
      method = "drawChat",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GlStateManager;scale(FFF)V", ordinal = 0, shift = At.Shift.AFTER),
      require = 0)
  private void sui$slideStart(int updateCounter, CallbackInfo ci) {
    ChatModule module = ChatModule.active();
    if (module == null || !module.smooth.get() || this.scrollPos != 0) return;
    float left = sui$slideLeft();
    if (left <= 0f) return;
    GlStateManager.translate(0f, left, 0f);
    WholePixels.clipBelow(Math.round((ChatScale.UNDER - sui$moved()[1]) * new ScaledResolution(this.mc).getScaleFactor()));
    this.sui$clipping = true;
  }

  @Inject(method = "drawChat", at = @At("RETURN"), require = 0)
  private void sui$slideEnd(int updateCounter, CallbackInfo ci) {
    if (!this.sui$clipping) return;
    this.sui$clipping = false;
    GL11.glDisable(GL11.GL_SCISSOR_TEST);
  }

  @ModifyConstant(method = "setChatLine", constant = @Constant(intValue = 100), require = 0)
  private int sui$historyLimit(int vanilla) {
    ChatModule module = ChatModule.active();
    return module != null && module.longHistory.get() ? ChatModule.LONG_HISTORY : vanilla;
  }

  @Unique private static final java.text.SimpleDateFormat sui$CLOCK = new java.text.SimpleDateFormat("HH:mm");

  /**
   * Applies the options to a new line.
   *
   * <p>The refresh after a resize passes displayOnly, and those lines already have them.
   */
  @WrapMethod(method = "setChatLine", require = 0)
  private void sui$newLine(IChatComponent message, int id, int tick, boolean displayOnly, Operation<Void> original) {
    ChatModule module = displayOnly ? null : ChatModule.active();
    if (module == null) {
      original.call(message, id, tick, displayOnly);
      sui$remember(message);
      return;
    }
    try {
      message = module.onMessage(message);
    } catch (Throwable error) {
      dev.sui.Sui.reportOnce("chat mentions", error);
    }
    // a replayed line is not from now
    if (module.timestamps.get() && !ReplayState.active) {
      IChatComponent stamped = new ChatComponentText("\u00a77[" + sui$CLOCK.format(new java.util.Date()) + "] \u00a7r");
      stamped.appendSibling(message);
      message = stamped;
    }
    ChatLine newest = this.drawnChatLines.isEmpty() ? null : this.drawnChatLines.get(0);
    original.call(message, id, tick, displayOnly);
    sui$remember(message);
    if (!module.smooth.get() || this.sui$reprinting || this.scrollPos != 0) return;
    int added = 0;
    while (added < this.drawnChatLines.size() && this.drawnChatLines.get(added) != newest) added++;
    this.sui$slideFrom = sui$slideLeft() + added * this.mc.fontRendererObj.FONT_HEIGHT;
    this.sui$slideAt = ReplayState.millis();
  }

  /**
   * Gives the new lines, which are at the front, the message they were wrapped from.
   */
  @Unique
  private void sui$remember(IChatComponent message) {
    for (ChatLine line : this.drawnChatLines) {
      WholeMessage part = (WholeMessage) line;
      if (part.sui$whole() != null) return;
      part.sui$whole(message);
    }
  }

  /**
   * Returns what makes two messages the same for stacking: the text and every click target in it.
   *
   * <p>Screenshot lines read the same but open different files, so they never stack.
   */
  @Unique
  private static String sui$stackKey(IChatComponent message) {
    StringBuilder key = new StringBuilder(message.getFormattedText());
    for (Object part : message) {
      net.minecraft.event.ClickEvent click = ((IChatComponent) part).getChatStyle().getChatClickEvent();
      if (click != null) key.append('|').append(click.getValue());
    }
    return key.toString();
  }

  @Inject(method = "printChatMessageWithOptionalDeletion", at = @At("HEAD"), cancellable = true, require = 0)
  private void sui$stack(IChatComponent message, int id, CallbackInfo ci) {
    if (!this.sui$reprinting && message != null) dev.sui.feature.duelinfo.DuelTracker.chatLine(message.getUnformattedText());
    this.sui$firstBefore = this.drawnChatLines.isEmpty() ? null : this.drawnChatLines.get(0);
    ChatModule module = ChatModule.active();
    if (module == null || !module.stack.get() || id != 0 || this.sui$reprinting) return;
    String text = sui$stackKey(message);
    if (text.equals(this.sui$lastText)
        && this.sui$lastLines > 0
        && this.drawnChatLines.size() >= this.sui$lastLines
        && !this.chatLines.isEmpty()) {
      this.sui$count++;
      for (int i = 0; i < this.sui$lastLines; i++) this.drawnChatLines.remove(0);
      this.chatLines.remove(0);
      IChatComponent stacked = message.createCopy();
      stacked.appendSibling(new ChatComponentText(" §7[x" + this.sui$count + "]"));
      this.sui$reprinting = true;
      try {
        ((GuiNewChat) (Object) this).printChatMessageWithOptionalDeletion(stacked, 0);
      } finally {
        this.sui$reprinting = false;
      }
      ci.cancel();
      return;
    }
    this.sui$lastText = text;
    this.sui$count = 1;
  }

  @Inject(method = "printChatMessageWithOptionalDeletion", at = @At("RETURN"), require = 0)
  private void sui$countLines(IChatComponent message, int id, CallbackInfo ci) {
    if (id != 0) return;
    int n = 0;
    while (n < this.drawnChatLines.size() && this.drawnChatLines.get(n) != this.sui$firstBefore) n++;
    this.sui$lastLines = n;
  }

  @Inject(method = "clearChatMessages", at = @At("HEAD"), require = 0)
  private void sui$forget(CallbackInfo ci) {
    this.sui$lastText = null;
    this.sui$count = 0;
    this.sui$lastLines = 0;
  }

  @Override
  public List<String> sui$newest(int count) {
    List<String> out = new java.util.ArrayList<>();
    for (ChatLine line : this.drawnChatLines) {
      if (out.size() >= count) break;
      out.add(line.getChatComponent().getFormattedText());
    }
    return out;
  }

  @Override
  public String sui$messageAt(int rawMouseX, int rawMouseY) {
    ScaledResolution resolution = new ScaledResolution(this.mc);
    GuiNewChat chat = (GuiNewChat) (Object) this;
    int scale = resolution.getScaleFactor();
    float chatScale = chat.getChatScale();
    rawMouseX = sui$mouseX(rawMouseX);
    rawMouseY = sui$mouseY(rawMouseY);
    int x = MathHelper.floor_float((rawMouseX / scale - 3) / chatScale);
    int y = MathHelper.floor_float((rawMouseY / scale - 27) / chatScale);
    if (x < 0 || y < 0) return null;
    int visible = Math.min(chat.getLineCount(), this.drawnChatLines.size());
    int font = this.mc.fontRendererObj.FONT_HEIGHT;
    if (x > MathHelper.floor_float(chat.getChatWidth() / chatScale) || y >= font * visible + visible) return null;
    int index = y / font + this.scrollPos;
    if (index < 0 || index >= this.drawnChatLines.size()) return null;
    IChatComponent message = ((WholeMessage) this.drawnChatLines.get(index)).sui$whole();
    if (message == null) return null;
    ChatModule module = ChatModule.active();
    return module != null && module.copyCodes.get() ? PlainText.coded(message.getFormattedText()) : PlainText.of(message.getUnformattedText());
  }
}
