package dev.sui.feature.shotchat;

import dev.sapphire.text.T;
import dev.sui.Sui;
import java.io.File;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.event.ClickEvent;
import net.minecraft.event.ClickEvent$Action;
import net.minecraft.event.HoverEvent;
import net.minecraft.event.HoverEvent$Action;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.ChatStyle;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.IChatComponent;

/**
 * The screenshot chat line and its buttons.
 *
 * <p>Each button runs a hidden client command, {@code /sapphireshot <action> <id>}, that is answered here and never sent
 * to the server. Ids carry a random tag of the session, so a button from an earlier session cannot act on a different
 * file.
 */
public final class ShotLinks {
  public static final String COMMAND = "/sapphireshot";
  private static final int REMEMBERED = 100;
  private static final long CONFIRM_MS = 10_000L;
  private static final String SESSION = Long.toString(ThreadLocalRandom.current().nextLong(36L * 36 * 36 * 36, 36L * 36 * 36 * 36 * 36), 36);

  private static final Map<String, File> TRACKED = new LinkedHashMap<String, File>();
  private static int counter;
  private static String confirmId;
  private static long confirmUntil;

  private ShotLinks() {}

  /**
   * Replaces vanilla's success message with Sapphire's line while the module is on.
   *
   * <p>Any other message is returned unchanged.
   */
  public static IChatComponent replaceMessage(IChatComponent message) {
    File file = savedFile(message);
    if (file == null) return message;
    ShotChatModule module = ShotChatModule.active();
    if (module == null) return message;
    String id = track(file);
    IChatComponent line = new ChatComponentText("");
    line.appendSibling(coloured(T.t("Screenshot taken"), EnumChatFormatting.GRAY));
    if (module.fileName.get()) {
      ChatComponentText name = new ChatComponentText(file.getName());
      name.getChatStyle().setUnderlined(true)
          .setChatClickEvent(new ClickEvent(ClickEvent$Action.OPEN_FILE, file.getAbsolutePath()))
          .setChatHoverEvent(new HoverEvent(HoverEvent$Action.SHOW_TEXT, new ChatComponentText(T.t("Open this picture"))));
      line.appendText(" ");
      line.appendSibling(name);
    }
    if (module.viewButton.get()) addButton(line, "View", EnumChatFormatting.GREEN, T.f("Open %s", file.getName()), "view", id);
    if (module.browseButton.get()) addButton(line, "Browse", EnumChatFormatting.YELLOW, folder(file).getAbsolutePath(), "browse", id);
    if (module.clipboardButton.get()) addButton(line, "Clipboard", EnumChatFormatting.AQUA, T.t("Put this picture on the clipboard"), "copy", id);
    if (module.shareButton.get()) addButton(line, "Share", EnumChatFormatting.LIGHT_PURPLE, T.t("Upload to Sapphire (anyone with the link can see it) and copy the link"), "share", id);
    if (module.removeButton.get()) addButton(line, "Remove", EnumChatFormatting.RED, T.t("Delete this picture from disk"), "remove", id);
    return line;
  }

  /**
   * Returns the file named by vanilla's "screenshot saved" message, or null for any other message.
   */
  private static File savedFile(IChatComponent message) {
    if (!(message instanceof ChatComponentTranslation)) return null;
    ChatComponentTranslation translated = (ChatComponentTranslation) message;
    if (!"screenshot.success".equals(translated.getKey())) return null;
    for (Object arg : translated.getFormatArgs()) {
      if (!(arg instanceof IChatComponent)) continue;
      ClickEvent click = ((IChatComponent) arg).getChatStyle().getChatClickEvent();
      if (click != null && click.getAction() == ClickEvent$Action.OPEN_FILE && click.getValue() != null) return new File(click.getValue());
    }
    return null;
  }

  private static void addButton(IChatComponent line, String label, EnumChatFormatting colour, String hover, String action, String id) {
    line.appendText(" ");
    line.appendSibling(button(label, colour, hover, action, id));
  }

  private static IChatComponent button(String label, EnumChatFormatting colour, String hover, String action, String id) {
    ChatComponentText b = new ChatComponentText("[" + T.in("chat", label) + "]");
    b.getChatStyle().setBold(true).setColor(colour)
        .setChatClickEvent(new ClickEvent(ClickEvent$Action.RUN_COMMAND, COMMAND + " " + action + " " + id))
        .setChatHoverEvent(new HoverEvent(HoverEvent$Action.SHOW_TEXT, new ChatComponentText(hover)));
    return b;
  }

  private static IChatComponent coloured(String text, EnumChatFormatting colour) {
    ChatComponentText c = new ChatComponentText(text);
    c.getChatStyle().setColor(colour);
    return c;
  }

  static IChatComponent line(String text, EnumChatFormatting colour) {
    return coloured(text, colour);
  }

  private static synchronized String track(File file) {
    String id = SESSION + "-" + (++counter);
    TRACKED.put(id, file);
    if (TRACKED.size() > REMEMBERED) {
      Iterator<String> oldest = TRACKED.keySet().iterator();
      oldest.next();
      oldest.remove();
    }
    return id;
  }

  private static synchronized File tracked(String id) {
    return TRACKED.get(id);
  }

  private static File folder(File file) {
    File dir = file.getParentFile();
    return dir != null ? dir : new File(Minecraft.getMinecraft().mcDataDir, "screenshots");
  }

  /**
   * Whether the text is Sapphire's screenshot command, which must never reach the server.
   */
  public static boolean isCommand(String text) {
    if (text == null) return false;
    String t = text.trim();
    int n = COMMAND.length();
    return t.regionMatches(true, 0, COMMAND, 0, n) && (t.length() == n || Character.isWhitespace(t.charAt(n)));
  }

  /**
   * Runs a button's command.
   *
   * <p>Works while the module is off, for buttons on messages already in chat.
   */
  public static void run(String text) {
    try {
      String[] parts = text.trim().split("\\s+");
      String action = parts.length > 1 ? parts[1].toLowerCase(Locale.ROOT) : "";
      String id = parts.length > 2 ? parts[2] : "";
      File file = tracked(id);
      if (file == null) {
        say(line(T.t("That screenshot is no longer tracked in this session."), EnumChatFormatting.GOLD));
        return;
      }
      if ("view".equals(action)) view(file);
      else if ("browse".equals(action)) browse(file);
      else if ("copy".equals(action)) copy(file);
      else if ("share".equals(action)) share(file);
      else if ("remove".equals(action)) remove(file, id);
      else say(line(T.t("Unknown screenshot action."), EnumChatFormatting.GOLD));
    } catch (Throwable error) {
      Sui.reportOnce("Screenshot Message Enhancer command", error);
    }
  }

  private static void view(File file) {
    ShotQueue.afterWrites(file, () -> {
      if (!file.isFile()) {
        say(line(T.f("Screenshot not found: %s", file.getName()), EnumChatFormatting.GOLD));
        return;
      }
      try {
        ShotDesktop.open(file);
      } catch (Throwable error) {
        say(line(T.f("Could not open %s: %s", file.getName(), ShotQueue.reason(error)), EnumChatFormatting.RED));
      }
    });
  }

  private static void browse(File file) {
    File dir = folder(file);
    ShotQueue.afterWrites(file, () -> {
      try {
        if (!dir.isDirectory()) dir.mkdirs();
        ShotDesktop.open(dir);
      } catch (Throwable error) {
        say(line(T.f("Could not open the screenshots folder: %s", ShotQueue.reason(error)), EnumChatFormatting.RED));
      }
    });
  }

  private static void copy(File file) {
    java.awt.image.RenderedImage inMemory = ShotQueue.recent(file);
    if (inMemory != null) {
      // the picture is still in memory, so there is no need to wait for the PNG
      ShotQueue.now(() -> {
        try {
          ShotDesktop.copyImage(inMemory);
          say(line(T.f("Copied %s to the clipboard.", file.getName()), EnumChatFormatting.GREEN));
        } catch (Throwable error) {
          say(line(T.f("Could not copy the picture: %s", ShotQueue.reason(error)), EnumChatFormatting.RED));
        }
      });
      return;
    }
    ShotQueue.afterWrites(file, () -> {
      if (!file.isFile()) {
        say(line(T.f("Screenshot not found: %s", file.getName()), EnumChatFormatting.GOLD));
        return;
      }
      try {
        ShotDesktop.copyImage(file);
        say(line(T.f("Copied %s to the clipboard.", file.getName()), EnumChatFormatting.GREEN));
      } catch (Throwable error) {
        say(line(T.f("Could not copy the picture: %s", ShotQueue.reason(error)), EnumChatFormatting.RED));
      }
    });
  }

  private static void share(File file) {
    ShotQueue.afterWrites(file, () -> {
      if (!file.isFile()) {
        say(line(T.f("Screenshot not found: %s", file.getName()), EnumChatFormatting.GOLD));
        return;
      }
      say(line(T.f("Uploading %s to Sapphire...", file.getName()), EnumChatFormatting.YELLOW));
      String link;
      try {
        link = ShotUpload.upload(file);
      } catch (Throwable error) {
        say(line(T.f("Upload failed: %s", ShotQueue.reason(error)), EnumChatFormatting.RED));
        return;
      }
      onGameThread(() -> {
        GuiScreen.setClipboardString(link);
        ChatComponentText url = new ChatComponentText(link);
        url.getChatStyle().setColor(EnumChatFormatting.AQUA).setUnderlined(true)
            .setChatClickEvent(new ClickEvent(ClickEvent$Action.OPEN_URL, link));
        IChatComponent done = coloured(T.t("Uploaded:") + " ", EnumChatFormatting.AQUA);
        done.appendSibling(url);
        done.appendSibling(coloured(" " + T.t("(link copied)"), EnumChatFormatting.GRAY));
        print(done);
      });
    });
  }

  private static void remove(File file, String id) {
    ShotChatModule module = ShotChatModule.find();
    boolean ask = module == null || module.askBeforeRemoving.get();
    long now = System.currentTimeMillis();
    synchronized (ShotLinks.class) {
      if (ask && !(id.equals(confirmId) && now <= confirmUntil)) {
        confirmId = id;
        confirmUntil = now + CONFIRM_MS;
        IChatComponent question = coloured(T.f("Delete %s from disk?", file.getName()) + " ", EnumChatFormatting.GOLD);
        question.appendSibling(button("Confirm", EnumChatFormatting.RED, T.t("Click within 10 seconds to delete it"), "remove", id));
        say(question);
        return;
      }
      confirmId = null;
    }
    ShotQueue.afterWrites(file, () -> {
      if (!file.exists()) {
        say(line(T.f("%s was already gone.", file.getName()), EnumChatFormatting.GOLD));
        return;
      }
      if (file.delete()) say(line(T.f("Deleted %s.", file.getName()), EnumChatFormatting.RED));
      else say(line(T.f("Could not delete %s.", file.getName()), EnumChatFormatting.RED));
    });
  }

  /**
   * Prints a line in chat.
   *
   * <p>Can be called from any thread.
   */
  static void say(IChatComponent message) {
    onGameThread(() -> print(message));
  }

  private static void print(IChatComponent message) {
    Minecraft mc = Minecraft.getMinecraft();
    if (mc.ingameGUI != null) mc.ingameGUI.getChatGUI().printChatMessage(message);
  }

  private static void onGameThread(Runnable task) {
    Minecraft mc = Minecraft.getMinecraft();
    if (mc.isCallingFromMinecraftThread()) task.run();
    else mc.addScheduledTask(task);
  }
}
