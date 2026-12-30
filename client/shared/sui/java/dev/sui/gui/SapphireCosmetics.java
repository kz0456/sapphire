package dev.sui.gui;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.util.ResourceLocation;

/**
 * Manages Sapphire's cosmetics.
 *
 * <p>This includes the catalog, the selection saved in {@code config/cosmetics.cfg}, the cape the player's own model
 * wears, and the preview camera. It was ported from the Forge client ({@code client.cosmetics}, {@code client.preview}
 * and {@code ui.cape} at sapphire-forge-final).
 *
 * <p>The client's own catalog is empty, as it was in the Forge client. While Sapphire Online is signed in, the capes
 * Sapphire's service lists for the account join the catalog (with art from the service, see {@code RemoteCapes}), the
 * chosen cape is sent to the service so other Sapphire players see it, and other players wear the cape the service
 * reports for them. The Wardrobe lists them with the capes the Minecraft account owns.
 */
public final class SapphireCosmetics {
  static final String[] TYPES = {"Capes"}, KEYS = {"cape"};

  /**
   * Sapphire's own cosmetics. A cape is a 64x32 texture under {@code assets/sapphire/ui/cosmetics}.
   */
  static final Item[] CATALOG = {};
  private static final String[] SELECTED = new String[TYPES.length];
  private static boolean loaded;

  /**
   * The capes from Sapphire's service, by id. They are kept so a card stays the same object between frames. Only
   * accessed from the render thread.
   */
  private static final java.util.Map<String, Item> REMOTE = new java.util.LinkedHashMap<String, Item>();
  private static java.util.List<dev.sui.social.SapphireNet.CapeEntry> remoteFrom;
  private static long nextRemoteRefresh;

  private SapphireCosmetics() {}

  static final class Item {
    final String id, label;
    final int type;
    final ResourceLocation texture;

    /**
     * Whether this is one of the Minecraft account's own capes, not Sapphire's.
     */
    boolean minecraft;

    Item(String id, String label, int type, String resource) {
      this.id = id;
      this.label = label;
      this.type = type;
      texture = new ResourceLocation("sapphire", "ui/cosmetics/" + resource);
    }

    Item(String id, String label, int type, ResourceLocation texture) {
      this.id = id;
      this.label = label;
      this.type = type;
      this.texture = texture;
    }
  }

  /**
   * Adds the service's capes for this account to the catalog. They are requested at most once a minute.
   */
  private static void remote() {
    try {
      long now = System.currentTimeMillis();
      if (dev.sui.social.SapphireNet.connected() && now >= nextRemoteRefresh) {
        nextRemoteRefresh = now + 60_000L;
        dev.sui.social.SapphireNet.refreshCapes();
      }
      java.util.List<dev.sui.social.SapphireNet.CapeEntry> capes = dev.sui.social.SapphireNet.connected()
          ? dev.sui.social.SapphireNet.capes() : java.util.Collections.<dev.sui.social.SapphireNet.CapeEntry>emptyList();
      if (capes == remoteFrom) return;
      remoteFrom = capes;
      java.util.Map<String, Item> next = new java.util.LinkedHashMap<String, Item>();
      for (dev.sui.social.SapphireNet.CapeEntry c : capes) {
        if (!c.owned) continue;
        Item known = REMOTE.get(c.id);
        if (known == null) {
          ResourceLocation texture = dev.sui.social.RemoteCapes.location(c.id);
          if (texture == null) continue;
          known = new Item(c.id, c.name.isEmpty() ? c.id : c.name, 0, texture);
        }
        next.put(c.id, known);
      }
      REMOTE.clear();
      REMOTE.putAll(next);
    } catch (Throwable error) {
      dev.sui.Sui.reportOnce("sapphire cosmetics catalog", error);
    }
  }

  private static net.minecraft.util.Session preparedFor;
  private static long refreshedAt, nextPrepare, prepareUntil;

  /**
   * Requests which skin and cape the account wears, unless that was done within the last minute.
   */
  static void refresh() {
    long now = System.nanoTime();
    if (refreshedAt != 0 && now - refreshedAt < 60_000_000_000L || dev.sui.skinchanger.SkinLibrary.checking()) return;
    refreshedAt = now;
    dev.sui.skinchanger.SkinLibrary.refresh();
  }

  /**
   * Loads the account's skin and cape while the title screen or the menu shows, so the player already stands in the
   * Wardrobe when it opens.
   *
   * <p>This is cheap to call every frame, as it only checks four times a second for as long as an answer can take.
   */
  public static void prepare() {
    try {
      Minecraft mc = Minecraft.getMinecraft();
      long now = System.nanoTime();
      if (mc.theWorld != null || now < nextPrepare) return;
      if (preparedFor != mc.getSession()) {
        preparedFor = mc.getSession();
        prepareUntil = now + 30_000_000_000L;
        refreshedAt = 0;
      }
      if (now > prepareUntil) return;
      nextPrepare = now + 250_000_000L;
      refresh();
      dev.sui.sapphire.Gfx.ownSkin();
      for (dev.sui.skinchanger.SkinLibrary.Saved skin : dev.sui.skinchanger.SkinLibrary.skins())
        dev.sui.skinchanger.OwnSkin.texture(skin.url, skin.slim);
      worn();
      capes();
    } catch (Throwable error) {
      nextPrepare = Long.MAX_VALUE;
      dev.sui.Sui.reportOnce("wardrobe preparation", error);
    }
  }

  static Item item(String id, int type) {
    if (id == null) return null;
    for (Item item : CATALOG)
      if (item.type == type && item.id.equals(id)) return item;
    Item remote = REMOTE.get(id);
    return remote != null && remote.type == type ? remote : null;
  }

  static Item selected(int type) {
    load();
    return item(SELECTED[type], type);
  }

  static String selectedId(int type) {
    load();
    return SELECTED[type];
  }

  static void select(int type, String id) {
    load();
    SELECTED[type] = id;
    save();
    // send the cape to Sapphire's service too, so other Sapphire players see it ("none" takes it off).
    if (type == 0 && dev.sui.social.SapphireNet.connected()) dev.sui.social.SapphireNet.equipCape(id == null ? "none" : id);
  }

  private static List<Item> minecraftCapes = new ArrayList<Item>();
  private static List<dev.sui.skinchanger.SkinLibrary.Cape> minecraftFrom;

  /**
   * Returns the capes to choose from. The ones the Minecraft account owns come first, then Sapphire's.
   */
  static List<Item> capes() {
    List<dev.sui.skinchanger.SkinLibrary.Cape> owned = dev.sui.skinchanger.SkinLibrary.capes();
    if (owned != minecraftFrom) {
      minecraftFrom = owned;
      minecraftCapes = new ArrayList<Item>();
      for (dev.sui.skinchanger.SkinLibrary.Cape cape : owned) {
        ResourceLocation texture = dev.sui.skinchanger.OwnSkin.cape(cape.url);
        if (texture == null) continue;
        Item item = new Item(cape.id, cape.name, 0, texture);
        item.minecraft = true;
        minecraftCapes.add(item);
      }
    }
    List<Item> out = new ArrayList<Item>(minecraftCapes);
    for (Item item : CATALOG) if (item.type == 0) out.add(item);
    remote();
    out.addAll(REMOTE.values());
    return out;
  }

  /**
   * Returns the cape the player wears. This is Sapphire's when one is chosen, or else the Minecraft account's, or null.
   */
  static Item worn() {
    Item sapphire = selected(0);
    if (sapphire != null) return sapphire;
    String active = dev.sui.skinchanger.SkinLibrary.activeCape();
    if (active != null) for (Item item : capes()) if (item.minecraft && item.id.equals(active)) return item;
    return null;
  }

  /**
   * Changes the cape. Sapphire's cape is drawn over the account's.
   *
   * @param cape The new cape, or null to take any cape off.
   */
  static void wear(Item cape) {
    if (cape != null && !cape.minecraft) {
      select(0, cape.id);
      return;
    }
    if (selectedId(0) != null) select(0, null);
    dev.sui.skinchanger.SkinLibrary.wearCape(cape == null ? null : cape.id);
  }

  /**
   * Returns the cape to draw on a player.
   *
   * <p>This is a Sapphire cape first, then the player's OptiFine cape, then the game's own (Mojang) cape, which also shows
   * while the OptiFine one is still downloading.
   *
   * @param mojang The game's cape texture, or null when the player has none.
   */
  public static ResourceLocation shownCape(AbstractClientPlayer player, ResourceLocation mojang) {
    ResourceLocation sapphire = capeTexture(player);
    if (sapphire != null) return sapphire;
    if (player == null || player.getGameProfile() == null) return mojang;
    ResourceLocation optifine = dev.sui.social.OptifineCapes.textureFor(player.getGameProfile().getName());
    return optifine != null ? optifine : mojang;
  }

  /**
   * Returns the Sapphire cape a player wears, or null.
   *
   * <p>The local player's choice comes first, then the cape Sapphire's service reports for the player if "Show Sapphire
   * capes" is enabled.
   */
  public static ResourceLocation capeTexture(AbstractClientPlayer player) {
    if (player == null) return null;
    if (player == Minecraft.getMinecraft().thePlayer) {
      Item selected = selected(0);
      if (selected != null) return selected.texture;
    }
    return dev.sui.social.RemoteCapes.textureFor(player.getUniqueID());
  }

  private static File file() {
    return new File(Minecraft.getMinecraft().mcDataDir, "config/cosmetics.cfg");
  }

  /**
   * Loads the selection.
   *
   * <p>This uses the same configuration file and format as the Forge client. A saved cosmetic that is no longer offered
   * counts as none.
   */
  public static synchronized void load() {
    if (loaded) return;
    loaded = true;
    try {
      File file = file();
      if (!file.isFile()) return;
      for (String line : Files.readAllLines(file.toPath(), StandardCharsets.UTF_8)) {
        String trimmed = line.trim();
        for (int type = 0; type < TYPES.length; type++) {
          String prefix = "S:" + KEYS[type] + "=";
          if (trimmed.startsWith(prefix)) {
            String id = trimmed.substring(prefix.length()).trim();
            // a cape from Sapphire's service is only known once signed in, so keep the id. an unknown one counts as
            // none.
            SELECTED[type] = id.isEmpty() ? null : id;
          }
        }
      }
    } catch (Exception error) {
      dev.sui.Sui.reportOnce("cosmetics.cfg", error);
    }
  }

  private static void save() {
    StringBuilder out = new StringBuilder("# Configuration file\n\ncosmetics {\n");
    for (int type = 0; type < TYPES.length; type++)
      out.append("    S:").append(KEYS[type]).append('=').append(SELECTED[type] == null ? "" : SELECTED[type]).append('\n');
    out.append("}\n\n");
    try {
      File file = file();
      file.getParentFile().mkdirs();
      Files.write(file.toPath(), out.toString().getBytes(StandardCharsets.UTF_8));
    } catch (Exception error) {
      dev.sui.Sui.reportOnce("cosmetics.cfg", error);
    }
  }

  /**
   * The Wardrobe's camera.
   *
   * <p>The player follows the mouse exactly while it is dragged and glides to a stop when let go. Turning around, zooming
   * and resetting are eased. A yaw of 0 shows the back, and 180 the front.
   */
  static final class Camera {
    static final float FRONT = 154, BACK = -26, HOME_PITCH = -12;
    private static final float STEEPEST = 88;
    private float home = FRONT;
    float yaw = FRONT, pitch = HOME_PITCH, zoom = 1;
    private float goalYaw, goalPitch, goalZoom = 1, spinYaw, spinPitch, movedYaw, movedPitch;
    private boolean turning, held;
    private long updated = System.nanoTime();

    /**
     * Invoked when the mouse moved with the button down. Distances are in canvas units.
     */
    void drag(float x, float y) {
      turning = false;
      held = true;
      movedYaw -= x;
      movedPitch -= y;
    }

    void release() { held = false; }

    void zoom(int direction) {
      goalZoom = Math.max(0.6F, Math.min(2.4F, goalZoom * (direction > 0 ? 1.12F : 1 / 1.12F)));
    }

    /**
     * Turns to the front or the back the short way round. {@link #reset} returns to the same side.
     */
    void face(boolean back) {
      home = back ? BACK : FRONT;
      turnTo(home, pitch);
    }

    void reset() {
      turnTo(home, HOME_PITCH);
      goalZoom = 1;
    }

    void flip() {
      boolean front = Math.cos(Math.toRadians(yaw)) < 0;
      turnTo(front ? BACK : FRONT, pitch);
    }

    private void turnTo(float toYaw, float toPitch) {
      float gap = (toYaw - yaw) % 360;
      if (gap > 180) gap -= 360;
      if (gap < -180) gap += 360;
      goalYaw = yaw + gap;
      goalPitch = toPitch;
      spinYaw = spinPitch = 0;
      turning = true;
    }

    void update() {
      long now = System.nanoTime();
      float elapsed = Math.max(0.0005F, Math.min(0.1F, (now - updated) / 1.0E9F));
      updated = now;
      if (held) {
        yaw += movedYaw;
        pitch += movedPitch;
        // use the speed of the last few hundredths of a second when it is let go, not the one of a single jumpy frame.
        float recent = 1 - (float) Math.exp(-elapsed * 28);
        spinYaw += (movedYaw / elapsed - spinYaw) * recent;
        spinPitch += (movedPitch / elapsed - spinPitch) * recent;
      } else if (turning) {
        float step = 1 - (float) Math.exp(-elapsed * 9);
        yaw += (goalYaw - yaw) * step;
        pitch += (goalPitch - pitch) * step;
        if (Math.abs(goalYaw - yaw) < 0.05F && Math.abs(goalPitch - pitch) < 0.05F) turning = false;
      } else {
        yaw += spinYaw * elapsed;
        pitch += spinPitch * elapsed;
        float slow = (float) Math.exp(-elapsed * 5);
        spinYaw *= slow;
        spinPitch *= slow;
      }
      movedYaw = movedPitch = 0;
      pitch = Math.max(-STEEPEST, Math.min(STEEPEST, pitch));
      zoom += (goalZoom - zoom) * (1 - (float) Math.exp(-elapsed * 14));
    }
  }
}
