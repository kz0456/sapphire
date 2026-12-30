package dev.replay.format;

/**
 * The types of log entries.
 *
 * <p>These are stored as the type (u8), the length (varint) and the payload. Numbers are little-endian except in raw
 * packets. {@code sub} is a u16 from 0 to 999, in thousandths of the current tick.
 */
public final class LogType {
  /**
   * Svarint tick advance (normally 1), then the player as a delta.
   *
   * <p>Written at the end of the client tick.
   */
  public static final int TICK = 1;

  /**
   * U8 flags (bit 0 = applied inside the tick), sub, raw bytes (id + body).
   */
  public static final int PACKET = 2;

  /**
   * Sub, u8 mask, then the fields that changed.
   */
  public static final int VIEW = 3;

  /**
   * Sub, x f32, y f32 from the GUI center, GUI scale u8.
   */
  public static final int CURSOR = 4;

  /**
   * U8 kind (ScreenState), optional UTF-8 class name for information only.
   */
  public static final int SCREEN = 5;

  /**
   * The whole state. Only written when it changed.
   */
  public static final int SCREEN_STATE = 6;

  /**
   * Sub, u16 held bits (Keys), u8 pressed.
   */
  public static final int KEYS = 7;

  /**
   * U8 kind (0 world, 1 UI, 2 loop start, 3 loop volume, 4 loop stop), varint loop id, name, x y z volume pitch f32.
   */
  public static final int SOUND = 8;

  /**
   * Type, x, y, z, data, all svarint.
   */
  public static final int EFFECT = 9;

  /**
   * X, y, z, face, all svarint.
   */
  public static final int HIT = 10;

  /**
   * X, y, z, stage, all svarint.
   */
  public static final int CRACK = 11;

  /**
   * X, y, z, block state id, flags, all svarint.
   *
   * <p>A block the client changed by itself.
   */
  public static final int BLOCK = 12;

  /**
   * Svarint line id, JSON.
   *
   * <p>A line as it was shown.
   */
  public static final int CHAT = 13;

  /**
   * U8 flags (bit 0 = rainbow), text.
   */
  public static final int ACTIONBAR = 14;

  /**
   * W, h, GUI scale varint, FOV setting f32, u8 view bob, render distance varint.
   */
  public static final int WINDOW = 15;

  /**
   * SHA-1 (20 bytes) or empty.
   */
  public static final int PACK = 16;

  /**
   * I64.
   *
   * <p>Only for tests.
   */
  public static final int SEED = 17;

  /**
   * U8 HighlightKind ordinal, ARGB u32, varint count, label.
   */
  public static final int MARK = 18;

  /**
   * U8 0 start, 1 stop, 2 pause, 3 resume.
   */
  public static final int TAKE = 19;

  /**
   * Empty.
   *
   * <p>The state is unknown until the next keyframe.
   */
  public static final int BREAK = 20;

  /**
   * Sub (start of the frame), varint stream id (0 = own microphone), name, u8 codec (1 =
   * {@code dev.replay.sound.ImaAdpcm}), then the codec's bytes.
   *
   * <p>Holds 20 ms of a voice at 48 kHz mono. Silent frames are left out.
   */
  public static final int VOICE = 21;

  /**
   * Varint id ({@code HudValues}), u8 1 = shown, then the text.
   *
   * <p>What a HUD module shows, written when it changes.
   */
  public static final int HUD = 22;

  private LogType() {}
}
