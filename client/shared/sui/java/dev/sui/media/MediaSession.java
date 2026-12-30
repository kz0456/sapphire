package dev.sui.media;

import dev.sapphire.replay.HudValues;
import dev.sui.social.SafeText;
import java.awt.image.BufferedImage;

/**
 * Reads the Windows media session.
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

    /**
     * The artwork for a recording, or null while nothing is recorded.
     */
    public final String cover;

    public Song(WindowsMedia.Track track) {
      this(track, null);
    }

    private Song(WindowsMedia.Track track, String cover) {
      this.cover = cover;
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
  }

  private void poll() {
    Thread owner = Thread.currentThread();
    BufferedImage written = null;
    String cover = null;
    try (WindowsMedia reader = new WindowsMedia()) {
      while (owner == worker && System.nanoTime() - requested < 2_500_000_000L) {
        WindowsMedia.Track track = reader.read(artwork);
        // this takes a while, so it is done here rather than on the client thread
        BufferedImage picture = track == null || !HudValues.recording ? null : track.artwork;
        if (picture != written) cover = picture == null ? null : CoverText.write(picture);
        written = picture;
        Song next = track == null ? null : new Song(track, cover);
        synchronized (this) {
          if (worker != owner) return;
          current = next == null || next.title.isEmpty() ? null : next;
        }
        Thread.sleep(1000);
      }
    } catch (InterruptedException stopped) {
      owner.interrupt();
    } catch (RuntimeException | LinkageError unavailable) {
      // the media service may be restarting or not available on this version of Windows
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
