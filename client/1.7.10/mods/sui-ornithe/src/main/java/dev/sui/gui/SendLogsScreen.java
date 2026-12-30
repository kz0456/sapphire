package dev.sui.gui;

import dev.sapphire.text.T;
import dev.sui.Sui;
import dev.sui.font.Fonts;
import dev.sui.font.SapphireFontRenderer;
import dev.sui.render.Draw;
import dev.sui.report.LogSender;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import org.lwjgl.input.Keyboard;

/**
 * Sends the parts of the logs that the player ticks (see {@link LogSender.Part}), with an optional note on what went
 * wrong.
 *
 * <p>Shows the id of the report afterwards.
 */
public final class SendLogsScreen extends GuiScreen {
  private static final int MUTED = 0xFFA0A8B5;
  private static final int ROW = 13;

  private final GuiScreen parent;
  private final Set<LogSender.Part> picked = EnumSet.allOf(LogSender.Part.class);
  private GuiTextField note;
  private float px, py, pw, ph;
  private String gpu = "";
  private final List<String> intro = new ArrayList<String>();
  private volatile boolean sending;
  private volatile String status = "";
  private volatile int statusColor = MUTED;

  public SendLogsScreen(GuiScreen parent) {
    this.parent = parent;
  }

  @Override public void initGui() {
    ScreenFade.enter(this);
    Keyboard.enableRepeatEvents(true);
    pw = 320;
    intro.clear();
    for (String line : new String[] {"Sent privately to Sapphire's team. Untick what you do not want to send.", "Never sent: account details, passwords, game chat."})
      intro.addAll(T.wrap(T.t(line), pw - 24, Fonts.regular()::getStringWidth));
    ph = Math.min(229 + 10 * intro.size(), height - 12);
    px = (width - pw) / 2f;
    py = (height - ph) / 2f;
    note = new GuiTextField(fontRendererObj, 0, 0, (int) pw - 32, 12);
    note.setMaxStringLength(300);
    note.setEnableBackgroundDrawing(false);
    note.setTextColor(0xFFFFFFFF);
    try {
      gpu = String.valueOf(org.lwjgl.opengl.GL11.glGetString(org.lwjgl.opengl.GL11.GL_RENDERER));
    } catch (Throwable ignored) {
      gpu = "";
    }
  }

  @Override public void onGuiClosed() {
    ScreenFade.left(null);
    Keyboard.enableRepeatEvents(false);
  }

  @Override public void updateScreen() {
    if (mc.theWorld == null) MenuPanorama.tick();
    if (note != null) note.updateCursorCounter();
  }

  @Override public boolean doesGuiPauseGame() { return false; }

  private float rowsTop() { return py + 30 + 10 * intro.size(); }

  private float noteY() { return rowsTop() + LogSender.Part.values().length * ROW + 15; }

  private float buttonsY() { return py + ph - 30; }

  @Override public void drawScreen(int mouseX, int mouseY, float partialTicks) {
    try {
      if (mc.theWorld == null) MenuPanorama.draw(width, height, partialTicks);
      drawGradientRect(0, 0, width, height, 0x90000000, 0xC0000000);
      UiWidgets.glass(px, py, px + pw, py + ph, 8, 0xF20B0C10);
      SapphireFontRenderer font = Fonts.regular();
      Fonts.bold(14).drawInBox(T.t("Send logs"), px + 12, py + 6, 18, 0xFFF2F4F8);
      for (int i = 0; i < intro.size(); i++) font.drawInBox(intro.get(i), px + 12, py + 25 + 10 * i, 10, MUTED);
      float y = rowsTop();
      for (LogSender.Part part : LogSender.Part.values()) {
        boolean on = picked.contains(part);
        boolean over = Draw.inside(mouseX, mouseY, px + 10, y - 2, pw - 20, ROW - 1);
        if (over) Draw.rounded(px + 8, y - 3, px + pw - 8, y + ROW - 4, 3, 0x26FFFFFF);
        Draw.rounded(px + 14, y, px + 23, y + 9, 2, on ? 0xFF4F8DFF : 0xFF252930);
        if (on) Draw.rounded(px + 16.5f, y + 2.5f, px + 20.5f, y + 6.5f, 1, 0xFFFFFFFF);
        font.drawInBox(T.t(part.label), px + 30, y, 9, on ? 0xFFFFFFFF : 0xFF7C8492);
        y += ROW;
      }
      float ny = noteY();
      font.drawInBox(T.t("What went wrong? (optional)"), px + 12, ny - 13, 11, MUTED);
      UiWidgets.glass(px + 10, ny, px + pw - 10, ny + 18, 4, note.isFocused() ? 0x33FFFFFF : 0x1AFFFFFF);
      dev.sapphire.compat.Compat.setPosition(note, (int) px + 16, (int) ny + 5);
      ModuleMenu.drawSearchText(note, "", px + 16, ny, 18, pw - 32);
      float by = buttonsY();
      boolean canSend = !sending;
      boolean overSend = canSend && Draw.inside(mouseX, mouseY, px + pw - 90, by, 80, 20);
      UiWidgets.glassButton(T.t(sending ? "Sending..." : "Send"), px + pw - 90, by, 80, 20, overSend, canSend, false);
      boolean overBack = Draw.inside(mouseX, mouseY, px + pw - 176, by, 80, 20);
      UiWidgets.glassButton(T.t("Back"), px + pw - 176, by, 80, 20, overBack, false, false);
      if (!status.isEmpty()) {
        float sy = ny + 22;
        for (String line : wrap(font, status, pw - 24)) {
          font.drawString(line, px + 12, sy, statusColor);
          sy += 10;
        }
      }
      ScreenFade.draw(this);
    } catch (Throwable error) {
      Sui.reportOnce("send logs screen", error);
      mc.displayGuiScreen(parent);
    }
  }

  private static List<String> wrap(SapphireFontRenderer font, String text, float width) {
    List<String> out = T.wrap(text, width, font::getStringWidth);
    return out.size() > 2 ? out.subList(0, 2) : out;
  }

  private void send() {
    if (sending) return;
    sending = true;
    status = T.t("Sending...");
    statusColor = MUTED;
    final String text = note.getText();
    final Set<LogSender.Part> parts = EnumSet.noneOf(LogSender.Part.class);
    parts.addAll(picked);
    final List<String> mods = new ArrayList<String>();
    try {
      for (net.fabricmc.loader.api.ModContainer m : net.fabricmc.loader.api.FabricLoader.getInstance().getAllMods()) {
        mods.add(m.getMetadata().getId() + " " + m.getMetadata().getVersion().getFriendlyString());
      }
      java.util.Collections.sort(mods);
    } catch (Throwable ignored) {
    }
    final java.io.File game = mc.mcDataDir;
    final String card = gpu;
    Thread t = new Thread(new Runnable() {
      @Override public void run() {
        try {
          LogSender sender = new LogSender(game);
          byte[] zip = sender.build(text, parts, card, mods);
          String id = sender.send(zip);
          status = T.f("Sent. Your report id is %s. Quote it when you ask for help.", id);
          statusColor = 0xFF4DDB6A;
        } catch (Throwable e) {
          status = T.f("Could not send the logs: %s", T.t(e.getMessage() == null ? e.toString() : e.getMessage()));
          statusColor = 0xFFFF8A8A;
        } finally {
          sending = false;
        }
      }
    }, "sapphire-send-logs");
    t.setDaemon(true);
    t.start();
  }

  @Override protected void mouseClicked(int mx, int my, int button) {
    try {
      if (button != 0) return;
      note.mouseClicked(mx, my, button);
      float y = rowsTop();
      for (LogSender.Part part : LogSender.Part.values()) {
        if (Draw.inside(mx, my, px + 10, y - 2, pw - 20, ROW - 1)) {
          if (!picked.remove(part)) picked.add(part);
          return;
        }
        y += ROW;
      }
      float by = buttonsY();
      if (Draw.inside(mx, my, px + pw - 90, by, 80, 20)) send();
      else if (Draw.inside(mx, my, px + pw - 176, by, 80, 20)) mc.displayGuiScreen(parent);
    } catch (Throwable error) {
      Sui.reportOnce("send logs click", error);
    }
  }

  @Override protected void keyTyped(char c, int key) {
    if (key == Keyboard.KEY_ESCAPE) {
      mc.displayGuiScreen(parent);
      return;
    }
    note.textboxKeyTyped(c, key);
  }
}
