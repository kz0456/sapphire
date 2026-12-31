package dev.sui.hud.module;

import dev.sapphire.replay.HudValues;
import dev.sapphire.text.T;
import dev.sui.hud.AbstractHudModule;
import dev.sui.font.Fonts;
import dev.sui.font.SapphireFontRenderer;
import dev.sui.hud.Anchor;
import dev.sui.hud.Setting;
import dev.sui.media.CoverText;
import dev.sui.media.MediaSession;
import dev.sui.media.MediaSession.Song;
import dev.sui.media.WindowsMedia;
import dev.sui.render.Draw;
import dev.sui.sapphire.Gfx;
import java.awt.image.BufferedImage;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.ResourceLocation;

/**
 * Shows the track that is playing on the system.
 *
 * <p>The editor always uses an example.
 */
public final class MediaPlayerModule extends AbstractHudModule {
  private static final Song SAMPLE = new Song(new WindowsMedia.Track("Sample track", "Sample artist", 87000, 218000, true));
  private static final ResourceLocation COVER = new ResourceLocation("sapphire", "media/cover");
  private static final SapphireFontRenderer TITLE = Fonts.hudFace(8f, true);
  private static final SapphireFontRenderer ARTIST = Fonts.hudFace(7.5f, false);
  private static final SapphireFontRenderer TIME = Fonts.hudFace(6.5f, false);
  private final Setting.Toggle artwork = add(new Setting.Toggle("Show artwork", true, "Use cover art from the media app"));
  private final Setting.Toggle paused = add(new Setting.Toggle("Show when paused", true));
  private final Setting.Color progress = add(new Setting.Color("Progress color", 0xFF55AEFF));
  private final MediaSession session = new MediaSession();
  private BufferedImage lastCover;
  private DynamicTexture texture;
  private Song displayed;
  private String title, artist, time;
  private long lastSecond;
  private boolean hadCover, blockFont;

  public MediaPlayerModule() {
    super("Media player", false, Anchor.TOP_RIGHT, 0, 52, 132, 27);
    backgroundColor.makeDefault(0xD60A0E15);
    minecraftFont.makeDefault(false);
    textShadow.makeDefault(false);
    radius.makeDefault(4f);
    padding.makeDefault(6f);
  }

  /**
   * The song as it was written to the recording, and as it was read back by the replay.
   */
  private Song told, recorded;
  private String recordedText, recordedCover;

  /**
   * The position a replay takes the song to be at by now.
   */
  private double toldAt;

  @Override protected boolean offInReplay() { return true; }
  @Override protected int recordedAs() { return HudValues.SONG; }

  /**
   * Records the song, but only if it is on the screen.
   *
   * <p>Nobody sees what is playing while the HUD is hidden.
   */
  @Override protected void record(boolean shown) {
    Song song = shown && !mc.gameSettings.hideGUI && !mc.gameSettings.showDebugInfo ? session.current() : null;
    if (song == null) {
      HudValues.show(HudValues.SONG, null);
      HudValues.show(HudValues.COVER, null);
      return;
    }
    // the time runs on by itself in a replay, so it is only written again if it is not where it should be
    long now = song.elapsed(System.nanoTime());
    if (HudValues.shown(HudValues.SONG) == null) told = null;
    if (told != null && told.playing) toldAt += 50 * told.rate;
    if (told == null || song.playing != told.playing || song.duration != told.duration || song.rate != told.rate
        || Math.abs(now - toldAt) > 300 || !song.title.equals(told.title) || !song.artist.equals(told.artist)) {
      told = song;
      toldAt = now;
      HudValues.begin(HudValues.SONG, (song.playing ? "1 " : "0 ") + now + ' ' + song.duration + ' ' + song.rate + '\n' + song.title + '\n' + song.artist);
    }
    HudValues.show(HudValues.COVER, artwork.get() ? song.cover : null);
  }

  @Override protected void showRecorded(String value) {
    String cover = HudValues.replayed(HudValues.COVER);
    if (value.equals(recordedText) && (cover == null ? recordedCover == null : cover.equals(recordedCover))) return;
    String[] lines = value.split("\n", -1), numbers = lines[0].split(" ");
    BufferedImage picture = recorded != null && cover != null && cover.equals(recordedCover) ? recorded.artwork : CoverText.read(cover);
    recorded = new Song(lines[1], lines[2], Long.parseLong(numbers[1]), Long.parseLong(numbers[2]), numbers[0].equals("1"),
        Double.parseDouble(numbers[3]), picture);
    recordedText = value;
    recordedCover = cover;
  }

  @Override protected void replayJumped() {
    recorded = told = null;
    recordedText = recordedCover = null;
    clearTrack();
  }

  private Song song() {
    return recorded != null ? recorded : session.current();
  }

  @Override public void enabled(boolean value) {
    super.enabled(value);
    if (!value) clear();
  }

  private void clear() {
    session.stop();
    clearTrack();
  }

  private void clearTrack() {
    displayed = null;
    lastCover = null;
    title = artist = time = null;
  }

  @Override public void tick() {
    if (mc.theWorld == null || !shownOnHud()) clear();
    else {
      session.tick(artwork.get());
      if (displayed != null && session.current() == null) clearTrack();
    }
  }

  @Override protected boolean nothingToShow() {
    Song song = song();
    return song == null || (!song.playing && !paused.get());
  }

  @Override protected void draw(float partialTicks, boolean editor) {
    Song song = editor ? SAMPLE : song();
    if (song == null) return;
    boolean cover = artwork.get() && song.artwork != null;
    long position = editor ? song.position
        : song == recorded ? song.after(HudValues.exactAge(HudValues.SONG) * 50) : song.elapsed(System.nanoTime());
    float left = cover ? 31 : 0, width = contentWidth();
    float titleX = left + (song.playing ? 0 : 8);
    boolean block = minecraftFont.get() || SapphireFontRenderer.minecraft;
    if (song != displayed || position / 1000 != lastSecond || cover != hadCover || blockFont != block) {
      displayed = song;
      lastSecond = position / 1000;
      hadCover = cover;
      blockFont = block;
      time = song.duration > 0 ? clock(position) + " / " + clock(song.duration) : "";
      if (measure(TIME, time) > width - left) time = clock(position);
      if (measure(TIME, time) > width - left) time = "";
      title = fit(TITLE, song == SAMPLE ? T.t(song.title) : song.title, width - titleX);
      artist = fit(ARTIST, song == SAMPLE ? T.t(song.artist) : song.artist, width - left - measure(TIME, time) - 4);
    }
    if (cover) drawCover(song.artwork);
    if (!song.playing) {
      Draw.rounded(left, 1, left + 1.5f, 7, 0, 0xFF98C8FF);
      Draw.rounded(left + 3, 1, left + 4.5f, 7, 0, 0xFF98C8FF);
    }
    line(TITLE, title, titleX, 0, textColor.get());
    line(ARTIST, artist, left, 11, 0xFFC8CED6);
    if (song.duration > 0) {
      line(TIME, time, width - measure(TIME, time), 11, 0xFFDAE1ED);
      Draw.rounded(left, 24, width, 26, 1, 0xFF4E545D);
      float end = left + Math.round(2 * (width - left) * position / song.duration) * .5f;
      if (end > left) Draw.rounded(left, 24, end, 26, Math.min(1, (end - left) / 2),
          song.playing ? progress.get() : 0xFFAEBBC9);
    }
  }

  private void drawCover(BufferedImage cover) {
    if (lastCover != cover) {
      if (texture == null) {
        texture = new DynamicTexture(52, 52);
        mc.getTextureManager().loadTexture(COVER, texture);
      }
      cover.getRGB(0, 0, 52, 52, texture.getTextureData(), 0, 52);
      texture.updateDynamicTexture();
      lastCover = cover;
    }
    Gfx.texture(COVER, 0, 0, 26, 26, 0xFFFFFFFF);
  }

  private void line(SapphireFontRenderer font, String value, float x, float y, int color) {
    if (value.isEmpty()) return;
    if (blockFont) {
      text(value, x, y, color);
      return;
    }
    if (font == TITLE && chromaText.get()) color = chroma(color, x, y);
    float top = y + 3.5f - font.capMiddle(value);
    if (textShadow.get()) font.drawStringWithShadow(value, x, top, color);
    else font.drawString(value, x, top, color);
  }

  private int measure(SapphireFontRenderer font, String value) {
    return blockFont ? textWidth(value) : font.getStringWidth(value);
  }

  private String fit(SapphireFontRenderer font, String value, float width) {
    if (measure(font, value) <= width) return value;
    int low = 0, high = value.length();
    width -= measure(font, "...");
    if (width < 0) return "";
    while (low < high) {
      int mid = (low + high + 1) / 2;
      if (measure(font, value.substring(0, mid)) <= width) low = mid;
      else high = mid - 1;
    }
    return value.substring(0, low) + "...";
  }

  private static String clock(long millis) {
    long seconds = Math.max(0, millis / 1000);
    long minutes = seconds / 60;
    String prefix = minutes < 60 ? Long.toString(minutes) : minutes / 60 + ":" + two(minutes % 60);
    return prefix + ":" + two(seconds % 60);
  }

  private static String two(long value) {
    return value < 10 ? "0" + value : Long.toString(value);
  }
}
