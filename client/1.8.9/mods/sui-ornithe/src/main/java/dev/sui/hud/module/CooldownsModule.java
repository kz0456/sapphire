package dev.sui.hud.module;

import dev.sapphire.replay.HudValues;
import dev.sapphire.text.T;
import dev.sui.hud.AbstractHudModule;
import dev.sui.hud.Anchor;
import dev.sui.hud.ServerCooldowns;
import dev.sui.hud.Setting;
import dev.sui.hud.TimerBook;
import dev.sui.sapphire.Gfx;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityEnderPearl;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.world.World;
import org.lwjgl.opengl.GL11;

/**
 * Shows the cooldowns that the server sends through Apollo, and optional client-side estimates for ender pearl, combat
 * tag and golden apple.
 *
 * <p>The server's come first, in their own colors. Each timer is a tile with the item inside a ring and the time left
 * beside it. The ring starts at the top and empties clockwise as the time runs out.
 */
public final class CooldownsModule extends AbstractHudModule {
  private static final int PEARL = 0, TAG = 1, GAPPLE = 2, SERVER_EXAMPLE = 3;

  /**
   * The size of a tile, and the gaps between two tiles and between a ring and its time.
   */
  private static final int TILE = 42, GAP = 4;

  /**
   * The radii from the tile's center: the outer edge, the band and the inner edge.
   */
  private static final float EDGE_OUT = 21, RIM = 20, BAND_OUT = 20.3f, BAND_IN = 16.7f, EDGE_IN = 17, HOLE = 16;
  private static final float ITEM_SCALE = 1.4f;

  /**
   * Where the part still to run begins, in degrees counter-clockwise from the right: a little past the top.
   */
  private static final float START = 360f / 3.95f;
  private static final int RING_STEPS = 32;

  /**
   * The longest time text, which the tiles keep room for so that they do not move as the digits change.
   */
  private static final String WIDEST = "23h59m";

  /**
   * The colors of the two thin layers over the part of the item's circle that is still to run.
   */
  private static final int VEIL_LIGHT = 0x33FFFFFF, VEIL_DARK = 0x33000000;
  private static final String VERTICAL = "Vertical", RIGHT = "Right", LEFT = "Left", ABOVE = "Above", BELOW = "Below";

  private final Setting.Toggle serverOn = grouped("Server", add(new Setting.Toggle("Server cooldowns", true, "Show the cooldowns the server sends (Apollo)")));
  private final Setting.Toggle pearlOn = grouped("Ender pearl", add(new Setting.Toggle("Ender pearl", false, "Guess a timer after you throw an ender pearl")));
  private final Setting.Slider pearlTime = grouped("Ender pearl", adv(new Setting.Slider("Ender pearl time (s)", 16, 1, 60, 1, "How long the server blocks pearls (strafepvp: 16)")));
  private final Setting.Toggle tagOn = grouped("Combat tag", add(new Setting.Toggle("Combat tag", false, "Guess a timer after you hit or get hit by a player")));
  private final Setting.Slider tagTime = grouped("Combat tag", adv(new Setting.Slider("Combat tag time (s)", 30, 1, 120, 1, "How long combat tag lasts on your server")));
  private final Setting.Toggle gappleOn = grouped("Golden apple", add(new Setting.Toggle("Golden apple", false, "Guess a timer after you eat a golden apple")));
  private final Setting.Slider gappleTime = grouped("Golden apple", adv(new Setting.Slider("Golden apple time (s)", 10, 1, 60, 1, "How long the server blocks golden apples")));
  private final Setting.Choice layout = grouped("Display", add(Setting.tip(new Setting.Choice("Layout", VERTICAL, VERTICAL, "Horizontal"), "Stack the timers in a column or lay them in a row")));
  private final Setting.Choice timePlace = grouped("Display", add(Setting.tip(new Setting.Choice("Time position", RIGHT, RIGHT, LEFT, ABOVE, BELOW), "Where the time left stands next to its ring")));
  private final Setting.Color ringColor = grouped("Ring", adv(new Setting.Color("Ring color", 0x99595959, "Colour of the part of the ring that is still to run")));
  private final Setting.Color trackColor = grouped("Ring", adv(new Setting.Color("Track color", 0xFFE5E5E5, "Colour of the part of the ring that has run out")));
  private final Setting.Color edgeColor = grouped("Ring", adv(new Setting.Color("Edge color", 0xFF404040, "Colour of the thin lines on both sides of the ring")));

  private final TimerBook book = new TimerBook(3);

  /**
   * The ticks each timer started with.
   */
  private final int[] total = new int[3];
  private final String[] text = new String[3];
  private final int[] shownTicks = {-1, -1, -1};
  private final int[] order = new int[3];
  private ItemStack[] icons;

  /**
   * The server's running cooldowns (Envoy's entries), as of the last tick.
   */
  private List<?> server = Collections.emptyList();
  private final List<String> serverText = new ArrayList<>();
  private long now;
  private int rows;
  private World lastWorld;
  private long lastHeldPearl = -100;
  private int lastPearlId = -1, prevHurt, prevSlot = -1, prevSize;
  private boolean wasSwinging, prevUsing, prevGapple;

  @Override protected boolean pixelArt() { return true; }

  public CooldownsModule() {
    super("Cooldowns", false, Anchor.BOTTOM_CENTER_LEFT, -125, 0, 82, 42);
    background.makeDefault(false);
    ServerCooldowns.takeOver();
  }

  /**
   * The tiles have their own padding.
   */
  @Override protected boolean padded() { return false; }

  @Override public void tick() {
    World world = mc.theWorld;
    if (world != lastWorld) { lastWorld = world; reset(); }
    if (mc.thePlayer == null || world == null) { rows = 0; server = Collections.emptyList(); resize(); return; }
    now++;
    if (pearlOn.get()) pollPearls(world);
    if (tagOn.get()) pollCombat();
    if (gappleOn.get()) pollGapple();

    readServer();
    count();
  }

  private void readServer() {
    server = serverOn.get() ? ServerCooldowns.active() : Collections.<Object>emptyList();
    serverText.clear();
    for (Object entry : server) serverText.add(millis(ServerCooldowns.remainingMillis(entry)));
  }

  @Override protected int recordedAs() { return HudValues.COOLDOWNS; }

  private final long[] told = new long[3];

  /**
   * Records the estimated timers that run, as "slot total left " each, whenever one starts.
   *
   * <p>A replay could estimate them again, but not after a jump past what started them.
   */
  @Override protected void record(boolean shown) {
    // no timer at all has to be recorded too
    shown = enabled() && shownOnHud();
    if (!shown) {
      HudValues.show(HudValues.COOLDOWNS, null);
      return;
    }
    boolean same = HudValues.shown(HudValues.COOLDOWNS) != null;
    for (int i = 0; i < 3; i++) {
      long end = enabled(i) && book.active(i, now) ? now + book.remaining(i, now) : 0;
      // one that ran out has done so in the replay as well
      if (end != 0 && end != told[i] || end == 0 && told[i] > now) same = false;
      told[i] = end;
    }
    if (same) return;
    StringBuilder out = new StringBuilder();
    for (int i = 0; i < 3; i++) if (told[i] != 0) out.append(i).append(' ').append(total[i]).append(' ').append(told[i] - now).append(' ');
    HudValues.begin(HudValues.COOLDOWNS, out.toString());
  }

  @Override protected void showRecorded(String value) {
    book.clearAll();
    if (!value.isEmpty()) {
      String[] parts = value.split(" ");
      for (int i = 0; i + 2 < parts.length; i += 3) {
        int slot = Integer.parseInt(parts[i]);
        total[slot] = Integer.parseInt(parts[i + 1]);
        book.start(slot, now - HudValues.age(HudValues.COOLDOWNS), Integer.parseInt(parts[i + 2]));
      }
    }
    readServer();
    count();
  }

  private void count() {
    rows = 0;
    for (int i = 0; i < 3; i++) {
      int left = enabled(i) ? book.remaining(i, now) : 0;
      if (left <= 0) { shownTicks[i] = -1; continue; }
      if (left != shownTicks[i]) { shownTicks[i] = left; text[i] = time(left); }
      order[rows++] = i;
    }
    resize();
  }

  private boolean enabled(int slot) { return slot == PEARL ? pearlOn.get() : slot == TAG ? tagOn.get() : gappleOn.get(); }

  private float seconds(int slot) { return slot == PEARL ? pearlTime.get() : slot == TAG ? tagTime.get() : gappleTime.get(); }

  private void start(int slot) {
    total[slot] = Math.round(seconds(slot) * 20);
    book.start(slot, now, total[slot]);
  }

  /**
   * Returns the time left as text: tenths of a second under a minute ("12.3s"), then "1m59s", "2h5m" and "1d3h".
   */
  static String time(int ticks) {
    if (ticks < 1200) {
      long tenths = Math.round(ticks / 2.0);
      return T.number(tenths / 10 + "." + tenths % 10) + "s";
    }
    long seconds = ticks / 20, minutes = seconds / 60 % 60, hours = seconds / 3600 % 24, days = seconds / 86400;
    if (days > 0) return days + "d" + hours + "h";
    if (hours > 0) return hours + "h" + minutes + "m";
    return minutes + "m" + seconds % 60 + "s";
  }

  /**
   * Returns the server's time left, written like {@link #time}.
   */
  static String millis(long millis) {
    if (millis < 60_000L) {
      long tenths = Math.round(millis / 100.0);
      return T.number(tenths / 10 + "." + tenths % 10) + "s";
    }
    return time((int) Math.min(Integer.MAX_VALUE, millis / 50L));
  }

  private boolean besideRing() {
    String place = timePlace.get();
    return RIGHT.equals(place) || LEFT.equals(place);
  }

  /**
   * Returns the width of a timer: the ring with its time beside it, or over or under it.
   */
  private int cellWidth() {
    int widest = textWidth(WIDEST);
    return besideRing() ? TILE + GAP + widest : Math.max(TILE, widest);
  }

  private int cellHeight() { return besideRing() ? TILE : TILE + GAP + lineHeight(); }

  /**
   * Sizes the box for the running timers, or for the editor's examples when none runs.
   */
  private void resize() {
    int count = rows + server.size();
    if (count == 0) count = examples();
    if (count == 0) { size(0, 0); return; }
    if (VERTICAL.equals(layout.get())) size(cellWidth(), count * cellHeight() + (count - 1) * GAP);
    else size(count * cellWidth() + (count - 1) * GAP, cellHeight());
  }

  /**
   * Returns how many examples the editor shows while nothing runs: one for the server's, and one for each chosen
   * estimate.
   */
  private int examples() {
    int count = serverOn.get() ? 1 : 0;
    for (int i = 0; i < 3; i++) if (enabled(i)) count++;
    return count;
  }

  /**
   * Returns the width.
   *
   * <p>A module that is off is not ticked, so its box is measured when the editor or the menu asks for it.
   */
  @Override public float width() {
    if (!enabled()) resize();
    return super.width();
  }

  @Override public float height() {
    if (!enabled()) resize();
    return super.height();
  }

  /**
   * Starts the pearl timer for the player's own pearls.
   *
   * <p>The client never learns who threw a pearl, so a new one counts when pearls were held a moment ago and it appeared
   * next to the player's eyes.
   */
  private void pollPearls(World world) {
    ItemStack held = mc.thePlayer.getHeldItem();
    if (held != null && held.getItem() == Items.ender_pearl) lastHeldPearl = now;
    if (now - lastHeldPearl > 10) return;
    List<Entity> list = world.loadedEntityList;
    double ex = mc.thePlayer.posX, ey = mc.thePlayer.posY + mc.thePlayer.getEyeHeight(), ez = mc.thePlayer.posZ;
    for (int i = 0, n = list.size(); i < n; i++) {
      Entity e = list.get(i);
      if (!(e instanceof EntityEnderPearl) || e.getEntityId() == lastPearlId || e.ticksExisted > 5) continue;
      Entity thrower = ((EntityEnderPearl) e).getThrower();
      if (thrower != null && thrower != mc.thePlayer) continue;
      double dx = e.posX - ex, dy = e.posY - ey, dz = e.posZ - ez;
      if (dx * dx + dy * dy + dz * dz > 16) continue;
      lastPearlId = e.getEntityId();
      start(PEARL);
    }
  }

  /**
   * Starts the combat tag when the player swings at another player, or gets hurt while a player nearby is mid-swing.
   */
  private void pollCombat() {
    int hurt = mc.thePlayer.hurtTime;
    if (hurt > prevHurt && attackerNearby()) start(TAG);
    prevHurt = hurt;
    boolean swinging = mc.thePlayer.isSwingInProgress;
    if (swinging && !wasSwinging) {
      MovingObjectPosition mop = mc.objectMouseOver;
      if (mop != null && mop.typeOfHit == MovingObjectPosition.MovingObjectType.ENTITY && mop.entityHit instanceof EntityPlayer) start(TAG);
    }
    wasSwinging = swinging;
  }

  private boolean attackerNearby() {
    if (mc.thePlayer.getAITarget() instanceof EntityPlayer) return true;
    List<EntityPlayer> players = mc.theWorld.playerEntities;
    for (int i = 0, n = players.size(); i < n; i++) {
      EntityPlayer other = players.get(i);
      if (other != mc.thePlayer && other.isSwingInProgress && other.getDistanceSqToEntity(mc.thePlayer) < 36) return true;
    }
    return false;
  }

  /**
   * Starts the golden apple timer when the stack in use shrank or vanished.
   */
  private void pollGapple() {
    ItemStack held = mc.thePlayer.getHeldItem();
    int slot = mc.thePlayer.inventory.currentItem;
    boolean using = mc.thePlayer.isUsingItem();
    Item gapple = Items.golden_apple;
    if (prevGapple && prevUsing && slot == prevSlot && (held == null || held.getItem() != gapple || held.stackSize < prevSize)) start(GAPPLE);
    prevUsing = using;
    prevSlot = slot;
    prevGapple = held != null && held.getItem() == gapple;
    prevSize = held == null ? 0 : held.stackSize;
  }

  @Override protected void replayJumped() { reset(); }

  private void reset() {
    book.clearAll();
    lastPearlId = -1; lastHeldPearl = -100; prevHurt = 0; prevSlot = -1; prevSize = 0;
    wasSwinging = prevUsing = prevGapple = false;
    rows = 0;
    server = Collections.emptyList();
    Arrays.fill(shownTicks, -1);
  }

  /**
   * Switches the module.
   *
   * <p>Running timers are dropped when it is switched off.
   */
  @Override public void enabled(boolean value) {
    super.enabled(value);
    if (!value) reset();
  }

  @Override protected boolean nothingToShow() { return rows == 0 && server.isEmpty(); }

  @Override protected void draw(float partialTicks, boolean editor) {
    boolean vertical = VERTICAL.equals(layout.get());
    int stepX = vertical ? 0 : cellWidth() + GAP, stepY = vertical ? cellHeight() + GAP : 0;
    float x = 0, y = 0;
    if (rows == 0 && server.isEmpty()) {
      if (!editor) return;
      // the editor's examples are a server cooldown and every chosen timer, running down over and over
      long clock = System.currentTimeMillis();
      if (serverOn.get()) {
        int left = 200 - (int) (clock / 50L % 200);
        tile(x, y, icon(SERVER_EXAMPLE), left / 200f, time(left), ringColor.get(), trackColor.get(), edgeColor.get(), textColor.get());
        x += stepX;
        y += stepY;
      }
      for (int i = 0; i < 3; i++) {
        if (!enabled(i)) continue;
        int whole = Math.max(1, Math.round(seconds(i) * 20));
        int left = whole - (int) (clock / 50L % whole);
        tile(x, y, i, left / (float) whole, time(left));
        x += stepX;
        y += stepY;
      }
      return;
    }
    for (int s = 0, n = Math.min(server.size(), serverText.size()); s < n; s++) {
      Object entry = server.get(s);
      tile(x, y, ServerCooldowns.icon(entry), ServerCooldowns.remainingFraction(entry), serverText.get(s), ServerCooldowns.ringColor(entry),
          ServerCooldowns.trackColor(entry), ServerCooldowns.edgeColor(entry), ServerCooldowns.textColor(entry));
      x += stepX;
      y += stepY;
    }
    for (int r = 0; r < rows; r++) {
      int slot = order[r];
      float left = Math.max(0f, book.remaining(slot, now) - partialTicks);
      tile(x, y, slot, total[slot] <= 0 ? 0f : Math.min(1f, left / total[slot]), text[slot]);
      x += stepX;
      y += stepY;
    }
  }

  private void tile(float x, float y, int slot, float share, String time) {
    tile(x, y, icon(slot), share, time, ringColor.get(), trackColor.get(), edgeColor.get(), textColor.get());
  }

  /**
   * Draws one timer with its tile's top left corner at (x, y): the item, the ring over it and the time.
   */
  private void tile(float x, float y, ItemStack icon, float share, String time, int ring, int track, int edge, int textArgb) {
    String place = timePlace.get();
    int widest = textWidth(WIDEST), line = lineHeight();
    float ringX = x + 1 + (LEFT.equals(place) ? widest + GAP : 0), ringY = y + 1 + (ABOVE.equals(place) ? line + GAP : 0);
    float cx = ringX + RIM, cy = ringY + RIM;
    if (icon != null) item(icon, ringX + RIM - 8 * ITEM_SCALE, ringY + RIM - 8 * ITEM_SCALE);
    if (share <= 0) return;

    GlStateManager.pushMatrix();
    try {
      // in front of the item, which the game draws well above the HUD's own depth
      GlStateManager.translate(0, 0, 300);
      GlStateManager.disableTexture2D();
      GlStateManager.enableBlend();
      Gfx.blendOver();
      float sweep = share * 360f;
      sector(cx, cy, RIM, 0, sweep, VEIL_LIGHT);
      sector(cx, cy, RIM, 0, sweep, VEIL_DARK);
      ring(cx, cy, BAND_OUT, BAND_IN, track);
      sector(cx, cy, BAND_OUT, BAND_IN, sweep, ring);
      ring(cx, cy, EDGE_OUT, RIM, edge);
      ring(cx, cy, EDGE_IN, HOLE, edge);
    } finally {
      Gfx.blend();
      GlStateManager.enableTexture2D();
      GlStateManager.color(1, 1, 1, 1);
      GlStateManager.popMatrix();
    }

    float textX, textY;
    if (RIGHT.equals(place)) { textX = x + TILE + GAP; textY = cy - line / 2f; }
    else if (LEFT.equals(place)) { textX = x; textY = cy - line / 2f; }
    else { textX = cx - textWidth(time) / 2f; textY = ABOVE.equals(place) ? y : y + TILE + GAP; }
    text(time, textX, textY, textArgb);
  }

  private ItemStack icon(int slot) {
    if (icons == null) icons = new ItemStack[] {new ItemStack(Items.ender_pearl), new ItemStack(Items.golden_sword), new ItemStack(Items.golden_apple), new ItemStack(Items.clock)};
    return icons[slot];
  }

  private void item(ItemStack stack, float x, float y) {
    GlStateManager.pushMatrix();
    try {
      GlStateManager.translate(x, y, 0);
      GlStateManager.scale(ITEM_SCALE, ITEM_SCALE, 1);
      GlStateManager.enableRescaleNormal();
      RenderHelper.enableGUIStandardItemLighting();
      mc.getRenderItem().renderItemAndEffectIntoGUI(stack, 0, 0);
      RenderHelper.disableStandardItemLighting();
      Gfx.solidItem(0, 0);
      GlStateManager.disableRescaleNormal();
    } finally {
      GlStateManager.popMatrix();
    }
    GlStateManager.enableBlend();
  }

  private static void paint(int color) {
    GlStateManager.color((color >>> 16 & 255) / 255f, (color >>> 8 & 255) / 255f, (color & 255) / 255f, (color >>> 24 & 255) / 255f);
    Tessellator.getInstance().getWorldRenderer().begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION);
  }

  private static void vertex(double x, double y) { Tessellator.getInstance().getWorldRenderer().pos(x, y, 0).endVertex(); }

  private static void flush() { Tessellator.getInstance().draw(); }

  /**
   * Draws a whole ring between two radii, in 32 straight pieces.
   */
  private static void ring(float cx, float cy, float outer, float inner, int color) {
    paint(color);
    for (int i = 0; i < RING_STEPS; i++) {
      double from = 2 * Math.PI * i / RING_STEPS, to = 2 * Math.PI * (i + 1) / RING_STEPS;
      vertex(cx + Math.cos(from) * inner, cy + Math.sin(from) * inner);
      vertex(cx + Math.cos(to) * inner, cy + Math.sin(to) * inner);
      vertex(cx + Math.cos(to) * outer, cy + Math.sin(to) * outer);
      vertex(cx + Math.cos(from) * outer, cy + Math.sin(from) * outer);
    }
    flush();
  }

  /**
   * Draws the part between two radii that reaches {@code sweep} degrees counter-clockwise from the start, one degree
   * per piece.
   */
  private static void sector(float cx, float cy, float outer, float inner, float sweep, int color) {
    paint(color);
    // a share such as 0.6 can be slightly above its whole degree, which must not add a piece
    for (int piece = 0, pieces = (int) Math.ceil(sweep - 0.001f); piece < pieces; piece++) {
      // each piece ends on a whole degree from the start, and the first one begins a degree before it, straight up
      double here = Math.toRadians(START + piece), before = Math.toRadians(START + piece - 1.0);
      vertex(cx + Math.cos(here) * inner, cy - Math.sin(here) * inner);
      vertex(cx + Math.cos(before) * inner, cy - Math.sin(before) * inner);
      vertex(cx + Math.cos(before) * outer, cy - Math.sin(before) * outer);
      vertex(cx + Math.cos(here) * outer, cy - Math.sin(here) * outer);
    }
    flush();
  }
}
