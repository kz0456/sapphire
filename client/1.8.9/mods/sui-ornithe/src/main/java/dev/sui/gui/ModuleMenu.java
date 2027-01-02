package dev.sui.gui;

import dev.sapphire.text.T;
import com.google.gson.JsonObject;
import dev.sui.Sui;
import dev.sui.config.Defaults;
import dev.sui.config.ProfileFiles;
import dev.sui.font.Fonts;
import dev.sui.font.SapphireFontRenderer;
import dev.sui.hud.AbstractHudModule;
import dev.sui.hud.Anchor;
import dev.sui.hud.HudElement;
import dev.sui.hud.LayoutMath;
import dev.sui.hud.Setting;
import dev.sui.input.Letters;
import dev.sui.render.Draw;
import java.awt.Color;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/**
 * The menu of all modules and their settings, with the hub and the HUD editor.
 */
public class ModuleMenu extends GuiScreen {
  static final ResourceLocation PROFILE_ICON =
      new ResourceLocation("sapphire", "ui/icons/profiles.png");
  static final ResourceLocation LOGO = SapphireTheme.LOGO;
  private static final ResourceLocation LOGO_SHADOW = new ResourceLocation("sapphire", "ui/logo-shadow.png");
  static final ResourceLocation COG_ICON = new ResourceLocation("sapphire", "ui/icons/settings.png");

  /**
   * The color of the X that switches a HUD box's module off.
   */
  static final int REMOVE_RED = 0xFFF2848F;
  static final int RED = SapphireTheme.ACCENT, CARD = 0xE614161B, MUTED = SapphireTheme.MUTED;

  enum View {
    COSMETICS,
    HUB,
    CARDS,
    SETTINGS,
    PROFILES,
    HUD
  }

  final GuiScreen parent;
  final boolean modsOnly;
  final List<Card> allCards = new ArrayList<>(), visibleCards = new ArrayList<>();
  final List<String> categories = new ArrayList<>();
  final List<UiFade> cardFades = new ArrayList<>();
  ModulesLayout layout;
  GuiTextField search, editField, profileField;
  ProfileFiles profiles;
  List<String> profileNames = Collections.emptyList();

  String activeProfile = "Default", category = "All", profileError = "";
  Card selected;
  View view = View.CARDS;

  /**
   * Whether the HUD editor is open, for its frame rate cap.
   */
  public static boolean hudEditorOpen() {
    net.minecraft.client.gui.GuiScreen s = net.minecraft.client.Minecraft.getMinecraft().currentScreen;
    return s instanceof ModuleMenu && ((ModuleMenu) s).view == View.HUD;
  }
  float scroll, targetScroll, settingsScroll, settingsTarget;
  HudElement dragging;

  /**
   * The selected box and the one whose scale handle is held.
   */
  HudElement hudSelected, resizing;
  List<HudHistory.Entry> pendingSnapshot;
  final HudHistory history = new HudHistory();
  Object editing;
  Object editOriginal;
  boolean renameProfile;

  /**
   * Whether the name popup is for a style preset instead of a profile.
   */
  boolean presetModal;
  List<String> presetNames = Collections.emptyList();
  long openedAt;

  /**
   * The view drawn last frame.
   */
  View drawnView;
  long hubEnteredAt, hudEnteredAt;

  /**
   * The GUI scale factor.
   *
   * <p>This screen is laid out in framebuffer pixels, so width and height are scaled up by it.
   */
  int sf = 1;

  /**
   * The zoom of the current view and of the menu.
   *
   * <p>The HUD editor always works at 1:1.
   */
  float zoom = 1f, menuZoom = 1f;
  int baseW, baseH;

  /**
   * Whether the module settings page was opened from a card, which Back returns to.
   */
  boolean fromCards;

  /**
   * Whether the settings page was opened from the HUD editor, which Back returns to.
   */
  boolean returnToHud;

  /**
   * Where Back goes from a module page opened with a HUD box's settings button.
   */
  View hudReturnView = View.HUD;

  /**
   * Whether "More options" is expanded on the open module page.
   */
  boolean showAdvanced;

  /**
   * The settings of the global style page.
   *
   * <p>These are copies, and changing one writes to every module.
   */
  List<Setting<?>> globalSettings;
  final java.util.Set<String> openSections = new java.util.HashSet<>();

  /**
   * The key of a press waiting for its release, or -1.
   *
   * <p>The menu key closes the menu when a tap of it is released, so that holding Shift for a capital letter or a shortcut
   * does not. A key still held from opening the menu only counts after it was let go once.
   */
  int tapKey = -1;
  boolean menuKeyFresh, menuKeyLooked;

  public ModuleMenu() {
    this(null, false);
  }

  public ModuleMenu(GuiScreen parent) {
    this(parent, false);
  }

  boolean startInHud;

  /**
   * Whether the hub is open, where players move HUD elements, switch profiles and open cosmetics or the mod menu.
   */
  boolean hubMode, hubShown;
  float hubX, hubY, hubW, hubH;

  /**
   * Opens the menu straight into the HUD editor.
   */
  public ModuleMenu inHud() {
    startInHud = true;
    return this;
  }

  public ModuleMenu(GuiScreen parent, boolean modsOnly) {
    this.parent = parent;
    this.modsOnly = modsOnly;
    this.hubMode = !modsOnly;
  }

  @Override
  public void initGui() {
    try {
      float[] before = ScreenFade.enter(this);
      if (before != null) sheet.comeFrom(before);
      openedAt = System.currentTimeMillis();
      if (!menuKeyLooked) {
        menuKeyLooked = true;
        menuKeyFresh = !menuKeyHeld();
      }
      if (startInHud) {
        startInHud = false;
        view = View.HUD;
        hubShown = true;
      } else if (hubMode && !hubShown) {
        hubShown = true;
        view = View.HUB;
      }
      sf = Math.max(1, new ScaledResolution(mc).getScaleFactor());
      baseW = width * sf;
      baseH = height * sf;
      // drawn at Minecraft's own GUI scale, a whole number that keeps pixel fonts, HUD previews and icons crisp
      menuZoom = sf;
      zoom = view == View.HUD ? 1f : menuZoom;
      UiWidgets.zoom = zoom;
      width = (int) Math.ceil(baseW / zoom);
      height = (int) Math.ceil(baseH / zoom);
      layout = ModulesLayout.fit(width, height);
      Keyboard.enableRepeatEvents(true);
      // after a resize the search text stays, but a half-typed value or a key being set does not
      String typed = search == null ? "" : search.getText();
      search = new GuiTextField(11, fontRendererObj, layout.panelX + 11, layout.panelY + 10, layout.panelWidth - 22, 8);
      search.setEnableBackgroundDrawing(false);
      search.setTextColor(0xFFFFFFFF);
      search.setMaxStringLength(80);
      search.setText(typed);
      editField = null;
      if (profileField == null) editing = null;
      editOriginal = null;
      profiles = Sui.config().profiles();
      activeProfile = Sui.config().activeProfile();
      refreshProfiles();
      buildCards();
      if (modsOnly) category = "Mods";
      filterCards();
    } catch (Throwable error) {
      fallback("initialization", error);
    }
  }

  void buildCards() {
    allCards.clear();
    categories.clear();
    Collections.addAll(categories, "All", "Enabled", "HUD", "Utility", "Visuals", "Mods");
    List<AbstractHudModule> ordered = new ArrayList<>(Sui.hud().modules());
    Collections.sort(ordered, (m1, m2) -> Integer.compare(profileOrder(m1.name()), profileOrder(m2.name())));
    for (AbstractHudModule module : ordered) {
      if (module instanceof dev.sui.feature.FeatureModule && !((dev.sui.feature.FeatureModule) module).visible()) continue;
      if (livesInSettings(module) && !PROFILE_ORDER.contains(module.name())) continue;
      allCards.add(new Card(module, nativeCategory(module)));
    }
    // keybinds that other mods register go onto one "Keybinds" card under MODS
    try {
      ConfigSnapshot.Mod keys = ModKeys.card();
      if (keys != null) allCards.add(new Card(keys));
    } catch (Throwable error) {
      Sui.reportOnce("mod keybinds", error);
    }
  }

  /**
   * The order of the modules in the shipped profile's browser.
   */
  private static final List<String> PROFILE_ORDER = Arrays.asList(
      "FPS", "CPS", "Toggle sprint", "Zoom", "Keystrokes", "Potion status", "Armour status",
      "Crosshair", "Coordinates", "Waypoints", "Team View", "Scoreboard", "Ping", "Chat", "Tab List", "Nametags",
      "Direction", "Potion counter", "Motion Blur", "Clips",
      "Nick Hider", "Cooldowns", "Combo", "Reach", "Time Changer",
      "Saturation", "Block Overlay",
      "Screenshot Message Enhancer", "FOVChanger", "Chat Macros", "Boss bar", "Freelook",
      "Resource packs", "Menu Blur", "Hitboxes", "Fullbright", "SoundTweaks", "BetterHurtCam",
      "DamageTint", "Overlay Tweaks");

  static int profileOrder(String name) {
    int index = PROFILE_ORDER.indexOf(name);
    return index < 0 ? PROFILE_ORDER.size() : index;
  }

  static String nativeCategory(AbstractHudModule module) {
    if (module instanceof dev.sui.feature.FeatureModule) return ((dev.sui.feature.FeatureModule) module).category();
    String n = module.name();
    if (n.equals("Toggle sprint") || n.equals("Clips")) return "UTILITY";
    if (n.equals("Menu Blur")) return "VISUALS";
    return "HUD";
  }

  void filterCards() {
    visibleCards.clear();
    visibleCards.addAll(
        ModuleSearch.filter(
            allCards, search == null ? "" : search.getText(), "Enabled".equals(category) || "All".equals(category) ? "ALL" : category));
    if ("Enabled".equals(category)) {
      // only what is switched on, without modules that are off and mods whose HUD is hidden
      for (int i = visibleCards.size() - 1; i >= 0; i--) if (!visibleCards.get(i).enabled()) visibleCards.remove(i);
    }
    cardFades.clear();
    for (int i = 0; i < visibleCards.size(); i++) cardFades.add(new UiFade(175));
    targetScroll = scroll = 0;
  }

  @Override
  public void updateScreen() {
    if (mc.theWorld == null) MenuPanorama.tick();
    if (search != null) search.updateCursorCounter();
    if (editField != null) editField.updateCursorCounter();
    if (profileField != null) profileField.updateCursorCounter();
    if (settingsTab == 0 && globalSettings != null && backgroundVersion != dev.sui.gui.CustomBackground.version()) globalSettings = null;
  }

  @Override
  public void onGuiClosed() {
    ScreenFade.left(sheet.place());
    // whatever view it had comes in again when the menu is back
    drawnView = null;
    exitAt = 0;
    finishHudDrag();
    UiWidgets.zoom = 1f;
    Keyboard.enableRepeatEvents(false);
    if (Sui.hud() != null) Sui.hud().editorOpen(false);
    saveCurrent();
  }

  @Override
  public void drawScreen(int guiMouseX, int guiMouseY, float partialTicks) {
    applyZoom();
    // without a world nothing else fills the screen, and what was left in the framebuffer would show
    if (mc.theWorld == null) MenuPanorama.draw(baseW / sf, baseH / sf, partialTicks);
    GlStateManager.pushMatrix();
    GlStateManager.scale(zoom / sf, zoom / sf, 1f);
    try {
      int mx = (int) (Mouse.getX() * (float) width / mc.displayWidth);
      int my = (int) (height - Mouse.getY() * (float) height / mc.displayHeight - 1);
      drawPixels(mx, my, partialTicks);
    } finally {
      GlStateManager.popMatrix();
    }
    if (mc.currentScreen == this) ScreenFade.draw(this);
  }

  /**
   * Switches between the zoomed menu and the 1:1 HUD editor when the view changes.
   */
  void applyZoom() {
    if (Sui.hud() != null) Sui.hud().editorOpen(view == View.HUD || view == View.HUB);
    float want = view == View.HUD ? 1f : menuZoom;
    if (want == zoom || baseW == 0) return;
    zoom = want;
    UiWidgets.zoom = zoom;
    width = (int) Math.ceil(baseW / zoom);
    height = (int) Math.ceil(baseH / zoom);
    layout = ModulesLayout.fit(width, height);
    String text = search == null ? "" : search.getText();
    boolean focus = search != null && search.isFocused();
    search = new GuiTextField(11, fontRendererObj, layout.panelX + 11, layout.panelY + 10, layout.panelWidth - 22, 8);
    search.setEnableBackgroundDrawing(false);
    search.setTextColor(0xFFFFFFFF);
    search.setMaxStringLength(80);
    search.setText(text);
    search.setFocused(focus);
  }

  void drawPixels(int mouseX, int mouseY, float partialTicks) {
    try {
      sheet.beat();
      if (view != drawnView) enterView(view);
      if (exitAt != 0 && UiClock.nanos() - exitAt >= SapphireSheet.CLOSE * 1.0e9F) {
        shut();
        return;
      }
      if (view == View.HUD) {
        layer(controls(hudEnteredAt), partialTicks, () -> drawHudEditor(mouseX, mouseY, partialTicks));
        return;
      }
      hintText = null;
      if (view == View.HUB) {
        layer(controls(hubEnteredAt), partialTicks, () -> drawHub(mouseX, mouseY, partialTicks));
        return;
      }
      // the panel draws its own value box, name box and color palette
      sheet.draw(mouseX, mouseY);
    } catch (Throwable error) {
      fallback("drawing", error);
    }
  }

  void drawBrand() {
    float alpha = Math.min(1f, (System.currentTimeMillis() - openedAt) / 350f);
    int color = ((int) (alpha * 255) << 24) | 0xF2F4F8;
    boolean hero = layout.toolbarY >= 70;
    float logoSize = hero ? 36 : 20;
    float fontSize = hero ? 20 : 16;
    float gap = hero ? 9 : 5;
    SapphireFontRenderer font = Fonts.bold(fontSize);
    float lockup = logoSize + gap + font.getStringWidth("Sapphire");
    float lx = Math.round(width / 2f - lockup / 2f);
    float ly = hero ? Math.max(14, layout.toolbarY - logoSize - 18) : layout.toolbarY - 31;
    Draw.texture(LOGO, lx, ly, logoSize, logoSize, alpha);
    font.drawInBox("Sapphire", lx + logoSize + gap, ly, logoSize, color);
  }

  /**
   * Returns the point that Profiles, Mods and the cog are symmetric about.
   *
   * <p>Shifted left by half of the HUD button that follows the cog, which centers the whole row under the brand.
   */
  int toolbarCenter() {
    return width / 2 - 25;
  }

  void drawToolbar(int mx, int my) {
    int center = toolbarCenter();
    iconButton(PROFILE_ICON, center - 82, layout.toolbarY, 28, mx, my, view == View.PROFILES);
    UiWidgets.cbButton(
        "Mods",
        center - 50,
        layout.toolbarY,
        100,
        28,
        Draw.inside(mx, my, center - 50, layout.toolbarY, 100, 28),
        view == View.CARDS);
    iconButton(COG_ICON, center + 54, layout.toolbarY, 28, mx, my, view == View.SETTINGS);
    UiWidgets.cbButton(
        "HUD", center + 90, layout.toolbarY, 42, 28, Draw.inside(mx, my, center + 90, layout.toolbarY, 42, 28), false);
  }

  void iconButton(
      ResourceLocation texture, int x, int y, int size, int mx, int my, boolean active) {
    boolean hover = Draw.inside(mx, my, x, y, size, size);
    UiWidgets.cbButton("", x, y, size, size, hover, active);
    Draw.texture(texture, x + 7, y + 7, size - 14, size - 14, hover ? 1 : .65f);
  }

  int pendingWheel;

  /**
   * Returns the wheel ticks since the last frame.
   *
   * <p>The delta of each event is collected in handleMouseInput, as the polled value is empty on LWJGL 3.
   */
  int takeWheel() {
    int polled = Mouse.getDWheel();
    int w = pendingWheel != 0 ? pendingWheel : polled;
    pendingWheel = 0;
    // LWJGL 3 may report one unit per notch instead of 120
    if (w != 0 && Math.abs(w) < 120) w = w > 0 ? 120 : -120;
    return w;
  }

  @Override
  public void handleInput() {
    View before = view;
    super.handleInput();
    // the pages of the panel have their own motion, and everything else melts into what follows
    if (view != before && (overlay(before) || overlay(view)) && mc.currentScreen == this) ScreenFade.melt(this);
  }

  /**
   * Whether this view is drawn over the game, without the panel.
   */
  private static boolean overlay(View view) {
    return view == View.HUB || view == View.HUD;
  }

  @Override
  public void handleMouseInput() {
    super.handleMouseInput();
    pendingWheel += Mouse.getEventDWheel();
  }
  void drawCards(int mx, int my) {
    int wheel = takeWheel();
    if (wheel != 0
        && Draw.inside(mx, my, layout.panelX, layout.panelY, layout.panelWidth, layout.panelHeight))
      targetScroll -= wheel / 6f;
    int strip = layout.strip,
        max = Math.max(0, layout.contentHeight(visibleCards.size()) - (layout.panelHeight - strip));
    targetScroll = clamp(targetScroll, 0, max);
    scroll += (targetScroll - scroll) * .32f;
    Draw.rect(layout.panelX + 6, layout.panelY + strip - 1, layout.panelX + layout.panelWidth - 6, layout.panelY + strip, 0x1FFFFFFF);
    UiWidgets.glass(
        layout.panelX + 6,
        layout.panelY + 5,
        layout.panelX + layout.panelWidth - 6,
        layout.panelY + 23,
        3,
        search.isFocused() ? 0x33FFFFFF : 0x1AFFFFFF);
    drawSearchText(search, "Search modules...", layout.panelX + 11, layout.panelY + 5, 18, layout.panelWidth - 22);
    if (!layout.compact) drawCategoryBar(mx, my);
    clipX = layout.panelX;
    clipY = layout.panelY + strip;
    clipW = layout.panelWidth;
    clipH = layout.panelHeight - strip;
    UiWidgets.beginClipPx(clipX, clipY, clipW, clipH);
    if (visibleCards.isEmpty())
      Fonts.regular().drawCentered("NO MODULES MATCH", width / 2f, layout.panelY + 66, MUTED);
    long now = System.currentTimeMillis();
    for (int i = 0; i < visibleCards.size(); i++) {
      int x = layout.cardX(i),
          y = layout.panelY + strip + 4 + (i / layout.columns) * layout.cardPitchY - (int) scroll;
      drawCard(visibleCards.get(i), i, x, y, mx, my, now);
    }
    UiWidgets.endClip();
    drawScrollbar(max, scroll, layout.panelY + strip, layout.panelHeight - strip);
  }

  /**
   * Draws a search field's text, placeholder and caret in the menu font.
   *
   * <p>The vanilla field only handles the typing.
   */
  static void drawSearchText(GuiTextField field, String placeholder, float x, float y, float h, float maxW) {
    String text = field.getText();
    if (text.isEmpty() && !field.isFocused()) {
      Fonts.regular().drawInBox(placeholder, x, y, h, 0xFF000000 | SapphireTheme.DIM);
      return;
    }
    String shown = text;
    while (shown.length() > 0 && Fonts.regular().getStringWidth(shown) > maxW - 3) shown = shown.substring(1);
    Fonts.regular().drawInBox(shown, x, y, h, 0xFFFFFFFF);
    if (field.isFocused() && System.currentTimeMillis() / 530 % 2 == 0) {
      int cursor = Math.max(0, Math.min(shown.length(), field.getCursorPosition() - (text.length() - shown.length())));
      float cx = SapphireFontRenderer.snap(x + Fonts.regular().getStringWidth(shown.substring(0, cursor)) + .5f);
      Draw.rect(cx, y + 4, cx + UiWidgets.hairline(), y + h - 4, 0xFFF2F4F8);
    }
  }

  void drawCategoryBar(int mx, int my) {
    int x = layout.panelX + 7, y = layout.panelY + 28;
    for (String item : categories) {
      int w = Math.max(37, Fonts.regular().getStringWidth(item) + 10);
      if (x + w > layout.panelX + layout.panelWidth - 5) break;
      UiWidgets.pill(item, x, y, w, 15, item.equals(category), Draw.inside(mx, my, x, y, w, 15));
      x += w + 3;
    }
  }

  /**
   * The tints of a card: green while a module is on, red while it is off, and neutral without a switch.
   */
  static final int CARD_ON = 0xEA24344F, CARD_ON_HOVER = 0xFF314867;
  static final int CARD_OFF = 0xE6191C22, CARD_OFF_HOVER = 0xFF262B34;
  static final int CARD_PLAIN = 0xE614161B, CARD_PLAIN_HOVER = 0xFF20242C;

  /**
   * Whether a card has the "Add to HUD" button beside its switch.
   */
  static boolean hudCard(Card card) {
    return card.nativeModule != null && card.nativeModule.hasHud() && card.toggleable();
  }

  void drawCard(Card card, int index, int x, int y, int mx, int my, long now) {
    int w = layout.cardWidth, h = layout.cardHeight;
    boolean hover = Draw.inside(mx, my, x, y, w, h);
    float fade = cardFades.get(index).update(hover, now);
    boolean on = card.enabled();
    int base = !card.toggleable() ? CARD_PLAIN : on ? CARD_ON : CARD_OFF;
    int lit = !card.toggleable() ? CARD_PLAIN_HOVER : on ? CARD_ON_HOVER : CARD_OFF_HOVER;
    UiWidgets.glass(x, y, x + w, y + h, 5, Draw.lerpColor(base, lit, fade));
    // the module's icon on its tile, accented while on
    String glyph = card.bridgeMod != null && !Glyphs.known(card.name) ? card.bridgeMod.id : card.name;
    boolean bright = on || !card.toggleable();
    Draw.rounded(x + w / 2f - 13, y + 4, x + w / 2f + 13, y + 30, 7, bright ? 0x294F8DFF : 0x0EFFFFFF);
    Glyphs.module(glyph, x + w / 2f - 7, y + 10, 14, bright ? 0xFF8DB8FF : 0xFFA8AEBB, sf);
    Fonts.regular().drawLabel(ellipsize(card.name, w - 10), x + w / 2f, y + 34, 14, 0xFFF4F4F4);
    if (card.serverBlocked()) Fonts.regular().drawLabel("Disabled by server", x + w / 2f, y + 44, 9, 0xFFFF9A9A);
    // two rows of 14 px buttons, 3 px apart, inset 4 px like the gap between the half-width buttons
    int bottom = y + h - CARD_ROW;
    if (hudCard(card)) {
      int half = (w - 8 - 3) / 2;
      // the pixel font has no smaller crisp size, so a button too narrow for "Add to HUD" says "+ HUD"
      String add = Fonts.regular().getStringWidth("Add to HUD") <= half - 4 ? "Add to HUD" : "+ HUD";
      UiWidgets.glassButton(add, x + 4, bottom, half, 14,
          Draw.inside(mx, my, x + 4, bottom, half, 14), false, false);
      UiWidgets.glassButton(on ? "Disable" : "Enable", x + 4 + half + 3, bottom, w - 8 - half - 3, 14,
          Draw.inside(mx, my, x + 4 + half + 3, bottom, w - 8 - half - 3, 14), false, false);
    } else if (card.toggleable()) {
      UiWidgets.glassButton(on ? "Disable" : "Enable", x + 4, bottom, w - 8, 14,
          Draw.inside(mx, my, x + 4, bottom, w - 8, 14), false, false);
    }
    UiWidgets.glassButton("Options", x + 4, y + h - 18, w - 8, 14,
        Draw.inside(mx, my, x + 4, y + h - 18, w - 8, 14), false, false);
  }

  /**
   * The distance from a card's bottom edge to the top of its first button row.
   */
  static final int CARD_ROW = 35;

  /**
   * Draws a HUD module's own box, scaled to fit the top of its card.
   *
   * @return False when there is nothing to draw.
   */
  boolean drawPreview(Card card, int x, int y, int w) {
    AbstractHudModule m = card.nativeModule;
    if (m == null || !m.hasHud() || previewFailed.contains(card.name)) return false;
    try {
      float bw = m.width(), bh = m.height();
      if (bw <= 0 || bh <= 0) return false;
      float scale = Math.min(Math.min((w - 14) / bw, 28f / bh), 1.25f);
      // only boxes of one or two lines read well at card size, and taller ones show the icon instead
      if (scale < .7f || bh > 24) return false;
      float px = x + (w - bw * scale) / 2f, py = y + 4 + (28 - bh * scale) / 2f;
      // keep it inside the card's top area even if the module draws more than its box says
      int clipTop = Math.max(y + 2, clipY), clipBottom = Math.min(y + 34, clipY + clipH);
      if (clipBottom <= clipTop) return true;
      UiWidgets.beginClipPx(x + 2, clipTop, w - 4, clipBottom - clipTop);
      try {
        m.renderPreview(px, py, scale);
      } finally {
        // the card grid's own clip again
        UiWidgets.beginClipPx(clipX, clipY, clipW, clipH);
        GlStateManager.color(1f, 1f, 1f, 1f);
        GlStateManager.enableBlend();
      }
      return true;
    } catch (Throwable error) {
      // one broken preview must not take the menu down, so that card shows its icon from now on
      previewFailed.add(card.name);
      Sui.reportOnce("module preview " + card.name, error);
      return false;
    }
  }

  final java.util.Set<String> previewFailed = new java.util.HashSet<>();

  /**
   * The clip rectangle of the card grid, which is restored after each preview's own.
   */
  int clipX, clipY, clipW, clipH;

  void drawSettings(int mx, int my) {
    if (selected == null) {
      drawSettingsList(mx, my);
      return;
    }
    int wheel = takeWheel();
    if (wheel != 0 && editField == null && paletteTarget == null) settingsTarget -= wheel / 6f;
    int max = Math.max(0, settingsHeight() - layout.panelHeight + 8);
    settingsTarget = clamp(settingsTarget, 0, max);
    settingsScroll += (settingsTarget - settingsScroll) * .32f;
    Draw.rect(
        layout.panelX + 32,
        layout.panelY + 4,
        layout.panelX + 33,
        layout.panelY + layout.panelHeight - 4,
        0x2F9A9A9A);
    UiWidgets.cbButton(
        "<",
        layout.panelX + 3,
        layout.panelY + 4,
        27,
        27,
        Draw.inside(mx, my, layout.panelX + 3, layout.panelY + 4, 27, 27),
        false);
    Fonts.bold()
        .drawString(
            selected.name,
            layout.panelX + 39,
            layout.panelY + 8,
            0xFFFFFFFF);
    Draw.rect(
        layout.panelX + 39,
        layout.panelY + 20,
        layout.panelX + layout.panelWidth - 8,
        layout.panelY + 21,
        0x2F9A9A9A);
    UiWidgets.beginClipPx(
        layout.panelX + 34, layout.panelY + 22, layout.panelWidth - 36, layout.panelHeight - 24);
    float y = layout.panelY + 27 - settingsScroll;
    if (selected.nativeModule != null) drawNativeSettings(selected.nativeModule, mx, my, y);
    else drawBridgeSettings(selected.bridgeMod, mx, my, y);
    UiWidgets.endClip();
    drawScrollbar(max, settingsScroll, layout.panelY + 24, layout.panelHeight - 28);
  }

  Setting.Toggle achievementsToggle, textShadowToggle, borderlessToggle, minimalBobbingToggle;

  /**
   * The version of the player's own menu background that the rows were built for.
   */
  private int backgroundVersion;
  Setting.Choice menuBackgroundChoice, heartFlashingChoice;

  /**
   * The choices of heart flashing, by GlobalOptions.heartFlashing.
   */
  static final String[] HEART_FLASHING = {"Off", "1.8 style", "1.7 style"};

  static <S extends Setting<?>> S withGroup(String group, S setting) {
    setting.setGroup(group);
    return setting;
  }







  static final String[][] SETTINGS_HOME = {
      {"Numerical Enchantments", "3", "Numerical Enchantments"},
      {"Raw Input", "3", "Raw Input"},
      {"Scroll Tweaks", "3", "Scroll Tweaks"},
      {"Auto Reconnect", "3", "Auto Reconnect"},
      {"Confirm Disconnect", "3", "Confirm Disconnect"},
      {"Auto Center Inventory", "3", "Auto center inventory"},
      {"Discord Status", "3", "Discord Status"},
      {"Sapphire Online", "3", "Sapphire"},
      {"CrashPatch", "3", "Crash Patch"},
  };

  /**
   * Whether the module is listed on a settings tab, in which case it gets no card.
   */
  static boolean livesInSettings(AbstractHudModule module) {
    for (String[] home : SETTINGS_HOME) if (home[0].equals(module.name())) return true;
    return false;
  }

  /**
   * The switch rows of the modules on the current settings tab, and the module each one switches.
   */
  final java.util.Map<Setting<?>, AbstractHudModule> homeSwitches = new java.util.IdentityHashMap<>();

  /**
   * Every row of the current settings tab that belongs to a module rather than to the whole client.
   */
  final java.util.Set<Setting<?>> homeRows = Collections.newSetFromMap(new java.util.IdentityHashMap<>());

  void addHomedModules(List<Setting<?>> list, int tab) {
    homeSwitches.clear();
    homeRows.clear();
    for (String[] home : SETTINGS_HOME) {
      if (Integer.parseInt(home[1]) != tab) continue;
      AbstractHudModule module = null;
      for (AbstractHudModule m : Sui.hud().modules()) if (m.name().equals(home[0])) module = m;
      if (module == null) continue;
      if (!(module instanceof dev.sui.feature.online.SapphireOnlineModule)) {
        Setting.Toggle on = new Setting.Toggle("Enabled", Defaults.moduleOn(module.name(), true), "Turn " + home[2] + " on or off");
        on.set(module.userEnabled());
        list.add(withGroup(home[2], on));
        homeSwitches.put(on, module);
        homeRows.add(on);
      }
      List<Setting<?>> own = new ArrayList<>(module.basicSettings());
      if (!module.hasHud()) own.addAll(module.advancedSettings());
      for (Setting<?> s : own) {
        list.add(withGroup(home[2], s));
        homeRows.add(s);
      }
      if (module instanceof dev.sui.feature.rawinput.RawInputModule) {
        minimalBobbingToggle = new Setting.Toggle("Minimal view bobbing", false,
            "With View bobbing on, only your hand bobs as you walk.");
        minimalBobbingToggle.set(dev.sui.config.GlobalOptions.minimalViewBobbing);
        list.add(withGroup("Camera", minimalBobbingToggle));
      }
    }
  }

  /**
   * The settings tabs.
   *
   * <p>Index 4, Controls, has no rows of its own here, as the panel lists every module's keys on it.
   */
  static final String[] SETTINGS_TABS = {"Style", "Video", "Performance", "General", "Controls"};

  /**
   * The open settings tab, General by default.
   */
  int settingsTab = 3;

  /**
   * Returns the rows of the current settings tab.
   *
   * <p>The style rows are copies that apply to every module, and the rest are switches of the whole client.
   */
  List<Setting<?>> buildGlobalSettings() {
    List<Setting<?>> list = new ArrayList<>();
    switch (settingsTab) {
      case 0:
        presetNames = dev.sui.config.StylePresets.list();
        list.addAll(dev.sui.hud.GlobalStyle.build(Sui.hud().modules()));
        textShadowToggle = new Setting.Toggle("Text shadow", true, "Drop shadow on all text: chat, hotbar counts, tooltips and every HUD module");
        textShadowToggle.set(dev.sui.config.GlobalOptions.textShadow);
        list.add(withGroup("Text", textShadowToggle));
        menuBackgroundChoice = Setting.tip(new Setting.Choice("Menu background", dev.sui.gui.MenuBackground.labels()[0],
            dev.sui.gui.MenuBackground.labels()), "Behind the title screen and menus");
        menuBackgroundChoice.set(dev.sui.gui.MenuBackground.label());
        list.add(withGroup("Menus", menuBackgroundChoice));
        backgroundVersion = dev.sui.gui.CustomBackground.version();
        String backgroundStatus = dev.sui.gui.CustomBackground.shortStatus();
        list.add(withGroup("Menus", new Setting.Action(backgroundStatus == null ? "Your own picture or video" : backgroundStatus,
            dev.sui.gui.CustomBackground.stored() ? "Change" : "Choose", "From your PC, behind the title screen and menus",
            dev.sui.gui.CustomBackground::pick)));
        addHomedModules(list, 0);
        break;
      case 1:
        // the VIDEO tab is not shown (see tabShown)
        break;
      case 2:
        list.addAll(dev.sui.config.PerfOptions.build());
        addHomedModules(list, 2);
        break;
      case 3:
        borderlessToggle = new Setting.Toggle("Borderless fullscreen", false, "Remove the window frame and cover the whole screen (keeps alt-tab and other windows working)");
        borderlessToggle.set(dev.sui.config.GlobalOptions.borderless);
        list.add(withGroup("Window", borderlessToggle));
        achievementsToggle = new Setting.Toggle("Hide achievement popups", Defaults.HIDE_ACHIEVEMENTS, "Never show the achievement toast");
        achievementsToggle.set(dev.sui.config.GlobalOptions.hideAchievements);
        list.add(withGroup("Popups", achievementsToggle));
        heartFlashingChoice = Setting.tip(new Setting.Choice("Heart flashing", HEART_FLASHING[2], HEART_FLASHING),
            "How your hearts blink after you take damage");
        heartFlashingChoice.set(HEART_FLASHING[Math.max(0, Math.min(2, dev.sui.config.GlobalOptions.heartFlashing))]);
        list.add(withGroup("Hearts", heartFlashingChoice));
        addHomedModules(list, 3);
        break;
      default:
        break;
    }
    return list;
  }

  static final int TAB_Y = 38, ROWS_Y = 62;

  /**
   * Whether a tab is shown.
   *
   * <p>The VIDEO tab (index 1) is not, as the game's video options are on the Video Settings screen.
   */
  static boolean tabShown(int i) {
    return i != 1;
  }

  int tabW(int i) {
    int gap = 3, total = layout.panelWidth - 24, sum = 0, n = 0;
    for (int k = 0; k < SETTINGS_TABS.length; k++) {
      if (!tabShown(k)) continue;
      sum += Fonts.bold().getStringWidth(SETTINGS_TABS[k]) + 22;
      n++;
    }
    int extra = (total - sum - gap * (n - 1)) / n;
    return Fonts.bold().getStringWidth(SETTINGS_TABS[i]) + 22 + Math.max(0, extra);
  }

  int tabX(int i) {
    int x = layout.panelX + 12;
    for (int k = 0; k < i; k++) if (tabShown(k)) x += tabW(k) + 3;
    return x;
  }

  /**
   * Draws the settings page: tabs along the top and the rows of the chosen one below.
   */
  void drawSettingsList(int mx, int my) {
    if (globalSettings == null) globalSettings = buildGlobalSettings();
    Fonts.bold().drawString("Settings", layout.panelX + 12, layout.panelY + 10, 0xFFFFFFFF);
    Fonts.regular()
        .drawString(settingsTab == 0 ? "Style applies to all HUD modules" : "Client settings", layout.panelX + 12, layout.panelY + 23, MUTED);
    for (int i = 0; i < SETTINGS_TABS.length; i++)
      if (tabShown(i)) UiWidgets.cbButton(
          SETTINGS_TABS[i], tabX(i), layout.panelY + TAB_Y, tabW(i), 16,
          Draw.inside(mx, my, tabX(i), layout.panelY + TAB_Y, tabW(i), 16), i == settingsTab);
    int wheel = takeWheel();
    if (wheel != 0 && editField == null && paletteTarget == null) settingsTarget -= wheel / 6f;
    int content = (int) rowsHeight(globalSettings) + 12 + (settingsTab == 0 ? presetsHeight() : 0);
    int viewport = layout.panelHeight - ROWS_Y - 4;
    settingsTarget = clamp(settingsTarget, 0, Math.max(0, content - viewport));
    settingsScroll += (settingsTarget - settingsScroll) * .32f;
    UiWidgets.beginClipPx(layout.panelX + 4, layout.panelY + ROWS_Y - 2, layout.panelWidth - 8, viewport + 2);
    int x = layout.panelX + 12, w = layout.panelWidth - 24;
      float top = layout.panelY + ROWS_Y - settingsScroll;
      if (settingsTab == 0) top = drawPresets(x, top, w, mx, my);
      drawSettingRows(globalSettings, x, top, w, mx, my);
    UiWidgets.endClip();
    drawScrollbar(Math.max(0, content - viewport), settingsScroll, layout.panelY + ROWS_Y, viewport);
  }

  float drawNativeSettings(AbstractHudModule module, int mx, int my, float y) {
    int x = layout.panelX + 42, w = layout.panelWidth - 54;
    hint("Turn this module on or off", mx, my, x, y, w, 21);
    y = drawToggleRow("ENABLED", module.userEnabled(), x, y, w, mx, my);
    boolean hud = module.hasHud();
    if (hud) {
      hint("Make the whole module bigger or smaller (also: drag a corner in the HUD editor)", mx, my, x, y, w, 21);
      y = drawSliderRow("Scale", module.scale(), module.minScale(), module.maxScale(), x, y, w, mx, my);
    }
    y = drawSettingRows(module.basicSettings(), x, y, w, mx, my);
    if (hud) {
      hint("Show or hide the fine-tuning options (box colours, padding, border, font)", mx, my, x, y, w, 19);
      UiWidgets.cbButton(
          showAdvanced ? "Fewer options" : "More options", x, y, w, 19, Draw.inside(mx, my, x, y, w, 19), false);
      y += 24;
    }
    if (hud && showAdvanced) {
      hint("The screen corner or edge the module sticks to, so it keeps its place when the window is resized", mx, my, x, y, w, 21);
      y = drawChoiceRow("Anchor", module.anchor().name(), x, y, w, mx, my);
      y = drawSettingRows(module.advancedSettings(), x, y, w, mx, my);
    }
    hint("Put this module's position, size and every setting back to the defaults", mx, my, x, y, w, 19);
    UiWidgets.cbButton("Reset module", x, y, w, 19, Draw.inside(mx, my, x, y, w, 19), false);
    return y + 24;
  }

  static final int GROUP_HEAD = 17, GROUP_GAP = 7;

  static int rowHeight(Setting<?> setting) {
    return setting instanceof Setting.Slider ? 22 : 23;
  }

  /**
   * Returns the extra space above row {@code i}, for the heading of the group it starts.
   */
  static int groupBefore(List<Setting<?>> list, int i) {
    String g = list.get(i).group();
    return !g.isEmpty() && (i == 0 || !list.get(i - 1).group().equals(g)) ? GROUP_HEAD : 0;
  }

  /**
   * Returns the extra space below row {@code i}, for the gap after the last row of a group.
   */
  static int groupAfter(List<Setting<?>> list, int i) {
    String g = list.get(i).group();
    return !g.isEmpty() && (i == list.size() - 1 || !list.get(i + 1).group().equals(g)) ? GROUP_GAP : 0;
  }

  static float rowsHeight(List<Setting<?>> list) {
    float h = 0;
    for (int i = 0; i < list.size(); i++) h += groupBefore(list, i) + rowHeight(list.get(i)) + groupAfter(list, i);
    return h;
  }

  String hintText;

  /**
   * Remembers a hint for this frame when the mouse is on the row.
   *
   * <p>It is drawn last, on top.
   */
  void hint(String tip, int mx, int my, int x, float y, int w, float h) {
    if (tip == null || tip.isEmpty() || paletteTarget != null || editField != null) return;
    if (my < layout.panelY + 22 || my > layout.panelY + layout.panelHeight - 2) return;
    if (Draw.inside(mx, my, x - 4, y, w + 8, h)) hintText = tip;
  }

  float drawSettingRows(List<Setting<?>> list, int x, float y, int w, int mx, int my) {
    for (int i = 0; i < list.size(); i++) {
      Setting<?> setting = list.get(i);
      if (groupBefore(list, i) > 0) {
        int j = i;
        float run = 0;
        while (j < list.size() && list.get(j).group().equals(setting.group())) run += rowHeight(list.get(j++));
        Draw.rounded(x - 6, y + GROUP_HEAD - 3, x + w + 6, y + GROUP_HEAD + run + 1, 4, 0xFF14161B);
        Fonts.bold().drawString(setting.group().toUpperCase(Locale.ROOT), x, y + 3, 0xFF8DB8FF);
        y += GROUP_HEAD;
      }
      float rowY = y;
      if (setting instanceof Setting.Toggle)
        y = drawToggleRow(setting.name(), ((Setting.Toggle) setting).get(), x, y, w, mx, my);
      else if (setting instanceof Setting.Slider) {
        Setting.Slider sl = (Setting.Slider) setting;
        y = drawSliderRow(sl.name(), sl.get(), sl.min(), sl.max(), x, y, w, mx, my);
      } else if (setting instanceof Setting.Color)
        y = drawColorRow(setting.name(), ((Setting.Color) setting).get(), x, y, w);
      else if (setting instanceof Setting.Choice)
        y = drawChoiceRow(setting.name(), ((Setting.Choice) setting).get(), x, y, w, mx, my);
      else if (setting instanceof Setting.Text)
        y = drawTextRow(setting.name(), ((Setting.Text) setting).get(), x, y, w);
      else if (setting instanceof Setting.Key)
        y = drawChoiceRow(setting.name(), editing == setting ? "PRESS A KEY" : keyName(((Setting.Key) setting).code()), x, y, w, mx, my);
      if (changed(setting)) drawReset(x + 113, rowY, mx, my);
      hint(setting.tooltip(), mx, my, x, rowY, w, rowHeight(setting));
      y += groupAfter(list, i);
    }
    return y;
  }

  static final int ROW_LIMIT = 7;

  static boolean changed(Setting<?> setting) {
    // a key can also be changed in the game's own Controls, which only its binding knows
    Object now = setting instanceof Setting.Key ? (Object) ((Setting.Key) setting).code() : setting.get();
    return !java.util.Objects.equals(now, setting.defaultValue());
  }

  static boolean changed(ConfigSnapshot.Row row) {
    if (row.defaultValue == null) return false;
    Object now = row.get();
    return !java.util.Objects.equals(now, row.defaultValue)
        && !(now instanceof Number
            && row.defaultValue instanceof Number
            && ((Number) now).doubleValue() == ((Number) row.defaultValue).doubleValue());
  }

  /**
   * Returns the rows that work in this menu, without the ones folded behind "show more".
   */
  List<ConfigSnapshot.Row> rowsOf(ConfigSnapshot.Section section) {
    List<ConfigSnapshot.Row> all = supportedRows(section);
    if (all.size() <= ROW_LIMIT + 1 || openSections.contains(section.name + "#more")) return all;
    return all.subList(0, ROW_LIMIT);
  }

  static List<ConfigSnapshot.Row> supportedRows(ConfigSnapshot.Section section) {
    List<ConfigSnapshot.Row> out = new ArrayList<>();
    for (ConfigSnapshot.Row row : section.rows)
      if (row.display() != ConfigSnapshot.Display.HIDDEN && row.kind != ConfigSnapshot.Kind.UNSUPPORTED) out.add(row);
    return out;
  }

  int foldedRows(ConfigSnapshot.Section section) {
    return supportedRows(section).size() - rowsOf(section).size();
  }

  float drawBridgeSettings(ConfigSnapshot.Mod mod, int mx, int my, float y) {
    int x = layout.panelX + 42, w = layout.panelWidth - 54;
    for (ConfigSnapshot.Section section : mod.sections) {
      boolean open = openSections.contains(section.name);
      boolean hover = Draw.inside(mx, my, x, y, w, 15);
      Fonts.bold()
          .drawString(
              (open ? "- " : "+ ") + section.name.toUpperCase(Locale.ROOT) + "  (" + supportedRows(section).size() + ")",
              x,
              y + 3,
              hover ? 0xFFDCE1E9 : MUTED);
      y += 16;
      if (!open) continue;
      for (ConfigSnapshot.Row row : rowsOf(section)) {
        Object value = row.get();
        float rowY = y;
        switch (row.kind) {
          case TOGGLE:
            y = drawToggleRow(row.label, Boolean.TRUE.equals(value), x, y, w, mx, my);
            break;
          case SLIDER:
          case NUMBER:
            y = drawSliderRow(row.label, number(value), row.min, row.max, x, y, w, mx, my);
            break;
          case COLOR:
            y = drawColorRow(row.label, color(value), x, y, w);
            break;
          case DROPDOWN:
            y = drawChoiceRow(row.label, valueText(value), x, y, w, mx, my);
            break;
          case KEYBIND:
            y =
                drawChoiceRow(
                    row.label,
                    editing == row && editField == null ? "Press a key" : keyName(value),
                    x,
                    y,
                    w,
                    mx,
                    my);
            break;
          case TEXT:
            y = drawTextRow(row.label, valueText(value), x, y, w);
            break;
          case BUTTON:
            UiWidgets.cbButton(row.label, x, y, w, 18, Draw.inside(mx, my, x, y, w, 18), false);
            y += 22;
            break;
          case INFO:
            Fonts.regular()
                .drawString(ellipsize(row.label + ": " + valueText(value), w), x, y + 4, MUTED);
            y += 18;
            break;
          case UNSUPPORTED:
            break;
        }
        if (row.kind != ConfigSnapshot.Kind.INFO
            && row.kind != ConfigSnapshot.Kind.BUTTON
            && changed(row)) drawReset(x + 113, rowY, mx, my);
      }
      int folded = foldedRows(section);
      if (folded > 0) {
        UiWidgets.cbButton(
            "Show " + folded + " more", x, y, w, 19, Draw.inside(mx, my, x, y, w, 19), false);
        y += 24;
      } else if (open && supportedRows(section).size() > ROW_LIMIT + 1) {
        UiWidgets.cbButton("Show less", x, y, w, 19, Draw.inside(mx, my, x, y, w, 19), false);
        y += 24;
      }
    }
    return y;
  }

  void drawReset(float x, float y, int mx, int my) {
    Fonts.bold()
        .drawInBox("R", x, y, 18, Draw.inside(mx, my, x - 2, y, 12, 18) ? 0xFF3665A8 : 0xFF6F7886);
  }

  float drawToggleRow(String label, boolean on, int x, float y, int w, int mx, int my) {
    Fonts.regular().drawInBox(ellipsize(label, 108), x + 2, y + 2, 16, 0xFFF2F4F8);
    UiWidgets.toggleSwitch(
        x + w - 58, y + 2, 54, 16, on, Draw.inside(mx, my, x + w - 58, y + 2, 54, 16));
    return y + 23;
  }

  float drawSliderRow(
      String label, double value, double min, double max, int x, float y, int w, int mx, int my) {
    String text = format(value);
    Fonts.regular()
        .drawInBox(
            ellipsize(label, 100 - Fonts.regular().getStringWidth(text)),
            x + 2,
            y,
            18,
            0xFFF2F4F8);
    Fonts.regular().drawInBox(text, x + 107 - Fonts.regular().getStringWidth(text), y, 18, MUTED);
    float sx = x + 124, sw = w - 128, p = max == min ? 0 : (float) ((value - min) / (max - min));
    UiWidgets.slider(sx, y + 8, sw, p, Draw.inside(mx, my, sx, y, sw, 16));
    return y + 22;
  }

  float drawColorRow(String label, int color, int x, float y, int w) {
    Fonts.regular().drawInBox(ellipsize(label, 108), x + 2, y, 19, 0xFFF2F4F8);
    Draw.rounded(x + w - 92, y + 2, x + w - 60, y + 18, 3, color);
    UiWidgets.field(String.format("#%08X", color), x + w - 56, y, 54, 19, false);
    return y + 23;
  }

  float drawChoiceRow(String label, String value, int x, float y, int w, int mx, int my) {
    Fonts.regular().drawInBox(ellipsize(label, 108), x + 2, y, 19, 0xFFF2F4F8);
    UiWidgets.choice(
        ellipsize(value, 80),
        x + w - 110,
        y,
        106,
        19,
        Draw.inside(mx, my, x + w - 110, y, 106, 19));
    return y + 23;
  }

  float drawTextRow(String label, String value, int x, float y, int w) {
    Fonts.regular().drawInBox(ellipsize(label, 108), x + 2, y, 19, 0xFFF2F4F8);
    UiWidgets.field(ellipsize(value, 92), x + w - 110, y, 106, 19, false);
    return y + 23;
  }

  static final int PRESET_ROW = 23;

  /**
   * Returns the height of the presets box, including the gap below.
   */
  int presetsHeight() {
    return GROUP_HEAD + presetNames.size() * PRESET_ROW + 24 + GROUP_GAP;
  }

  /**
   * Draws the presets box like a settings group and returns the y below it.
   */
  float drawPresets(int x, float y, int w, int mx, int my) {
    float inner = presetNames.size() * PRESET_ROW + 22;
    Draw.rounded(x - 6, y + GROUP_HEAD - 3, x + w + 6, y + GROUP_HEAD + inner + 1, 4, 0xFF14161B);
    Fonts.bold().drawString("Presets", x, y + 3, 0xFF8DB8FF);
    y += GROUP_HEAD;
    String active = dev.sui.config.StylePresets.active();
    for (int i = 0; i < presetNames.size(); i++) {
      String name = presetNames.get(i);
      boolean on = name.equals(active), hover = Draw.inside(mx, my, x - 2, y, w + 4, 20);
      Draw.rounded(x - 2, y, x + w + 2, y + 20, 2, on ? 0xFF294C79 : hover ? 0xFF20242B : 0xCC0B0C10);
      Fonts.regular().drawInBox(ellipsize(name, w - 130), x + 4, y, 20, 0xFFFFFFFF);
      if (on) Fonts.bold().drawInBox("Active", x + w - 106, y, 20, 0xFF8DB8FF);
      Fonts.regular().drawInBox("Rename", x + w - 56, y, 20, Draw.inside(mx, my, x + w - 60, y, 40, 20) ? 0xFFFFFFFF : MUTED);
      Fonts.bold().drawInBox("X", x + w - 10, y, 20, Draw.inside(mx, my, x + w - 16, y, 18, 20) ? 0xFFFF6F8A : 0xFF4F8DFF);
      hint("Use this look on every HUD module", mx, my, x, y, w - 64, 20);
      y += PRESET_ROW;
    }
    hint("Save the style below as a new preset", mx, my, x, y, w, 19);
    UiWidgets.cbButton("Save current look as preset", x, y, w, 19, Draw.inside(mx, my, x, y, w, 19), false);
    return y + 24 + GROUP_GAP;
  }

  /**
   * Handles a click in the presets box, which has the layout of {@link #drawPresets}.
   *
   * @return Whether the click was used.
   */
  boolean presetsClick(int mx, int my, int x, float y, int w) {
    y += GROUP_HEAD;
    for (int i = 0; i < presetNames.size(); i++) {
      String name = presetNames.get(i);
      if (Draw.inside(mx, my, x + w - 16, y, 18, 20)) {
        deletePreset(name);
        return true;
      }
      if (Draw.inside(mx, my, x + w - 60, y, 40, 20)) {
        beginPresetEdit(name, true);
        return true;
      }
      if (Draw.inside(mx, my, x - 2, y, w + 4, 20)) {
        applyPreset(name);
        return true;
      }
      y += PRESET_ROW;
    }
    if (Draw.inside(mx, my, x, y, w, 19)) {
      beginPresetEdit(null, false);
      return true;
    }
    return false;
  }

  void beginPresetEdit(String name, boolean rename) {
    beginProfileEdit(name, rename);
    presetModal = true;
  }

  void commitPresetEdit() {
    String name = profileField.getText().trim();
    try {
      ProfileFiles.ensureName(name, "Preset");
      if (renameProfile) dev.sui.config.StylePresets.rename((String) editing, name);
      else dev.sui.config.StylePresets.create(name, Sui.hud().modules());
      profileField = null;
      presetModal = false;
      editing = null;
      globalSettings = buildGlobalSettings();
    } catch (Exception error) {
      profileError = error.getMessage() == null ? "Could not save preset" : error.getMessage();
    }
  }

  void applyPreset(String name) {
    try {
      dev.sui.config.StylePresets.apply(name, Sui.hud().modules());
      saveCurrent();
    } catch (Exception error) {
      Sui.reportOnce("style preset apply", error);
    }
    globalSettings = buildGlobalSettings();
  }

  void deletePreset(String name) {
    try {
      dev.sui.config.StylePresets.delete(name);
    } catch (Exception error) {
      Sui.reportOnce("style preset delete", error);
    }
    globalSettings = buildGlobalSettings();
  }

  void drawProfiles(int mx, int my) {
    Fonts.bold().drawString("Local profiles", layout.panelX + 10, layout.panelY + 11, 0xFFFFFFFF);
    UiWidgets.cbButton(
        "+ NEW",
        layout.panelX + layout.panelWidth - 57,
        layout.panelY + 6,
        48,
        19,
        Draw.inside(mx, my, layout.panelX + layout.panelWidth - 57, layout.panelY + 6, 48, 19),
        false);
    int y = layout.panelY + 34;
    drawProfileRow("Default", y, mx, my, false);
    y += 25;
    for (String name : profileNames) {
      drawProfileRow(name, y, mx, my, true);
      y += 25;
      if (y > layout.panelY + layout.panelHeight - 24) break;
    }
    if (profileNames.isEmpty())
      Fonts.regular()
          .drawCentered(
              "CREATE A LOCAL PROFILE TO SAVE THIS LAYOUT", width / 2f, layout.panelY + 68, MUTED);
  }

  void drawProfileRow(String name, int y, int mx, int my, boolean editable) {
    boolean active = name.equals(activeProfile),
        hover = Draw.inside(mx, my, layout.panelX + 6, y, layout.panelWidth - 12, 21);
    Draw.rounded(
        layout.panelX + 6,
        y,
        layout.panelX + layout.panelWidth - 6,
        y + 21,
        2,
        active ? 0xFF2B4164 : hover ? 0xFF1B1E25 : 0xCC14161B);
    Fonts.regular()
        .drawInBox(
            ellipsize(name, layout.panelWidth - 100), layout.panelX + 13, y, 21, 0xFFFFFFFF);
    if (active)
      Fonts.bold().drawInBox("Active", layout.panelX + layout.panelWidth - 100, y, 21, RED);
    if (editable) {
      Fonts.regular().drawInBox("Rename", layout.panelX + layout.panelWidth - 66, y, 21, MUTED);
      Fonts.bold().drawInBox("X", layout.panelX + layout.panelWidth - 18, y, 21, 0xFF4F8DFF);
    }
  }

  void drawProfileModal() {
    drawRect(0, 0, width, height, 0xA0000000);
    int x = width / 2 - 78, y = height / 2 - 24;
    Draw.rounded(x, y, x + 156, y + 55, 4, 0xFF1B1E25);
    Fonts.bold()
        .drawString(presetModal ? (renameProfile ? "Rename preset" : "Save style preset") : renameProfile ? "Rename profile" : "Create profile", x + 8, y + 8, 0xFFFFFFFF);
    profileField.drawTextBox();
    if (!profileError.isEmpty())
      Fonts.regular().drawString(ellipsize(profileError, 145), x + 7, y + 42, 0xFF8DB8FF);
  }

  /**
   * Draws the HUD editor, where widgets are dragged to move and resized from any corner.
   */
  void drawHudEditor(int mx, int my, float partial) {
    // holding right click shows the real HUD without guides or buttons
    boolean peek = Mouse.isButtonDown(1);
    Emblem.still();
    drawGradientRect(0, 0, width, height, shade(peek ? 0x18 : 0x38) << 24, shade(peek ? 0x28 : 0x58) << 24);
    List<HudElement> elements = Sui.hud().editorElements();
    if (Mouse.isButtonDown(0)) moveGrabbed(Mouse.getX(), Mouse.getY(), elements);
    layoutHudControls(elements);
    HudElement hover = dragging != null ? dragging : resizing != null ? resizing : hoveredElement(elements, mx, my);
    updateHudControls(hover, mx, my);
    int wheel = takeWheel();
    if (wheel != 0 && hover != null && dragging == null && resizing == null && hover.module() != null && !hover.locked()) {
      history.push(Sui.hud().modules());
      hover.stepScale(wheel > 0);
      hover.dragEnd();
      saveCurrent();
    }
    ScaledResolution resolution = new ScaledResolution(mc);
    GlStateManager.pushMatrix();
    GlStateManager.scale(sf, sf, 1f);
    for (HudElement e : elements) {
      AbstractHudModule m = e.module();
      if (m == null || e.width() <= 0) continue;
      try {
        m.render(resolution, partial, true);
      } catch (Throwable error) {
        Sui.reportOnce("HUD editor preview: " + m.name(), error);
      }
    }
    GlStateManager.popMatrix();
    if (peek) return;
    int line = sf >= 3 ? 2 : 1;
    for (HudElement e : elements) {
      if (e.width() <= 0 || e.height() <= 0) continue;
      float x = e.x() * sf, y = e.y() * sf, w = e.width() * sf, h = e.height() * sf;
      boolean visible = e.hudVisible(), hot = e == hover;
      if (!visible) Draw.rect(x, y, x + w, y + h, HudOutline.HIDDEN_FILL);
      if (hot) Draw.rect(x, y, x + w, y + h, HudOutline.HOVER_FILL);
      int c = HudOutline.color(e.locked(), hot, visible);
      Draw.rect(x, y, x + w, y + line, c);
      Draw.rect(x, y + h - line, x + w, y + h, c);
      Draw.rect(x, y, x + line, y + h, c);
      Draw.rect(x + w - line, y, x + w, y + h, c);
      if (e == hudSelected && e.module() != null) {
        Draw.rect(x - 1, y - 1, x + w + 1, y, 0xFFFFFFFF);
        Draw.rect(x - 1, y + h, x + w + 1, y + h + 1, 0xFFFFFFFF);
        Draw.rect(x - 1, y, x, y + h, 0xFFFFFFFF);
        Draw.rect(x + w, y, x + w + 1, y + h, 0xFFFFFFFF);
      }
      if (hot || e == hudSelected) drawResizeGrip(e, mx, my);
      drawBoxButtons(e, mx, my);
    }
    if (dragging != null) drawSnapGuides(dragging, elements);
  }

  static boolean intersects(float ax, float ay, float aw, float ah, float bx, float by, float bw, float bh) {
    return ax < bx + bw && bx < ax + aw && ay < by + bh && by < ay + ah;
  }

  /**
   * The sizes of a widget's controls, which follow the HUD density up to the size of a GUI unit.
   */
  static final float CONTROL = 22, CONTROL_GAP = 1, CONTROL_ICON = 16;
  float controlPixels = 1;

  /**
   * The rectangles of the control rows in GUI units.
   */
  final java.util.IdentityHashMap<HudElement, float[]> controlRows = new java.util.IdentityHashMap<HudElement, float[]>();
  HudElement hudControls;
  long hudControlTime;

  /**
   * Keeps the row of a widget visible while the mouse crosses the gap to a button.
   *
   * <p>The gap itself is not draggable.
   */
  void updateHudControls(HudElement hover, int mx, int my) {
    long now = UiClock.nanos();
    // the path from the boss bar to its buttons can cross the compass preview
    if (hudControls != null && hover != hudControls && mx >= 0 && my >= 0
        && (hover == null || now - hudControlTime < 300_000_000L)) {
      float[] row = controlRows.get(hudControls);
      if (row != null) {
        float x = mx / (float) sf, y = my / (float) sf;
        float left = hudControls.x(), top = hudControls.y();
        if (x >= Math.min(left, row[0]) - 2 && y >= Math.min(top, row[1]) - 2
            && x <= Math.max(left + hudControls.width(), row[0] + row[2]) + 2
            && y <= Math.max(top + hudControls.height(), row[1] + row[3]) + 2) return;
      }
    }
    hudControls = hover;
    hudControlTime = now;
  }

  static int controlCount(HudElement e) {
    return e.module() != null ? 3 : 2;
  }

  /**
   * Places every widget's control row once per frame.
   *
   * <p>The row goes above the middle of the widget when that is on screen and clear of the other widgets and rows, or else
   * below it, at one of its ends, or beside it.
   */
  void layoutHudControls(List<HudElement> elements) {
    controlRows.clear();
    // GUI units, the same in the editor and the hub
    float gw = baseW / (float) sf, gh = baseH / (float) sf;
    controlPixels = Math.min(sf, dev.sui.hud.HudManager.space(new ScaledResolution(mc)).density);
    float unit = controlPixels / sf, gap = CONTROL_GAP * unit;
    List<float[]> taken = new ArrayList<float[]>();
    float[][] bodies = new float[elements.size()][];
    for (int i = 0; i < elements.size(); i++) {
      HudElement e = elements.get(i);
      float w = e.width(), h = e.height();
      if (w <= 0 || h <= 0) continue;
      bodies[i] = new float[] {e.x(), e.y(), w, h};
      if (e.module() != null && !e.locked()) {
        LayoutMath.Grips g = e.grips();
        float left = Math.min(bodies[i][0], (g.left - g.reach) / (float) sf);
        float top = Math.min(bodies[i][1], (g.top - g.reach) / (float) sf);
        float right = Math.max(bodies[i][0] + w, (g.right + g.reach) / (float) sf);
        float bottom = Math.max(bodies[i][1] + h, (g.bottom + g.reach) / (float) sf);
        bodies[i] = new float[] {left, top, right - left, bottom - top};
      }
      taken.add(bodies[i]);
    }
    for (int i = 0; i < elements.size(); i++) {
      float[] body = bodies[i];
      if (body == null) continue;
      HudElement e = elements.get(i);
      int n = controlCount(e);
      float rh = CONTROL * unit, rw = n * rh + (n - 1) * gap;
      float ex = body[0], ey = body[1], ew = body[2], eh = body[3];
      float middle = ex + (ew - rw) / 2f;
      float[][] tries = {
        {middle, ey - rh - gap}, {middle, ey + eh + gap},
        {ex + ew - rw, ey - rh - gap}, {ex + ew - rw, ey + eh + gap},
        {ex, ey - rh - gap}, {ex, ey + eh + gap},
        {ex - rw - gap, ey}, {ex + ew + gap, ey}
      };
      float[] chosen = null;
      for (float[] t : tries) {
        float x = Math.max(0, Math.min(gw - rw, t[0])), y = Math.max(2, Math.min(gh - rh - 2, t[1]));
        if (clearControlRow(x, y, rw, rh, taken)) { chosen = new float[] {x, y, rw, rh}; break; }
      }
      if (chosen == null) chosen = nearestControlRow(tries[0], rw, rh, gw, gh, taken);
      if (chosen == null) {
        // a box can fill the screen, so its own buttons are kept along its edge
        taken.remove(body);
        int count = taken.size();
        if (e.module() != null && !e.locked()) {
          LayoutMath.Grips g = e.grips();
          float d = 2f * g.reach / sf;
          for (int corner = 0; corner < 4; corner++)
            taken.add(new float[] {(g.x(corner) - g.reach) / (float) sf, (g.y(corner) - g.reach) / (float) sf, d, d});
        }
        chosen = nearestControlRow(tries[0], rw, rh, gw, gh, taken);
        while (taken.size() > count) taken.remove(taken.size() - 1);
        taken.add(body);
      }
      controlRows.put(e, chosen);
      if (chosen != null) taken.add(chosen);
    }
  }

  /**
   * Returns the nearest clear place for a control row when all adjacent ones are taken.
   *
   * <p>Such a row touches the edge of the screen or of an obstacle on each displaced axis.
   */
  static float[] nearestControlRow(float[] preferred, float w, float h, float screenW, float screenH, List<float[]> taken) {
    float maxX = screenW - w - 2, maxY = screenH - h - 2;
    if (maxX < 2 || maxY < 2) return null;
    float[] xs = new float[3 + 2 * taken.size()], ys = new float[xs.length];
    xs[0] = Math.max(2, Math.min(maxX, preferred[0]));
    ys[0] = Math.max(2, Math.min(maxY, preferred[1]));
    xs[1] = ys[1] = 2;
    xs[2] = maxX;
    ys[2] = maxY;
    int i = 3;
    for (float[] r : taken) {
      xs[i] = r[0] - w;
      ys[i] = r[1] - h;
      xs[i + 1] = r[0] + r[2];
      ys[i + 1] = r[1] + r[3];
      i += 2;
    }
    float best = Float.POSITIVE_INFINITY;
    float[] result = null;
    for (float y : ys) {
      float dy = y - ys[0];
      if (y < 2 || y > maxY || dy * dy >= best) continue;
      for (float x : xs) {
        float dx = x - xs[0], distance = dx * dx + dy * dy;
        if (x < 2 || x > maxX || distance >= best) continue;
        if (clearControlRow(x, y, w, h, taken)) {
          best = distance;
          result = new float[] {x, y, w, h};
        }
      }
    }
    return result;
  }

  static boolean clearControlRow(float x, float y, float w, float h, List<float[]> taken) {
    for (float[] r : taken) if (intersects(x, y, w, h, r[0], r[1], r[2], r[3])) return false;
    return true;
  }

  /**
   * Splits a hint made of " - " separated parts into lines no wider than {@code maxWidth}, with at least one part each.
   */
  static List<String> hintLines(String hint, float maxWidth) {
    List<String> lines = new ArrayList<String>();
    StringBuilder line = new StringBuilder();
    for (String part : hint.split("  -  ")) {
      String trial = line.length() == 0 ? part : line + "  -  " + part;
      if (line.length() > 0 && Fonts.regular().getStringWidth(trial) > maxWidth) {
        lines.add(line.toString());
        line = new StringBuilder(part);
      } else {
        line = new StringBuilder(trial);
      }
    }
    if (line.length() > 0) lines.add(line.toString());
    return lines;
  }

  static final int GUIDE = HudOutline.GUIDE;

  boolean onHandle(HudElement e, int mx, int my) {
    return !e.locked() && e.grips().hit(mx, my) >= 0;
  }

  void drawResizeGrip(HudElement e, int mx, int my) {
    if (e.module() == null || e.locked()) return;
    LayoutMath.Grips g = e.grips();
    int hot = e == resizing ? e.activeGrip() : g.hit(mx, my);
    int r = g.radius, border = Math.max(1, r / 3);
    for (int i = 0; i < 4; i++) {
      int x = g.x(i), y = g.y(i);
      Draw.rect(x - r - 1, y - r - 1, x + r + 1, y + r + 1, 0xD9101620);
      Draw.rect(x - r, y - r, x + r, y + r, i == hot ? 0xFFFFFFFF : 0xFFC6DCFF);
      int m = r - border;
      Draw.rect(x - m, y - m, x + m, y + m, i == hot ? 0xFF4F8DFF : 0xFF294C79);
    }
  }

  /**
   * Draws lines where the dragged box aligns with the center of the screen or with another box.
   */
  void drawSnapGuides(HudElement d, List<HudElement> elements) {
    float x = d.x() * sf, y = d.y() * sf, w = d.width() * sf, h = d.height() * sf;
    float[] xs = {x, x + w / 2, x + w}, ys = {y, y + h / 2, y + h};
    for (float v : xs) if (Math.abs(v - baseW / 2f) < 1.5f) Draw.rect(baseW / 2f, 0, baseW / 2f + 1, baseH, GUIDE);
    for (float v : ys) if (Math.abs(v - baseH / 2f) < 1.5f) Draw.rect(0, baseH / 2f, baseW, baseH / 2f + 1, GUIDE);
    for (HudElement o : elements) {
      if (o == d || o.width() <= 0) continue;
      float ox = o.x() * sf, oy = o.y() * sf, ow = o.width() * sf, oh = o.height() * sf;
      float[] oxs = {ox, ox + ow / 2, ox + ow}, oys = {oy, oy + oh / 2, oy + oh};
      for (float a : xs)
        for (float b : oxs)
          if (Math.abs(a - b) < 1.5f) Draw.rect(b, Math.min(y, oy), b + 1, Math.max(y + h, oy + oh), GUIDE);
      for (float a : ys)
        for (float b : oys)
          if (Math.abs(a - b) < 1.5f) Draw.rect(Math.min(x, ox), b, Math.max(x + w, ox + ow), b + 1, GUIDE);
    }
  }

  /**
   * Handles the keyboard shortcuts of the HUD editor.
   *
   * @return Whether the key was used.
   */
  boolean handleHudKey(int key) {
    boolean ctrl = Keyboard.isKeyDown(Keyboard.KEY_LCONTROL) || Keyboard.isKeyDown(Keyboard.KEY_RCONTROL);
    boolean shift = Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT);
    if (ctrl) key = Letters.of(key);
    List<AbstractHudModule> modules = Sui.hud().modules();
    if (ctrl && (key == Keyboard.KEY_Z || key == Keyboard.KEY_Y)) {
      boolean did = (key == Keyboard.KEY_Y || shift) ? history.redo(modules) : history.undo(modules);
      if (did) {
        if (hudSelected != null && !hudSelected.enabled()) hudSelected = null;
        saveCurrent();
      }
      return true;
    }
    HudElement e = hudSelected;
    if (e == null || e.locked()) return false;
    float step = shift ? 5 : 1;
    float dx = 0, dy = 0;
    if (key == Keyboard.KEY_LEFT) dx = -step;
    else if (key == Keyboard.KEY_RIGHT) dx = step;
    else if (key == Keyboard.KEY_UP) dy = -step;
    else if (key == Keyboard.KEY_DOWN) dy = step;
    else if (key == Keyboard.KEY_DELETE) {
      history.push(modules);
      e.enabled(false);
      hudSelected = null;
      saveCurrent();
      return true;
    } else return false;
    history.push(modules);
    e.nudge(dx, dy);
    saveCurrent();
    return true;
  }

  /**
   * Returns a widget's control (0 = cog, 1 = eye, 2 = X) in framebuffer pixels, from this frame's layout.
   */
  float[] hudButton(HudElement e, int index) {
    float[] row = controlRows.get(e);
    if (row == null && !controlRows.containsKey(e)) {
      layoutHudControls(Sui.hud().editorElements());
      row = controlRows.get(e);
    }
    if (row == null) return null;
    int slot = e.module() != null ? index : index - 1;
    // whole pixels keep the icons sharp
    return new float[] {Math.round(row[0] * sf) + slot * (CONTROL + CONTROL_GAP) * controlPixels, Math.round(row[1] * sf), row[3] * sf, row[3] * sf};
  }

  /**
   * Draws a box's settings, hide and disable buttons.
   *
   * <p>Takes framebuffer pixels.
   */
  void drawBoxButtons(HudElement e, int mx, int my) {
    if (e != hudSelected && e != hudControls) return;
    float[] cog = hudButton(e, 0), i = hudButton(e, 1), xb = hudButton(e, 2);
    if (i == null) return;
    boolean visible = e.hudVisible();
    boolean hoverC = e.module() != null && Draw.inside(mx, my, cog[0], cog[1], cog[2], cog[3]);
    boolean hoverI = Draw.inside(mx, my, i[0], i[1], i[2], i[3]), hoverX = Draw.inside(mx, my, xb[0], xb[1], xb[2], xb[3]);
    GlStateManager.pushMatrix();
    GlStateManager.scale(controlPixels, controlPixels, 1f);
    if (e.module() != null) controlButton(cog, hoverC, "settings", 0xD9FFFFFF, 0xFFFFFFFF);
    // an eye while shown, a crossed eye while hidden
    controlButton(i, hoverI, visible ? "eye" : "eye-off", visible ? 0xD9FFFFFF : 0x99FFFFFF, 0xFFFFFFFF);
    controlButton(xb, hoverX, "x", REMOVE_RED, 0xFFFFB3BA);
    GlStateManager.popMatrix();
  }

  /**
   * Draws a control without a border, with a faint background and a brighter icon on hover.
   *
   * @param r The rectangle in framebuffer pixels.
   */
  void controlButton(float[] r, boolean hover, String icon, int color, int hoverColor) {
    float x = r[0] / controlPixels, y = r[1] / controlPixels, s = r[2] / controlPixels;
    if (hover) dev.sui.sapphire.Soft.rounded(x, y, s, s, 4, hoverColor & 0xFFFFFF | 0x38000000, 1 / controlPixels);
    // the cross fills less of its picture than the other icons
    float size = "x".equals(icon) ? CONTROL_ICON + 6 : CONTROL_ICON, c = (s - size) / 2f;
    Glyphs.draw(icon, x + c, y + c, size, hover ? hoverColor : color, controlPixels);
  }

  /**
   * Runs the box button under the mouse, if there is one.
   *
   * <p>Takes framebuffer pixels.
   */
  boolean boxButtonClick(List<HudElement> elements, int mx, int my) {
    Object[] clicked = hudButtonAt(elements, mx, my);
    if (clicked == null) return false;
    HudElement target = (HudElement) clicked[0];
    int which = (Integer) clicked[1];
    if (which == 0) {
      openModuleSettings(target);
      return true;
    }
    history.push(Sui.hud().modules());
    if (which == 1) target.hudVisible(!target.hudVisible());
    else {
      target.enabled(false);
      if (hudSelected == target) hudSelected = null;
    }
    saveCurrent();
    return true;
  }

  /**
   * Opens the settings page of the module behind a HUD box.
   *
   * <p>Back returns to the editor.
   */
  void openModuleSettings(HudElement element) {
    AbstractHudModule module = element.module();
    if (module == null) return;
    saveCurrent();
    for (Card card : allCards) {
      if (card.nativeModule != module) continue;
      selected = card;
      resetPage(card);
      fromCards = false;
      returnToHud = true;
      hudReturnView = view;
      settingsScroll = settingsTarget = 0;
      view = View.SETTINGS;
      return;
    }
  }

  /**
   * Returns the box and button (0 = cog, 1 = eye, 2 = X) under the mouse, or null.
   */
  Object[] hudButtonAt(List<HudElement> elements, int mx, int my) {
    for (int i = elements.size() - 1; i >= 0; i--) {
      HudElement e = elements.get(i);
      if ((e != hudSelected && e != hudControls) || e.width() <= 0) continue;
      for (int b = 0; b < 3; b++) {
        // another mod's HUD has no settings page here
        if (b == 0 && e.module() == null) continue;
        float[] r = hudButton(e, b);
        if (r != null && Draw.inside(mx, my, r[0], r[1], r[2], r[3])) return new Object[] {e, b};
      }
    }
    return null;
  }

  /**
   * Returns the topmost box under the mouse, or the one whose buttons the mouse is on.
   */
  HudElement hoveredElement(List<HudElement> elements, int mx, int my) {
    Object[] button = hudButtonAt(elements, mx, my);
    if (button != null) return (HudElement) button[0];
    if (hudSelected != null && elements.contains(hudSelected) && hudSelected.module() != null
        && !hudSelected.locked() && onHandle(hudSelected, mx, my)) return hudSelected;
    for (int i = elements.size() - 1; i >= 0; i--) {
      HudElement e = elements.get(i);
      // the box's own edges count on all four sides
      if (e.width() > 0 && mx >= e.x() * sf && mx <= (e.x() + e.width()) * sf && my >= e.y() * sf && my <= (e.y() + e.height()) * sf)
        return e;
    }
    // the scale handle reaches past its box
    if (view == View.HUD || view == View.HUB)
      for (int i = elements.size() - 1; i >= 0; i--) {
        HudElement e = elements.get(i);
        if (e.width() > 0 && e.module() != null && !e.locked() && onHandle(e, mx, my)) return e;
      }
    return null;
  }

  @Override
  protected void mouseClicked(int mx, int my, int button) {
    if (exitAt != 0) return;
    try {
      tapKey = -1;
      if (editing instanceof Setting.Key && button >= (((Setting.Key) editing).onScreen ? 1 : 2) && editField == null) {
        ((Setting.Key) editing).set(button - 100);
        editing = null;
        saveCurrent();
        return;
      }
      // a keybind waiting for its key also takes the extra mouse buttons, stored as -100 + button like in Controls
      if (button >= 2 && editing instanceof ConfigSnapshot.Row && editField == null && ((ConfigSnapshot.Row) editing).kind == ConfigSnapshot.Kind.KEYBIND) {
        setKey((ConfigSnapshot.Row) editing, editOriginal, button - 100);
        editing = null;
        editOriginal = null;
        return;
      }
      // a left or right click cancels a keybind waiting for its key
      if (editField == null && profileField == null && capturingKey()) {
        editing = null;
        editOriginal = null;
        return;
      }
      // the menu key can be a mouse button, which closes the menu like it opened it
      if (button >= 2 && profileField == null && editField == null && button - 100 == MenuKey.code()) {
        close();
        return;
      }
      if (profileField != null) {
        sheet.modalClick(mx, my, button);
        return;
      }
      if (view == View.HUD) {
        hudClick(mx, my, button);
        return;
      }
      if (view == View.HUB) {
        hubClick(mx, my, button);
        return;
      }
      // a click anywhere else keeps the value being typed
      if (editField != null) {
        if (!sheet.overValueBox(mx, my)) commitQuietly();
        return;
      }
      if (paletteTarget != null) {
        sheet.paletteClick(mx, my, button);
        return;
      }
      sheet.click(mx, my, button);
    } catch (Throwable error) {
      Sui.reportOnce("module menu input", error);
    }
  }

  void cardsClick(int mx, int my) {
    // the whole search box is clickable, not just the 8 px of the text field itself
    boolean inSearchBox = Draw.inside(mx, my, layout.panelX + 6, layout.panelY + 5, layout.panelWidth - 12, 18);
    search.mouseClicked(mx, inSearchBox ? layout.panelY + 12 : my, 0);
    int x = layout.panelX + 7, y = layout.panelY + 28;
    for (String item : layout.compact ? java.util.Collections.<String>emptyList() : categories) {
      int w = Math.max(37, Fonts.regular().getStringWidth(item) + 10);
      if (x + w > layout.panelX + layout.panelWidth - 5) break;
      if (Draw.inside(mx, my, x, y, w, 15)) {
        category = item;
        filterCards();
        return;
      }
      x += w + 3;
    }
    // the search bar and category chips cover the top of the scrolled grid, where a click must not reach a card behind
    // them
    if (my < layout.panelY + layout.strip || my > layout.panelY + layout.panelHeight) return;
    for (int i = 0; i < visibleCards.size(); i++) {
      Card card = visibleCards.get(i);
      int cx = layout.cardX(i),
          cy = layout.panelY + layout.strip + 4 + (i / layout.columns) * layout.cardPitchY - (int) scroll;
      if (!Draw.inside(mx, my, cx, cy, layout.cardWidth, layout.cardHeight)) continue;
      int row = cy + layout.cardHeight - CARD_ROW, w = layout.cardWidth;
      if (hudCard(card)) {
        int half = (w - 8 - 3) / 2;
        if (Draw.inside(mx, my, cx + 4, row, half, 14)) {
          // switches the module on if needed and opens the HUD editor to place it
          if (!card.enabled()) card.toggle();
          saveCurrent();
          view = View.HUD;
          Sui.hud().editorOpen(true);
          return;
        }
        if (Draw.inside(mx, my, cx + 4 + half + 3, row, w - 8 - half - 3, 14)) {
          card.toggle();
          saveCurrent();
          return;
        }
      } else if (card.toggleable() && Draw.inside(mx, my, cx + 4, row, w - 8, 14)) {
        card.toggle();
        saveCurrent();
        return;
      }
      selected = card;
      resetPage(card);
      fromCards = true;
      view = View.SETTINGS;
      settingsScroll = settingsTarget = 0;
      return;
    }
  }

  /**
   * Resets a freshly opened settings page: shared options folded away, and only the first section of another mod's
   * options open.
   */
  void resetPage(Card card) {
    showAdvanced = false;
    openSections.clear();
    if (card.bridgeMod != null && card.bridgeMod.sections.size() == 1)
      openSections.add(card.bridgeMod.sections.get(0).name);
  }

  void settingsClick(int mx, int my) {
    if (selected == null) {
      for (int i = 0; i < SETTINGS_TABS.length; i++)
        if (tabShown(i) && Draw.inside(mx, my, tabX(i), layout.panelY + TAB_Y, tabW(i), 16)) {
          if (i != settingsTab) {
            dev.sui.config.PerfOptions.flush();
            settingsTab = i;
            settingsScroll = settingsTarget = 0;
            globalSettings = buildGlobalSettings();
          }
          return;
        }
      if (globalSettings != null && settingsTab != 4 && my >= layout.panelY + ROWS_Y - 2 && my < layout.panelY + layout.panelHeight - 2) {
        float top = layout.panelY + ROWS_Y - settingsScroll;
        if (settingsTab == 0) {
          if (presetsClick(mx, my, layout.panelX + 12, top, layout.panelWidth - 24)) return;
          top += presetsHeight();
        }
        nativeRowsClick(globalSettings, mx, my, layout.panelX + 12, top, layout.panelWidth - 24);
      }
      return;
    }
    if (Draw.inside(mx, my, layout.panelX + 3, layout.panelY + 4, 27, 27)) {
      selected = null;
      if (returnToHud) view = hudReturnView;
      else if (fromCards) view = View.CARDS;
      returnToHud = false;
      fromCards = false;
      settingsScroll = settingsTarget = 0;
      return;
    }
    float y = layout.panelY + 27 - settingsScroll;
    int x = layout.panelX + 42, w = layout.panelWidth - 54;
    if (selected.nativeModule != null) nativeSettingsClick(selected.nativeModule, mx, my, x, y, w);
    else bridgeSettingsClick(selected.bridgeMod, mx, my, x, y, w);
  }

  void nativeSettingsClick(
      AbstractHudModule module, int mx, int my, int x, float y, int w) {
    if (hit(mx, my, x, y, w, 21)) {
      module.enabled(!module.userEnabled());
      saveCurrent();
      return;
    }
    y += 23;
    boolean hud = module.hasHud();
    if (hud) {
      if (hit(mx, my, x, y, w, 20)) {
        module.scale((float) sliderValue(mx, x + 124, w - 128, module.minScale(), module.maxScale()));
        saveCurrent();
        return;
      }
      y += 22;
    }
    y = nativeRowsClick(module.basicSettings(), mx, my, x, y, w);
    if (y < 0) return;
    if (hud) {
      if (hit(mx, my, x, y, w, 21)) {
        showAdvanced = !showAdvanced;
        return;
      }
      y += 24;
    }
    if (hud && showAdvanced) {
      if (hit(mx, my, x, y, w, 21)) {
        Anchor[] values = Anchor.values();
        module.anchor(values[(module.anchor().ordinal() + 1) % values.length]);
        saveCurrent();
        return;
      }
      y += 23;
      y = nativeRowsClick(module.advancedSettings(), mx, my, x, y, w);
      if (y < 0) return;
    }
    if (hit(mx, my, x, y, w, 21)) {
      module.resetLayout();
      module.resetSettings();
      saveCurrent();
    }
  }

  /**
   * Invoked after a change.
   *
   * <p>One on the global style page is written to every module.
   */
  void afterChange(Setting<?> setting) {
    AbstractHudModule switched = homeSwitches.get(setting);
    if (switched != null) {
      switched.enabled(((Setting.Toggle) setting).get());
      return;
    }
    // a module's own option, which the module reads itself
    if (homeRows.contains(setting)) return;
    if ((settingsTab == 1 || settingsTab == 2) && globalSettings != null && globalSettings.contains(setting)) {
      dev.sui.config.PerfOptions.apply(setting);
      return;
    }
    if (setting == borderlessToggle) {
      dev.sui.config.GlobalOptions.borderless = borderlessToggle.get();
      dev.sui.config.Borderless.apply(borderlessToggle.get());
      return;
    }
    if (setting == minimalBobbingToggle) {
      dev.sui.config.GlobalOptions.minimalViewBobbing = minimalBobbingToggle.get();
      return;
    }
    if (setting == achievementsToggle) {
      dev.sui.config.GlobalOptions.hideAchievements = achievementsToggle.get();
      return;
    }
    if (setting == heartFlashingChoice) {
      dev.sui.config.GlobalOptions.heartFlashing = Arrays.asList(HEART_FLASHING).indexOf(heartFlashingChoice.get());
      return;
    }
    if (setting == menuBackgroundChoice) {
      dev.sui.gui.MenuBackground.chooseLabel(menuBackgroundChoice.get());
      return;
    }
    if (setting == textShadowToggle) {
      dev.sui.config.StylePresets.textShadow(textShadowToggle.get(), Sui.hud().modules());
      return;
    }
    if (globalSettings != null && globalSettings.contains(setting))
      dev.sui.hud.GlobalStyle.apply(setting, Sui.hud().modules());
  }

  /**
   * Handles a click on one of the setting rows.
   *
   * @return The y below them, or -1 when the click was used.
   */
  float nativeRowsClick(List<Setting<?>> list, int mx, int my, int x, float y, int w) {
    for (int i = 0; i < list.size(); i++) {
      Setting<?> setting = list.get(i);
      y += groupBefore(list, i);
      if (changed(setting) && Draw.inside(mx, my, x + 111, y, 14, 19)) {
        setting.reset();
        afterChange(setting);
        saveCurrent();
        return -1;
      }
      if (hit(mx, my, x, y, w, 21)) {
        if (setting instanceof Setting.Key) {
          editing = setting;
          editField = null;
          return -1;
        }
        if (setting instanceof Setting.Text) {
          beginNativeTextEdit((Setting.Text) setting, x + w - 110, y);
          return -1;
        }
        if (setting instanceof Setting.Slider && mx < x + 124) {
          beginNativeEdit((Setting.Slider) setting, x + w - 110, y);
          return -1;
        }
        if (setting instanceof Setting.Color) {
          if (mx > x + w - 58) beginColorEdit(setting, setting.get(), x + w - 110, y);
          else openPalette((Setting.Color) setting, x + w - 164, y);
          return -1;
        }
        changeNative(setting, mx, x, w);
        afterChange(setting);
        saveCurrent();
        return -1;
      }
      y += rowHeight(setting) + groupAfter(list, i);
    }
    return y;
  }

  static final int[] PALETTE = {
    0xFFFFFFFF, 0xFFD0D0D0, 0xFF909090, 0xFF505050, 0xFF202020, 0xFF000000, 0xFFFF5555, 0xFFFF8A3D,
    0xFFFFD23F, 0xFFB6E34A, 0xFF55D65A, 0xFF2FBF9B, 0xFF3DD5F3, 0xFF4F9DFF, 0xFF4F5BFF, 0xFF9D4EDD,
    0xFF8DB8FF, 0xFFE05CFF, 0xFFFF6FB5, 0xFFFF4D6D, 0xFF8B5A2B, 0xFFE0B04A, 0xFF9AF2C8, 0xFFFFA8A0
  };
  Setting.Color paletteTarget;
  int paletteX, paletteY, paletteRowY;
  boolean paletteAlphaDrag;
  static final int PAL_W = 160, PAL_H = 153;

  void openPalette(Setting.Color target, int px, float rowY) {
    paletteTarget = target;
    paletteRowY = (int) rowY;
    // below the row when it fits there, otherwise above it
    paletteX = Math.max(4, Math.min(px, width - PAL_W - 4));
    int below = (int) rowY + 22;
    paletteY = below + PAL_H <= height - 4 ? below : Math.max(4, (int) rowY - PAL_H - 2);
  }

  void setPaletteColor(int argb, boolean remember) {
    paletteTarget.set(argb);
    afterChange(paletteTarget);
    if (remember) dev.sui.config.GlobalOptions.pushRecentColor(argb);
    saveCurrent();
  }

  int[] paletteCell(int index, int mx, int my, int baseY) {
    int col = index % 8, row = index / 8;
    return new int[] {paletteX + 6 + col * 19, baseY + row * 19};
  }

  void drawPalette(int mx, int my) {
    Draw.rounded(paletteX - 1, paletteY - 1, paletteX + PAL_W + 1, paletteY + PAL_H + 1, 6, 0xFF365F9A);
    UiWidgets.glass(paletteX, paletteY, paletteX + PAL_W, paletteY + PAL_H, 6, 0xFF0B0C10);
    Fonts.bold().drawString("Colors", paletteX + 6, paletteY + 5, 0xFF8DB8FF);
    int cur = paletteTarget.get();
    for (int i = 0; i < PALETTE.length; i++) {
      int[] c = paletteCell(i, mx, my, paletteY + 17);
      boolean hover = Draw.inside(mx, my, c[0], c[1], 16, 16);
      if (hover) Draw.rounded(c[0] - 1, c[1] - 1, c[0] + 17, c[1] + 17, 3, 0xFFFFFFFF);
      Draw.rounded(c[0], c[1], c[0] + 16, c[1] + 16, 3, PALETTE[i]);
    }
    int recentY = paletteY + 17 + 3 * 19 + 4;
    Fonts.bold().drawString("Recent", paletteX + 6, recentY, 0xFF8DB8FF);
    List<Integer> recent = dev.sui.config.GlobalOptions.recentColors;
    for (int i = 0; i < 8; i++) {
      int[] c = paletteCell(i, mx, my, recentY + 12);
      if (i < recent.size()) {
        boolean hover = Draw.inside(mx, my, c[0], c[1], 16, 16);
        if (hover) Draw.rounded(c[0] - 1, c[1] - 1, c[0] + 17, c[1] + 17, 3, 0xFFFFFFFF);
        Draw.rounded(c[0], c[1], c[0] + 16, c[1] + 16, 3, recent.get(i) | 0xFF000000);
      } else Draw.rounded(c[0], c[1], c[0] + 16, c[1] + 16, 3, 0xFF1A1620);
    }
    float ay = recentY + 12 + 19 + 3;
    Fonts.regular().drawString("Opacity", paletteX + 6, ay + 3, 0xFFF2F4F8);
    float sx = paletteX + 56, sw = PAL_W - 64, p = (cur >>> 24) / 255f;
    UiWidgets.slider(sx, ay + 6, sw, p, Draw.inside(mx, my, sx, ay, sw, 16));
    float hy = ay + 19;
    boolean hexHover = Draw.inside(mx, my, paletteX + 6, hy, PAL_W - 12, 15);
    Draw.rounded(paletteX + 6, hy, paletteX + PAL_W - 6, hy + 15, 3, hexHover ? 0xFF262A33 : 0xFF1B1E25);
    Fonts.regular().drawInBox("Type a color", paletteX + 11, hy, 15, hexHover ? 0xFFFFFFFF : 0xFFDDE1E8);
    String hex = String.format("#%08X", cur);
    Fonts.regular().drawInBox(hex, paletteX + PAL_W - 11 - Fonts.regular().getStringWidth(hex), hy, 15, 0xFFA8AEBB);
  }

  /**
   * Handles a click while the palette is open: picks a color, drags the opacity, or closes it.
   */
  void paletteClick(int mx, int my) {
    if (!Draw.inside(mx, my, paletteX, paletteY, PAL_W, PAL_H)) {
      paletteTarget = null;
      return;
    }
    int cur = paletteTarget.get();
    int alpha = (cur >>> 24) == 0 ? 255 : cur >>> 24;
    for (int i = 0; i < PALETTE.length; i++) {
      int[] c = paletteCell(i, mx, my, paletteY + 17);
      if (Draw.inside(mx, my, c[0], c[1], 16, 16)) {
        setPaletteColor((alpha << 24) | (PALETTE[i] & 0xFFFFFF), true);
        return;
      }
    }
    int recentY = paletteY + 17 + 3 * 19 + 4;
    List<Integer> recent = dev.sui.config.GlobalOptions.recentColors;
    for (int i = 0; i < Math.min(8, recent.size()); i++) {
      int[] c = paletteCell(i, mx, my, recentY + 12);
      if (Draw.inside(mx, my, c[0], c[1], 16, 16)) {
        setPaletteColor((alpha << 24) | (recent.get(i) & 0xFFFFFF), false);
        return;
      }
    }
    float ay = recentY + 12 + 19 + 3, sx = paletteX + 56, sw = PAL_W - 64;
    if (Draw.inside(mx, my, paletteX + 6, ay + 19, PAL_W - 12, 15)) {
      Setting.Color target = paletteTarget;
      paletteTarget = null;
      beginColorEdit(target, target.get(), paletteX + PAL_W - 108, paletteRowY);
      return;
    }
    if (Draw.inside(mx, my, sx - 4, ay, sw + 8, 18)) {
      paletteAlphaDrag = true;
      paletteAlpha(mx);
    }
  }

  void paletteAlpha(int mx) {
    float sx = paletteX + 56, sw = PAL_W - 64;
    int a = Math.max(0, Math.min(255, Math.round((mx - sx) / sw * 255)));
    setPaletteColor((a << 24) | (paletteTarget.get() & 0xFFFFFF), false);
  }

  void drawHint(int mx, int my) {
    if (hintText == null || paletteTarget != null || editField != null) return;
    int maxW = 190;
    List<String> lines = new ArrayList<>();
    StringBuilder cur = new StringBuilder();
    for (String word : hintText.split(" ")) {
      String next = cur.length() == 0 ? word : cur + " " + word;
      if (Fonts.regular().getStringWidth(next) > maxW && cur.length() > 0) {
        lines.add(cur.toString());
        cur = new StringBuilder(word);
      } else cur = new StringBuilder(next);
    }
    if (cur.length() > 0) lines.add(cur.toString());
    int w = 0;
    for (String l : lines) w = Math.max(w, Fonts.regular().getStringWidth(l));
    int h = lines.size() * 11 + 8;
    int x = Math.min(mx + 12, width - w - 14), y = Math.min(my + 14, height - h - 4);
    UiWidgets.glass(x, y, x + w + 10, y + h, 5, 0xF50B0C10);
    for (int i = 0; i < lines.size(); i++) Fonts.regular().drawInBox(lines.get(i), x + 5, y + 4 + i * 11, 11, 0xFFF2F4F8);
  }

  void changeNative(Setting<?> setting, int mx, int x, int w) {
    if (setting instanceof Setting.Toggle) {
      Setting.Toggle s = (Setting.Toggle) setting;
      s.set(!s.get());
    } else if (setting instanceof Setting.Slider) {
      Setting.Slider s = (Setting.Slider) setting;
      s.set((float) sliderValue(mx, x + 124, w - 128, s.min(), s.max()));
    } else if (setting instanceof Setting.Choice) ((Setting.Choice) setting).next();
  }

  void bridgeSettingsClick(ConfigSnapshot.Mod mod, int mx, int my, int x, float y, int w) {
    for (ConfigSnapshot.Section section : mod.sections) {
      if (hit(mx, my, x, y, w, 15)) {
        if (!openSections.remove(section.name)) openSections.add(section.name);
        return;
      }
      y += 16;
      if (!openSections.contains(section.name)) continue;
      for (ConfigSnapshot.Row row : rowsOf(section)) {
        int h =
            row.kind == ConfigSnapshot.Kind.BUTTON
                ? 22
                : row.kind == ConfigSnapshot.Kind.INFO ? 18 : 20;
        if (changed(row) && Draw.inside(mx, my, x + 111, y, 14, 19)) {
          row.reset();
          return;
        }
        if (hit(mx, my, x, y, w, h)) {
          Object old = row.get();
          switch (row.kind) {
            case TOGGLE:
              row.set(!Boolean.TRUE.equals(old));
              break;
            case SLIDER:
            case NUMBER:
              if (mx < x + 124) beginEdit(row, valueText(old), x + w - 110, y);
              else row.set(typed(sliderValue(mx, x + 124, w - 128, row.min, row.max), old));
              break;
            case DROPDOWN:
              cycle(row, old);
              break;
            case COLOR:
              if (mx > x + w - 58) beginColorEdit(row, old, x + w - 110, y);
              else
                row.set(
                    old instanceof Color
                        ? new Color(hue(color(old), (mx - (x + w - 110)) / 106f), true)
                        : hue(color(old), (mx - (x + w - 110)) / 106f));
              break;
            case KEYBIND:
              editing = row;
              editOriginal = old;
              break;
            case TEXT:
              beginEdit(row, valueText(old), x + w - 110, y);
              break;
            case BUTTON:
              row.set(null);
              break;
            case UNSUPPORTED:
              row.openFallback();
              break;
            default:
              break;
          }
          return;
        }
        y +=
            row.kind == ConfigSnapshot.Kind.SLIDER || row.kind == ConfigSnapshot.Kind.NUMBER
                ? 22
                : 23;
      }
      boolean canFold = supportedRows(section).size() > ROW_LIMIT + 1;
      if (canFold) {
        if (hit(mx, my, x, y, w, 21)) {
          String key = section.name + "#more";
          if (!openSections.remove(key)) openSections.add(key);
          return;
        }
        y += 24;
      }
    }
  }

  void profilesClick(int mx, int my) {
    if (Draw.inside(mx, my, layout.panelX + layout.panelWidth - 57, layout.panelY + 6, 48, 19)) {
      beginProfileEdit(null, false);
      return;
    }
    int y = layout.panelY + 34;
    if (Draw.inside(mx, my, layout.panelX + 6, y, layout.panelWidth - 12, 21)) {
      switchProfile("Default");
      return;
    }
    y += 25;
    for (String name : profileNames) {
      if (Draw.inside(mx, my, layout.panelX + layout.panelWidth - 24, y, 18, 21)) {
        deleteProfile(name);
        return;
      }
      if (Draw.inside(mx, my, layout.panelX + layout.panelWidth - 72, y, 47, 21)) {
        beginProfileEdit(name, true);
        return;
      }
      if (Draw.inside(mx, my, layout.panelX + 6, y, layout.panelWidth - 12, 21)) {
        switchProfile(name);
        return;
      }
      y += 25;
      // same cut-off as drawProfiles
      if (y > layout.panelY + layout.panelHeight - 24) break;
    }
  }

  boolean overPanel(int mx, int my) {
    return view == View.HUB && Draw.inside(mx, my, hubX, hubY, hubW, hubH);
  }

  static final ResourceLocation HUB_SHIRT = new ResourceLocation("sui", "icons/hub_cosmetics.png");

  /**
   * The transparent hub, with the live HUD behind it, the logo and three buttons.
   */

  /**
   * The hub's row, logo and tools.
   */
  private final dev.sui.sapphire.Motion[] hubHover = {dev.sui.sapphire.Motion.light(), dev.sui.sapphire.Motion.light(),
      dev.sui.sapphire.Motion.light(), dev.sui.sapphire.Motion.light(), dev.sui.sapphire.Motion.light(), dev.sui.sapphire.Motion.light()};
  private final dev.sui.sapphire.Motion hubHelp = new dev.sui.sapphire.Motion(0);

  /**
   * The rows of the help panel: what to press, and what it does.
   */
  static final String[][] HUB_TIPS = {
    {"Drag", "Move a widget"}, {"Scroll", "Resize it"}, {"Eye", "Hide it"}, {"X", "Turn it off"},
    {"Ctrl+Z / Y", "Undo / redo"}, {"Esc", "Close"}
  };

  void drawHub(int mx, int my, float partial) {
    drawGradientRect(0, 0, width, height, shade(41) << 24 | 0x08090C, shade(82) << 24 | 0x0B0C10);
    drawHubControls(mx, my, partial);
  }

  private float veil = 1;

  /**
   * Draws the hub or the HUD editor over the game.
   *
   * <p>The game keeps its own HUD until this is fully faded in. The samples, buttons and shade fade as one picture, and
   * what the HUD shows anyway stays put.
   */
  private void layer(float in, float partial, Runnable content) {
    if (in >= 1) {
      content.run();
      return;
    }
    boolean done = ScreenFade.layer(in, () -> {
      if (mc.theWorld != null && !mc.gameSettings.showDebugInfo) {
        GlStateManager.pushMatrix();
        GlStateManager.scale(sf / zoom, sf / zoom, 1f);
        Sui.hud().drawLive(partial);
        GlStateManager.popMatrix();
      }
      if (exitAt == 0 && fromSheet) drawGradientRect(0, 0, width, height, 0x30000000, 0x30000000);
    }, content);
    if (done) return;
    veil = in;
    dev.sui.sapphire.Gfx.veil = in;
    try {
      content.run();
    } finally {
      veil = 1;
      dev.sui.sapphire.Gfx.veil = 1;
    }
  }

  /**
   * Returns a shade of this strength.
   *
   * <p>Only needed where the layer cannot fade as one, and the shade has to fade by itself.
   */
  private int shade(int full) {
    int from = exitAt == 0 && fromSheet ? 0x30 : 0;
    return Math.round(from + (full - from) * veil);
  }

  private boolean fromSheet;

  private void drawHubControls(int mx, int my, float partial) {
    drawHudGhost(mx, my, partial);
    float cx = width / 2f, cy = height / 2f, row = cy - HUB_ROW / 2f;
    hubW = 156;
    hubH = 62;
    hubX = cx + HUB_STAR_X;
    hubY = cy - 50;
    float size = 34, logoY = cy - 33;
    boolean logo = false;
    if (exitAt != 0) Emblem.at("game", Emblem.Kind.NONE, mc.displayWidth / 2.0, mc.displayHeight / 2.0, 0, false);
    else logo = Emblem.at("hub", Emblem.Kind.LOGO, cx * sf, logoY * sf, size * sf, true);
    // the small buttons slide out from under Mods
    float away = (float) Emblem.away(18.5, .55), aside = 19 * away, above = -7 * away;
    long now = UiClock.nanos();
    hubAction(1, cx + HUB_STAR_X + aside, row, HUB_ROW, HUB_ROW, mx, my, now);
    hubAction(2, cx + HUB_PROFILES_X - aside, row, HUB_ROW, HUB_ROW, mx, my, now);
    dev.sui.sapphire.Images.draw(HUB_STAR, cx + HUB_STAR_X + 6 + aside, row + 6, 12, sf, -1);
    dev.sui.sapphire.Images.draw(PROFILE_ICON, cx + HUB_PROFILES_X + 6 - aside, row + 6, 12, sf, -1);
    hubAction(0, cx - 50, row + above, 100, HUB_ROW, mx, my, now);
    dev.sui.sapphire.Type.label("Mods", cx, cy + above + hubInset(0, cx - 50, row, 100, mx, my), 10, -1);
    if (logo) {
      Emblem.beneath();
      float wide = size * 1.5F;
      // the game discards anything fainter than a tenth, which is most of a soft shadow
      org.lwjgl.opengl.GL11.glAlphaFunc(516, 0);
      dev.sui.sapphire.Images.draw(LOGO_SHADOW, cx - wide / 2, logoY - wide / 2, wide, sf, -1);
      org.lwjgl.opengl.GL11.glAlphaFunc(516, .1F);
      dev.sui.sapphire.Images.draw(LOGO, cx - size / 2, logoY - size / 2, size, sf, -1);
    }
    // help, undo and redo at the bottom left
    float ty = height - 30;
    hubAction(3, 6, ty, 24, 24, mx, my, now);
    dev.sui.sapphire.Type.label("?", 18, ty + 12 + hubInset(3, 6, ty, 24, mx, my), 10, -1);
    boolean canUndo = history.canUndo(), canRedo = history.canRedo();
    float undo = hubTool("Undo"), redo = hubTool("Redo"), redoX = 34 + undo + 4;
    hubAction(4, 34, ty, undo, 24, mx, my, now);
    dev.sui.sapphire.Type.label("Undo", 34 + undo / 2, ty + 12, 10, canUndo ? -1 : 0xFF727987);
    hubAction(5, redoX, ty, redo, 24, mx, my, now);
    dev.sui.sapphire.Type.label("Redo", redoX + redo / 2, ty + 12, 10, canRedo ? -1 : 0xFF727987);
    drawHubHelp((float) hubHelp.update(Draw.inside(mx, my, 6, ty, 24, 24) ? 1 : 0, .2, now), ty);
  }

  /**
   * Draws the help panel over the "?" button, which rises 5 units while fading in.
   */
  private void drawHubHelp(float shown, float bottom) {
    // text this faint would be drawn solid
    if (shown < .03F) return;
    float keys = 0, words = 0;
    for (String[] tip : HUB_TIPS) {
      keys = Math.max(keys, dev.sui.sapphire.Type.width(tip[0], 8.5F));
      words = Math.max(words, dev.sui.sapphire.Type.width(tip[1], 8.5F));
    }
    float line = 11, w = keys + words + 23, h = line * HUB_TIPS.length + 10;
    float x = 6, y = bottom - h - 5 + 5 * (1 - shown);
    dev.sui.sapphire.Soft.rounded(x, y, w, h, 5, Math.round(0xC4 * shown) << 24 | 0x0B0C10, 1F / sf);
    dev.sui.sapphire.Soft.line(x, y, w, h, 5, Math.round(0x30 * shown) << 24 | 0xFFFFFF, 1F / sf);
    int alpha = Math.round(255 * shown) << 24;
    for (int i = 0; i < HUB_TIPS.length; i++) {
      float cy = y + 5 + line * (i + .5F);
      dev.sui.sapphire.Type.left(HUB_TIPS[i][0], x + 7, cy, 8.5F, alpha | 0x8DB8FF);
      dev.sui.sapphire.Type.left(HUB_TIPS[i][1], x + keys + 16, cy, 8.5F, alpha | 0xF2F4F8);
    }
  }

  /**
   * Starts a view's entry motion.
   *
   * <p>The hub and the HUD editor are views of one screen, so their shade, logo and plates start over each time the view
   * is entered.
   */
  void enterView(View next) {
    // what melts in is already complete underneath, or it would fade twice
    long now = UiClock.millis() - (drawnView != null && ScreenFade.running() ? 1000 : 0);
    sheet.viewChanged(drawnView, next);
    fromSheet = drawnView != null && drawnView != View.HUB && drawnView != View.HUD;
    if (next == View.HUB) {
      hubEnteredAt = now;
      hubHelp.reset(0);
      for (dev.sui.sapphire.Motion m : hubHover) m.reset(0);
    } else if (next == View.HUD) {
      hudEnteredAt = now;
      for (dev.sui.sapphire.Motion m : hubHover) m.reset(0);
    }
    drawnView = next;
  }

  /**
   * Returns the progress of the shade, from 0 to 1 over 240 ms with a quadratic ease-out.
   */
  static float shadeEntry(long since) {
    float entry = Math.min(1F, Math.max(0F, (UiClock.millis() - since) / 240F));
    return 1 - (1 - entry) * (1 - entry);
  }

  private void hubAction(int id, float x, float y, float w, float h, int mx, int my, long now) {
    boolean enabled = id < 4 || (id == 4 ? history.canUndo() : history.canRedo());
    boolean hover = Draw.inside(mx, my, x, y, w, h);
    float hot = (float) hubHover[id].light(enabled && hover, now);
    float inset = enabled && hover && Mouse.isButtonDown(0) ? 1 : 0;
    dev.sui.sapphire.Soft.button(x + inset, y + inset, w - 2 * inset, h - 2 * inset, hot, false, false, enabled);
  }

  private float hubInset(int id, float x, float y, float w, int mx, int my) {
    return Draw.inside(mx, my, x, y, w, HUB_ROW) && Mouse.isButtonDown(0) ? 1 : 0;
  }

  /**
   * Returns the width of an undo or redo button, which depends on its word.
   */
  private static float hubTool(String word) {
    return Math.max(38, dev.sui.sapphire.Type.width(word, 10) + 14);
  }

  static final int HUB_ROW = 24, HUB_STAR_X = -78, HUB_PROFILES_X = 54;
  static final ResourceLocation HUB_STAR = new ResourceLocation("sapphire", "ui/icons/cosmetics.png");

  void hubClick(int mx, int my, int button) {
    if (button == 0) {
      float cx = width / 2f, by = height / 2f - HUB_ROW / 2f;
      float ty = height - 30;
      if (Draw.inside(mx, my, 34, ty, hubTool("Undo"), 24)) {
        if (history.undo(Sui.hud().modules())) { dev.sui.sapphire.Gfx.click(); saveCurrent(); }
        return;
      }
      if (Draw.inside(mx, my, 34 + hubTool("Undo") + 4, ty, hubTool("Redo"), 24)) {
        if (history.redo(Sui.hud().modules())) { dev.sui.sapphire.Gfx.click(); saveCurrent(); }
        return;
      }
      if (Draw.inside(mx, my, 6, ty, 24, 24)) return;
      if (Draw.inside(mx, my, cx + HUB_STAR_X, by, HUB_ROW, HUB_ROW)) { dev.sui.sapphire.Gfx.click(); openCosmetics(); return; }
      if (Draw.inside(mx, my, cx + HUB_PROFILES_X, by, HUB_ROW, HUB_ROW)) {
        view = View.PROFILES;
        selected = null;
        Sui.hud().editorOpen(false);
        return;
      }
      if (Draw.inside(mx, my, cx - 50, by, 100, HUB_ROW)) {
        view = View.CARDS;
        selected = null;
        Sui.hud().editorOpen(false);
        buildCards();
        filterCards();
        return;
      }
    }
    if (button != 0) return;
    if (!overPanel(mx, my) && boxButtonClick(Sui.hud().editorElements(), (int) (mx * zoom), (int) (my * zoom))) return;
    ghostClick(mx, my);
  }

  /**
   * Draws the HUD boxes with their sample content behind the card list.
   *
   * <p>The one under the mouse lights up, and can be dragged or resized with the mouse wheel. Positions are in framebuffer
   * pixels like in the HUD editor, whatever the menu's zoom is.
   */
  void drawHudGhost(int mx, int my, float partial) {
    float z = zoom;
    int rx = (int) (mx * z), ry = (int) (my * z);
    List<HudElement> elements = Sui.hud().editorElements();
    if (Mouse.isButtonDown(0)) moveGrabbed(Mouse.getX(), Mouse.getY(), elements);
    layoutHudControls(elements);
    boolean overPanel = overPanel(mx, my);
    HudElement hover = dragging != null ? dragging : resizing != null ? resizing : overPanel ? null : hoveredElement(elements, rx, ry);
    updateHudControls(hover, overPanel ? -1 : rx, overPanel ? -1 : ry);
    // read every frame, or wheel turns made away from a widget would add up and resize the next one the mouse reaches
    int wheel = takeWheel();
    if (wheel != 0 && hover != null && dragging == null && resizing == null && hover.module() != null && !hover.locked()) {
      history.push(Sui.hud().modules());
      hover.stepScale(wheel > 0);
      hover.dragEnd();
      saveCurrent();
    }
    ScaledResolution resolution = new ScaledResolution(mc);
    GlStateManager.pushMatrix();
    GlStateManager.scale(1f / z, 1f / z, 1f);
    GlStateManager.pushMatrix();
    GlStateManager.scale(sf, sf, 1f);
    for (HudElement e : elements) {
      AbstractHudModule m = e.module();
      if (m == null || e.width() <= 0) continue;
      try {
        m.render(resolution, partial, true);
      } catch (Throwable error) {
        Sui.reportOnce("HUD preview: " + m.name(), error);
      }
    }
    GlStateManager.popMatrix();
    int line = sf >= 3 ? 2 : 1;
    for (HudElement e : elements) {
      if (e.width() <= 0 || e.height() <= 0) continue;
      float x = e.x() * sf, y = e.y() * sf, w = e.width() * sf, h = e.height() * sf;
      boolean hot = e == hover || e == dragging;
      if (!e.hudVisible()) Draw.rect(x, y, x + w, y + h, 0x9008090C);
      if (hot) Draw.rect(x, y, x + w, y + h, 0x304F8DFF);
      int c = hot ? RED : e.locked() ? 0x708A93A3 : 0x55FFFFFF;
      Draw.rect(x, y, x + w, y + line, c);
      Draw.rect(x, y + h - line, x + w, y + h, c);
      Draw.rect(x, y, x + line, y + h, c);
      Draw.rect(x + w - line, y, x + w, y + h, c);
      if (hot || e == hudSelected) drawResizeGrip(e, overPanel ? -1 : rx, overPanel ? -1 : ry);
      drawBoxButtons(e, overPanel ? -1 : rx, overPanel ? -1 : ry);
    }
    if (dragging != null) drawSnapGuides(dragging, elements);
    GlStateManager.popMatrix();
  }

  /**
   * Handles a press on a HUD box outside the panel, which starts dragging it.
   */
  boolean ghostClick(int mx, int my) {
    if (overPanel(mx, my)) return false;
    List<HudElement> elements = Sui.hud().editorElements();
    HudElement e = hoveredElement(elements, (int) (mx * zoom), (int) (my * zoom));
    return beginHudDrag(e);
  }

  /**
   * The pointer of the mouse event being handled, in device pixels from the top left.
   */
  float pointerX() {
    return Mouse.getEventX();
  }

  float pointerY() {
    return mc.displayHeight - Mouse.getEventY() - 1;
  }

  void hudClick(int mx, int my, int button) {
    if (button != 0) return;
    List<HudElement> elements = Sui.hud().editorElements();
    if (boxButtonClick(elements, mx, my)) return;
    beginHudDrag(hoveredElement(elements, mx, my));
  }

  private boolean beginHudDrag(HudElement e) {
    hudSelected = e;
    if (e == null || e.locked()) return false;
    if (e.module() != null && e.handleGrab(pointerX(), pointerY())) resizing = e;
    else {
      dragging = e;
      e.dragStart(pointerX(), pointerY());
    }
    pendingSnapshot = HudHistory.take(Sui.hud().modules());
    return true;
  }

  @Override
  protected void mouseClickMove(int mx, int my, int button, long elapsed) {
    if (view != View.HUD && view != View.HUB) sheet.drag(mx, my);
    if (paletteAlphaDrag && paletteTarget != null) {
      paletteAlpha(mx);
      return;
    }
    if (button == 0) moveGrabbed(Mouse.getEventX(), Mouse.getEventY(), Sui.hud().editorElements());
  }

  /**
   * Moves or resizes the grabbed box to the mouse.
   *
   * <p>Runs every frame, as mouse events only arrive once a tick.
   */
  private void moveGrabbed(int mouseX, int mouseY, List<HudElement> elements) {
    if (view != View.HUD && view != View.HUB) return;
    float y = mc.displayHeight - mouseY - 1;
    if (resizing != null) resizing.handlePull(mouseX, y);
    // absolute, so the box keeps the grabbed point under the cursor even when it is held at an edge
    else if (dragging != null) dragging.dragTo(mouseX, y, true, elements);
  }

  @Override
  protected void mouseReleased(int mx, int my, int state) {
    sheet.release(mx, my);
    if (paletteAlphaDrag) {
      paletteAlphaDrag = false;
      if (paletteTarget != null) dev.sui.config.GlobalOptions.pushRecentColor(paletteTarget.get());
      return;
    }
    if (state != 0) return;
    // the button may have been let go a few frames before this event arrived
    moveGrabbed(Mouse.getEventX(), Mouse.getEventY(), Sui.hud().editorElements());
    if (finishHudDrag()) saveCurrent();
  }

  private boolean finishHudDrag() {
    if (dragging == null && resizing == null) return false;
    boolean changed = history.finishDrag(pendingSnapshot, dragging, resizing);
    dragging = null;
    resizing = null;
    pendingSnapshot = null;
    dev.sui.config.PerfOptions.flush();
    return changed;
  }

  @Override
  protected void keyTyped(char c, int key) {
    if (exitAt != 0) return;
    try {
      if (menuKeyPress(c, key)) return;
      if (sheet.typed(c, key)) return;
      // undo, redo, the arrow keys and Delete work in the hub like in the editor
      if ((view == View.HUD || view == View.HUB) && profileField == null && editField == null && handleHudKey(key)) return;
      if (profileField != null) {
        if (key == Keyboard.KEY_ESCAPE) {
          cancelProfileEdit();
          return;
        }
        if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) {
          commitProfileEdit();
          return;
        }
        profileField.textboxKeyTyped(c, key);
        return;
      }
      if (editing instanceof Setting.Key && editField == null) {
        // the modules cannot read a key without a code of its own, as on some other layouts, so keep waiting
        if (key == 0) return;
        ((Setting.Key) editing).set(key == Keyboard.KEY_ESCAPE ? 0 : key);
        editing = null;
        saveCurrent();
        return;
      }
      if (editing instanceof ConfigSnapshot.Row && editField == null) {
        ConfigSnapshot.Row row = (ConfigSnapshot.Row) editing;
        if (row.kind == ConfigSnapshot.Kind.KEYBIND) {
          // like in Controls, a key without a code of its own is bound as its character
          // another mod's own key type cannot hold that, so it keeps waiting
          int code = editOriginal instanceof Number ? MenuKey.codeOf(c, key) : key;
          if (code == 0) return;
          setKey(row, editOriginal, key == Keyboard.KEY_ESCAPE ? 0 : code);
          editing = null;
          editOriginal = null;
          return;
        }
      }
      if (editField != null && editField.isFocused()) {
        if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) {
          commitQuietly();
          return;
        }
        if (key == Keyboard.KEY_ESCAPE) {
          editField = null;
          editing = null;
          editOriginal = null;
          return;
        }
        editField.textboxKeyTyped(c, key);
        return;
      }
      if ((view == View.CARDS || view == View.SETTINGS || view == View.PROFILES) && paletteTarget == null && !sheet.closing()) {
        // typing anywhere on the panel goes to the search
        if (!search.isFocused() && c > ' ' && c != 127 && !isCtrlKeyDown()) search.setFocused(true);
        if (search.textboxKeyTyped(c, key)) {
          filterCards();
          return;
        }
      }
      if (sheet.key(key)) return;
      if (key == Keyboard.KEY_ESCAPE) {
        if (paletteTarget != null) {
          paletteTarget = null;
          return;
        }
        if (view == View.HUB) {
          close();
          return;
        }
        if (view == View.HUD) {
          if (finishHudDrag()) saveCurrent();
          view = View.CARDS;
          returnToHud = false;
          selected = null;
          return;
        }
        // Esc goes back the way the pages were opened, and from every top page to the hub, or out when the menu was
        // opened without it
        if (sheet.escape()) return;
        if (view == View.COSMETICS && cosmeticsReturn != View.HUB) {
          view = cosmeticsReturn;
          return;
        }
        closeSheet();
        return;
      }
      super.keyTyped(c, key);
    } catch (Throwable error) {
      Sui.reportOnce("module menu keyboard", error);
    }
  }

  /**
   * Handles a press of the menu key while no box takes keys, which starts the tap that closes the menu (see
   * {@link #tapKey}).
   *
   * <p>Any other key cancels a waiting tap.
   */
  boolean menuKeyPress(char c, int key) {
    boolean repeat = Keyboard.isRepeatEvent();
    int code = MenuKey.code();
    boolean typing = profileField != null || editField != null || capturingKey() || sheet.typing()
        || search != null && search.isFocused() && (view == View.CARDS || view == View.SETTINGS || view == View.PROFILES);
    if (code == 0 || MenuKey.codeOf(c, key) != code || typing) {
      if (!repeat) tapKey = -1;
      return false;
    }
    if (repeat || !menuKeyFresh) return true;
    // a key without a code of its own sends no release to match, so it closes at once
    if (key == 0) close();
    else tapKey = key;
    return true;
  }

  @Override
  public void handleKeyboardInput() {
    super.handleKeyboardInput();
    try {
      if (Keyboard.getEventKeyState()) return;
      int key = Keyboard.getEventKey();
      if (key != 0 && MenuKey.codeOf((char) 0, key) == MenuKey.code()) menuKeyFresh = true;
      if (key == tapKey) {
        tapKey = -1;
        // a key typed just before could have closed the menu or opened another screen
        if (mc.currentScreen == this) close();
      }
    } catch (Throwable error) {
      Sui.reportOnce("module menu keyboard", error);
    }
  }

  /**
   * Whether the menu key is down now, as it is when the menu was opened by holding it.
   */
  static boolean menuKeyHeld() {
    try {
      int code = MenuKey.code();
      return code < 0 ? Mouse.isButtonDown(code + 100) : code > 0 && code < 256 && Keyboard.isKeyDown(code);
    } catch (Throwable notReady) {
      return false;
    }
  }

  void beginProfileEdit(String name, boolean rename) {
    presetModal = false;
    renameProfile = rename;
    editing = name;
    profileError = "";
    profileField = new GuiTextField(31, fontRendererObj, width / 2 - 70, height / 2 - 4, 140, 16);
    profileField.setMaxStringLength(40);
    profileField.setText(name == null ? "" : name);
    profileField.setFocused(true);
  }

  /**
   * Closes the name box without saving.
   */
  void cancelProfileEdit() {
    profileField = null;
    presetModal = false;
    editing = null;
    profileError = "";
  }

  /**
   * Whether a key setting is waiting for the key to bind.
   */
  boolean capturingKey() {
    return editing instanceof Setting.Key
        || editing instanceof ConfigSnapshot.Row && ((ConfigSnapshot.Row) editing).kind == ConfigSnapshot.Kind.KEYBIND;
  }

  /**
   * Applies the typed value.
   *
   * <p>Text that is not a number or a color leaves the setting as it was.
   */
  void commitQuietly() {
    try {
      commitEditField();
    } catch (RuntimeException notAValue) {
      // commitEditField has already closed the box
    }
  }

  /**
   * The position of the open value box in GUI units.
   */
  int editX;
  float editY;

  private void placeEdit(int fx, float fy) {
    editX = fx;
    editY = fy;
  }

  void commitProfileEdit() {
    if (presetModal) {
      commitPresetEdit();
      return;
    }
    String name = profileField.getText().trim();
    try {
      if (renameProfile) Sui.config().renameProfile((String) editing, name);
      else {
        Sui.config().createProfile(Sui.hud(), name);
        resetProfileView();
      }
      activeProfile = Sui.config().activeProfile();
      profileField = null;
      editing = null;
      refreshProfiles();
    } catch (Exception error) {
      profileError = error.getMessage() == null ? "Could not save profile" : error.getMessage();
    }
  }

  void switchProfile(String name) {
    try {
      Sui.config().select(Sui.hud(), name);
      if (!activeProfile.equals(Sui.config().activeProfile())) resetProfileView();
      activeProfile = Sui.config().activeProfile();
    } catch (Exception error) {
      Sui.reportOnce("profile switch", error);
    }
  }

  void deleteProfile(String name) {
    try {
      Sui.config().deleteProfile(Sui.hud(), name);
    } catch (Exception error) {
      Sui.reportOnce("profile delete", error);
    } finally {
      if (!activeProfile.equals(Sui.config().activeProfile())) resetProfileView();
      activeProfile = Sui.config().activeProfile();
      refreshProfiles();
    }
  }

  void restoreDefault() {
    try {
      Sui.config().restoreDefault(Sui.hud());
      refreshProfiles();
      resetProfileView();
    } catch (Exception error) {
      Sui.reportOnce("restore default", error);
    }
  }

  private void resetProfileView() {
    history.clear();
    pendingSnapshot = null;
    globalSettings = null;
  }

  void refreshProfiles() {
    profileNames = profiles == null ? Collections.<String>emptyList() : profiles.list();
  }

  void saveCurrent() {
    if (Sui.config() == null || Sui.hud() == null) return;
    Sui.config().save(Sui.hud());
  }

  void beginEdit(ConfigSnapshot.Row row, String text, int fx, float fy) {
    editing = row;
    editField = new GuiTextField(41, fontRendererObj, fx, (int) fy, 106, 19);
    editField.setText(text);
    editField.setFocused(true);
    if (row.kind == ConfigSnapshot.Kind.SLIDER || row.kind == ConfigSnapshot.Kind.NUMBER) editField.setSelectionPos(0);
    placeEdit(fx, fy);
  }

  void beginNativeEdit(Setting.Slider setting, int fx, float fy) {
    editing = setting;
    editField = new GuiTextField(42, fontRendererObj, fx, (int) fy, 106, 19);
    editField.setText(Float.toString(setting.get()));
    editField.setFocused(true);
    editField.setSelectionPos(0);
    placeEdit(fx, fy);
  }

  void beginNumericEdit(float value, java.util.function.DoubleConsumer setter, int fx, float fy) {
    editing = setter;
    editField = new GuiTextField(42, fontRendererObj, fx, (int) fy, 106, 19);
    editField.setText(Float.toString(value));
    editField.setFocused(true);
    editField.setSelectionPos(0);
    placeEdit(fx, fy);
  }

  void beginNativeTextEdit(Setting.Text setting, int fx, float fy) {
    editing = setting;
    editField = new GuiTextField(44, fontRendererObj, fx, (int) fy, 106, 19);
    editField.setMaxStringLength(256);
    editField.setText(setting.get());
    editField.setFocused(true);
    placeEdit(fx, fy);
  }

  void beginColorEdit(Object target, Object old, int fx, float fy) {
    editing = target;
    editOriginal = old;
    editField = new GuiTextField(43, fontRendererObj, fx, (int) fy, 106, 19);
    editField.setText(String.format("#%08X", color(old)));
    editField.setFocused(true);
    placeEdit(fx, fy);
  }

  void commitEditField() {
    try {
      if (editing instanceof Setting.Slider)
        ((Setting.Slider) editing).set((float) parseNumber(editField));
      else if (editing instanceof java.util.function.DoubleConsumer)
        ((java.util.function.DoubleConsumer) editing).accept(parseNumber(editField));
      else if (editing instanceof Setting.Text)
        ((Setting.Text) editing).set(editField.getText());
      else if (editing instanceof Setting.Color) {
        int typed = parseColor(editField.getText());
        ((Setting.Color) editing).set(typed);
        dev.sui.config.GlobalOptions.pushRecentColor(typed);
      }
      else if (editing instanceof ConfigSnapshot.Row) {
        ConfigSnapshot.Row row = (ConfigSnapshot.Row) editing;
        Object old = editOriginal == null ? row.get() : editOriginal;
        if (row.kind == ConfigSnapshot.Kind.SLIDER || row.kind == ConfigSnapshot.Kind.NUMBER) {
          double value = parseNumber(editField);
          if (row.kind == ConfigSnapshot.Kind.SLIDER) value = Math.max(row.min, Math.min(row.max, value));
          row.set(typed(value, old));
        }
        else if (row.kind == ConfigSnapshot.Kind.COLOR) {
          int argb = parseColor(editField.getText());
          row.set(old instanceof Color ? new Color(argb, true) : argb);
        } else row.set(editField.getText());
      }
      if (editing instanceof Setting<?>) afterChange((Setting<?>) editing);
      saveCurrent();
    } finally {
      editField = null;
      editing = null;
      editOriginal = null;
    }
  }

  private static double parseNumber(GuiTextField field) {
    double value = Double.parseDouble(field.getText().trim());
    if (!Double.isFinite(value) || Math.abs(value) > Float.MAX_VALUE) throw new NumberFormatException();
    return value;
  }

  /**
   * When the hub or the HUD editor began to fade out into the game, or 0.
   */
  long exitAt;

  /**
   * Returns how much of the controls of the hub and the HUD editor shows.
   */
  float controls(long since) {
    float leave = exitAt == 0 ? 0 : Math.min(1, (UiClock.nanos() - exitAt) / 1.0e9F / SapphireSheet.CLOSE);
    return shadeEntry(since) * (1 - leave);
  }

  /**
   * Closes the menu, fading into the screen it came from or into the game.
   */
  void close() {
    if (parent != null || mc.theWorld == null) shut();
    else if (view == View.HUB || view == View.HUD) {
      if (exitAt == 0) exitAt = UiClock.nanos();
    } else sheet.closeThen(this::shut);
  }

  private void shut() {
    dev.sui.config.PerfOptions.flush();
    saveCurrent();
    mc.displayGuiScreen(parent);
    // a key pressed while the menu faded out was typed into it, so the game would not know that it is held
    if (mc.currentScreen != null || !mc.inGameHasFocus) return;
    net.minecraft.client.settings.GameSettings keys = mc.gameSettings;
    for (net.minecraft.client.settings.KeyBinding key : new net.minecraft.client.settings.KeyBinding[] {
        keys.keyBindForward, keys.keyBindBack, keys.keyBindLeft, keys.keyBindRight, keys.keyBindJump}) {
      int code = key.getKeyCode();
      if (code > 0 && code < 256) net.minecraft.client.settings.KeyBinding.setKeyBindState(code, Keyboard.isKeyDown(code));
    }
  }

  void fallback(String area, Throwable error) {
    Sui.reportOnce("module menu " + area, error);
    mc.displayGuiScreen(parent);
  }

  @Override
  public boolean doesGuiPauseGame() {
    return false;
  }

  int settingsHeight() {
    if (selected == null) return visibleCards.size() * 20 + 30;
    if (selected.nativeModule != null) {
      AbstractHudModule m = selected.nativeModule;
      int rows = m.basicSettings().size() + (showAdvanced ? m.advancedSettings().size() + 1 : 0);
      boolean adv = m.hasHud() && showAdvanced;
      return 100 - (m.hasHud() ? 0 : 46) + (int) (rowsHeight(m.basicSettings()) + (adv ? rowsHeight(m.advancedSettings()) + 23 : 0)) + 23;
    }
    int h = 30;
    if (selected.bridgeMod == null) return h + 18;
    for (ConfigSnapshot.Section s : selected.bridgeMod.sections) {
      h += 16;
      if (!openSections.contains(s.name)) continue;
      h += rowsOf(s).size() * 23;
      if (supportedRows(s).size() > ROW_LIMIT + 1) h += 24;
    }
    return h;
  }

  void drawScrollbar(int max, float value, int y, int h) {
    if (max <= 0) return;
    float thumb = Math.max(18, h * h / (float) (h + max)), top = y + (h - thumb) * (value / max);
    Draw.rounded(
        layout.panelX + layout.panelWidth - 5,
        y + 3,
        layout.panelX + layout.panelWidth - 3,
        y + h - 3,
        1,
        0x40342D3B);
    Draw.rounded(
        layout.panelX + layout.panelWidth - 6,
        top,
        layout.panelX + layout.panelWidth - 2,
        top + thumb,
        2,
        RED);
  }

  static boolean hit(int mx, int my, int x, float y, int w, int h) {
    return Draw.inside(mx, my, x, y, w, h);
  }

  static float clamp(float v, float min, float max) {
    return Math.max(min, Math.min(max, v));
  }

  static double sliderValue(int mx, float x, float w, double min, double max) {
    return min + Math.max(0, Math.min(1, (mx - x) / w)) * (max - min);
  }

  static String format(double v) {
    return Math.abs(v - Math.rint(v)) < .0001
        ? String.valueOf((int) v)
        : String.format(Locale.ROOT, "%.2f", v);
  }

  static double number(Object v) {
    return v instanceof Number ? ((Number) v).doubleValue() : 0;
  }

  static int color(Object v) {
    return v instanceof Color
        ? ((Color) v).getRGB()
        : v instanceof Number ? ((Number) v).intValue() : 0xFFFFFFFF;
  }

  static int hue(int old, float position) {
    int alpha = old >>> 24;
    return alpha << 24 | (Color.HSBtoRGB(clamp(position, 0, 1), .78f, 1f) & 0xFFFFFF);
  }

  static Object typed(double value, Object old) {
    if (old instanceof Integer) return (int) Math.round(value);
    if (old instanceof Float) return (float) value;
    if (old instanceof Long) return Math.round(value);
    return value;
  }

  static String valueText(Object v) {
    return v == null ? "None" : String.valueOf(v);
  }

  static int parseColor(String text) {
    String clean = text.trim().replace("#", "");
    if (clean.length() == 6) clean = "FF" + clean;
    if (clean.length() != 8) throw new IllegalArgumentException("Use #RRGGBB or #AARRGGBB");
    return (int) Long.parseLong(clean, 16);
  }

  static String keyName(Object value) {
    try {
      if (value instanceof Number) {
        int key = ((Number) value).intValue();
        if (key >= -100 && key <= -98) return key == -100 ? "Left click" : key == -99 ? "Right click" : "Middle click";
        // the game's own names for other mouse buttons and the character keys without a code of their own (+ 256)
        return key == 0 ? "None" : net.minecraft.client.settings.GameSettings.getKeyDisplayString(key);
      }
      Method getter = value.getClass().getMethod("getKeyCodes");
      int[] keys = (int[]) getter.invoke(value);
      return keys.length == 0 ? "None" : Keyboard.getKeyName(keys[0]);
    } catch (Throwable ignored) {
      return valueText(value);
    }
  }

  static void setKey(ConfigSnapshot.Row row, Object old, int key) throws Exception {
    if (old instanceof Number) {
      row.set(typed(key, old));
      return;
    }
    try {
      Method setter = old.getClass().getMethod("setKeyCodes", int[].class);
      setter.invoke(old, (Object) (key == 0 ? new int[0] : new int[] {key}));
      row.set(old);
      return;
    } catch (NoSuchMethodException ignored) {
    }
    int[] mouse = (int[]) old.getClass().getMethod("getMouseBtns").invoke(old);
    byte mods = ((Number) old.getClass().getMethod("getMods").invoke(old)).byteValue();
    long duration = ((Number) old.getClass().getMethod("getDurationNanos").invoke(old)).longValue();
    for (Constructor<?> constructor : old.getClass().getConstructors()) {
      Class<?>[] p = constructor.getParameterTypes();
      if (p.length == 5 && p[0] == int[].class && p[1] == int[].class) {
        row.set(
            constructor.newInstance(
                key == 0 ? new int[0] : new int[] {key}, mouse, mods, duration, null));
        return;
      }
    }
  }

  static void cycle(ConfigSnapshot.Row row, Object old) {
    if (row.options.isEmpty()) return;
    int i = old instanceof Number ? ((Number) old).intValue() : row.options.indexOf(valueText(old));
    i = (i + 1) % row.options.size();
    row.set(old instanceof Number ? typed(i, old) : row.options.get(i));
  }

  static String ellipsize(String text, int width) {
    if (text == null) return "";
    if (Fonts.regular().getStringWidth(text) <= width) return text;
    String out = text;
    while (out.length() > 1 && Fonts.regular().getStringWidth(out + "...") > width)
      out = out.substring(0, out.length() - 1);
    return out + "...";
  }

  /**
   * The mod menu panel: cards, a module's page, settings and profiles.
   */
  final SapphireSheet sheet = new SapphireSheet(this);

  /**
   * Handles the panel's close button, which returns to the hub when the menu came from it.
   */
  void closeSheet() {
    if (!hubMode) {
      close();
      return;
    }
    selected = null;
    returnToHud = false;
    view = View.HUB;
  }

  /**
   * Returns from a module's page to where it was opened from.
   */
  void leaveModule() {
    fromCards = false;
    if (returnToHud) {
      // opened with a widget's cog
      returnToHud = false;
      selected = null;
      view = hudReturnView;
      return;
    }
    selected = null;
    view = View.CARDS;
  }

  void openModule(Card card) {
    selected = card;
    resetPage(card);
    fromCards = true;
    view = View.SETTINGS;
  }

  /**
   * Opens the Cosmetics page.
   *
   * <p>Esc and the close button return to where it was opened from.
   */
  void openCosmetics() {
    if (view != View.COSMETICS) cosmeticsReturn = view == View.HUB ? View.HUB : View.CARDS;
    selected = null;
    view = View.COSMETICS;
    Sui.hud().editorOpen(false);
  }

  View cosmeticsReturn = View.CARDS;

  /**
   * Creates a menu with only the Wardrobe, where Esc returns to {@code parent}.
   */
  static ModuleMenu wardrobe(GuiScreen parent) {
    ModuleMenu menu = new ModuleMenu(parent, true);
    menu.view = View.COSMETICS;
    menu.cosmeticsReturn = View.HUB;
    return menu;
  }

  /**
   * Creates a text field that the sheet draws itself, where the vanilla field only handles the typing.
   */
  GuiTextField textField(int maxLength) {
    GuiTextField field = new GuiTextField(51, fontRendererObj, 0, 0, 200, 12);
    field.setEnableBackgroundDrawing(false);
    field.setMaxStringLength(maxLength);
    return field;
  }

  void openHudEditor() {
    selected = null;
    returnToHud = false;
    view = View.HUD;
    Sui.hud().editorOpen(true);
  }

  /**
   * Opens the HUD editor with this module's widget selected.
   */
  void editInHud(AbstractHudModule module) {
    for (HudElement element : Sui.hud().editorElements()) if (element.module() == module) hudSelected = element;
    openHudEditor();
  }

  static final class Card implements ModuleSearch.Entry {
    final String name, category, search, initials;
    final AbstractHudModule nativeModule;
    final ConfigSnapshot.Mod bridgeMod;
    private final List<String> texts = new ArrayList<>();
    private String translated = "";
    private int generation = -1;

    Card(AbstractHudModule module, String category) {
      nativeModule = module;
      bridgeMod = null;
      name = module.name();
      this.category = category;
      for (Setting<?> setting : module.settings()) add(setting.name(), setting.tooltip());
      add(module.searchWords());
      search = name + ' ' + String.join(" ", texts);
      initials = initials(name);
    }

    Card(ConfigSnapshot.Mod mod) {
      nativeModule = null;
      bridgeMod = mod;
      name = mod.name;
      category = "Mods";
      add(mod.category);
      for (ConfigSnapshot.Section section : mod.sections) {
        add(section.name);
        for (ConfigSnapshot.Row row : section.rows) add(row.label, row.tooltip);
      }
      search = name + ' ' + String.join(" ", texts);
      initials = initials(name);
    }

    private void add(String... more) {
      for (String text : more) if (text != null && !text.isEmpty()) texts.add(text);
    }

    /**
     * Returns the names and explanations of the settings in the game's language, for the search.
     */
    String translated() {
      if (generation != T.generation()) {
        generation = T.generation();
        StringBuilder s = new StringBuilder();
        // "Creatures - Box edges" has a word for each half
        for (String text : texts) for (String part : text.split(" - ")) s.append(T.t(part)).append(' ');
        for (String text : texts) s.append(T.t(text)).append(' ');
        translated = T.fold(s.toString());
      }
      return translated;
    }

    public String searchText() {
      return search;
    }

    public String category() {
      return category;
    }

    public String name() {
      return name;
    }

    boolean toggleable() {
      return nativeModule != null;
    }

    void toggle() {
      try {
        if (nativeModule != null) nativeModule.enabled(!nativeModule.userEnabled());
      } catch (Throwable error) {
        Sui.reportOnce("HUD toggle: " + name, error);
      }
    }

    /**
     * Whether the server has switched this mod off.
     *
     * <p>The card still shows the player's own switch.
     */
    boolean serverBlocked() {
      return nativeModule != null && nativeModule.serverBlocked();
    }

    boolean enabled() {
      if (nativeModule != null) return nativeModule.userEnabled();
      for (ConfigSnapshot.Section s : bridgeMod.sections)
        for (ConfigSnapshot.Row r : s.rows)
          if (r.kind == ConfigSnapshot.Kind.TOGGLE
              && (r.id.toLowerCase(Locale.ROOT).contains("enable")
                  || r.label.toLowerCase(Locale.ROOT).contains("enable")))
            return Boolean.TRUE.equals(r.get());
      return false;
    }

    private static String initials(String name) {
      StringBuilder out = new StringBuilder();
      for (String word : name.split("\\s+"))
        if (!word.isEmpty() && out.length() < 2) out.append(Character.toUpperCase(word.charAt(0)));
      return out.length() == 0 ? "?" : out.toString();
    }
  }
}
