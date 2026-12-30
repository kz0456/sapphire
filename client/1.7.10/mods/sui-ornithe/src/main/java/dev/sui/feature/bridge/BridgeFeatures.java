package dev.sui.feature.bridge;

import dev.sui.hud.AbstractHudModule;
import java.util.List;
import java.util.function.BooleanSupplier;
import org.lwjgl.input.Keyboard;

/**
 * The cards for the settings of Envoy and Motion Blur.
 */
public final class BridgeFeatures {
  private static final String A = "dev.envoy.EnvoySettings";
  private static final String AC = "dev.envoy.EnvoyConfig";
  private static final String SAVE_CLASS = AC;

  private BridgeFeatures() {}

  public static void addAll(List<AbstractHudModule> out) {
    out.add(nametags());
    out.add(staffTags());
    out.add(waypoints());
    out.add(simple("Team View", "teamView", "Shows your team's members through walls with the server's colours.")
        .toggle("Apollo teams", "teamViewVesper", true, "Mark teammates supplied by the server")
        .toggle("Hypixel teams", "teamViewHypixel", true, "Show teammate or party markers on supported Hypixel modes")
        .color("Hypixel team color", "teamViewHypixelColor", 0xFF2BFF41, "Marker color for teammates on Hypixel")
        .color("Hypixel party color", "teamViewHypixelPartyColor", 0xFFF6C634, "Marker color for party members on Hypixel"));
    out.add(simple("Holograms", "holograms", "Floating text the server places in the world.").alwaysOn());
    out.add(simple("Beams", "beams", "Light beams the server places in the world.").alwaysOn());
    out.add(simple("World Border", "border", "Server-drawn borders and claim outlines.").alwaysOn());
    out.add(simple("Notifications", "notifications", "Pop-up notifications sent by the server.").alwaysOn());
    out.add(simple("Boss Bars", "bossBars", "Boss bars sent by the server.").alwaysOn());
    out.add(simple("Titles", "titles", "Large on-screen titles sent by the server.").alwaysOn());
    out.add(simple("Server TNT Timer", "tntCountdown", "The fuse timer the server sends for primed TNT.").alwaysOn());
    // 1.7.10 already has the 1.7 combat, so it has no card
    out.add(motionBlur());
  }

  /**
   * Moves the settings of the server's (Apollo) tags onto the Nametags card.
   */
  public static void merge(List<AbstractHudModule> all) {
    dev.sui.feature.FeatureModule nametags = null, staffCard = null;
    BridgeModule server = null, staffTags = null;
    for (AbstractHudModule m : all) {
      if (m instanceof dev.sui.feature.labels.LabelsModule) nametags = (dev.sui.feature.FeatureModule) m;
      if (m instanceof dev.sui.feature.staff.StaffModeModule) staffCard = (dev.sui.feature.FeatureModule) m;
      if (m instanceof BridgeModule && m.name().equals("Nametags (server)")) server = (BridgeModule) m;
      if (m instanceof BridgeModule && m.name().equals("Staff nametags (server)")) staffTags = (BridgeModule) m;
    }
    if (nametags != null && server != null)
      server.embedInto(nametags, "Server tags (Apollo)", "Show the server's tags", true,
          "Draws the tags the server sends (CPS line, ranks, [Mod Mode]) in the style set on this card");
    if (staffCard != null && staffTags != null)
      staffTags.embedInto(staffCard, "Sticky nametags", "Sticky nametags", true,
          "Every other player gets a tag through walls and from far away (Apollo compatible). Needs the server to grant it");
  }

  private static BridgeModule simple(String name, String field, String tip) {
    BridgeModule m = new BridgeModule(name, "MODS", true, A, field).after(SAVE_CLASS, "save");
    return m;
  }

  private static BridgeModule nametags() {
    return new BridgeModule("Nametags (server)", "MODS", true, A, "nametags").after(SAVE_CLASS, "save")
        .slider("Maximum distance", "nametagMaxDistance", 64, 8, 128, 4, "How far away the server's tags are still drawn, in blocks")
        .toggle("Visible through walls", "nametagThroughWalls", true, "Server tags stay readable behind blocks");
  }

  /**
   * Creates the tag options embedded in the Staff Mode card: tags through walls and from far away, with details.
   */
  private static BridgeModule staffTags() {
    return new BridgeModule("Staff nametags (server)", "UTILITY", true, A, "staffSticky").after(SAVE_CLASS, "save")
        .slider("Sticky tag distance", "staffStickyDistance", 128, 16, 512, 16, "How far away other players still get a tag, in blocks")
        .toggle("Health", "staffTagHealth", true, "Health (and absorption) under the name, red when low")
        .toggle("Distance", "staffTagDistance", true, "How far the player is, in blocks")
        .toggle("Equipment", "staffTagEquipment", true, "The held item and armour as small icons above the tag")
        .toggle("Enchants", "staffTagEnchants", true, "Short enchant labels (P4, U3...) over each icon")
        .slider("Tag size", "staffTagScale", 1f, 0.25f, 3f, 0.05f, "How big the sticky tags are (the gear icons scale with them)")
        .toggle("Status", "staffTagStatus", true, "Shows Sneaking, Invisible, Sprinting, Blocking, Burning, Riding or Eating under the name")
        .toggle("Constant size", "staffTagConstantSize", false, "Keeps far tags readable by growing them with distance");
  }

  private static BridgeModule waypoints() {
    return new BridgeModule("Waypoints", "MODS", true, A, "waypoints").after(SAVE_CLASS, "save")
        .group("General")
        .toggle("Compact waypoints", "compactWaypoints", true, "Show fading diamonds and a small label when aiming. Turn off for classic labels and beams")
        .slider("Maximum render distance", "waypointMaxDistance", 0, 0, 5000, 50, "In blocks; 0 means no limit")
        .group("Label")
        .toggle("Show names", "waypointName", true, "The waypoint's name above it")
        .toggle("Show distance", "waypointDistance", true, "How far away it is")
        .slider("Text size", "waypointTextScale", 1f, 0.1f, 3f, 0.1f, "Size of the label text")
        .toggle("Text shadow", "waypointTextShadow", false, "A dark shadow behind the letters")
        .toggle("Only show when looking near", "waypointOnlyLookingNear", false, "Show the label as you look toward the waypoint")
        .toggle("Label background", "waypointLabelBackground", true, "A dark box behind the label")
        .slider("Label background opacity", "waypointLabelBackgroundOpacity", 0.45f, 0f, 1f, 0.05f, "How solid the box is")
        .toggle("Label border", "waypointLabelBorder", true, "Draw a coloured line along the label")
        .slider("Label padding", "waypointLabelPadding", 4f, 1f, 8f, 0.5f, "Space around the text")
        .toggle("Marker diamond", "waypointMarker", false, "The small diamond under the label")
        .slider("Marker size", "waypointMarkerScale", 1.5f, 0.1f, 3f, 0.1f, "Size of the diamond")
        .group("Beam")
        .toggle("Show beams", "waypointBeam", true, "A light beam at the waypoint")
        .slider("Beam opacity", "waypointBeamOpacity", 0.4f, 0f, 1f, 0.05f, "How see-through the beam is")
        .slider("Beam width", "waypointBeamWidth", 1f, 0.5f, 4f, 0.1f, "Multiplier on the normal width")
        .group("Server waypoints (Apollo)")
        .toggle("Show server waypoints", "waypointShowServer", true, "Waypoints the server sends (Apollo). Your own waypoints always show")
        .group("Death")
        .toggle("Create a waypoint on death", "deathWaypoints", true, "Marks where you died")
        .toggle("Limit death waypoints", "limitDeathWaypoints", true, "Keep the latest death waypoints")
        .slider("Death waypoints to keep", "deathWaypointCount", 3, 0, 20, 1, "How many are kept")
        .group("Creation")
        .text("Quick waypoint name", "quickWaypointNameFormat", "Quick Waypoint", "Use $X, $Y and $Z for coordinates and $W for the dimension")
        .toggle("Add waypoints from chat", "waypointFromChat", true, "Open the waypoint editor from coordinates in chat")
        .toggle("Confirm deletion", "confirmWaypointDelete", true, "Ask before deleting a waypoint")
        .color("Default new colour", "defaultWaypointColor", 0xFFFF5555, "Colour a new waypoint starts with");
  }

  private static BridgeModule combat() {
    return new BridgeModule("Combat 1.7 Feel", "UTILITY", false, A, "disableMissPenalty")
        .after("dev.envoy.module.combat.CombatState", "localSettingsChanged").after(SAVE_CLASS, "save")
        .toggle("Disable block miss penalty", "disableBlockMissPenalty", false, "Removes the delay after hitting an air-like block. Servers may treat this as unfair")
        .toggle("Allow dig and use", "allowDigAndUse", false, "Use an item while digging, as in 1.7. May conflict with server anti-cheat");
  }

  private static BridgeModule motionBlur() {
    String s = "dev.motionblur.MotionBlurSettings";
    String mb = "dev.motionblur.MotionBlur";
    final BridgeModule card = new BridgeModule("Motion Blur", "VISUALS", false, s, mb, "setEnabled");
    BooleanSupplier phosphor = () -> card.is("Type", "Phosphor"), unity = () -> card.is("Type", "Unity");
    return card.after(mb, "settingsChanged").after(mb, "save")
        .choice("Type", null, "type", 0, "Phosphor: a soft trail behind everything that moves. Unity: the world smears only while you turn or move, like a camera. Hybrid: Unity for the world, Phosphor for your hand", "Phosphor", "Unity", "Hybrid")
        .slider("Strength", "level", 5, 1, 10, 1, "How long the trail lasts. 1 is faint, 10 is a long smear").shownWhen(() -> !unity.getAsBoolean())
        .labelled(() -> phosphor.getAsBoolean() ? "Strength" : "Hand strength")
        .slider("Unity strength", "unityStrength", 3, 1, 10, 1, "How far the world smears when you turn or move").shownWhen(() -> !phosphor.getAsBoolean())
        .labelled(() -> unity.getAsBoolean() ? "Strength" : "World strength")
        .slider("Samples", "samples", 8, 4, 32, 1, "Higher makes long smears smoother, but costs FPS").shownWhen(() -> !phosphor.getAsBoolean())
        .toggle("Hand only", "handOnly", false, "Only your hand and held item get the blur (swings, sway when turning); the world stays sharp").shownWhen(phosphor)
        .toggle("Blur hand", "blurHand", true, "Your hand and held item get the blur too")
        .shownWhen(() -> unity.getAsBoolean() || phosphor.getAsBoolean() && !card.is("Hand only", true))
        .toggle("Blur while in menus", "blurMenus", true, "Keeps the world-background blur running while a menu is open")
        .slider("Blend every Nth frame", "frameSkip", 1, 1, 10, 1, "1 blends every frame; higher trades smoothness for less GPU work")
        .shownWhen(() -> phosphor.getAsBoolean() && !card.is("Hand only", true))
        .group("Smoothing")
        .toggle("Smooth swings", "smoothSwings", true, "Eases the start and restarts of the arm swing")
        .toggle("Smooth FOV", "smoothFov", true, "Eases sprint, speed and bow FOV changes between ticks")
        .toggle("Smooth hand sway", "smoothHandSway", true, "Eases the held item sway when turning");
  }
}
