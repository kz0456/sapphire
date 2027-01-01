package dev.sui.media;

import com.sun.jna.Function;
import com.sun.jna.NativeLibrary;
import com.sun.jna.Pointer;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URL;
import java.net.URLConnection;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Reads the media players of a Linux desktop over D-Bus (MPRIS) and controls the one that is shown.
 */
final class LinuxMedia implements MediaReader {
  private static final String PLAYERS = "org.mpris.MediaPlayer2.", BUS = "org.freedesktop.DBus";
  private static final int SESSION_BUS = 2, TIMEOUT_MS = 500;

  private static final String PLAYER = "org.mpris.MediaPlayer2.Player", PATH = "/org/mpris/MediaPlayer2";

  private Pointer bus;

  private final ShownPlayer player = new ShownPlayer();

  /**
   * The name that the shown player has for its track, and the one of the track read last.
   */
  private String shownTrack, readTrack;

  /**
   * The players that have a volume but ignore a new one, as browsers do.
   */
  private final Set<String> stubborn = new HashSet<>();

  /**
   * The volume last asked for, until it was seen whether the player took it.
   */
  private double asked = -1;
  private String askedPlayer;
  private long askedAt;
  private String coverUrl;
  private BufferedImage cover;
  private long retryCover;

  @Override
  public WindowsMedia.Track read(boolean includeArtwork) {
    if (!includeArtwork) {
      coverUrl = null;
      cover = null;
    }
    if (bus == null) {
      bus = Api.gio("g_bus_get_sync").invokePointer(new Object[] {SESSION_BUS, null, null});
      if (bus == null) return null;
      // the library ends the whole game with the bus otherwise
      Api.gio("g_dbus_connection_set_exit_on_close").invokeVoid(new Object[] {bus, 0});
    }
    if (Api.gio("g_dbus_connection_is_closed").invokeInt(new Object[] {bus}) != 0) {
      close();
      return null;
    }
    WindowsMedia.Track paused = null;
    try (Value reply = call(BUS, "/org/freedesktop/DBus", BUS, "ListNames", null); Value names = reply == null ? null : reply.child(0)) {
      if (names == null) return null;
      List<String> players = new ArrayList<>();
      for (int i = 0, count = names.size(); i < count; i++) {
        String name;
        try (Value value = names.child(i)) {
          name = value.text();
        }
        // this one only repeats the others
        if (name.startsWith(PLAYERS) && !name.equals(PLAYERS + "playerctld")) players.add(name);
      }
      if (player.holds()) {
        Map<String, Boolean> playing = new HashMap<>();
        for (String name : players) {
          WindowsMedia.Track track = track(name, false);
          if (track != null) playing.put(name, track.playing);
        }
        String held = player.pick(playing);
        if (held != null) players = Collections.singletonList(held);
      }
      for (String name : players) {
        WindowsMedia.Track track = track(name, includeArtwork);
        if (track == null) continue;
        if (track.playing || paused == null) {
          player.shown = name;
          shownTrack = readTrack;
        }
        if (track.playing) return track;
        if (paused == null) paused = track;
      }
    }
    return paused;
  }

  private WindowsMedia.Track track(String player, boolean includeArtwork) {
    try (Value reply = call(player, PATH, "org.freedesktop.DBus.Properties", "GetAll", "('" + PLAYER + "',)");
         Value all = reply == null ? null : reply.child(0);
         Value status = all == null ? null : all.get("PlaybackStatus");
         Value song = all == null ? null : all.get("Metadata")) {
      if (status == null || song == null) return null;
      boolean playing = status.text().equals("Playing");
      if (!playing && !status.text().equals("Paused")) return null;
      try (Value title = song.get("xesam:title"); Value artists = song.get("xesam:artist"); Value length = song.get("mpris:length");
           Value art = song.get("mpris:artUrl"); Value position = all.get("Position"); Value rate = all.get("Rate");
           Value id = song.get("mpris:trackid"); Value previous = all.get("CanGoPrevious"); Value next = all.get("CanGoNext");
           Value seek = all.get("CanSeek"); Value volume = all.get("Volume")) {
        if (title == null || title.text().isEmpty()) return null;
        long duration = length == null ? 0 : Math.max(0, (long) length.number() / 1000);
        long at = position == null ? 0 : Math.max(0, (long) position.number() / 1000);
        double speed = rate == null || !playing || rate.number() <= 0 ? 1 : rate.number();
        readTrack = id == null ? "" : id.text();
        BufferedImage picture = includeArtwork && art != null ? artwork(art.text()) : null;
        return new WindowsMedia.Track(title.text(), artists == null ? "" : artists.joined(), duration > 0 ? Math.min(at, duration) : at, duration,
            playing, picture, speed, yes(previous), yes(next), yes(seek) && readTrack.matches("(/[A-Za-z0-9_]+)+"),
            volume == null || !Volume.read ? -1 : volume(player, volume.number()));
      }
    }
  }

  private static boolean yes(Value value) { return value != null && value.number() != 0; }

  private float volume(String player, double now) {
    if (asked >= 0 && player.equals(askedPlayer) && System.nanoTime() - askedAt > 1_000_000_000L) {
      if (Math.abs(now - asked) > 0.02) stubborn.add(player);
      asked = -1;
    }
    return stubborn.contains(player) ? -1 : (float) Math.max(0, Math.min(1, now));
  }

  @Override
  public void control(Control control, long value) {
    if (bus == null || player.shown == null) return;
    player.hold();
    if (control == Control.VOLUME) {
      asked = value / 1000.0;
      askedPlayer = player.shown;
      askedAt = System.nanoTime();
      Value reply = call(player.shown, PATH, "org.freedesktop.DBus.Properties", "Set",
          "('" + PLAYER + "', 'Volume', <" + String.format(Locale.ROOT, "%.3f", asked) + ">)");
      if (reply == null) stubborn.add(player.shown);
      else reply.close();
      return;
    }
    String method = control == Control.NEXT ? "Next" : control == Control.PREVIOUS ? "Previous" : control == Control.TOGGLE ? "PlayPause" : "SetPosition";
    Value reply = call(player.shown, PATH, PLAYER, method,
        control == Control.SEEK ? "(objectpath '" + shownTrack + "', int64 " + value * 1000 + ")" : null);
    if (reply != null) reply.close();
  }

  private Value call(String name, String path, String owner, String method, String arguments) {
    Pointer values = arguments == null ? null : Api.glib("g_variant_parse").invokePointer(new Object[] {null, arguments, null, null, null});
    try {
      return Value.of(Api.gio("g_dbus_connection_call_sync").invokePointer(
          new Object[] {bus, name, path, owner, method, values, null, 0, TIMEOUT_MS, null, null}));
    } finally {
      if (values != null) Api.glib("g_variant_unref").invokeVoid(new Object[] {values});
    }
  }

  private BufferedImage artwork(String url) {
    long now = System.nanoTime();
    if (url.equals(coverUrl) && (cover != null || now - retryCover < 0)) return cover;
    coverUrl = url;
    cover = null;
    retryCover = now + 15_000_000_000L;
    try {
      byte[] bytes = null;
      if (url.startsWith("file://")) {
        java.nio.file.Path file = Paths.get(URI.create(url));
        if (Files.size(file) <= CoverPicture.LIMIT) bytes = Files.readAllBytes(file);
      } else if (url.startsWith("https://")) {
        bytes = download(url);
      }
      if (bytes != null) cover = CoverPicture.decode(bytes);
    } catch (IOException | RuntimeException ignored) {
      // a missing or unsupported cover does not hide the track
    }
    return cover;
  }

  private static byte[] download(String url) throws IOException {
    URLConnection connection = new URL(url).openConnection();
    connection.setConnectTimeout(1000);
    connection.setReadTimeout(1000);
    try (InputStream in = connection.getInputStream()) {
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      byte[] buffer = new byte[8192];
      for (int n; (n = in.read(buffer)) > 0; ) {
        out.write(buffer, 0, n);
        if (out.size() > CoverPicture.LIMIT) return null;
      }
      return out.toByteArray();
    }
  }

  @Override
  public void close() {
    if (bus != null) Api.gobject("g_object_unref").invokeVoid(new Object[] {bus});
    bus = null;
  }

  private static final class Api {
    private static final NativeLibrary GIO = NativeLibrary.getInstance("libgio-2.0.so.0"), GLIB = NativeLibrary.getInstance("libglib-2.0.so.0"),
        GOBJECT = NativeLibrary.getInstance("libgobject-2.0.so.0");

    static Function gio(String name) { return GIO.getFunction(name); }

    static Function glib(String name) { return GLIB.getFunction(name); }

    static Function gobject(String name) { return GOBJECT.getFunction(name); }
  }

  /**
   * Owns one value of a D-Bus reply.
   */
  private static final class Value implements AutoCloseable {
    private final Pointer pointer;

    private Value(Pointer pointer) { this.pointer = pointer; }

    static Value of(Pointer pointer) { return pointer == null ? null : new Value(pointer); }

    private String type() {
      return Api.glib("g_variant_get_type_string").invokePointer(new Object[] {pointer}).getString(0);
    }

    int size() {
      return Api.glib("g_variant_n_children").invokeInt(new Object[] {pointer});
    }

    Value child(int index) {
      return of(Api.glib("g_variant_get_child_value").invokePointer(new Object[] {pointer, (long) index}));
    }

    Value get(String key) {
      return type().equals("a{sv}") ? of(Api.glib("g_variant_lookup_value").invokePointer(new Object[] {pointer, key, null})) : null;
    }

    String text() {
      if (!type().equals("s") && !type().equals("o")) return "";
      byte[] text = Api.glib("g_variant_get_string").invokePointer(new Object[] {pointer, null}).getByteArray(0, textLength());
      return new String(text, java.nio.charset.StandardCharsets.UTF_8).trim();
    }

    private int textLength() {
      // the size counts the closing zero
      return (int) Api.glib("g_variant_get_size").invokeLong(new Object[] {pointer}) - 1;
    }

    String joined() {
      if (!type().equals("as")) return text();
      StringBuilder all = new StringBuilder();
      for (int i = 0, count = size(); i < count; i++)
        try (Value value = child(i)) {
          if (!value.text().isEmpty()) all.append(all.length() == 0 ? "" : ", ").append(value.text());
        }
      return all.toString();
    }

    double number() {
      switch (type()) {
        case "x": return Api.glib("g_variant_get_int64").invokeLong(new Object[] {pointer});
        case "t": return Api.glib("g_variant_get_uint64").invokeLong(new Object[] {pointer});
        case "i": return Api.glib("g_variant_get_int32").invokeInt(new Object[] {pointer});
        case "u": return Api.glib("g_variant_get_uint32").invokeInt(new Object[] {pointer});
        case "d": return Api.glib("g_variant_get_double").invokeDouble(new Object[] {pointer});
        case "b": return Api.glib("g_variant_get_boolean").invokeInt(new Object[] {pointer});
        default: return 0;
      }
    }

    @Override public void close() {
      Api.glib("g_variant_unref").invokeVoid(new Object[] {pointer});
    }
  }
}
