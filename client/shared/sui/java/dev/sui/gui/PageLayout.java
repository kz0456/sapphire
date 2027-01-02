package dev.sui.gui;

import dev.sapphire.text.T;
import dev.sui.extra.Choices;
import dev.sui.hud.AbstractHudModule;
import dev.sui.hud.Setting;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Where each setting is placed on the page of a mod, for both game versions.
 * <ol>
 * <li>Every page has Enabled, Scale (for HUD boxes), the mod's own rows, text color, background, named folds and
 * Advanced.
 * <li>About 11 rows are in view, which are the main mode, the switches to show and hide things, and the main size and
 * color. Timings, limits, padding and extra colors are folded.
 * <li>Three or more switches for the parts of one box share a row of buttons.
 * <li>A named fold is one clear topic of at least four rows. A page has three at most, and none inside another. Only a
 * set that repeats, such as one fold per kind of entity, may be longer. What is left goes in Advanced.
 * <li>A page without a HUD box and with 15 rows or fewer has no folds and no entry here.
 * <li>One or two rows that need another are dimmed until it is on. A larger block is hidden.
 * </ol>
 * A setting without an entry goes in Advanced on a page listed here. On other pages, it stays where its module placed
 * it.
 */
public final class PageLayout {
  public static final class Fold {
    public final String name;
    public final List<Setting<?>> rows = new ArrayList<>();

    Fold(String name) { this.name = name; }
  }

  /**
   * The switches for the parts of a box, as one row of buttons.
   */
  public static final class Chips extends Choices {
    public final List<Setting.Toggle> switches = new ArrayList<>();
    private final List<String> labels = new ArrayList<>();

    Chips(int count) { super("Show", count); }

    @Override public int count() { return switches.size(); }
    @Override public String label(int i) { return T.t(labels.get(i)); }
    @Override public boolean on(int i) { return switches.get(i).get(); }
    @Override public void press(int i) { switches.get(i).set(!on(i)); }

    /**
     * Returns the name on the button of a setting, or null if it has none.
     */
    public String label(Setting<?> setting) {
      int i = switches.indexOf(setting);
      return i < 0 ? null : label(i);
    }
  }

  /**
   * The rows of one page. A flat page keeps its group headings in view.
   */
  public static final class Page {
    public final List<Setting<?>> view = new ArrayList<>(), advanced = new ArrayList<>();
    public final List<Fold> folds = new ArrayList<>();
    public boolean flat, boxInAdvanced;

    /**
     * The rows in view that share a row of buttons, or null for none.
     */
    public Chips chips;
  }

  /**
   * A condition a row waits for.
   */
  public static final class Need {
    private final Setting<?> setting;
    private final String value;
    private final boolean not;

    /**
     * Whether the row is hidden until the condition is met, instead of dimmed.
     */
    public final boolean hides;

    Need(Setting<?> setting, String value, boolean not, boolean hides) {
      this.setting = setting; this.value = value; this.not = not; this.hides = hides;
    }

    public boolean met() {
      Object now = setting.get();
      return not != (value == null ? Boolean.TRUE.equals(now) : value.equals(now));
    }

    /**
     * Returns "Turn on X first", with the parent's name as shown on the page.
     */
    public String hint(java.util.function.Function<Setting<?>, String> label) {
      String shownParent = label.apply(setting);
      shownParent = T.t(shownParent);
      if (value == null) return T.f(not ? "Turn off %s first" : "Turn on %s first", shownParent);
      return not ? T.f("Set %s first", shownParent) : T.f("Only for %s: %s", shownParent, T.t(value));
    }
  }

  private static final class Rule {
    final String row, parent;
    final boolean hides;

    Rule(String row, String parent, boolean hides) { this.row = row; this.parent = parent; this.hides = hides; }
  }

  private static final class Spec {
    String[] view, chips = {};
    final List<String[]> folds = new ArrayList<>();
    final List<Rule> rules = new ArrayList<>();
    boolean repeats, boxInAdvanced;

    /**
     * Set the mod's own rows in view, in order.
     */
    Spec view(String... names) { view = names; return this; }

    /**
     * Put switches in view that share a row of buttons.
     *
     * @param names The name of each switch and the one on its button, as "Show icons=Icons".
     */
    Spec chips(String... names) { chips = names; return this; }

    /**
     * Add a fold.
     *
     * @param rows The names of its rows. "?" marks one that may be missing, "{Group}" is the rest of a group and
     *     "{Group*}" is all groups starting with that name.
     */
    Spec fold(String name, String... rows) {
      String[] all = new String[rows.length + 1];
      all[0] = name;
      System.arraycopy(rows, 0, all, 1, rows.length);
      folds.add(all);
      return this;
    }

    /**
     * Dim rows until a condition is met.
     *
     * @param parent The setting which has to be on. "!X" means it has to be off. "X=v" and "X!=v" mean that it must
     *     have, or not have, a value.
     */
    Spec dims(String parent, String... rows) { for (String row : rows) rules.add(new Rule(row, parent, false)); return this; }
    Spec hides(String parent, String... rows) { for (String row : rows) rules.add(new Rule(row, parent, true)); return this; }

    /**
     * Move the text and background of the HUD box to Advanced, as the box is a side matter here.
     */
    Spec boxInAdvanced() { boxInAdvanced = true; return this; }
  }

  private static final List<String> BOX = Arrays.asList("Text color", "Chroma text", "Background", "Background color");
  private static final List<String> LAST_GROUPS = Arrays.asList("Text", "Background", "Border");
  private static final Map<String, Spec> SPECS = new HashMap<>();
  private static final Spec EVERY = new Spec()
      .dims("Background", "Background color").dims("Border", "Border color", "Chroma border").dims("Hide when!=Off", "Hide value")
      .hides("Color by value", "Below", "Below color", "At or above", "At or above color");

  private static Spec page(String module) {
    Spec spec = new Spec();
    SPECS.put(module, spec);
    return spec;
  }

  static {
    page("Media player").dims("Song buttons", "Volume");
    page("Toggle sprint").view("Sprint", "Always sprint", "Toggle sneak", "Fly boost", "Fly boost amount", "Show label")
        .fold("Status text", "{Status text}").dims("Fly boost", "Fly boost amount").dims("!Always sprint", "Sprint")
        .dims("Toggle sneak", "Sneak in containers");
    page("Zoom").view("Key mode", "Magnification", "Smooth aim while zoomed", "Slow aim when magnified (%)", "Mouse wheel refines zoom",
        "Magnify held item", "Steady head-bob")
        .fold("Animation", "Ease-in time", "Ease-out time", "Ease-in curve", "Ease-out curve")
        .fold("Wheel steps", "{Wheel steps}").fold("Cinematic zoom", "{Cinematic zoom}");
    page("Keystrokes").chips("Show movement keys=Movement", "Show mouse buttons=Mouse", "Show space bar=Space").view("Left click CPS", "Right click CPS", "Pressed color")
        .dims("Show movement keys", "Movement arrows").dims("Show space bar", "Space bar thickness");
    page("Potion status").chips("Show icons=Icons", "Show effect names=Names", "Show effect levels=Levels", "Show effect durations=Times")
        .view("Color by effect", "Show effects in inventory")
        .fold("Time", "Blink when ending", "Blink icons", "Blink at", "Time color", "Compact durations").fold("Effects to hide", "{Hidden effects}").dims("Blink when ending", "Blink icons", "Blink at")
        .dims("!Color by effect", "Text color");
    page("Armour status").view("Layout", "Durability", "Held item", "Color by durability", "Vanilla mode")
        .fold("Durability details", "{Durability options}", "{Durability colors}").fold("Break alert", "{Break alert}")
        .fold("Hotbar style options", "{Vanilla mode}").hides("Vanilla mode", "{Vanilla mode}")
        .hides("Color by durability", "Critical durability color", "Low durability color", "Medium-low durability color",
            "Medium durability color", "High durability color");
    Spec crosshair = page("Crosshair").view("Default - shape", "Default - colour", "Default - reach", "Default - line width",
        "Default - middle gap", "Default - border", "Default - border colour", "Default - invert background", "Default - invert tint")
        .fold("Ally", "{Ally}").fold("Foe", "{Foe}").fold("Game's crosshair", "{Plain crosshair}")
        .hides("Ally - on", "{Ally}").hides("Foe - on", "{Foe}").hides("Restyle the plain crosshair", "{Plain crosshair}")
        .dims("Plain - invert background", "Plain - invert tint").dims("!Plain - invert background", "Plain - colour")
        .dims("Plain - own size", "Plain - size");
    for (String target : new String[] {"Default - ", "Ally - ", "Foe - "})
      crosshair.dims(target + "border", target + "border width", target + "border colour").dims(target + "invert background", target + "invert tint")
          .dims(target + "low health tint", target + "low health at", target + "low health colour")
          .dims(target + "bow spread", target + "bow spread style", target + "spread distance").dims(target + "own size", target + "size");
    page("Waypoints").view("Compact waypoints", "Show names", "Show distance", "Text size", "Show beams", "Maximum render distance",
        "Create a waypoint on death", "Show server waypoints").fold("Label", "{Label}").fold("New waypoints", "{Creation}")
        .dims("Label background", "Label background opacity").dims("Marker diamond", "Marker size").dims("Show beams", "Beam opacity", "Beam width")
        .dims("Limit death waypoints", "Death waypoints to keep");
    page("Ping").view("Color by ping", "Icon", "Spike warning").fold("Number color", "{Number color}").fold("Spike options", "{Spikes}")
        .fold("Icon options", "{Icon}").dims("Ping mode=Average", "Average of").dims("Icon", "{Icon}").dims("Spike warning", "{Spikes}");
    page("Nametags").view("Hide all nametags", "Show my own name", "Size", "Draw range", "Shadow under letters", "Box behind name", "Box colour",
        "Blocked by walls").fold("Name box", "{Label box}").fold("?Server tags", "{Server tags (Apollo)*}")
        .dims("Box behind name", "{Label box}").dims("Round box corners", "Corner roundness");
    page("Clips").boxInAdvanced().view("Your clips and recordings", "Clips folder", "Save clip key", "Record key", "Clip length", "Highlights", "Record microphone")
        .fold("Highlight options", "{Highlights}").fold("Recording", "{Recording}").fold("More keys", "{Keys}")
        .dims("Clip combos", "Combo hits").dims("Highlights", "{Highlights}");
    page("Coordinates").chips("Show facing=Facing", "Show biome=Biome", "Show chunk count=Chunks").view("Layout").dims("Show biome", "Biome color");
    page("Combo").view();
    page("Potion counter").view("Count", "Splash potions only", "Numbers only", "Warn below");
    page("Team HUD").chips("Show armour=Armor", "Show distance=Distance", "Show arrow=Arrow").view("Max rows", "Sort by");

    Spec hitboxes = page("Hitboxes").view("Visibility", "Edge colour", "Edge width", "Eye line", "Look direction", "Aimed-at colours",
        "Hit-cooldown colours", "Fill faces", "Fill colour").dims("Fill faces", "Fill colour").dims("Line pattern=Dashed", "Dash length");
    hitboxes.repeats = true;
    for (String kind : new String[] {"Other players", "You", "Creatures", "Hostile mobs", "Thrown items", "Arrows", "Fireballs", "Wither skulls",
        "Hanging entities", "?Armour stands", "Dropped items", "Experience orbs"}) {
      hitboxes.fold(kind, "{" + kind.replace("?", "") + "}");
      kind = kind.replace("?", "");
      hitboxes.hides(kind + " - Use own visibility", kind + " - Visibility").hides(kind + " - Use own look", "{" + kind + "}");
    }

    // flat pages only define what waits for what
    page("Tab List").dims("Ping as number", "Ping number color", "Ping number shadow", "Color ping by value").dims("Highlight my row", "Highlight color");
    page("Block Overlay").dims("Outline", "Outline color", "Outline width").dims("Fill", "Fill color").dims("Chroma", "Chroma speed");
    page("Fullbright").dims("!Full bright", "Dynamic lights");
    page("DamageTint").dims("Fade the overlay", "Fade length (ticks)", "Fade on death too").hides("Colour by hit kind", "{Colours per hit kind}");
    page("Nick Hider").dims("Hide my name", "Fake name");
    page("Freelook").dims("Key behaviour=Tap or hold", "Long-press time (ms)").dims("Turn sideways", "Reverse sideways")
        .dims("Turn up and down", "Reverse up and down");
    page("FOVChanger").hides("Use fixed angles", "{Fixed angles}").hides("!Use fixed angles", "{Strength of each change}");
    page("Time Changer").dims("Run the day fast", "Day speed").dims("!Use today's real moon phase", "Moon");
    page("Render Tweaks").dims("!Hide bolts", "Bolt colour").dims("!Hide bobber and line", "Line thickness", "Line colour")
        .dims("!Hide still border", "?Still border colour").dims("!Hide closing border", "?Closing border colour")
        .dims("!Hide widening border", "?Widening border colour");
    page("Old Animations").dims("Smooth Sneaking", "Longer Unsneak");
  }

  private PageLayout() {}

  public static Page of(AbstractHudModule module) {
    Spec spec = SPECS.get(module.name());
    boolean hud = module.hasHud(), listed = spec != null && spec.view != null;
    List<Setting<?>> basic = module.basicSettings(), left = new ArrayList<>(basic);
    for (Setting<?> s : module.advancedSettings()) if (!left.contains(s)) left.add(s);
    Page page = new Page();
    page.flat = !hud && !listed;
    page.boxInAdvanced = listed && spec.boxInAdvanced;
    if (page.flat) {
      page.view.addAll(basic);
      left.removeAll(basic);
    } else if (listed) {
      if (spec.chips.length > 0) page.chips = new Chips(spec.chips.length);
      for (String chip : spec.chips) {
        String[] parts = chip.split("=");
        take(parts[0], left, page.view);
        page.chips.switches.add((Setting.Toggle) page.view.get(page.view.size() - 1));
        page.chips.labels.add(parts[1]);
      }
      for (String name : spec.view) take(name, left, page.view);
    } else
      for (Setting<?> s : basic)
        if (!BOX.contains(s.name()) && !s.name().equals("Hold to show") && !s.name().equals("Show or hide scoreboard")
            && !s.name().equals("Brackets")) take(s.name(), left, page.view);
    if (hud && !page.boxInAdvanced) for (String name : BOX) take(name, left, page.view);
    if (spec != null) for (String[] fold : spec.folds) {
      Fold made = new Fold(fold[0].replace("?", ""));
      for (int i = 1; i < fold.length; i++) take(fold[i], left, made.rows);
      if (!made.rows.isEmpty()) page.folds.add(made);
    }
    // the mod's own leftovers come first, then what every HUD box has, in the same order everywhere
    for (Setting<?> s : left) if (!LAST_GROUPS.contains(s.group())) page.advanced.add(s);
    for (String group : LAST_GROUPS) for (Setting<?> s : left) if (group.equals(s.group())) page.advanced.add(s);
    return page;
  }

  private static boolean matches(String selector, Setting<?> s) {
    if (selector.startsWith("{")) {
      String group = selector.substring(1, selector.length() - 1);
      return group.endsWith("*") ? s.group().startsWith(group.substring(0, group.length() - 1)) : group.equals(s.group());
    }
    return selector.replace("?", "").equals(s.name());
  }

  private static void take(String selector, List<Setting<?>> from, List<Setting<?>> to) {
    for (java.util.Iterator<Setting<?>> each = from.iterator(); each.hasNext(); ) {
      Setting<?> s = each.next();
      if (!matches(selector, s)) continue;
      to.add(s);
      each.remove();
    }
  }

  /**
   * Returns what the page's rows wait for. Rows without a condition are not included, and hiding wins over dimming.
   */
  public static Map<Setting<?>, List<Need>> needs(AbstractHudModule module) {
    Map<Setting<?>, List<Need>> out = new java.util.IdentityHashMap<>();
    // these two draw with the box color regardless of whether their box is on
    boolean ownBox = module.name().equals("Keystrokes") || module.name().equals("Clips");
    List<Setting<?>> all = all(module);
    for (Spec spec : new Spec[] {EVERY, SPECS.get(module.name())}) {
      if (spec == null) continue;
      for (Rule rule : spec.rules) {
        if (ownBox && rule.row.equals("Background color")) continue;
        boolean not = rule.parent.startsWith("!") || rule.parent.contains("!=");
        String[] parts = (rule.parent.startsWith("!") ? rule.parent.substring(1) : rule.parent).split("!?=", 2);
        Setting<?> parent = named(all, parts[0]);
        if (parent == null) continue;
        for (Setting<?> s : all) {
          if (s == parent || !matches(rule.row, s)) continue;
          // the switches that open a block are not part of it
          if (rule.row.startsWith("{") && s.name().contains(" - Use own ")) continue;
          if (rule.row.startsWith("{") && (s.name().endsWith(" - Visibility") || s.name().endsWith(" - Arrows stuck in blocks"))) continue;
          out.computeIfAbsent(s, none -> new ArrayList<>()).add(new Need(parent, parts.length > 1 ? parts[1] : null, not, rule.hides));
        }
      }
    }
    return out;
  }

  private static List<Setting<?>> all(AbstractHudModule module) {
    List<Setting<?>> all = new ArrayList<>(module.basicSettings());
    all.addAll(module.advancedSettings());
    return all;
  }

  private static Setting<?> named(List<Setting<?>> all, String name) {
    for (Setting<?> s : all) if (s.name().equals(name)) return s;
    return null;
  }

  /**
   * Returns what is wrong with a module's entry, for the checks. This includes names it no longer has, rows lost or
   * doubled, and too many folds.
   */
  public static List<String> problems(AbstractHudModule module) {
    List<String> out = new ArrayList<>();
    List<Setting<?>> all = all(module), placed = new ArrayList<>();
    Page page = of(module);
    placed.addAll(page.view);
    for (Fold fold : page.folds) placed.addAll(fold.rows);
    placed.addAll(page.advanced);
    Set<Setting<?>> once = new HashSet<>(placed);
    if (once.size() != placed.size() || !once.equals(new HashSet<>(all))) out.add(placed.size() + " rows placed of " + all.size());
    Spec spec = SPECS.get(module.name());
    if (spec == null) return out;
    if (spec.folds.size() > 3 && !spec.repeats) out.add("more than 3 folds");
    List<String> names = new ArrayList<>();
    if (spec.view != null) names.addAll(Arrays.asList(spec.view));
    for (String chip : spec.chips) names.add(chip.split("=")[0]);
    for (String[] fold : spec.folds) if (!fold[0].startsWith("?")) names.addAll(Arrays.asList(fold).subList(1, fold.length));
    for (Rule rule : spec.rules) names.add(rule.row);
    for (String name : names) {
      boolean found = name.startsWith("?") || name.equals("{Armour stands}") || name.startsWith("Armour stands - ");
      for (Setting<?> s : all) found |= matches(name, s);
      if (!found) out.add("no setting " + name);
    }
    for (Rule rule : spec.rules) {
      String parent = (rule.parent.startsWith("!") ? rule.parent.substring(1) : rule.parent).split("!?=", 2)[0];
      if (named(all, parent) == null && !parent.startsWith("Armour stands - ") && !rule.row.startsWith("?")) out.add("no setting " + parent);
    }
    return out;
  }
}
