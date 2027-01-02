package dev.sui.hud;

import dev.sapphire.replay.HudValues;
import dev.sapphire.replay.ReplayMods;
import dev.sapphire.replay.ReplayState;
import dev.sui.font.Fonts;
import dev.sui.font.SapphireFontRenderer;
import dev.sui.render.WholePixels;
import net.minecraft.client.gui.FontRenderer;
import dev.sui.render.Draw;
import dev.sui.render.Shapes;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;

/**
 * One HUD element: a named box with an anchor on the screen, an offset, a scale and a list of settings.
 *
 * <p>Subclasses report the size of their <em>content</em> with {@link #size} and draw it in content coordinates. This
 * class adds the box around it (padding, background, border) and the text helpers that give every module the same font,
 * color and shadow.
 *
 * <p>{@link #renderBox} draws the box at the current origin and {@link #renderAt} places and scales it, so the HUD and the
 * previews of the editor draw the same thing.
 */
public abstract class AbstractHudModule {
  /**
   * The scale limits of a box that sets none of its own.
   */
  public static final float MIN_SCALE = .25f, MAX_SCALE = 5f;
  protected final Minecraft mc = Minecraft.getMinecraft();
  private final String name;
  private final List<Setting<?>> settings = new ArrayList<>();

  /**
   * The settings every module shares, which come after a module's own in the menu.
   */
  private final java.util.Set<Setting<?>> common =
      java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<Setting<?>, Boolean>());
  private boolean enabled;

  /**
   * Whether the box is shown on the HUD while the module is on.
   *
   * <p>A hidden module keeps working.
   */
  private boolean hudVisible = true;
  private Anchor anchor;
  private float offsetX, offsetY, contentWidth, contentHeight, scale = 1;
  private Anchor defaultAnchor;
  private float defaultX, defaultY;

  /**
   * Whether the hold key is down, which flips the box's visibility.
   *
   * <p>Never saved, as {@link #hudVisible} keeps the real value.
   */
  private boolean held;

  private boolean toggleDown;

  /**
   * The code of the hold key, or 0.
   *
   * <p>Mirrored from {@link HoldKeys}, so that the check every frame is a field read.
   */
  private int holdCode;

  /**
   * The key that flips the visibility of the box while it is held and no screen is open.
   */
  private final Setting.Key holdKey =
      add(new Setting.Key("Hold to show", 0, "While this key is held, a hidden box shows and a shown box hides (only with no screen open)"));
  protected final Setting.Toggle background =
      grouped("Background", add(new Setting.Toggle("Background", true, "A dark box behind the module")));
  protected final Setting.Color backgroundColor =
      grouped("Background", adv(new Setting.Color("Background color", 0x6F000000, "Colour and see-through amount of the box")));
  protected final Setting.Slider radius =
      grouped("Background", adv(new Setting.Slider("Corner radius", 0, 0, 8, .5f, "How round the corners of the box are")));
  protected final Setting.Slider padding =
      grouped("Background", adv(new Setting.Slider("Padding", 4, 0, 10, .5f, "Space between the text and the edge of the box")));
  protected final Setting.Toggle border = grouped("Border", adv(new Setting.Toggle("Border", false, "A thin outline around the box")));
  protected final Setting.Color borderColor = grouped("Border", adv(new Setting.Color("Border color", 0xFFFFFFFF, "Colour of the outline")));
  protected final Setting.Toggle chromaBorder =
      grouped("Border", adv(new Setting.Toggle("Chroma border", false, "Cycle the outline through rainbow colours")));
  protected final Setting.Color textColor = grouped("Text", add(new Setting.Color("Text color", 0xFFFFFFFF, "Colour of the text")));
  protected final Setting.Toggle chromaText =
      grouped("Text", add(new Setting.Toggle("Chroma text", false, "Cycle the text through rainbow colours")));
  protected final Setting.Slider chromaSpeed =
      grouped("Text", adv(new Setting.Slider("Chroma speed", 4, 1, 10, 1, "How fast the rainbow moves (higher is faster)")));
  protected final Setting.Toggle textShadow = grouped("Text", adv(new Setting.Toggle("Text shadow", true, "A dark shadow behind the letters so they stay readable")));
  protected final Setting.Toggle minecraftFont =
      grouped("Text", adv(new Setting.Toggle("Minecraft font", true, "On: the blocky Minecraft font. Off: the smooth Geist font")));

  /**
   * Puts a setting under a menu heading and returns it.
   */
  protected static <S extends Setting<?>> S grouped(String group, S setting) {
    setting.setGroup(group);
    return setting;
  }

  protected AbstractHudModule(
      String name, boolean enabled, Anchor anchor, float x, float y, float width, float height) {
    this.name = name;
    // the default comes from Defaults, and a saved choice replaces it when the config loads
    this.enabled = dev.sui.config.Defaults.moduleOn(name, enabled);
    this.anchor = this.defaultAnchor = anchor;
    this.offsetX = this.defaultX = x;
    this.offsetY = this.defaultY = y;
    this.contentWidth = width;
    this.contentHeight = height;
    common.addAll(settings);
    holdCode = HoldKeys.get(name);
    holdKey.bind(new Setting.Key.Binding() {
      @Override public int get() { return holdCode; }
      @Override public void set(int key) {
        holdCode = key;
        HoldKeys.set(AbstractHudModule.this.name, key);
      }
    });
  }

  protected final <T extends Setting<?>> T add(T setting) {
    settings.add(setting);
    if (name != null) dev.sui.server.RelayReportSource.bindOption(name, setting);
    return setting;
  }

  /**
   * Puts a setting under "More options" and returns it.
   */
  protected final <T extends Setting<?>> T adv(T setting) {
    setting.markAdvanced();
    return add(setting);
  }

  /**
   * Returns the settings the menu shows first: this module's own, then the shared basics.
   */
  public List<Setting<?>> basicSettings() {
    List<Setting<?>> out = new ArrayList<>();
    // the hold key is right under the on/off switch and the scale
    if (hasHud()) out.add(holdKey);
    for (Setting<?> s : settings()) if (!s.isAdvanced() && !common.contains(s)) out.add(s);
    // a module without a HUD box has no use for the settings of the box
    if (hasHud()) for (Setting<?> s : settings()) if (!s.isAdvanced() && common.contains(s) && s != holdKey) out.add(s);
    return out;
  }

  /**
   * Returns the settings behind "More options".
   */
  public List<Setting<?>> advancedSettings() {
    List<Setting<?>> out = new ArrayList<>();
    for (Setting<?> s : settings()) if (s.isAdvanced() && (hasHud() || !common.contains(s))) out.add(s);
    return out;
  }

  /**
   * Invoked once per client tick while the module is enabled.
   *
   * <p>Values should be computed here rather than in {@link #draw}.
   */
  public void tick() {}

  /**
   * Places, scales and draws the box.
   *
   * <p>Must be called with the matrix in GUI units. The box is drawn in HUD units (see {@link HudSpace}).
   */
  public final void render(ScaledResolution resolution, float partialTicks, boolean editor) {
    HudSpace space = HudManager.space(resolution);
    LayoutMath.Box box = box(space);
    float x = box.screenX(space), y = box.screenY(space);
    if (!editor && (x >= space.width || y >= space.height || x + box.w() <= 0 || y + box.h() <= 0)) return;
    float pixels = space.density * box.scale, factor = pixelArt() ? WholePixels.factor(pixels * pixelSize()) : 1;
    if (factor == 1) {
      renderIn(space, box, x, y, pixels, partialTicks, editor);
      return;
    }
    if (!editor && (!shownOnHud() || nothingToShow())) return;
    // a part of an icon or a letter can reach past the box
    float over = Math.max(2, reach()) * box.scale, r = space.ratio;
    WholePixels.draw((x - over) * r, (y - over) * r, (box.w() + 2 * over) * r, (box.h() + 2 * over) * r, x * r, y * r, factor,
        () -> renderIn(space, box, x, y, pixels * factor, partialTicks, editor));
  }

  /**
   * @param pixels The pixels per unit of the box in the picture it is drawn into.
   */
  private void renderIn(HudSpace space, LayoutMath.Box box, float x, float y, float pixels, float partialTicks, boolean editor) {
    float fontPixels = SapphireFontRenderer.hudPixels;
    GlStateManager.pushMatrix();
    try {
      if (space.ratio != 1f) GlStateManager.scale(space.ratio, space.ratio, 1);
      SapphireFontRenderer.hudPixels = pixels;
      // the compass can fit a narrower visible box without changing its configured width
      if (box.width == width()) {
        renderAt(x, y, box.scale, partialTicks, editor);
      } else {
        float original = contentWidth;
        try {
          contentWidth = box.width - 2 * pad();
          renderAt(x, y, box.scale, partialTicks, editor);
        } finally {
          contentWidth = original;
        }
      }
    } finally {
      SapphireFontRenderer.hudPixels = fontPixels;
      GlStateManager.popMatrix();
    }
  }

  /**
   * Draws the box at a scale with its top left corner at (x, y) in GUI units.
   */
  public final void renderAt(float x, float y, float scale, float partialTicks, boolean editor) {
    GlStateManager.pushMatrix();
    try {
      GlStateManager.translate(x, y, 0);
      GlStateManager.scale(scale, scale, 1);
      renderBox(partialTicks, editor);
    } finally {
      GlStateManager.popMatrix();
    }
  }

  /**
   * Draws the box for a menu, with its top left corner at (x, y) in framebuffer pixels.
   */
  public final void renderPreview(float x, float y, float scale) {
    float fontPixels = SapphireFontRenderer.hudPixels;
    SapphireFontRenderer.hudPixels = scale;
    try {
      renderAt(x, y, scale, 0, true);
    } finally {
      SapphireFontRenderer.hudPixels = fontPixels;
    }
  }

  /**
   * Draws the background, border and content with the box's top left corner at the current origin.
   */
  public final void renderBox(float partialTicks, boolean editor) {
    float w = width(), h = height();
    if (w <= 0 || h <= 0) return;
    if (!editor && (!shownOnHud() || nothingToShow())) return;
    GlStateManager.color(1, 1, 1, 1);
    GlStateManager.enableBlend();
    drawBehind(w, h);
    if (frameBackground()) Draw.rounded(0, 0, w, h, radius.get(), backgroundColor.get());
    float thickness = border.get() ? frameBorderThickness() : 0;
    if (thickness > 0)
      Shapes.roundedOutline(
          0, 0, w, h, radius.get(), thickness, chromaBorder.get() ? chroma(borderColor.get(), 0, 0) : borderColor.get());
    float p = pad();
    float previousFontOffset = SapphireFontRenderer.hudPadding;
    GlStateManager.pushMatrix();
    try {
      GlStateManager.translate(p, p, 0);
      SapphireFontRenderer.hudPadding = p;
      draw(partialTicks, editor);
    } finally {
      SapphireFontRenderer.hudPadding = previousFontOffset;
      GlStateManager.popMatrix();
      GlStateManager.color(1, 1, 1, 1);
    }
  }

  /**
   * Draws the content, where (0, 0) is its top left corner inside the padding.
   */
  protected abstract void draw(float partialTicks, boolean editor);

  /**
   * Whether the box shows Minecraft's font or icons, whose pixels would be uneven at most scales.
   */
  protected boolean pixelArt() {
    return useVanilla();
  }

  /**
   * Returns how many units of the box one pixel of its font and icons takes.
   */
  protected float pixelSize() {
    return 1;
  }

  /**
   * Draws what is behind the box, which may reach past it as far as {@link #reach} says.
   */
  protected void drawBehind(float w, float h) {}

  /**
   * Returns how many units the module draws past its box.
   */
  protected float reach() {
    return 0;
  }

  protected boolean frameBackground() {
    return background.get();
  }

  protected float frameBorderThickness() {
    return 1;
  }

  /**
   * Whether the module has no content right now, in which case the box is only drawn in the editor.
   */
  protected boolean nothingToShow() {
    return false;
  }

  /**
   * Whether the box moves every frame, and has to be drawn over the cached HUD image.
   */
  protected boolean everyFrame() {
    return false;
  }

  /**
   * Whether the module still has something to show while switched off.
   *
   * <p>Only asked of live boxes.
   */
  protected boolean drawnWhileOff() {
    return false;
  }

  /**
   * Returns extra words that the menu's search finds this card by, which are never shown.
   */
  public String searchWords() {
    return "";
  }

  /**
   * Whether the module has a box on the HUD.
   *
   * <p>Others are not shown in the HUD editor.
   */
  public boolean hasHud() {
    return true;
  }

  /**
   * Whether the box has padding.
   *
   * <p>False for modules whose own artwork fills it from edge to edge.
   */
  protected boolean padded() {
    return true;
  }

  /**
   * Whether the HUD editor can move and scale the module.
   */
  public boolean placeable() {
    return hasHud();
  }

  protected final float pad() {
    return padded() ? padding.get() : 0;
  }

  /**
   * Whether the box follows Minecraft's GUI scale and stays on whole GUI units, like the parts of the game's own HUD.
   */
  protected boolean guiScaled() {
    return false;
  }

  /**
   * Whether a setting fixes this module's position and scale relative to the game's HUD.
   */
  protected boolean layoutLocked() {
    return false;
  }

  /**
   * Returns the offset added to the box's row before it is scaled, for a box that follows the GUI scale.
   */
  protected double rowShift(float drawnScale) {
    return 0;
  }

  public float minScale() {
    return MIN_SCALE;
  }

  public float maxScale() {
    return MAX_SCALE;
  }

  private float drawnScale(HudSpace space, float scale) {
    return guiScaled() ? scale / space.ratio : scale;
  }

  void stepScale(boolean up) {
    scale(Math.round((scale() + (up ? .05f : -.05f)) * 20) / 20f);
  }

  /**
   * Sets the scale to the size the box had in a config older than version 6, when boxes were only drawn in whole pixels.
   */
  protected void wholeScale(HudSpace space) {
    float drawn = LayoutMath.crisp(drawnScale(space, scale), space.density);
    scale(guiScaled() ? drawn * space.ratio : drawn);
  }

  /**
   * Returns this box for the layout calculations: HUD units, the scale it is drawn at and the screen it anchors to.
   */
  public LayoutMath.Box box(HudSpace space) {
    float[] spot = ReplayMods.spot(name);
    return spot == null ? box(space, anchor, offsetX, offsetY, scale)
        : box(space, Anchor.values()[(int) spot[0]], spot[1], spot[2], spot[3]);
  }

  private LayoutMath.Box box(HudSpace space, Anchor anchor, float offsetX, float offsetY, float scale) {
    boolean gui = guiScaled();
    LayoutMath.Box box = new LayoutMath.Box(anchor, offsetX, offsetY, width(), height(), drawnScale(space, scale),
        space.areaWidth(gui), space.areaHeight(gui));
    box.whole = gui;
    if (gui) box.shiftY = rowShift(box.scale);
    return box;
  }

  /**
   * Returns where a replay shows the box, as its anchor, offset and scale for {@link ReplayMods}.
   */
  private float[] spot() {
    float[] spot = ReplayMods.spot(name);
    return spot != null ? spot : new float[] {anchor.ordinal(), offsetX, offsetY, scale};
  }

  /**
   * Returns the place in a replay after the box was dragged, which snaps like in the HUD editor.
   *
   * @param x The wanted left edge in HUD units.
   * @param snap Whether it snaps to the middle and to other boxes.
   * @param pointerX The position of the pointer in HUD units.
   */
  public float[] dragged(HudSpace space, float x, float y, boolean snap, float pointerX, float pointerY, List<AbstractHudModule> others) {
    float[] spot = spot();
    LayoutMath.Box box = box(space);
    List<LayoutMath.Box> near = new ArrayList<>();
    if (snap) for (AbstractHudModule other : others) if (other != this) near.add(other.box(space));
    LayoutMath.drag(box, box.offsetX + x - box.x(), box.offsetY + y - box.y(), (float) space.width, (float) space.height,
        snap ? LayoutMath.region(pointerX, pointerY, space.width, space.height) : null, near);
    LayoutMath.reanchor(box, space.width, space.height);
    return new float[] {box.anchor.ordinal(), box.offsetX, box.offsetY, spot[3]};
  }

  /**
   * Returns the place in a replay with the box a step larger or smaller, which keeps its center.
   */
  public float[] resized(HudSpace space, boolean up) {
    float[] spot = spot();
    LayoutMath.Box from = box(space);
    float next = Math.max(minScale(), Math.min(maxScale(), Math.round((spot[3] + (up ? .1f : -.1f)) * 20) / 20f));
    LayoutMath.Box box = box(space, Anchor.values()[(int) spot[0]], spot[1], spot[2], next);
    float x = from.x() + (from.w() - box.w()) / 2, y = from.y() + (from.h() - box.h()) / 2;
    LayoutMath.drag(box, box.offsetX + x - box.x(), box.offsetY + y - box.y(), (float) space.width, (float) space.height, null, Collections.<LayoutMath.Box>emptyList());
    LayoutMath.reanchor(box, space.width, space.height);
    return new float[] {box.anchor.ordinal(), box.offsetX, box.offsetY, next};
  }

  /**
   * Whether the player can put the box somewhere else in a replay.
   */
  public boolean movable() {
    return hasHud() && !layoutLocked();
  }

  /**
   * Returns where the box would be drawn as {x, y, width, height} in HUD units.
   */
  public float[] bounds(HudSpace space) {
    return box(space).drawnBounds(space);
  }

  /**
   * Returns where the box is drawn as {x, y, width, height} in GUI units.
   */
  public float[] bounds(ScaledResolution r) {
    HudSpace space = HudManager.space(r);
    LayoutMath.Box box = box(space);
    return guiUnits(box.drawnBounds(space), space);
  }

  /**
   * Returns everything the module draws, in GUI units.
   */
  float[] paintedBounds(ScaledResolution r) {
    float[] b = bounds(r);
    HudSpace space = HudManager.space(r);
    float over = reach() * box(space).scale * space.ratio;
    return over == 0 ? b : new float[] {b[0] - over, b[1] - over, b[2] + 2 * over, b[3] + 2 * over};
  }

  /**
   * Returns the box that the HUD editor outlines and hit-tests as {x, y, width, height} in GUI units.
   */
  public float[] editorBounds(HudSpace space) {
    LayoutMath.Box box = box(space);
    if (!box.whole) return guiUnits(box.drawnBounds(space), space);
    return guiUnits(LayoutMath.onScreen(LayoutMath.pixel(box.x(), space.density), LayoutMath.pixel(box.y(), space.density), box.w(), box.h(),
        space.width, space.height), space);
  }

  private static float[] guiUnits(float[] b, HudSpace space) {
    for (int i = 0; i < 4; i++) b[i] *= space.ratio;
    return b;
  }

  public String name() {
    return name;
  }

  /**
   * Whether the switch is part of profiles and HUD history.
   *
   * <p>False for switches that only apply to a connection.
   */
  public boolean rememberEnabled() { return true; }

  /**
   * Whether the player has switched the module on, as shown in the menu.
   */
  public boolean userEnabled() {
    return enabled;
  }

  private long blockedVersion = -2;
  private boolean blocked;
  private Boolean enabledOverride;

  /**
   * Whether the server has switched this mod off.
   *
   * <p>The player's own setting is kept.
   */
  public boolean serverBlocked() {
    long version = dev.sui.server.ServerRulesBridge.cachedVersion();
    if (version != blockedVersion) {
      blockedVersion = version;
      blocked = dev.sui.server.ServerRulesBridge.moduleBlocked(name);
      enabledOverride = dev.sui.server.ServerRulesBridge.moduleEnabledOverride(name);
    }
    return blocked;
  }

  /**
   * Whether the module is in effect.
   *
   * <p>{@link #userEnabled()} is the choice saved in the profile.
   */
  public boolean enabled() {
    return !(ReplayState.active && offInReplay()) && switchedOn();
  }

  /**
   * The characters that a recording puts in front of each box's name.
   */
  private static final char SHOWN = '+', HIDDEN = '-', HIDDEN_WITH_KEY = '~', OFF = 0;

  /**
   * What a recording puts in front of a box that was not on the screen but is recorded anyway.
   *
   * <p>The two characters keep older versions from taking it for one that is on.
   */
  private static final String KEPT = "*:";
  private String recordedBoxes;
  private char recordedMark;
  private boolean recordedAnyway;

  final void mark(StringBuilder boxes) {
    if (enabled()) boxes.append(hudVisible ? SHOWN : holdKeyCode() == 0 ? HIDDEN : HIDDEN_WITH_KEY).append(name).append('\n');
    if (alwaysRecorded() && !serverBlocked() && !(enabled() && hudVisible)) boxes.append(KEPT).append(name).append('\n');
  }

  /**
   * Whether the open replay recorded this module as on.
   *
   * <p>False outside a replay, or in an older recording.
   */
  private boolean recorded() {
    String all = HudValues.replayed(HudValues.MODS);
    if (all == null) return false;
    if (all != recordedBoxes) {
      recordedBoxes = all;
      recordedMark = OFF;
      recordedAnyway = false;
      for (String line : all.split("\n"))
        if (line.length() == name.length() + 1 && line.endsWith(name)) recordedMark = line.charAt(0);
        else if (line.length() == name.length() + 2 && line.startsWith(KEPT) && line.endsWith(name)) recordedAnyway = true;
    }
    return true;
  }

  /**
   * Whether the open replay can have this box on the screen.
   */
  final boolean inReplay() {
    if (!hasHud() || !switchedOnThen()) return false;
    if (recorded()) return recordedMark != HIDDEN && (recordedAs() >= 0 || !offInReplay());
    return hudVisible && (offInReplay() ? fromRecording() : true);
  }

  /**
   * Whether the open replay can show this box although it was not on the screen.
   */
  final boolean couldBeInReplay() {
    return !offInReplay() || recordedAs() >= 0 && recorded() && recordedAnyway;
  }

  /**
   * Whether the box is one that a recording keeps even when it is not on the screen.
   *
   * <p>A player can then show it in the replay.
   */
  protected boolean alwaysRecorded() {
    return false;
  }

  /**
   * Whether the module works only for the recording right now.
   */
  public final boolean onlyRecorded() {
    return alwaysRecorded() && HudValues.recording && !ReplayState.active && !enabled() && !serverBlocked();
  }

  /**
   * Invoked instead of {@link #tick} while the module is off and only works for the recording.
   */
  protected void tickForRecording() {
    tick();
  }

  private boolean switchedOn() {
    return ReplayMods.added(name) || switchedOnThen();
  }

  private boolean switchedOnThen() {
    if (ReplayState.active && hasHud() && recorded()) return recordedMark != OFF;
    boolean blockedNow = serverBlocked();
    return (enabledOverride == null ? enabled : enabledOverride.booleanValue()) && !blockedNow;
  }

  public void enabled(boolean value) {
    enabled = value;
  }

  /**
   * Whether the module is off while a replay is open.
   *
   * <p>True for anything that works on the player's own input or connection.
   */
  protected boolean offInReplay() {
    return false;
  }

  /**
   * Returns the number in HudValues under which a recording keeps what this box shows, or -1 when a replay can work it
   * out.
   *
   * <p>Such a box only shows what {@link #showRecorded} restores.
   */
  protected int recordedAs() {
    return -1;
  }

  /**
   * Invoked once per tick while recording, to store what is on the screen in HudValues, or null when the box is not.
   */
  protected void record(boolean shown) {}

  /**
   * Restores what was recorded for the shown moment of a replay.
   *
   * <p>The value comes from a file, and any exception hides the box.
   */
  protected void showRecorded(String value) {}

  private boolean unreadable;

  /**
   * Whether a replay shows this box as it was recorded.
   */
  public final boolean fromRecording() {
    int id = recordedAs();
    return id >= 0 && !unreadable && HudValues.replayed(id) != null && switchedOn();
  }

  final void readRecorded() {
    unreadable = false;
    if (!fromRecording()) return;
    try {
      showRecorded(HudValues.replayed(recordedAs()));
    } catch (RuntimeException damaged) {
      unreadable = true;
    }
  }

  final void unreadable() {
    unreadable = true;
  }

  /**
   * Whether the box is on the screen when it has something to show.
   */
  public final boolean drawn() {
    return enabled() || fromRecording();
  }

  /**
   * Invoked when a replay was opened, closed or moved to another moment.
   *
   * <p>Anything counted before must be dropped.
   */
  protected void replayJumped() {}

  public boolean hudVisible() {
    return hudVisible;
  }

  public void hudVisible(boolean value) {
    hudVisible = value;
  }

  /**
   * Whether the box is drawn right now, which is the saved visibility, flipped while the hold key is down.
   */
  public boolean shownOnHud() {
    return ReplayMods.added(name) || (ReplayState.active && recorded() ? recordedMark == SHOWN : hudVisible) != held;
  }

  /**
   * Returns the code of the hold key, 0 for none.
   *
   * <p>Mouse buttons are -100 + button. Modules without a box have none.
   */
  public int holdKeyCode() {
    return hasHud() ? holdCode : 0;
  }

  public boolean held() {
    return held;
  }

  /**
   * Returns the code of the key that shows or hides the box with a press, 0 for none.
   */
  public int toggleKeyCode() {
    return 0;
  }

  /**
   * Invoked by the HUD every frame with whether the toggle key is down.
   *
   * @return Whether it was just pressed.
   */
  public boolean togglePressed(boolean down) {
    boolean pressed = down && !toggleDown;
    toggleDown = down;
    return pressed;
  }

  /**
   * Invoked by the HUD every frame with whether the hold key is down.
   *
   * @return Whether that changed.
   */
  public boolean held(boolean down) {
    if (held == down) return false;
    held = down;
    return true;
  }

  /**
   * Anchors the box to the region of the screen its center is in, without moving it (see {@link LayoutMath#reanchor}).
   */
  public void reanchor(HudSpace space) {
    LayoutMath.Box box = box(space);
    if (!LayoutMath.reanchor(box, space.width, space.height)) return;
    anchor = box.anchor;
    offsetX = box.offsetX;
    offsetY = box.offsetY;
  }

  public Anchor anchor() {
    return anchor;
  }

  public void anchor(Anchor value) {
    anchor = value;
  }

  public float offsetX() {
    return offsetX;
  }

  public float offsetY() {
    return offsetY;
  }

  public void offset(float x, float y) {
    offsetX = x;
    offsetY = y;
  }

  /**
   * Converts a place saved in GUI units (a config older than version 5) to HUD units.
   *
   * <p>The box keeps its distance from its anchor and its size in pixels, so a layout of boxes next to each other stays as
   * it was. A box that follows the GUI scale keeps its own scale, and one at its default place stays there.
   */
  protected void offsetFromGuiUnits(HudSpace space) {
    boolean moved = anchor != defaultAnchor || offsetX != defaultX || offsetY != defaultY;
    if (moved) {
      offsetX /= space.ratio;
      offsetY /= space.ratio;
    }
    if (!guiScaled() && (moved || scale != 1f)) scale(scale / space.ratio);
  }

  /**
   * Returns the unscaled width of the box, including the padding.
   */
  public float width() {
    return contentWidth <= 0 ? 0 : contentWidth + 2 * pad();
  }

  /**
   * Returns the unscaled height of the box, including the padding.
   */
  public float height() {
    return contentHeight <= 0 ? 0 : contentHeight + 2 * pad();
  }

  protected final float contentWidth() {
    return contentWidth;
  }

  protected final float contentHeight() {
    return contentHeight;
  }

  /**
   * Sets the size of the content, without the padding.
   */
  protected void size(float w, float h) {
    contentWidth = w;
    contentHeight = h;
  }

  public float scale() {
    return scale;
  }

  public void scale(float value) {
    // a box that follows the GUI scale is sized in hundredths of its drawn size, so its own scale stays as given
    scale = guiScaled() ? Math.max(minScale(), Math.min(maxScale(), value)) : LayoutMath.scale(value, minScale(), maxScale());
  }

  public List<Setting<?>> settings() {
    return Collections.unmodifiableList(settings);
  }

  /**
   * Sets the default place of the box, which a layout reset returns it to.
   */
  public void defaultLayout(Anchor anchor, float x, float y) {
    this.anchor = defaultAnchor = anchor;
    offsetX = defaultX = x;
    offsetY = defaultY = y;
  }

  public void resetLayout() {
    anchor = defaultAnchor;
    offsetX = defaultX;
    offsetY = defaultY;
    scale = 1f;
  }

  public void resetSettings() {
    for (Setting<?> setting : settings) setting.reset();
  }

  /**
   * Returns the rainbow color for the current time and position, with the alpha of {@code argb}.
   */
  protected final int chroma(int argb, float x, float y) {
    float period = 12000f / chromaSpeed.get();
    float hue = ((ReplayState.millis() % 1000000L) / period + (x + y) * 0.004f) % 1f;
    int alpha = argb >>> 24 == 0 ? 0xFF : argb >>> 24;
    return (alpha << 24) | (java.awt.Color.HSBtoRGB(hue, 0.75f, 1f) & 0xFFFFFF);
  }

  protected final float text(String text, float x, float y, int color) {
    if (chromaText.get() && color == textColor.get()) color = chroma(color, x, y);
    if (useVanilla()) {
      FontRenderer font = mc.fontRendererObj;
      return textShadow.get() ? font.drawStringWithShadow(text, x, y, color) : font.drawString(text, x, y, color, false);
    }
    return textShadow.get()
        ? Fonts.hud().drawStringWithShadow(text, x, y, color)
        : Fonts.hud().drawString(text, x, y, color);
  }

  private boolean useVanilla() {
    return (minecraftFont.get() || dev.sui.font.SapphireFontRenderer.minecraft) && mc.fontRendererObj != null;
  }

  protected final int textWidth(String text) {
    if (useVanilla()) return mc.fontRendererObj.getStringWidth(text);
    return Fonts.hud().getStringWidth(text);
  }

  /**
   * Returns the distance from the start of a line to the middle of its letters.
   */
  protected final float textMiddle(String text) {
    return useVanilla() ? textWidth(text) / 2f : Fonts.hud().inkMiddle(text);
  }

  /**
   * Returns how far a row moves right and down to put its letters in the middle of a box.
   *
   * <p>Minecraft's font leaves a column free after each letter and a row below it. The result is in whole device pixels.
   */
  protected final float inkShift() {
    float pixels = SapphireFontRenderer.hudPixels;
    return useVanilla() && padded() && pixels > 0 ? (float) Math.floor(pixels / 2) / pixels : 0;
  }

  /**
   * Returns the height of a text row, which the shadow fits inside.
   */
  protected final int lineHeight() {
    if (useVanilla()) return mc.fontRendererObj.FONT_HEIGHT;
    return Fonts.hud().lineHeight();
  }

  /**
   * Returns where a row starts whose letters are centered in {@code height}.
   *
   * <p>Minecraft's letters are 7 high at the top of their row.
   */
  protected final float middleRow(float height) {
    return (height - (useVanilla() ? 7 : lineHeight())) / 2f;
  }

  /**
   * Returns the distance between the tops of two text rows.
   */
  protected final int lineStep() {
    return lineHeight() + 1;
  }

  /**
   * Returns the height of {@code lines} stacked text rows.
   */
  protected final float linesHeight(int lines) {
    return lines <= 0 ? 0 : lines * lineHeight() + (lines - 1) * (lineStep() - lineHeight());
  }

  /**
   * Draws a line of text centered horizontally in the content.
   */
  protected void centered(String text, float y) {
    text(text, contentWidth / 2f - textMiddle(text), y, textColor.get());
  }
}
