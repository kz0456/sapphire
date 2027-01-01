package dev.sui.feature.chat;

import com.google.gson.JsonObject;
import dev.sapphire.replay.HudValues;
import dev.sapphire.replay.ReplayState;
import dev.sui.Sui;
import dev.sui.chat.ChatAccess;
import dev.sui.chat.ChatScale;
import dev.sui.chat.Mentions;
import dev.sui.feature.FeatureModule;
import dev.sui.feature.Features;
import dev.sui.hud.Anchor;
import dev.sui.hud.HudManager;
import dev.sui.hud.HudSpace;
import dev.sui.hud.LayoutMath;
import dev.sui.hud.Setting;
import dev.sui.render.Draw;
import dev.sui.sapphire.Gfx;
import dev.sui.server.ServerRulesBridge;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.IChatComponent;
import net.minecraft.util.ResourceLocation;

/**
 * Changes how chat looks and behaves.
 *
 * <p>While the card is off, new messages do not appear on the screen, but still arrive and show when chat is opened. A
 * server that blocks the mod gives plain vanilla chat.
 */
public final class ChatModule extends FeatureModule implements Features.Synced {
  public final Setting.Slider scale = grouped("Look", add(new Setting.Slider("Scale", 1, 0.5F, 2, 0.001F, "Make chat bigger or smaller")));
  public final Setting.Toggle noBackground = grouped("Look", add(new Setting.Toggle("No chat background", true, "Remove the dark box behind chat lines")));
  public final Setting.Toggle shadow = grouped("Look", add(new Setting.Toggle("Chat text shadow", true, "Drop shadow on chat text")));
  public final Setting.Toggle smooth = grouped("Look", add(new Setting.Toggle("Smooth chat", true, "New messages slide in instead of jumping into place")));
  public final Setting.Toggle highlight = grouped("Mentions", add(new Setting.Toggle("Highlight your name", false, "Your name turns yellow when someone writes it in chat")));
  public final Setting.Toggle mentionSound = grouped("Mentions", add(new Setting.Toggle("Mention sound", true, "Play a sound when someone writes your name in chat")));
  public final Setting.Toggle stack = grouped("Messages", add(new Setting.Toggle("Stack repeated messages", false, "Identical messages in a row become one line with a count")));
  public final Setting.Toggle timestamps = grouped("Messages", add(new Setting.Toggle("Timestamps", false, "A grey [HH:mm] in front of every new message")));
  public final Setting.Toggle longHistory = grouped("Messages", add(new Setting.Toggle("Long chat history", true, "Remember 8192 lines instead of 100")));
  public final Setting.Key copy = grouped("Messages", add(new Setting.Key("Copy message", -99, "Press this on a message in the open chat to copy its text")));
  public final Setting.Toggle copyCodes = grouped("Messages", adv(new Setting.Toggle("Copy color codes", false, "Keep codes like \u00a7c in copied messages")));

  private final Setting.Key toggleKey = grouped("Key", add(new Setting.Key("Show or hide chat", 0,
      "Press this key in game to show or hide chat")));

  /**
   * The number of lines kept with "Long chat history".
   */
  public static final int LONG_HISTORY = 8192;

  private String patternName;
  private Pattern pattern;

  public ChatModule() {
    super("Chat", true);
    defaultLayout(Anchor.BOTTOM_LEFT, 0, DEFAULT_Y);
    copy.onScreen = true;
    toggleKey.bind(new Setting.Key.Binding() {
      @Override public int get() {
        KeyBinding key = Sui.chatKey();
        return key == null ? 0 : key.getKeyCode();
      }

      @Override public void set(int code) {
        KeyBinding key = Sui.chatKey();
        if (key == null || key.getKeyCode() == code) return;
        key.setKeyCode(code);
        KeyBinding.resetKeyBindingArrayAndHash();
        mc.gameSettings.saveOptions();
      }
    });
  }

  @Override public String category() { return "UTILITY"; }

  /**
   * Together with the bottom left anchor, this stands for the place the game gives the chat.
   */
  private static final float DEFAULT_Y = 2 - ChatScale.UNDER;

  @Override public boolean placeable() { return true; }
  @Override public float scale() { return scale.get(); }
  @Override public void scale(float value) { scale.set(value); }
  @Override public float minScale() { return scale.min(); }
  @Override public float maxScale() { return scale.max(); }
  @Override protected boolean padded() { return false; }
  @Override protected boolean frameBackground() { return false; }
  @Override protected float frameBorderThickness() { return 0; }
  @Override protected boolean pixelArt() { return true; }
  @Override protected float pixelSize() { return vanillaScale(); }
  @Override protected void offsetFromGuiUnits(HudSpace space) {}

  @Override protected void wholeScale(HudSpace space) {
    if (scale() != 1) scale(LayoutMath.crisp(vanillaScale() * scale(), space.guiScale) / vanillaScale());
  }

  @Override public void resetLayout() {
    super.resetLayout();
    scale.reset();
  }

  /**
   * Gives the chat its default place in a config from before it could be moved.
   */
  public static void placeByDefault(JsonObject saved) {
    if (saved == null) return;
    saved.addProperty("anchor", Anchor.BOTTOM_LEFT.name());
    saved.addProperty("x", 0);
    saved.addProperty("y", DEFAULT_Y);
    saved.addProperty("hudVisible", true);
  }

  private boolean moved() {
    return anchor() != Anchor.BOTTOM_LEFT || offsetX() != 0 || offsetY() != DEFAULT_Y;
  }

  private float vanillaScale() {
    return Math.max(0.1F, mc.gameSettings.chatScale);
  }

  private static int guiUnits(int pixels) {
    int gui = Gfx.guiScale();
    return (pixels + gui - 1) / gui;
  }

  /**
   * Returns the width in GUI units at a scale of 1, like the game draws it.
   */
  @Override public float width() {
    float vanilla = vanillaScale(), drawn = vanilla * scale();
    float line = ChatScale.exactWidth(ChatScale.vanillaWidth(mc.gameSettings.chatWidth), vanilla, drawn, guiUnits(mc.displayWidth));
    return (line / drawn + ChatScale.WIDER) * vanilla;
  }

  /**
   * Returns the height while the chat is closed. An open chat reaches further up.
   */
  @Override public float height() {
    float vanilla = vanillaScale();
    int lines = ChatScale.vanillaLines(mc.gameSettings.chatHeightUnfocused);
    return ChatScale.lines(lines, vanilla * scale(), guiUnits(mc.displayHeight) - ChatScale.FREE) * ChatScale.LINE * vanilla;
  }

  @Override public LayoutMath.Box box(HudSpace space) {
    LayoutMath.Box box = new LayoutMath.Box(anchor(), offsetX(), offsetY(), width(), height(), scale() / space.ratio, space.width, space.height);
    if (!moved()) {
      box.offsetX = box.offsetY = 0;
      box.offsetX = ChatScale.LEFT / space.ratio - box.x();
      box.offsetY = (float) space.areaHeight(true) - ChatScale.UNDER / space.ratio - box.h() - box.y();
    }
    return box;
  }

  @Override public void reanchor(HudSpace space) {
    if (moved()) super.reanchor(space);
  }

  /**
   * Returns the left and bottom edge of the chat in GUI units, or null where the game puts it.
   *
   * @param open Whether the text field is on the screen, which the chat stays above.
   */
  public float[] place(boolean open) {
    if (!moved()) return null;
    HudSpace space = HudManager.space();
    LayoutMath.Box box = box(space);
    float left = box.screenX(space) * space.ratio, bottom = (box.screenY(space) + box.h()) * space.ratio;
    if (open) bottom = Math.min(bottom, guiUnits(mc.displayHeight) - ChatScale.TYPING);
    return new float[] {left, Math.round(bottom * space.guiScale) / (float) space.guiScale};
  }

  private static final List<String> SAMPLE = Arrays.asList("<Steve> rematch?", "<Alex> gg", "<Steve> gg");

  /**
   * Draws the newest messages for the HUD editor.
   */
  @Override protected void draw(float partialTicks, boolean editor) {
    float vanilla = vanillaScale();
    int lines = Math.round(height() / vanilla / ChatScale.LINE), wide = Math.round(width() / vanilla);
    List<String> newest = mc.ingameGUI == null ? SAMPLE : ((ChatAccess) mc.ingameGUI.getChatGUI()).sui$newest(lines);
    if (newest.isEmpty()) newest = SAMPLE;
    dev.sapphire.compat.GlStateManager.pushMatrix();
    dev.sapphire.compat.GlStateManager.translate(0, height(), 0);
    dev.sapphire.compat.GlStateManager.scale(vanilla, vanilla, 1);
    for (int i = 0; i < newest.size() && i < lines; i++) {
      int y = -ChatScale.LINE * (i + 1);
      if (!noBackground.get()) Draw.rect(0, y, wide, y + ChatScale.LINE, 0x7F000000);
      String line = newest.get(i);
      dev.sapphire.compat.Compat.drawString(mc.fontRendererObj, line, 0, y + 1, 0xFFFFFFFF, shadow.get());
    }
    dev.sapphire.compat.GlStateManager.popMatrix();
  }

  /**
   * Returns the module, or null when a server wants vanilla chat.
   *
   * <p>A hidden chat keeps its options, as they are seen when it is opened.
   */
  public static ChatModule active() {
    ChatModule module = Features.get(ChatModule.class);
    return module != null && (module.enabled() || !module.userEnabled() && !module.serverBlocked()
        && !Boolean.FALSE.equals(ServerRulesBridge.moduleEnabledOverride(module.name()))) ? module : null;
  }

  /**
   * Whether the player hid chat, which is then only drawn while it is open.
   *
   * <p>A replay uses what was recorded, or the current switch for recordings that do not have it.
   */
  public static boolean hidden() {
    String then = HudValues.replayed(HudValues.CHAT);
    if (then != null) return then.equals("0");
    ChatModule module = Features.get(ChatModule.class);
    return module != null && !(module.userEnabled() && module.hudVisible());
  }

  /**
   * Invoked once per tick during a recording.
   */
  public static void record() {
    HudValues.show(HudValues.CHAT, hidden() ? 0 : 1);
  }

  private boolean switchChecked;

  /**
   * Migrates the switch of configs from before 1.6.8 once, when off meant plain vanilla chat instead of hidden chat.
   *
   * <p>A player who had it off keeps seeing chat, with every option set to vanilla's behavior.
   */
  @Override
  public void sync() {
    migrateChatSwitch();
    wrap();
    KeyBinding key = Sui.chatKey();
    if (key == null) return;
    boolean pressed = false;
    while (key.isPressed()) pressed = true;
    if (!pressed || key.getKeyCode() == 0 || mc.thePlayer == null || mc.currentScreen != null) return;
    boolean show = hidden();
    enabled(show);
    if (show) hudVisible(true);
    if (Sui.config() != null && Sui.hud() != null) Sui.config().save(Sui.hud());
  }

  private int wrapped = -1;

  /**
   * Wraps the lines again when chat is so large that the screen limits its width.
   *
   * <p>Lines are otherwise only wrapped when they arrive.
   */
  private void wrap() {
    if (mc.ingameGUI == null || ReplayState.active) return;
    net.minecraft.client.gui.GuiNewChat chat = mc.ingameGUI.getChatGUI();
    int width = Math.round(chat.getChatWidth() / Math.max(0.01F, chat.getChatScale()));
    if (Math.abs(width - wrapped) < 2) return;
    boolean first = wrapped < 0;
    wrapped = width;
    if (!first) chat.refreshChat();
  }

  private void migrateChatSwitch() {
    if (switchChecked) return;
    switchChecked = true;
    try {
      java.io.File marker = new java.io.File(mc.mcDataDir, "config/sui/chat-switch-hides.done");
      if (marker.exists()) return;
      if (!userEnabled()) {
        noBackground.set(false);
        shadow.set(true);
        smooth.set(false);
        highlight.set(false);
        mentionSound.set(false);
        stack.set(false);
        timestamps.set(false);
        longHistory.set(false);
        enabled(true);
        if (Sui.config() != null && Sui.hud() != null) Sui.config().save(Sui.hud());
      }
      if (!marker.getParentFile().isDirectory()) marker.getParentFile().mkdirs();
      marker.createNewFile();
    } catch (Throwable error) {
      Sui.reportOnce("chat switch update", error);
    }
  }

  /**
   * Applies the mention options to a new message and returns the message to show.
   */
  public IChatComponent onMessage(IChatComponent message) {
    if (!highlight.get() && !mentionSound.get()) return message;
    Pattern name = namePattern();
    if (name == null || !Mentions.mentioned(message.getUnformattedText(), name)) return message;
    if (mentionSound.get() && !ReplayState.active && !hidden()) mc.getSoundHandler().playSound(PositionedSoundRecord.createPositionedSoundRecord(new ResourceLocation("random.orb"), 1f));
    return highlight.get() ? mark(message, name) : message;
  }

  private Pattern namePattern() {
    String me = mc.getSession().getUsername();
    if (me == null || me.length() < 3) return null;
    if (!me.equals(patternName)) {
      patternName = me;
      pattern = Mentions.pattern(me);
    }
    return pattern;
  }

  private static IChatComponent mark(IChatComponent component, Pattern name) {
    IChatComponent out;
    String base = component.getChatStyle().getFormattingCode();
    if (component instanceof ChatComponentText) {
      out = new ChatComponentText(Mentions.highlight(component.getUnformattedTextForChat(), name, base));
    } else if (component instanceof ChatComponentTranslation) {
      ChatComponentTranslation translation = (ChatComponentTranslation) component;
      Object[] args = translation.getFormatArgs().clone();
      for (int i = 0; i < args.length; i++) {
        if (args[i] instanceof IChatComponent) args[i] = mark((IChatComponent) args[i], name);
        else if (args[i] instanceof String) args[i] = Mentions.highlight((String) args[i], name, base);
      }
      out = new ChatComponentTranslation(translation.getKey(), args);
    } else {
      return component;
    }
    out.setChatStyle(component.getChatStyle().createShallowCopy());
    for (Object sibling : component.getSiblings()) out.appendSibling(mark((IChatComponent) sibling, name));
    return out;
  }
}
