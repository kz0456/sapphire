package dev.sui.feature.chat;

import dev.sapphire.replay.HudValues;
import dev.sapphire.replay.ReplayState;
import dev.sui.Sui;
import dev.sui.chat.Mentions;
import dev.sui.feature.FeatureModule;
import dev.sui.feature.Features;
import dev.sui.hud.Setting;
import dev.sui.server.ServerRulesBridge;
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
  public final Setting.Slider scale = grouped("Look", add(new Setting.Slider("Scale", 1, 0.5F, 2, 0.05F, "Make chat bigger or smaller")));
  public final Setting.Toggle noBackground = grouped("Look", add(new Setting.Toggle("No chat background", true, "Remove the dark box behind chat lines")));
  public final Setting.Toggle shadow = grouped("Look", add(new Setting.Toggle("Chat text shadow", true, "Drop shadow on chat text")));
  public final Setting.Toggle smooth = grouped("Look", add(new Setting.Toggle("Smooth chat", true, "New messages slide in instead of jumping into place")));
  public final Setting.Toggle highlight = grouped("Mentions", add(new Setting.Toggle("Highlight your name", false, "Your name turns yellow when someone writes it in chat")));
  public final Setting.Toggle mentionSound = grouped("Mentions", add(new Setting.Toggle("Mention sound", true, "Play a sound when someone writes your name in chat")));
  public final Setting.Toggle stack = grouped("Messages", add(new Setting.Toggle("Stack repeated messages", false, "Identical messages in a row become one line with a count")));
  public final Setting.Toggle timestamps = grouped("Messages", add(new Setting.Toggle("Timestamps", false, "A grey [HH:mm] in front of every new message")));
  public final Setting.Toggle longHistory = grouped("Messages", add(new Setting.Toggle("Long chat history", true, "Remember 8192 lines instead of 100")));
  public final Setting.Toggle copy = grouped("Messages", add(new Setting.Toggle("Ctrl+click copies", false, "Hold Ctrl and click a message to copy it")));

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
    return module != null && !module.userEnabled();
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
    enabled(!userEnabled());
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
        copy.set(false);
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
