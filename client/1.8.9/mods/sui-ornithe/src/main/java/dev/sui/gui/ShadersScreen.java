package dev.sui.gui;

import dev.sapphire.text.T;
import java.io.File;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/**
 * The list of OptiFine-format shader packs: OFF, then every pack in the renderer's shaderpacks folder.
 *
 * <p>Clicking a pack turns it on, and the renderer rebuilds its pipeline at the start of the next frame. Calls
 * {@code yt.ren.astatine.shaderpack.ShaderpackApi} by reflection, so that the menus can build without the renderer.
 */
public final class ShadersScreen extends GuiScreen {
  private static final String API = "yt.ren.astatine.shaderpack.ShaderpackApi";
  private static final int DONE = 200, FOLDER = 201, SETTINGS = 202, PACK = 1000;
  private static final int BUTTON = 310, ROW = 21;

  private final GuiScreen parent;
  private final List<String> packs = new ArrayList<>();
  private final List<GuiButton> rows = new ArrayList<>();
  private Runnable pending;
  private int scroll;
  private String message;
  private boolean messageIsError;
  private long lastRefresh;

  public ShadersScreen(GuiScreen parent) {
    this.parent = parent;
  }

  private static Class<?> api() {
    try {
      return Class.forName(API);
    } catch (Throwable unavailable) {
      return null;
    }
  }

  /**
   * Whether the Vulkan renderer with shader pack support is in the game.
   */
  public static boolean available() {
    return api() != null;
  }

  private static Object call(String name, Class<?>[] types, Object... args) {
    Class<?> api = api();
    if (api == null) return null;
    try {
      Method m = api.getMethod(name, types);
      return m.invoke(null, args);
    } catch (Throwable error) {
      dev.sui.Sui.reportOnce("shaders " + name, error);
      return null;
    }
  }

  private static Object call(String name) {
    return call(name, new Class<?>[0]);
  }

  @SuppressWarnings("unchecked")
  private static List<String> listPacks() {
    Object list = call("packs");
    return list instanceof List ? (List<String>) list : Collections.<String>emptyList();
  }

  private static String current() {
    Object v = call("current");
    return v instanceof String ? (String) v : null;
  }

  @Override public void initGui() {
    buttonList.clear();
    rows.clear();
    packs.clear();
    if (available()) {
      packs.add(null);
      packs.addAll(listPacks());
      for (int i = 0; i < packs.size(); i++) {
        GuiButton row = new GuiButton(PACK + i, 0, 0, BUTTON, 20, "");
        rows.add(row);
        buttonList.add(row);
      }
      GuiButton settings = new GuiButton(SETTINGS, width / 2 - 155, doneY() - 24, 310, 20, T.t("Shader settings..."));
      settings.enabled = current() != null && ShaderOptionsScreen.available();
      buttonList.add(settings);
      buttonList.add(new GuiButton(FOLDER, width / 2 - 155, doneY(), 150, 20, T.t("Open shader pack folder")));
      buttonList.add(new GuiButton(DONE, width / 2 + 5, doneY(), 150, 20, I18n.format("gui.done")));
    } else {
      buttonList.add(new GuiButton(DONE, width / 2 - 100, doneY(), 200, 20, I18n.format("gui.done")));
    }
    lastRefresh = System.currentTimeMillis();
    layout();
  }

  private int top() { return Math.max(height / 6 + 12, 40); }

  private int doneY() { return Math.min(height / 6 + 168 + 11, height - 25); }

  private int visibleRows() { return Math.max(1, (doneY() - 54 - top()) / ROW); }

  private void layout() {
    scroll = Math.max(0, Math.min(scroll, Math.max(0, rows.size() - visibleRows())));
    String on = current();
    for (int i = 0; i < rows.size(); i++) {
      GuiButton row = rows.get(i);
      int at = i - scroll;
      row.visible = at >= 0 && at < visibleRows();
      row.xPosition = width / 2 - BUTTON / 2;
      row.yPosition = top() + at * ROW;
      String name = packs.get(i);
      String label = name == null ? T.t("OFF") : shortName(name);
      boolean selected = name == null ? on == null : name.equals(on);
      row.displayString = selected ? "§a" + label + "  §7" + T.t("(on)") : label;
    }
  }

  private String shortName(String name) {
    String s = name.endsWith(".zip") ? name.substring(0, name.length() - 4) : name;
    while (fontRendererObj.getStringWidth(s) > BUTTON - 24 && s.length() > 4) s = s.substring(0, s.length() - 2);
    return s.equals(name) || name.endsWith(".zip") && s.length() == name.length() - 4 ? s : s + "...";
  }

  @Override protected void actionPerformed(GuiButton button) {
    if (!button.enabled) return;
    if (button.id == DONE) {
      pending = () -> mc.displayGuiScreen(parent);
    } else if (button.id == SETTINGS) {
      String on = current();
      pending = () -> mc.displayGuiScreen(new ShaderOptionsScreen(this, null, on == null ? T.t("Shader settings") : shortName(on)));
    } else if (button.id == FOLDER) {
      pending = () -> {
        Object folder = call("folder");
        if (folder instanceof File) {
          try {
            dev.sui.feature.shotchat.ShotDesktop.open((File) folder);
          } catch (Throwable error) {
            say(T.f("Could not open the folder: %s", ((File) folder).getAbsolutePath()), true);
          }
        }
      };
    } else if (button.id >= PACK && button.id - PACK < packs.size()) {
      String name = packs.get(button.id - PACK);
      pending = () -> {
        Object error = call("select", new Class<?>[] {String.class}, name);
        if (error instanceof String) say((String) error, true);
        else say(name == null ? T.t("Shaders off.") : T.f("Loading %s...", shortName(name)), false);
        layout();
      };
    }
  }

  private void say(String text, boolean error) {
    message = text;
    messageIsError = error;
  }

  @Override protected void keyTyped(char typed, int key) {
    if (key == Keyboard.KEY_ESCAPE) pending = () -> mc.displayGuiScreen(parent);
  }

  @Override public void handleMouseInput() {
    super.handleMouseInput();
    int wheel = Mouse.getEventDWheel();
    if (wheel != 0) {
      scroll += wheel > 0 ? -1 : 1;
      layout();
    }
  }

  @Override public void drawScreen(int mouseX, int mouseY, float partialTicks) {
    if (pending != null) {
      Runnable run = pending;
      pending = null;
      run.run();
    }
    // packs dropped into the folder while this screen is open show up within a second
    if (available() && System.currentTimeMillis() - lastRefresh > 1000) {
      List<String> now = new ArrayList<>();
      now.add(null);
      now.addAll(listPacks());
      if (!now.equals(packs)) initGui();
      else {
        lastRefresh = System.currentTimeMillis();
        layout();
        for (Object b : buttonList)
          if (((GuiButton) b).id == SETTINGS) ((GuiButton) b).enabled = current() != null && ShaderOptionsScreen.available();
      }
    }
    drawDefaultBackground();
    drawCenteredString(fontRendererObj, T.t("Shaders"), width / 2, 15, 0xFFFFFF);
    if (!available()) {
      drawCenteredString(fontRendererObj, T.t("Shader packs are unavailable. Check game files in the launcher."), width / 2, height / 2 - 20, 0xFFFFFF);
    } else {
      String status = status();
      drawCenteredString(fontRendererObj, status, width / 2, top() - 14, messageIsError ? 0xFF7070 : 0xA0A0A0);
      if (packs.size() == 1)
        drawCenteredString(fontRendererObj, T.t("No shader packs yet: put a pack (.zip or folder) in the shader pack folder."),
            width / 2, top() + ROW + 6, 0xA0A0A0);
    }
    super.drawScreen(mouseX, mouseY, partialTicks);
  }

  private String status() {
    String error = (String) (call("lastError") instanceof String ? call("lastError") : null);
    if (error != null && current() != null) {
      messageIsError = true;
      return trim(error);
    }
    if (message != null && messageIsError) return trim(message);
    String on = current();
    if (on == null) return T.t("Shaders are off.");
    Object active = call("active");
    return Boolean.TRUE.equals(active) ? T.f("Using %s", shortName(on)) : T.f("Loading %s...", shortName(on));
  }

  private String trim(String s) {
    String t = s.replace('\n', ' ');
    while (fontRendererObj.getStringWidth(t) > width - 20 && t.length() > 10) t = t.substring(0, t.length() - 2);
    return t.length() == s.length() ? t : t + "...";
  }

  @Override public boolean doesGuiPauseGame() {
    return true;
  }
}
