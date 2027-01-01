package dev.sui.media;

import dev.sapphire.replay.HudValues;
import dev.sui.social.SafeText;
import java.awt.image.BufferedImage;

/**
 * Reads and controls the media session of the system.
 *
 * <p>One worker owns the session, and the game only sees immutable snapshots.
 */
public final class MediaSession {
  public static final class Song {
    public final String title, artist;
    public final long position, duration, sampled;
    public final boolean playing;
    public final double rate;
    public final BufferedImage artwork;
    public final boolean canPrevious, canNext, canSeek;

    /**
     * The volume of the player from 0 to 1, or -1 if it cannot be changed.
     */
    public final float volume;

    /**
     * The artwork for a recording, or null while nothing is recorded.
     */
    public final String cover;

    public Song(WindowsMedia.Track track) {
      this(track, null);
    }

    private Song(WindowsMedia.Track track, String cover) {
      this.cover = cover;
      volume = track.volume;
      canPrevious = track.previous;
      canNext = track.next;
      canSeek = track.seek && track.durationMs > 0;
      title = SafeText.safeText(track.title, 160);
      artist = SafeText.safeText(track.artist, 120);
      position = track.positionMs;
      duration = track.durationMs;
      playing = track.playing;
      rate = track.playbackRate;
      artwork = track.artwork;
      sampled = System.nanoTime();
    }

    /**
     * Create a song from a recording.
     */
    public Song(String title, String artist, long position, long duration, boolean playing, double rate, BufferedImage artwork) {
      this.title = SafeText.safeText(title, 160);
      this.artist = SafeText.safeText(artist, 120);
      this.position = position;
      this.duration = duration;
      this.playing = playing;
      this.rate = rate;
      this.artwork = artwork;
      cover = null;
      sampled = 0;
      canPrevious = canNext = canSeek = false;
      volume = -1;
    }

    private Song(Song song, boolean playing, long position, float volume) {
      this.volume = volume;
      title = song.title;
      artist = song.artist;
      duration = song.duration;
      rate = song.rate;
      artwork = song.artwork;
      cover = song.cover;
      canPrevious = song.canPrevious;
      canNext = song.canNext;
      canSeek = song.canSeek;
      this.playing = playing;
      this.position = position;
      sampled = System.nanoTime();
    }

    public long elapsed(long now) {
      return after(Math.max(0, now - sampled) / 1_000_000.0);
    }

    public long after(double millis) {
      double delta = playing ? millis * rate : 0;
      long value = Math.max(0, (long) (position + delta));
      return duration > 0 ? Math.min(duration, value) : value;
    }
  }

  private volatile Song current;
  private volatile boolean artwork;
  private volatile Thread worker;
  private volatile long requested, retry;

  /**
   * The time between two reads, and how soon and how often the song is read again after it was controlled.
   */
  private static final long POLL_MS = 1000, SOON_MS = 250;
  private static final int SOON = 5;

  private static final class Order {
    final MediaReader.Control control;
    final long value;

    Order(MediaReader.Control control, long value) {
      this.control = control;
      this.value = value;
    }
  }

  private final java.util.concurrent.LinkedBlockingQueue<Order> orders = new java.util.concurrent.LinkedBlockingQueue<>();

  public void previous() { order(MediaReader.Control.PREVIOUS, 0); }
  public void next() { order(MediaReader.Control.NEXT, 0); }

  public synchronized void toggle() {
    Song song = current();
    if (song == null) return;
    order(MediaReader.Control.TOGGLE, 0);
    // shown at once, as the player takes a moment
    current = new Song(song, !song.playing, song.elapsed(System.nanoTime()), song.volume);
  }

  public synchronized void seek(long position) {
    Song song = current();
    if (song == null || !song.canSeek) return;
    order(MediaReader.Control.SEEK, position);
    current = new Song(song, song.playing, position, song.volume);
  }

  /**
   * Sets whether the volume of the player is read. Without it, a song has none and it cannot be changed.
   */
  public void readsVolume(boolean reads) { MediaReader.Volume.read = reads; }

  /**
   * Changes the volume of the player, which is not the one of the whole system.
   */
  public synchronized void volume(float volume) {
    Song song = current();
    if (song == null || song.volume < 0) return;
    // only the last one counts while it is dragged
    orders.removeIf(order -> order.control == MediaReader.Control.VOLUME);
    order(MediaReader.Control.VOLUME, Math.round(volume * 1000));
    current = new Song(song, song.playing, song.elapsed(System.nanoTime()), volume);
  }

  private boolean changesVolume() {
    for (Order order : orders) if (order.control == MediaReader.Control.VOLUME) return true;
    return false;
  }

  private void order(MediaReader.Control control, long value) {
    if (worker != null && orders.size() < 8) orders.add(new Order(control, value));
  }

  public Song current() {
    Song song = current;
    return song != null && System.nanoTime() - song.sampled < 4_000_000_000L ? song : null;
  }

  public synchronized void tick(boolean includeArtwork) {
    artwork = includeArtwork;
    requested = System.nanoTime();
    if (worker != null || (retry != 0 && requested - retry < 0)) return;
    worker = new Thread(this::poll, "Sapphire media");
    worker.setDaemon(true);
    worker.start();
  }

  public synchronized void stop() {
    if (worker != null) worker.interrupt();
    worker = null;
    current = null;
    orders.clear();
  }

  private void poll() {
    Thread owner = Thread.currentThread();
    BufferedImage written = null;
    String cover = null;
    int soon = 0;
    try (MediaReader reader = MediaReader.open()) {
      while (owner == worker && System.nanoTime() - requested < 2_500_000_000L) {
        WindowsMedia.Track track = reader.read(artwork);
        // this takes a while, so it is done here rather than on the client thread
        BufferedImage picture = track == null || !HudValues.recording ? null : track.artwork;
        if (picture != written) cover = picture == null ? null : CoverText.write(picture);
        written = picture;
        Song next = track == null ? null : new Song(track, cover);
        synchronized (this) {
          if (worker != owner) return;
          // this was read before the player heard of its new volume
          if (next != null && current != null && changesVolume()) next = new Song(next, next.playing, next.position, current.volume);
          current = next == null || next.title.isEmpty() ? null : next;
        }
        Order order = orders.poll(soon > 0 ? SOON_MS : POLL_MS, java.util.concurrent.TimeUnit.MILLISECONDS);
        soon--;
        while (order != null) {
          soon = SOON;
          try {
            reader.control(order.control, order.value);
          } catch (RuntimeException refused) {
            // the player may just have closed, which the next read finds out
          }
          order = orders.poll(SOON_MS, java.util.concurrent.TimeUnit.MILLISECONDS);
        }
      }
    } catch (InterruptedException stopped) {
      owner.interrupt();
    } catch (RuntimeException | LinkageError unavailable) {
      // the media service may be restarting or not available on this system
      if (worker == owner) retry = System.nanoTime() + 15_000_000_000L;
    } finally {
      synchronized (this) {
        if (worker == owner) {
          current = null;
          worker = null;
        }
      }
    }
  }
}
