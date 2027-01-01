package dev.sui.hud.module;

import dev.sapphire.replay.HudValues;
import dev.sapphire.text.T;
import dev.sui.hud.Anchor;
import dev.sui.hud.Setting;
import dev.sui.input.TapToggle;
import dev.sui.input.InputRules;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.player.EntityPlayer;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/**
 * Toggles sprinting and sneaking, with one label on screen.
 * <ul>
 * <li>Sprint "Toggle": a tap of the sprint key starts or stops sprinting, and a longer press is a normal held sprint.
 * "Always sprint" sprints whenever the player moves forward. Both hold the sprint key and leave it to the game's
 * movement update when to sprint.</li>
 * <li>Toggle sneak: a tap of the sneak key starts or stops sneaking, and holding it sneaks while it is held. A toggled
 * sneak rests while flying and while a screen other than chat is open. "Sneak in containers" keeps it through screens,
 * but never on Hypixel. The sneak itself is applied in {@code MovementInputMixin}.</li>
 * <li>Taps while flying do nothing, as the sneak key flies down there.</li>
 * <li>Fly boost: flying in Creative and Spectator is faster while the sprint key is held.</li>
 * <li>The status text has one editable line per state, and an empty line shows nothing. The Brackets option of other
 * text modules does not apply.</li>
 * </ul>
 */
public final class ToggleSprintModule extends LabelModule {
  public static final String TOGGLE = "Toggle", ALWAYS = "Always", OFF = "Off";

  /**
   * The longest press in milliseconds that is a tap, for the sprint and the sneak key.
   */
  public static final long SPRINT_TAP_MILLIS = 400L, SNEAK_TAP_MILLIS = 200L;

  /**
   * The placeholder in the flying lines that becomes " (4.00x boost)" while boosting.
   */
  private static final String BOOST = "{boost}";
  private static final double BOOST_LIFT = 0.15;
  private static volatile ToggleSprintModule instance;

  private final Setting.Toggle alwaysSprint = grouped("Sprint", add(new Setting.Toggle("Always sprint", false,
      "Sprint whenever you move forward. No key can turn it off")));
  private final Setting.Choice sprintMode = grouped("Sprint", add(Setting.tip(
      new Setting.Choice("Sprint", TOGGLE, TOGGLE, OFF),
      "Toggle: tap the sprint key to keep sprinting. Off: vanilla sprinting. Always sprint above overrides both")));
  private final Setting.Toggle doubleTap = grouped("Sprint", add(new Setting.Toggle("Double-tap forward", true,
      "Start sprinting when you press forward twice")));
  private final Setting.Toggle toggleSneak = grouped("Sneak", add(new Setting.Toggle(
      "Toggle sneak", false, "Tap the sneak key to keep sneaking, tap again to stop. Holding it sneaks as usual")));
  private final Setting.Toggle inContainers = grouped("Sneak", add(new Setting.Toggle(
      "Sneak in containers", false, "Keep a toggled sneak while a chest, the inventory or another screen is open")));
  private final Setting.Toggle flyBoost = grouped("Flying", add(new Setting.Toggle(
      "Fly boost", true, "Fly faster in Creative and Spectator while the sprint key is held")));
  private final Setting.Slider flyBoostAmount = grouped("Flying", add(new Setting.Slider(
      "Fly boost amount", 4, 2, 8, 1, "How many times faster the boost flies")));
  private final Setting.Toggle showLabel = grouped("Display", add(new Setting.Toggle(
      "Show label", true, "Show the status text, like [Sprinting (Toggled)] (off: still works, nothing is drawn)")));
  private final Setting.Text sprintToggledText = line("Sprinting (toggled)", "[Sprinting (Toggled)]", "Shown while toggle sprint is on");
  private final Setting.Text sprintAlwaysText = line("Sprinting (always)", "[Sprinting (Always)]", "Shown while sprinting with Sprint set to Always");
  private final Setting.Text sprintHeldText = line("Sprinting (held)", "[Sprinting (Key Held)]", "Shown while you hold the sprint key");
  private final Setting.Text sprintVanillaText = line("Sprinting (vanilla)", "[Sprinting (Vanilla)]", "Shown while sprinting by double-tapping forward");
  private final Setting.Text sneakToggledText = line("Sneaking (toggled)", "[Sneaking (Toggled)]", "Shown while toggle sneak is on");
  private final Setting.Text sneakHeldText = line("Sneaking (held)", "[Sneaking (Key Held)]", "Shown while you hold the sneak key");
  private final Setting.Text sneakContainerText = line("Sneaking (container)", "[Sneaking (Container)]", "Shown while a toggled sneak is kept in an open screen");
  private final Setting.Text flyingText = line("Flying", "[Flying{boost}]", "Shown while flying. {boost} is the fly boost, like (4.00x boost)");
  private final Setting.Text descendingText = line("Descending", "[Descending]", "Shown while flying down with the sneak key. {boost} works here too");
  private final Setting.Text ridingText = line("Riding", "[Riding]", "Shown while riding a horse, boat or minecart");
  private final Setting.Text dismountingText = line("Dismounting", "[Dismounting]", "Shown while pressing the sneak key to get off");

  /**
   * The status lines.
   *
   * <p>Recordings know them by their index, so new ones must go at the end.
   */
  private final List<Setting.Text> lines = Arrays.asList(sprintToggledText, sprintAlwaysText, sprintHeldText, sprintVanillaText,
      sneakToggledText, sneakHeldText, sneakContainerText, flyingText, descendingText, ridingText, dismountingText);

  /**
   * The line for this tick, or null.
   */
  private Setting.Text line;
  private boolean boosting;

  private final TapToggle sprintTap = new TapToggle(SPRINT_TAP_MILLIS), sneakTap = new TapToggle(SNEAK_TAP_MILLIS);

  /**
   * Whether the toggled sneak applies this tick.
   */
  private boolean sneaking;
  private boolean sprintCharacter, sneakCharacter;

  /**
   * Whether there is nothing to show this tick, which hides the label outside the HUD editor.
   */
  private boolean idle = true;
  private final FlyBoost boostSpeed = new FlyBoost();

  /**
   * The last line that contained {boost}, the boost it was filled with and the result.
   */
  private String boostRaw, boostFill, boostResolved;
  private String boostText = "";
  private int boostTextFor, boostLanguage = -1;

  public ToggleSprintModule() {
    super("Toggle sprint", false, Anchor.BOTTOM_CENTER, 0, -50, "[Sprinting (Toggled)]", false);
    background.makeDefault(false);
    instance = this;
  }

  @Override protected boolean offInReplay() { return true; }
  @Override protected int recordedAs() { return HudValues.SPRINT; }

  /**
   * Records which line is shown rather than its text, so that a replay uses the player's current wording.
   *
   * <p>0 is none, otherwise it is twice the line, plus 1 with the boost.
   */
  @Override protected void record(boolean shown) {
    if (shown && showLabel.get()) HudValues.show(HudValues.SPRINT, line == null ? 0 : (lines.indexOf(line) + 1) * 2 + (boosting ? 1 : 0));
    else HudValues.show(HudValues.SPRINT, null);
  }

  @Override protected void showRecorded(String value) {
    int then = Integer.parseInt(value);
    show(then < 2 ? null : lines.get(then / 2 - 1), (then & 1) != 0);
  }

  @Override protected void replayJumped() { idle = true; }

  /**
   * Returns the sprint mode in effect, which is Always while "Always sprint" is on.
   *
   * <p>A server rule can set it as well.
   */
  public String mode() {
    String chosen = sprintMode.get();
    return ALWAYS.equals(chosen) || alwaysSprint.get() ? ALWAYS : chosen;
  }

  private Setting.Text line(String name, String text, String tip) {
    return grouped("Status text", adv(new Setting.Text(name, text, tip + ". Empty: nothing is shown")));
  }

  /**
   * Whether the toggled sneak keeps the player sneaking, whatever the sneak key does.
   */
  public static boolean sneakHeld() {
    ToggleSprintModule m = instance;
    return m != null && m.enabled() && m.sneaking;
  }

  public static boolean sprintHeld() {
    ToggleSprintModule module = instance;
    if (module == null || !module.enabled() || module.mc.thePlayer == null) return false;
    String mode = module.mode();
    return InputRules.sprintHeld(TOGGLE.equals(mode) && module.sprintTap.toggled(),
        ALWAYS.equals(mode), module.mc.currentScreen != null);
  }

  public static boolean allowsDoubleTap() {
    ToggleSprintModule module = instance;
    return module == null || !module.enabled() || module.doubleTap.get();
  }

  /**
   * Reads the sprint and sneak keys.
   *
   * <p>Runs every frame and every tick, so that a tap shorter than a tick is seen.
   */
  public void frame() {
    EntityPlayer player = mc.thePlayer;
    if (mc.gameSettings == null) return;
    long now = System.currentTimeMillis();
    boolean world = player != null && mc.currentScreen == null;
    boolean walking = player != null && !player.capabilities.isFlying;
    if (TOGGLE.equals(mode())) sprintTap.sample(now, SprintKey.physicallyDown(mc), world, walking);
    else sprintTap.clear();
    if (toggleSneak.get()) sneakTap.sample(now, sneakKeyDown(), world, walking);
    else sneakTap.clear();
  }

  private boolean sneakKeyDown() {
    KeyBinding bind = mc.gameSettings.keyBindSneak;
    int code = bind.getKeyCode();
    try {
      return code < 0 ? Mouse.isButtonDown(code + 100) : code > 0 && code < 256 && Keyboard.isKeyDown(code);
    } catch (Throwable notReady) {
      return false;
    }
  }

  /**
   * Handles a key that only has a character, which has a press in the game's queue but no reliable release.
   */
  public void characterPress(int code) {
    if (!enabled() || mc.currentScreen != null || mc.thePlayer == null) return;
    boolean sprint = code == mc.gameSettings.keyBindSprint.getKeyCode();
    boolean sneak = code == mc.gameSettings.keyBindSneak.getKeyCode();
    sprintCharacter |= sprint;
    sneakCharacter |= sneak;
    if (mc.thePlayer.capabilities.isFlying) return;
    if (sprint && TOGGLE.equals(mode())) tap(sprintTap);
    if (sneak && toggleSneak.get()) tap(sneakTap);
  }

  private static void tap(TapToggle key) {
    long now = System.currentTimeMillis();
    key.sample(now, true, true, true);
    key.sample(now, false, true, true);
  }

  @Override
  public void tick() {
    EntityPlayer player = mc.thePlayer;
    String mode = mode();
    frame();
    boolean world = mc.currentScreen == null;
    boolean flying = player != null && player.capabilities.isFlying;

    // while toggled (or always) the sprint key is held for the player and the game sprints as in vanilla
    // with a screen open the key rests, like every key does
    boolean key = sprintCharacter || SprintKey.physicallyDown(mc);
    sprintCharacter = false;
    boolean sprintToggled = sprintTap.toggled();

    // the toggled sneak rests while flying, where the key flies down, and in screens that do not keep it
    boolean screenKept = !world && !(mc.currentScreen instanceof GuiChat);
    sneaking = player != null && InputRules.sneakApplies(sneakTap.toggled(), flying, !world,
        mc.currentScreen instanceof GuiChat, inContainers.get(), !world && onHypixel());

    boolean sneakDown = (sneakCharacter || sneakKeyDown()) && world;
    sneakCharacter = false;
    boolean boost = flyBoost(player, flying, key && world);

    // the status text, which never changes how sprint or sneak behave
    boolean sprinting = player != null && player.isSprinting();
    Setting.Text line;
    if (player != null && player.isRiding()) line = sneakDown || sneaking ? dismountingText : ridingText;
    else if (flying) line = sneakDown ? descendingText : flyingText;
    else if (sneaking && screenKept) line = sneakContainerText;
    else if (sneaking) line = sneakToggledText;
    else if (player != null && player.isSneaking()) line = sneakHeldText;
    else if (ALWAYS.equals(mode)) line = sprinting ? sprintAlwaysText : null;
    else if (sprintToggled) line = sprintToggledText;
    else if (sprinting && key) line = sprintHeldText;
    else if (sprinting) line = sprintVanillaText;
    else line = null;
    show(line, boost);
  }

  private void show(Setting.Text line, boolean boost) {
    this.line = line;
    boosting = boost;
    String text = line == null ? "" : resolve(T.t(line.get()), boost);
    idle = text.isEmpty();
    if (!idle) label(text);
    if (!showLabel.get()) size(0, 0);
    else if (contentWidth() <= 0) resize();
  }

  @Override
  protected void restyled() {
    if (showLabel.get()) resize();
  }

  /**
   * Multiplies the fly speed while flying in Creative or Spectator with the sprint key held, also when going up or
   * down.
   *
   * <p>The player's own fly speed is restored when it ends.
   *
   * @return Whether the boost is on.
   */
  private boolean flyBoost(EntityPlayer player, boolean flying, boolean sprintKey) {
    boolean on = flyBoost.get() && flying && sprintKey && (player.capabilities.isCreativeMode || player.isSpectator());
    if (on) {
      int amount = Math.round(flyBoostAmount.get());
      boostSpeed.apply(player.capabilities, amount);
      if (mc.thePlayer.movementInput != null) {
        if (mc.thePlayer.movementInput.sneak) player.motionY -= BOOST_LIFT * amount;
        if (mc.thePlayer.movementInput.jump) player.motionY += BOOST_LIFT * amount;
      }
    } else {
      boostSpeed.release();
    }
    return on;
  }

  /**
   * Whether the current server is Hypixel, which does not allow sneaking with a screen open.
   */
  private boolean onHypixel() {
    ServerData server = mc.getCurrentServerData();
    if (server == null || server.serverIP == null) return false;
    String host = server.serverIP.trim().toLowerCase(Locale.ROOT);
    int colon = host.lastIndexOf(':');
    if (colon > 0 && host.indexOf(':') == colon) host = host.substring(0, colon);
    while (host.endsWith(".")) host = host.substring(0, host.length() - 1);
    return host.equals("hypixel.net") || host.endsWith(".hypixel.net");
  }

  /**
   * Returns the line with {boost} filled in.
   */
  private String resolve(String raw, boolean boost) {
    if (raw.indexOf(BOOST) < 0) return raw;
    String fill = boost ? boostText() : "";
    if (!raw.equals(boostRaw) || !fill.equals(boostFill)) {
      boostRaw = raw;
      boostFill = fill;
      boostResolved = raw.replace(BOOST, fill);
    }
    return boostResolved;
  }

  /**
   * Returns " (4.00x boost)" for the current amount, built once per amount.
   */
  private String boostText() {
    int amount = Math.round(flyBoostAmount.get());
    if (amount != boostTextFor || boostLanguage != T.generation()) {
      boostTextFor = amount;
      boostLanguage = T.generation();
      boostText = " " + T.f("(%sx boost)", T.number(amount + ".00"));
    }
    return boostText;
  }

  @Override
  public void enabled(boolean on) {
    super.enabled(on);
    if (!on) releaseInputs();
  }

  /**
   * Releases the held keys.
   *
   * <p>A server restriction can stop ticks without changing the saved switch.
   */
  public void releaseInputs() {
    sprintCharacter = sneakCharacter = false;
    sprintTap.clear();
    sneakTap.clear();
    sneaking = false;
    idle = true;
    boostSpeed.release();
  }

  /**
   * Whether there is no line, in which case there is no box either.
   */
  @Override protected boolean nothingToShow() { return idle; }

  @Override
  protected void draw(float partialTicks, boolean editor) {
    if (showLabel.get() && (editor || !idle)) super.draw(partialTicks, editor);
  }
}
