package dev.sui.feature.clips;

import dev.sui.feature.Features;
import dev.sui.gui.MenuKey;
import dev.sui.hud.AbstractHudModule;
import dev.sui.hud.Anchor;
import dev.sui.hud.Setting;
import dev.sui.render.Draw;
import java.io.File;
import java.util.List;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.settings.KeyBinding;
import org.lwjgl.input.Keyboard;

/**
 * The Clips card, along with its keys and its status box on the HUD.
 *
 * <p>The replay mod does the work. It takes this card over with {@link #host}, reads the settings and paints the box.
 */
public final class ClipsModule extends AbstractHudModule implements Features.Synced {
  /**
   * The side implemented by the replay mod. Must be used from the client thread.
   */
  public interface Host {
    /**
     * Invoked every client tick, even while the module is off.
     */
    void tick(ClipsModule module);

    /**
     * Returns whether the status box has something to show now, and updates its size.
     */
    boolean boxShown(ClipsModule module);
    float boxWidth(ClipsModule module, boolean editor);

    /**
     * Returns the opacity of the box while it fades in and out, from 0 to 1.
     */
    float boxOpacity(boolean editor);
    void drawBox(ClipsModule module, boolean editor);
    void openLibrary(GuiScreen from);

    /**
     * Returns the end of the path of the folder for clips.
     */
    String folder();

    /**
     * Asks the player for another folder, in a window of the system.
     */
    void chooseFolder();
    PauseMenu pauseMenu(GuiScreen screen, List<GuiButton> buttons);

    /**
     * Provides the player's ffmpeg, looking for it when needed. Provides null when there is none.
     */
    void findFfmpeg(java.util.function.Consumer<File> done);

    /**
     * Returns a description of the ffmpeg Clips can download, such as "195 MB, BtbN on GitHub, GPL-3.0". Returns null
     * when none is offered.
     */
    String ffmpegOffer();

    /**
     * Downloads the offered ffmpeg. Must only be called after the player agreed.
     *
     * @param done Receives the file, or null if the download failed.
     * @return The current progress, from 0 to 1.
     */
    java.util.function.DoubleSupplier downloadFfmpeg(java.util.function.Consumer<File> done);
  }

  /**
   * The parts Clips adds to the pause menu.
   */
  public interface PauseMenu {
    boolean pressed(GuiButton button);

    /**
     * Returns the button that opens the library, as x, y, width and height.
     */
    int[] libraryButton();

    /**
     * Invoked when the mouse is clicked.
     *
     * @return Whether the click was handled, in which case the menu does not see it.
     */
    boolean clicked(int mouseX, int mouseY, int button);
    boolean typed(char typed, int key);
    void draw(int mouseX, int mouseY);
    void closed();
  }

  private static Host host;

  public final Setting.Slider length = add(new Setting.Slider("Clip length", 30, 5, 120, 5, "Seconds a clip goes back"));
  public final Setting.Toggle highlights =
      add(new Setting.Toggle("Highlights", true, "After a fight, offer a clip of its combo or kill"));
  public final Setting.Key clipKey = key("Save clip key", Keyboard.KEY_F9, "Saves the last seconds. While a highlight is offered, saves that");
  public final Setting.Key recordKey = key("Record key", Keyboard.KEY_F8, "Starts and stops recording a whole match");

  public final Setting.Folder folder = add(new Setting.Folder("Clips folder", "Where clips and recordings are saved",
      () -> host == null ? "" : host.folder(), () -> {
        if (host != null) host.chooseFolder();
      }));

  public final Setting.Slider tail =
      grouped("Highlights", adv(new Setting.Slider("Seconds after a highlight", 3, 0, 15, 1, "How long a highlight's clip goes on after it")));
  public final Setting.Toggle combos = grouped("Highlights", adv(new Setting.Toggle("Clip combos", true, "Offer a clip of long combos")));
  public final Setting.Slider comboHits =
      grouped("Highlights", adv(new Setting.Slider("Combo hits", 5, 3, 20, 1, "Hits in a row that make a combo")));
  public final Setting.Toggle kills = grouped("Highlights", adv(new Setting.Toggle("Clip kills", true, "Offer a clip of kills")));
  public final Setting.Toggle beds = grouped("Highlights", adv(new Setting.Toggle("Clip bed breaks", false, "Offer a clip when you break a bed")));
  public final Setting.Toggle autoSave =
      grouped("Highlights", adv(new Setting.Toggle("Save highlights by themselves", false, "Save every highlight without a key press")));

  public final Setting.Toggle notifySaved =
      grouped("Recording", adv(new Setting.Toggle("Notify when a clip is saved", true, "Show \"Clip saved\" on the HUD")));
  public final Setting.Toggle acrossServers =
      grouped("Recording", adv(new Setting.Toggle("Keep recording between servers", true, "Go on with the recording after a server change")));
  public final Setting.Toggle microphone =
      grouped("Recording", adv(new Setting.Toggle("Record microphone", false, "Your own voice, as a separate sound in the editor")));
  public final Setting.Slider buffer =
      grouped("Recording", adv(new Setting.Slider("Buffer memory (MB)", 48, 16, 256, 16, "Memory for the last minutes. Long clips on busy servers need more")));
  public final Setting.Toggle collision =
      grouped("Editor", adv(new Setting.Toggle("Free camera collision", false, "The editor's free camera stops at blocks")));

  public final Setting.Key openKey = keyMore("Open Clips key", "Opens your clips and recordings");
  public final Setting.Key clip15Key = keyMore("Save last 15 s key", "Saves the last 15 seconds");
  public final Setting.Key clip30Key = keyMore("Save last 30 s key", "Saves the last 30 seconds");
  public final Setting.Key pauseKey = keyMore("Pause recording key", "Pauses and resumes the recording");
  public final Setting.Key markKey = keyMore("Add marker key", "Marks this moment on the timeline");
  public final Setting.Key instantKey = keyMore("Pause clips key", "Stops and starts keeping the last minutes");
  public final Setting.Key skipKey = keyMore("Skip highlight key", "Closes the offer of a highlight without saving it");

  public final Setting.Toggle showText = grouped("Status", adv(new Setting.Toggle("Show time", true, "The recording's time beside the dot")));
  public final Setting.Toggle showDot = grouped("Status", adv(new Setting.Toggle("Show dot", true, "A dot while recording")));
  public final Setting.Slider dotSize = grouped("Status", adv(new Setting.Slider("Dot size", 5, 2, 12, .5f, "How large the dot is")));
  public final Setting.Color dotColor = grouped("Status", adv(new Setting.Color("Dot color", 0xFFFF4B4B, "Color of the dot while recording")));
  public final Setting.Toggle blink = grouped("Status", adv(new Setting.Toggle("Blinking dot", false, "The dot fades in and out")));
  public final Setting.Slider gap = grouped("Status", adv(new Setting.Slider("Gap", 4, 0, 12, .5f, "Space between the dot and the text")));

  /**
   * The keys, in the order of {@link #settingKeys}.
   */
  private final KeyBinding[] keys = {
      new KeyBinding("Save clip", clipKey.defaultValue(), "Clips"), new KeyBinding("Start or stop recording", recordKey.defaultValue(), "Clips"),
      new KeyBinding("Open Clips", Keyboard.KEY_NONE, "Clips"), new KeyBinding("Save last 15 seconds", Keyboard.KEY_NONE, "Clips"),
      new KeyBinding("Save last 30 seconds", Keyboard.KEY_NONE, "Clips"), new KeyBinding("Pause or resume recording", Keyboard.KEY_NONE, "Clips"),
      new KeyBinding("Add marker", Keyboard.KEY_NONE, "Clips"), new KeyBinding("Pause or resume keeping clips", Keyboard.KEY_NONE, "Clips"),
      new KeyBinding("Skip highlight", Keyboard.KEY_NONE, "Clips")};
  private final Setting.Key[] settingKeys = {clipKey, recordKey, openKey, clip15Key, clip30Key, pauseKey, markKey, instantKey, skipKey};
  private boolean keysReady;

  /**
   * Whether the replay mod is installed.
   */
  public static boolean available() { return host != null; }

  /**
   * Returns Clips' side for other features, or null without the replay mod.
   */
  public static Host host() { return host; }

  public static void open(GuiScreen from) {
    if (host != null) host.openLibrary(from);
  }

  /**
   * Whether the library has been opened before. 0 means not looked up yet, 1 means no and 2 means yes.
   */
  private static int seen;

  private static File seenMark() { return new File(net.minecraft.client.Minecraft.getMinecraft().mcDataDir, "config/sui/clips-seen.done"); }

  /**
   * Whether nobody has opened the library in this game folder yet.
   */
  public static boolean isNew() {
    if (seen == 0) seen = seenMark().exists() ? 2 : 1;
    return seen == 1;
  }

  /**
   * Invoked when the library was opened.
   */
  public static void opened() {
    if (!isNew()) return;
    seen = 2;
    try {
      seenMark().getParentFile().mkdirs();
      seenMark().createNewFile();
    } catch (java.io.IOException again) {
      // the mark comes back at the next start
    }
  }

  public ClipsModule() {
    super("Clips", false, Anchor.TOP_CENTER, 0, 46, 60, 9);
    add(new Setting.Action("Your clips and recordings", "Open Clips", "Look at, edit and export your clips", () -> {
      if (host != null) host.openLibrary(mc.currentScreen);
    }));
    background.makeDefault(true);
    backgroundColor.makeDefault(0xE00B0C10);
    radius.makeDefault(6f);
    padding.makeDefault(5f);
    minecraftFont.makeDefault(false);
    textShadow.makeDefault(false);
    for (int i = 0; i < keys.length; i++) {
      final KeyBinding key = keys[i];
      settingKeys[i].twin = key;
      settingKeys[i].bind(new Setting.Key.Binding() {
        @Override public int get() { return key.getKeyCode(); }
        @Override public void set(int code) {
          if (key.getKeyCode() == code) return;
          key.setKeyCode(code);
          KeyBinding.resetKeyBindingArrayAndHash();
          if (keysReady) mc.gameSettings.saveOptions();
        }
      });
    }
  }

  private Setting.Key key(String name, int code, String tip) { return add(new Setting.Key(name, code, tip)); }

  private Setting.Key keyMore(String name, String tip) { return grouped("Keys", adv(new Setting.Key(name, 0, tip))); }

  /**
   * Sets the replay mod which works for this card.
   */
  public static void host(Host replay) { host = replay; }

  /**
   * Returns the parts for the pause menu, or null.
   */
  public static PauseMenu pauseMenu(GuiScreen screen, List<GuiButton> buttons) {
    return host != null && Features.on(ClipsModule.class) ? host.pauseMenu(screen, buttons) : null;
  }

  /**
   * Opens the library when the clip key is pressed on the title and pause screens.
   *
   * @return Whether it was that key.
   */
  public static boolean screenKey(GuiScreen screen, int key) {
    ClipsModule module = Features.get(ClipsModule.class);
    if (host == null || module == null || key == 0 || !module.enabled()) return false;
    if (key != module.clipKey.code() && key != module.openKey.code()) return false;
    host.openLibrary(screen);
    return true;
  }

  public boolean clipPressed() { return pressed(0); }
  public boolean recordPressed() { return pressed(1); }
  public boolean openPressed() { return pressed(2); }
  public boolean clip15Pressed() { return pressed(3); }
  public boolean clip30Pressed() { return pressed(4); }
  public boolean pausePressed() { return pressed(5); }
  public boolean markPressed() { return pressed(6); }
  public boolean instantPressed() { return pressed(7); }
  public boolean skipPressed() { return pressed(8); }

  /**
   * Whether a key was pressed since the last call.
   *
   * <p>This uses the presses counted by the game, so a tap shorter than a frame is not missed.
   */
  private boolean pressed(int key) {
    boolean pressed = false;
    while (keys[key].isPressed()) pressed = true;
    return pressed;
  }

  @Override public void sync() {
    if (host == null) return;
    if (!keysReady) {
      if (mc.gameSettings == null) return;
      MenuKey.register(mc.gameSettings, new File(mc.mcDataDir, "options.txt"), keys);
      keysReady = true;
      for (Setting.Key key : settingKeys) key.set(key.code());
    }
    host.tick(this);
  }

  @Override public String searchWords() { return "replay record recording highlight editor export shadowplay video movie"; }

  @Override protected boolean everyFrame() { return true; }

  /**
   * The message that clips are off is shown while the module is off.
   */
  @Override protected boolean drawnWhileOff() { return host != null && host.boxShown(this); }

  @Override protected boolean nothingToShow() { return host == null || !host.boxShown(this); }

  @Override public float width() {
    measure(false);
    return super.width();
  }

  @Override public float height() {
    measure(false);
    return super.height();
  }

  private void measure(boolean editor) {
    if (host == null) return;
    size(host.boxWidth(this, editor || !host.boxShown(this)), lineHeight());
  }

  /**
   * The background is painted with the content, so that the two fade together.
   */
  @Override protected boolean frameBackground() { return false; }

  @Override protected void draw(float partialTicks, boolean editor) {
    if (host == null) return;
    boolean sample = editor || !host.boxShown(this);
    int color = backgroundColor.get(), alpha = Math.round((color >>> 24) * host.boxOpacity(sample));
    if (background.get() && alpha > 0)
      Draw.rounded(-pad(), -pad(), contentWidth() + pad(), contentHeight() + pad(), radius.get(), alpha << 24 | color & 0xFFFFFF);
    host.drawBox(this, sample);
  }

  public int color() { return textColor.get(); }

  /**
   * Draws text in the box's font.
   *
   * @param x The offset from the left of the content.
   */
  public void write(String text, float x, int color) {
    if (color >>> 24 > 5) text(text, x, middleRow(contentHeight()), color);
  }

  public float widthOf(String text) { return textWidth(text); }

  public float rowHeight() { return lineHeight(); }
}
