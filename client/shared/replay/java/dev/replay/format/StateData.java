package dev.replay.format;

import dev.replay.adapter.PlayerSnapshot;
import dev.replay.adapter.ScreenState;
import dev.replay.adapter.ViewSample;
import java.util.ArrayList;
import java.util.List;

/**
 * What {@code Keyframe.state} holds, which is the world right after a client tick and before any later packet.
 *
 * <p>Chunks are not included (see {@link ColumnTable}). Written by {@code CaptureAdapter.encodeState} and read by
 * {@code WorldAdapter.restoreState}.
 */
public final class StateData {
  /**
   * The {@code JoinGame} packet of this connection, and the last {@code Respawn} packet after it or null.
   */
  public byte[] join, respawn;

  /**
   * The packets which recreate the rest when applied in this order: tab list, spawns, teleports to the server position,
   * velocity, head yaw, metadata, equipment, attributes, riding and leashes, effects, scoreboard, border, game mode,
   * abilities, health, experience, time, spawn point, weather, block entities, maps and the open window.
   */
  public List<byte[]> packets = new ArrayList<>();

  public PlayerSnapshot player = new PlayerSnapshot();

  /**
   * The last {@code VIEW} before this moment.
   */
  public ViewSample view = new ViewSample();

  /**
   * All slots, with the numbers of {@code SlotSink} and items in network format.
   */
  public int[] slots = {};
  public byte[][] items = {};

  /**
   * The boss bar. There is none if {@code bossTime} is 0.
   */
  public String bossName = "";
  public float bossHealth;
  public int bossTime;
  public boolean bossDarkSky;

  /**
   * The titles and the tab list texts as JSON, or empty if there are none. Only used on 1.8.9.
   */
  public String title = "", subtitle = "", tabHeader = "", tabFooter = "";
  public int titleLeft, titleFadeIn, titleStay, titleFadeOut;
  public String actionBar = "";
  public int actionBarLeft;
  public boolean actionBarRainbow;

  /**
   * The chat with the newest line first. Ages are in ticks.
   */
  public List<ChatLine> chat = new ArrayList<>();
  public List<EntityPose> entities = new ArrayList<>();

  public ScreenState screen = new ScreenState();

  /**
   * The payload of the last {@code WINDOW} entry. Empty if unknown.
   */
  public byte[] window = {};

  /**
   * The SHA-1 of the server's resource pack. Empty if there is none.
   */
  public byte[] pack = {};
  public int heldKeys;

  /**
   * The key presses of the last 20 ticks with the oldest first, as pairs of the ticks since and {@code Keys.PRESSED_*}.
   */
  public int[] clicks = {};

  /**
   * What the HUD modules show and a replay cannot work out.
   */
  public List<HudValue> hud = new ArrayList<>();

  /**
   * The blocks the client changed before the server did, as {x, y, z, state id}.
   */
  public List<int[]> predicted = new ArrayList<>();

  public static final class ChatLine {
    public int id, age;
    public String json = "";
  }

  /**
   * A value with its id from {@code HudValues}, and its age in ticks.
   */
  public static final class HudValue {
    public final int id, age;
    public final String text;

    public HudValue(int id, int age, String text) {
      this.id = id;
      this.age = age;
      this.text = text;
    }
  }

  /**
   * What no packet tells about an entity.
   *
   * <p>{@code y} is the entity's own {@code posY}. The local player is not in the list, as its fields are in
   * {@code player}.
   */
  public static final class EntityPose {
    /**
     * {@code STUCK} is an arrow in a block.
     */
    public static final int LIVING = 1, SWINGING = 2, ON_GROUND = 4, STUCK = 8;

    /**
     * The age is {@code ticksExisted}.
     */
    public int id, flags, age;
    public double x, y, z, prevX, prevY, prevZ;
    public float yaw, pitch, prevYaw, prevPitch;
    public double motionX, motionY, motionZ;

    /**
     * Where a living entity glides to, and in how many ticks.
     */
    public double toX, toY, toZ;
    public float toYaw, toPitch;
    public int glide;
    public float limbSwing, limbAmount, prevLimbAmount, body, prevBody, head, prevHead, swing, prevSwing;
    public int swingTicks, hurtTime, maxHurtTime, deathTime;

    /**
     * The value of {@code attackedAtYaw}.
     */
    public float hurtYaw;
  }
}
