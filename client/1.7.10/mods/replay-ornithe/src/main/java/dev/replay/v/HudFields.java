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
import net.minecraft.util.IChatComponent$Serializer;

/**
 * The state of the chat, action bar and boss bar, which belong to the game rather than to a world.
 */
final class HudFields {
  private final List<ChatLine> lines, drawn;
  private final List<?> sent;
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
    sent = new ArrayList<Object>(gui.getSentMessages());
    scroll = chat.play$scrollPos();
    scrolled = chat.play$isScrolled();
    counter = ((GuiIngameAccessor) mc.ingameGUI).play$updateCounter();
    clear(mc);
  }

  @SuppressWarnings("unchecked")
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
    hud.play$recordPlaying("");
    hud.play$recordPlayingUpFor(0);
    hud.play$recordIsPlaying(false);
    hud.play$remainingHighlightTicks(0);
    hud.play$highlightingItemStack(null);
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
    hud.play$recordPlaying(s.actionBar);
    hud.play$recordPlayingUpFor(s.actionBarLeft);
    hud.play$recordIsPlaying(s.actionBarRainbow);
    if (s.bossTime > 0) {
      BossStatus.bossName = s.bossName;
      BossStatus.healthScale = s.bossHealth;
      BossStatus.statusBarTime = s.bossTime;
      BossStatus.hasColorModifier = s.bossDarkSky;
    }
    // do not show the name of an item that was in the hand all along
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
      IChatComponent text = IChatComponent$Serializer.jsonToComponent(json);
      if (text != null) return text;
    } catch (RuntimeException e) {
      // already formatted
    }
    return new ChatComponentText(json);
  }
}
