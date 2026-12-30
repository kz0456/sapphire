package dev.replay.ui;

import dev.replay.api.ExportProgress;
import dev.replay.api.Highlight;
import dev.replay.api.HighlightKind;
import dev.replay.api.LibraryItem;
import dev.replay.api.ReplayError;
import dev.sapphire.text.T;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Collection;
import java.util.Date;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * How times, sizes, names and errors are written.
 */
public final class Words {
  private Words() {}

  /**
   * Returns a length such as 1:05 or 1:02:03.
   */
  public static String length(int ticks) {
    int seconds = Math.max(0, Math.round(ticks / 20F));
    int hours = seconds / 3600;
    return hours > 0 ? hours + ":" + two(seconds / 60 % 60) + ":" + two(seconds % 60) : seconds / 60 + ":" + two(seconds % 60);
  }

  /**
   * Returns a time exact to the tick, such as 1:05.45.
   */
  public static String time(double ticks) {
    int at = Math.max(0, (int) Math.floor(ticks + 1e-6)), seconds = at / 20;
    String clock = seconds >= 3600 ? seconds / 3600 + ":" + two(seconds / 60 % 60) : String.valueOf(seconds / 60);
    return clock + ":" + two(seconds % 60) + "." + two(at % 20 * 5);
  }

  private static String two(int n) {
    return n < 10 ? "0" + n : String.valueOf(n);
  }

  /**
   * Returns seconds such as 1.5s or 30s.
   */
  public static String seconds(int ticks) {
    return T.f("%ss", ticks % 20 == 0 ? ticks / 20 : T.number(number(ticks / 20.0, 2)));
  }

  public static String number(double value, int digits) {
    String s = String.format(Locale.ROOT, "%." + digits + "f", value);
    if (s.indexOf('.') >= 0) s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
    return s.equals("-0") ? "0" : s;
  }

  /**
   * Returns a size counted the way Discord and shops do, where 1 MB is 1,000,000 bytes.
   */
  public static String bytes(long bytes) {
    if (bytes < 1000_000) return T.f("%s KB", Math.max(1, Math.round(bytes / 1000.0)));
    if (bytes < 1000_000_000L) return T.f("%s MB", T.number(number(bytes / 1e6, bytes < 10_000_000 ? 1 : 0)));
    return T.f("%s GB", T.number(number(bytes / 1e9, 1)));
  }

  /**
   * Returns the end of the path of a folder, such as "Videos\\Sapphire".
   */
  static String folder(File folder) {
    File above = folder.getParentFile();
    if (above == null) return folder.getPath();
    return above.getName().isEmpty() ? folder.getPath() : above.getName() + File.separator + folder.getName();
  }

  /**
   * Returns a rough duration such as "about 2 min".
   */
  public static String about(long seconds) {
    if (seconds < 5) return T.t("a few seconds");
    if (seconds < 55) return T.f("about %d s", Math.round(seconds / 5.0) * 5);
    if (seconds < 3300) return T.f("about %d min", Math.max(1, Math.round(seconds / 60.0)));
    return T.f("about %s h", T.number(number(seconds / 3600.0, 1)));
  }

  public static String left(long millis) {
    long s = Math.max(0, Math.round(millis / 1000.0));
    return s >= 3600 ? s / 3600 + ":" + two((int) (s / 60 % 60)) + ":" + two((int) (s % 60)) : s / 60 + ":" + two((int) (s % 60));
  }

  private static final SimpleDateFormat CLOCK = new SimpleDateFormat("HH:mm", Locale.ENGLISH);
  private static SimpleDateFormat day, year;
  private static int written = -1;

  public static String clock(long millis) {
    return CLOCK.format(new Date(millis));
  }

  /**
   * Returns the days since 1970 in the player's time zone, which is equal for two moments of the same day.
   */
  public static int day(long millis) {
    return (int) Math.floorDiv(millis + Calendar.getInstance().getTimeZone().getOffset(millis), 86_400_000L);
  }

  /**
   * Returns the heading for the clips of a day.
   */
  public static String dayName(long millis) {
    String name = date(millis);
    return Character.toUpperCase(name.charAt(0)) + name.substring(1);
  }

  private static String date(long millis) {
    int ago = day(System.currentTimeMillis()) - day(millis);
    if (ago == 0) return T.t("Today");
    if (ago == 1) return T.t("Yesterday");
    if (written != T.generation()) {
      // the order of day, month and year is part of the word lists too
      Locale locale = new Locale(T.language());
      day = new SimpleDateFormat(T.t("EEEE, MMM d"), locale);
      year = new SimpleDateFormat(T.t("MMM d, yyyy"), locale);
      written = T.generation();
    }
    Calendar then = Calendar.getInstance(), now = Calendar.getInstance();
    then.setTimeInMillis(millis);
    return (then.get(Calendar.YEAR) == now.get(Calendar.YEAR) ? day : year).format(new Date(millis));
  }

  public static String ago(long millis) {
    int days = day(System.currentTimeMillis()) - day(millis);
    return days == 0 ? T.f("today, %s", clock(millis)) : days == 1 ? T.f("yesterday, %s", clock(millis)) : date(millis);
  }

  private static final Map<String, String> SERVERS = new HashMap<>();
  static {
    String[][] known = {{"minemen", "Minemen"}, {"hypixel", "Hypixel"}, {"strafepvp", "StrafePvP"}, {"pvpland", "PvP Land"},
        {"bridger", "Bridger Land"}, {"blocksmc", "BlocksMC"}, {"mccentral", "MC Central"}, {"localhost", "Localhost"}};
    for (String[] one : known) SERVERS.put(one[0], one[1]);
  }

  private static final Map<String, String> NAMED = new java.util.concurrent.ConcurrentHashMap<>();

  /**
   * Returns the part of an address people call a server by.
   *
   * <p>This is remembered, as it is asked for every file in every frame.
   */
  public static String server(String address) {
    return address == null || address.isEmpty() ? T.t("Singleplayer") : NAMED.computeIfAbsent(address, Words::named);
  }

  private static String named(String address) {
    String host = address.toLowerCase(Locale.ROOT).replaceAll(":\\d+$", "");
    if (host.matches("[0-9.]+") || host.indexOf(':') >= 0) return host;
    String[] parts = host.split("\\.");
    String name = parts.length > 1 ? parts[parts.length - 2] : parts[0];
    for (Map.Entry<String, String> known : SERVERS.entrySet()) if (name.startsWith(known.getKey())) return known.getValue();
    return name.isEmpty() ? host : Character.toUpperCase(name.charAt(0)) + name.substring(1);
  }

  /**
   * Returns highlights such as "5 hit combo + kill" with combos first, or an empty string if there are none.
   *
   * @param hits The hits of the longest combo, or 0 if unknown.
   */
  public static String highlights(Map<HighlightKind, Integer> kinds, int hits) {
    StringBuilder out = new StringBuilder();
    for (HighlightKind kind : HighlightKind.values()) {
      Integer count = kinds.get(kind);
      if (count == null || count <= 0 || kind == HighlightKind.MARKER) continue;
      if (out.length() > 0) out.append(" + ");
      if (kind == HighlightKind.COMBO && hits > 0) out.append(T.f("%d hit combo", hits));
      else out.append(count == 1 ? kind(kind) : T.n(count, counted(kind)));
    }
    if (out.length() == 0) return "";
    out.setCharAt(0, Character.toUpperCase(out.charAt(0)));
    return out.toString();
  }

  public static String highlights(Collection<Highlight> list) {
    Map<HighlightKind, Integer> kinds = new EnumMap<>(HighlightKind.class);
    for (Highlight h : list) kinds.merge(h.kind, 1, Integer::sum);
    return highlights(kinds, hits(list));
  }

  public static int hits(Collection<Highlight> list) {
    int hits = 0;
    for (Highlight h : list) if (h.kind == HighlightKind.COMBO) hits = Math.max(hits, h.count);
    return hits;
  }

  public static String kind(HighlightKind kind) {
    switch (kind) {
      case COMBO: return T.t("combo");
      case KILL: return T.t("kill");
      case FINAL_KILL: return T.t("final kill");
      case BED: return T.t("bed break");
      default: return T.t("marker");
    }
  }

  private static String counted(HighlightKind kind) {
    switch (kind) {
      case COMBO: return "%d combo / %d combos";
      case KILL: return "%d kill / %d kills";
      case FINAL_KILL: return "%d final kill / %d final kills";
      case BED: return "%d bed break / %d bed breaks";
      default: return "%d marker / %d markers";
    }
  }

  /**
   * Returns the text of one mark on the timeline.
   */
  public static String highlight(Highlight h) {
    if (h.kind == HighlightKind.MARKER) return h.label.isEmpty() ? T.t("Marker") : h.label;
    if (h.kind == HighlightKind.COMBO && h.count > 1) return T.f("%d hit combo", h.count);
    String name = kind(h.kind);
    return Character.toUpperCase(name.charAt(0)) + name.substring(1);
  }

  public static int color(HighlightKind kind) {
    switch (kind) {
      case COMBO: return 0xFFFFB347;
      case KILL: return 0xFFFF6B6B;
      case FINAL_KILL: return 0xFFE57BFF;
      case BED: return 0xFF63D9E8;
      default: return 0xFFE6EAF2;
    }
  }

  /**
   * Returns the name the player gave an item, or what happened in it.
   */
  public static String title(LibraryItem item, int hits) {
    if (!item.name.isEmpty()) return item.name;
    if (item.health == LibraryItem.Health.UNREADABLE || item.health == LibraryItem.Health.NEWER_FORMAT)
      return item.id.toString().replaceAll("\\.srpl$", "");
    String what = item.kind == LibraryItem.Kind.RECORDING ? "" : highlights(item.highlights, hits);
    if (what.isEmpty()) what = item.kind == LibraryItem.Kind.RECORDING ? T.in("clips", "Recording") : T.t("Clip");
    return what + ", " + server(item.server) + ", " + clock(item.createdMillis);
  }

  /**
   * Returns the title without the server, for narrow places.
   */
  static String brief(LibraryItem item, int hits) {
    if (!item.name.isEmpty()) return item.name;
    String what = item.kind == LibraryItem.Kind.RECORDING ? T.in("clips", "Recording") : highlights(item.highlights, hits);
    return (what.isEmpty() ? T.t("Clip") : what) + ", " + clock(item.createdMillis);
  }

  public static String unusable(LibraryItem item) {
    switch (item.health) {
      case WRONG_VERSION: return item.gameVersion.isEmpty() ? T.t("From another version") : T.f("Made in %s", item.gameVersion);
      case NEWER_FORMAT: return T.t("Needs a newer Sapphire");
      case UNREADABLE: return T.t("Cannot be read");
      case DAMAGED: return T.t("Damaged");
      default: return T.t("Empty");
    }
  }

  /**
   * Returns an error as one short sentence without a full stop.
   */
  public static String error(ReplayError error) {
    if (error == null) return T.t("Something went wrong");
    switch (error.code) {
      case IO: return T.t("The file could not be read or written");
      case DISK_FULL: return T.t("The disk is full");
      case DISK_LOW: return T.t("The disk is almost full");
      case FILE_MISSING: return T.t("The file is gone");
      case FILE_DAMAGED: return T.t("The file is damaged");
      case FILE_EMPTY: return T.t("There is nothing in this file");
      case WRONG_VERSION: return T.t("This was recorded in another version of the game");
      case NEWER_FORMAT: return T.t("This was made with a newer Sapphire");
      case IN_WORLD: return T.t("Leave the world first");
      case NOT_IN_WORLD: return T.t("Join a world first");
      case NOTHING_BUFFERED: return T.t("Nothing to save yet");
      case BUSY: return T.t("Still busy with the last one");
      case ALREADY_RECORDING: return T.t("Already recording");
      case NAME_TAKEN: return T.t("That name is taken");
      case NAME_INVALID: return T.t("That name does not work");
      case IN_USE: return T.t("It is open right now");
      case MICROPHONE_FAILED: return T.t("The microphone does not work");
      case FFMPEG_MISSING: return T.t("ffmpeg is missing");
      case FFMPEG_FAILED: return T.t("ffmpeg stopped with an error");
      case NO_ENCODER: return T.t("No encoder on this PC can make this");
      case FORMAT_UNSUPPORTED: return T.t("This encoder cannot make that file type");
      case SIZE_UNSUPPORTED: return T.t("That size is too large for this encoder");
      case LIMIT_TOO_SMALL: return error.number > 0 ? T.f("Too long for this file size, it takes %s", bytes(error.number)) : T.t("Too long for this file size");
      case FORBIDDEN: return T.t("This server does not allow Clips");
      case DOWNLOAD_FAILED: return T.t("The download did not work");
      case HASH_MISMATCH: return T.t("The downloaded file is not the right one, it was thrown away");
      case PROJECT_EMPTY: return T.t("There is nothing to export yet");
      case PROJECT_DAMAGED: return T.t("This project is damaged");
      case NO_BIN: return T.t("The recycle bin cannot take it");
      case PACK_BROKEN: return T.t("A resource pack could not be loaded");
      case LOAD_TIMEOUT: return T.t("The replay took too long to load");
      default: return T.t("Something went wrong");
    }
  }

  /**
   * Returns what a replay could not show.
   */
  public static String problems(java.util.List<ReplayError> all) {
    return T.t("Some of the replay could not be shown.") + " " + error(all.get(all.size() - 1));
  }

  /**
   * Returns an error in two or three words, for the HUD.
   */
  public static String brief(ReplayError error) {
    if (error == null) return T.t("error");
    switch (error.code) {
      case DISK_FULL: return T.t("disk full");
      case DISK_LOW: return T.t("disk almost full");
      case NOT_IN_WORLD: return T.t("join a world first");
      case NOTHING_BUFFERED: return T.t("nothing to save yet");
      case BUSY: return T.t("still saving");
      case MICROPHONE_FAILED: return T.t("no microphone");
      default: return T.t("file error");
    }
  }

  static String warnings(java.util.Collection<ExportProgress.Warning> some) {
    StringBuilder all = new StringBuilder();
    for (ExportProgress.Warning one : some) all.append(all.length() == 0 ? "" : ". ").append(warning(one));
    return all.toString();
  }

  public static String warning(ExportProgress.Warning warning) {
    switch (warning) {
      case BLUR_UNAVAILABLE: return T.t("Without motion blur: this PC could not add it");
      case ENCODER_FELL_BACK: return T.t("The chosen encoder failed, another one was used");
      case SIMPLE_AUDIO: return T.t("The sound is simpler than in the game");
      case TERRAIN_INCOMPLETE: return T.t("Some terrain was still loading");
      default: return T.t("Clips whose file is missing are black");
    }
  }
}
