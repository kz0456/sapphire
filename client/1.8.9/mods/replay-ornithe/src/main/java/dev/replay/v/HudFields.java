package dev.replay.v;

import dev.replay.format.StateData;
import dev.replay.mixin.play.ChatAccessor;
import dev.replay.mixin.play.GuiIngameAccessor;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ChatLine;
import net.minecraft.client.gui.GuiNewChat;
import net.minecraft.entity.boss.BossStatus;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.IChatComponent;
import net.minecraft.util.MathHelper;

/**
 * The state of the chat, titles, action bar and boss bar, which belong to the game rather than to a world.
 */
final class HudFields {
  private final List<ChatLine> lines, drawn;
  private final List<String> sent;
  private final int scroll, counter;
  private final boolean scrolled;

  /**
   * Stores what the viewer had before the replay.
   */
  HudFields(Minecraft mc) {
    GuiNewChat gui = mc.ingameGUI.getChatGUI();
    ChatAccessor chat = (ChatAccessor) gui;
    lines = new ArrayList<>(chat.play$chatLines());
    drawn = new ArrayList<>(chat.play$drawnChatLines());
    sent = new ArrayList<>(gui.getSentMessages());
    scroll = chat.play$scrollPos();
    scrolled = chat.play$isScrolled();
    counter = ((GuiIngameAccessor) mc.ingameGUI).play$updateCounter();
    clear(mc);
  }

  void restore(Minecraft mc) {
    clear(mc);
    GuiNewChat gui = mc.ingameGUI.getChatGUI();
    ChatAccessor chat = (ChatAccessor) gui;
    chat.play$chatLines().addAll(lines);
    chat.play$drawnChatLines().addAll(drawn);
    gui.getSentMessages().clear();
    gui.getSentMessages().addAll(sent);
    chat.play$scrollPos(scroll);
    chat.play$isScrolled(scrolled);
    ((GuiIngameAccessor) mc.ingameGUI).play$updateCounter(counter);
  }

  static void clear(Minecraft mc) {
    ChatAccessor chat = (ChatAccessor) mc.ingameGUI.getChatGUI();
    chat.play$chatLines().clear();
    chat.play$drawnChatLines().clear();
    chat.play$scrollPos(0);
    chat.play$isScrolled(false);
    GuiIngameAccessor hud = (GuiIngameAccessor) mc.ingameGUI;
    hud.play$titlesTimer(0);
    hud.play$displayedTitle("");
    hud.play$displayedSubTitle("");
    mc.ingameGUI.setDefaultTitlesTimes();
    hud.play$recordPlaying("");
    hud.play$recordPlayingUpFor(0);
    hud.play$recordIsPlaying(false);
    hud.play$remainingHighlightTicks(0);
    hud.play$highlightingItemStack(null);
    mc.ingameGUI.resetPlayersOverlayFooterHeader();
    BossStatus.bossName = null;
    BossStatus.statusBarTime = 0;
    BossStatus.hasColorModifier = false;
  }

  /**
   * Writes a recorded state to the HUD.
   *
   * <p>The player must already have their inventory and health.
   */
  static void write(Minecraft mc, StateData s) {
    GuiIngameAccessor hud = (GuiIngameAccessor) mc.ingameGUI;
    hud.play$updateCounter(s.player.hudTicks);
    for (int i = s.chat.size() - 1; i >= 0; i--) {
      StateData.ChatLine line = s.chat.get(i);
      line(mc, line.id, line.json, s.player.hudTicks - line.age);
    }
    hud.play$displayedTitle(formatted(s.title));
    hud.play$displayedSubTitle(formatted(s.subtitle));
    hud.play$titlesTimer(s.titleLeft);
    if (s.titleLeft > 0) {
      hud.play$titleFadeIn(s.titleFadeIn);
      hud.play$titleDisplayTime(s.titleStay);
      hud.play$titleFadeOut(s.titleFadeOut);
    }
    hud.play$recordPlaying(s.actionBar);
    hud.play$recordPlayingUpFor(s.actionBarLeft);
    hud.play$recordIsPlaying(s.actionBarRainbow);
    if (!s.tabHeader.isEmpty()) mc.ingameGUI.getTabList().setHeader(text(s.tabHeader));
    if (!s.tabFooter.isEmpty()) mc.ingameGUI.getTabList().setFooter(text(s.tabFooter));
    if (s.bossTime > 0) {
      BossStatus.bossName = s.bossName;
      BossStatus.healthScale = s.bossHealth;
      BossStatus.statusBarTime = s.bossTime;
      BossStatus.hasColorModifier = s.bossDarkSky;
    }
    // no flash and no name of an item that was in the hand all along
    int health = MathHelper.ceiling_float_int(mc.thePlayer.getHealth());
    hud.play$playerHealth(health);
    hud.play$lastPlayerHealth(health);
    hud.play$lastSystemTime(Minecraft.getSystemTime());
    hud.play$healthUpdateCounter(0);
    hud.play$highlightingItemStack(mc.thePlayer.inventory.getCurrentItem());
    hud.play$remainingHighlightTicks(0);
  }

  /**
   * Adds a line straight to the list, as code that listens to new chat would take it for news.
   */
  static void line(Minecraft mc, int id, String json, int counter) {
    ((ChatAccessor) mc.ingameGUI.getChatGUI()).play$setChatLine(text(json), id, counter, false);
  }

  private static IChatComponent text(String json) {
    try {
      IChatComponent text = IChatComponent.Serializer.jsonToComponent(json);
      if (text != null) return text;
    } catch (RuntimeException e) {
      // already formatted
    }
    return new ChatComponentText(json);
  }

  private static String formatted(String json) {
    return json.isEmpty() ? "" : text(json).getFormattedText();
  }
}
