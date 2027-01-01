package dev.sui.hud.module;

import dev.sapphire.replay.HudValues;
import dev.sapphire.replay.ReplayState;
import dev.sapphire.text.T;
import dev.sui.hud.AbstractHudModule;
import dev.sui.font.Fonts;
import dev.sui.font.SapphireFontRenderer;
import dev.sui.gui.Glyphs;
import dev.sui.hud.Anchor;
import dev.sui.hud.HudCache;
import dev.sui.hud.HudSpace;
import dev.sui.hud.LayoutMath;
import dev.sui.hud.Setting;
import dev.sui.media.CoverText;
import dev.sui.media.MediaSession;
import dev.sui.media.MediaSession.Song;
import dev.sui.media.WindowsMedia;
import dev.sui.render.Draw;
import dev.sui.render.Shapes;
import dev.sui.sapphire.Gfx;
import java.awt.image.BufferedImage;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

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
  private final Setting.Toggle shadow = grouped("Shadow", add(new Setting.Toggle("Drop shadow", false, "A soft shadow around the box")));
  private final Setting.Color shadowColor = grouped("Shadow", adv(new Setting.Color("Shadow color", 0xA0000000, "Color and strength of the shadow")));
  private final Setting.Slider shadowSize = grouped("Shadow", adv(new Setting.Slider("Shadow size", 7, 2, 12, .5f, "How far the shadow reaches")));
  private final Setting.Toggle buttons = add(new Setting.Toggle("Song buttons", true, "Skip, pause and seek with the mouse while chat is open"));
  private final Setting.Toggle volume = add(new Setting.Toggle("Volume", true, "Changes the volume of the music app with the mouse while chat is open"));
  private final Setting.Key previousKey = grouped("Keys", add(new Setting.Key("Previous song key", 0, "Goes back to the previous song")));
  private final Setting.Key toggleKey = grouped("Keys", add(new Setting.Key("Play or pause key", 0, "Pauses or resumes the song")));
  private final Setting.Key nextKey = grouped("Keys", add(new Setting.Key("Next song key", 0, "Skips to the next song")));
  private final MediaSession session = new MediaSession();
  private BufferedImage lastCover;
  private DynamicTexture texture;
  private Song displayed;
  private String title, artist, time;
  private long lastSecond;
  private boolean hadCover, blockFont, hadButtons, hadVolume;

  /**
   * What the mouse can press, in the order the buttons are drawn.
   */
  private static final int NONE = -1, PREVIOUS = 0, TOGGLE = 1, NEXT = 2, BAR = 3, SPEAKER = 4, SLIDER = 5;

  /**
   * The width of a button's area and the size of its icon.
   */
  private static final float BUTTON = 12, ICON = 9;
  private int hovered = NONE;
  private boolean usable;

  /**
   * How much one step of the mouse wheel changes the volume.
   */
  private static final float STEP = .05f;

  /**
   * The volume while the slider is dragged, or -1.
   */
  private float dragged = -1;

  /**
   * The volume to go back to after muting.
   */
  private float loud = .5f;

  /**
   * The position of the mouse in the content of the box.
   */
  private float pointerX, pointerY;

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

  private boolean hasShadow() { return shadow.get() && frameBackground(); }

  @Override protected void drawBehind(float w, float h) {
    if (hasShadow()) Shapes.shadow(w, h, radius.get(), shadowSize.get(), shadowColor.get());
  }

  @Override protected float reach() { return hasShadow() ? Shapes.shadowReach(shadowSize.get()) : 0; }

  @Override protected boolean nothingToShow() {
    Song song = song();
    return song == null || (!song.playing && !paused.get() && !usable);
  }

  /**
   * Finds what the mouse is on.
   *
   * @return Whether the box looks different now.
   */
  public boolean pointerMoved(HudSpace space) {
    session.readsVolume(volume.get() && buttons.get());
    boolean now = enabled() && buttons.get() && !ReplayState.active && mc.currentScreen instanceof GuiChat && shownOnHud() && session.current() != null;
    int at = NONE;
    if (now) {
      LayoutMath.Box box = box(space);
      pointerX = (space.units(Mouse.getX()) - box.screenX(space)) / box.scale - pad();
      pointerY = (space.units(mc.displayHeight - 1 - Mouse.getY()) - box.screenY(space)) / box.scale - pad();
      at = at(session.current(), pointerX, pointerY);
      if (dragged >= 0) {
        if (!Mouse.isButtonDown(0)) dragged = -1;
        else {
          at = SLIDER;
          float volume = pointed(session.current());
          if (volume != dragged) {
            session.volume(dragged = volume);
            HudCache.dirty = true;
          }
        }
      }
    } else dragged = -1;
    boolean changed = now != usable || at != hovered;
    usable = now;
    hovered = at;
    return changed;
  }

  /**
   * Returns the left edge of the buttons, whose last icon ends where the time below it does.
   */
  private float firstButton() {
    return contentWidth() - 3 * BUTTON + Math.min(3, pad());
  }

  private int at(Song song, float x, float y) {
    float first = firstButton();
    if (y >= -pad() && y < 10 && x >= first && x < contentWidth() + pad()) {
      int button = Math.min(NEXT, (int) ((x - first) / BUTTON));
      return can(song, button) ? button : NONE;
    }
    if (song.volume >= 0 && y >= -pad() && y < 10 && x < first) {
      if (x >= first - BUTTON) return SPEAKER;
      // the slider stays open until the mouse leaves it
      if (x >= barLeft(song) - 2 && (hovered == SPEAKER || hovered == SLIDER)) return SLIDER;
    }
    return song.canSeek && y >= 20 && y < 27 + pad() && x >= barLeft(song) - 1 && x <= contentWidth() + 1 ? BAR : NONE;
  }

  /**
   * Returns the right edge of the volume slider, which takes the place of the title.
   */
  private float sliderEnd() {
    return firstButton() - BUTTON - 3;
  }

  /**
   * Returns the volume the mouse is on.
   */
  private float pointed(Song song) {
    float left = barLeft(song);
    return Math.round(100 * Math.max(0, Math.min(1, (pointerX - left) / (sliderEnd() - left)))) / 100f;
  }

  private static boolean can(Song song, int button) {
    return button == PREVIOUS ? song.canPrevious : button != NEXT || song.canNext;
  }

  private float barLeft(Song song) {
    return artwork.get() && song.artwork != null ? 31 : 0;
  }

  /**
   * Handles a left click while chat is open.
   */
  public boolean click() {
    Song song = session.current();
    if (!usable || song == null || hovered == NONE) return false;
    if (hovered == BAR) {
      float left = barLeft(song), part = (pointerX - left) / (contentWidth() - left);
      session.seek((long) (Math.max(0, Math.min(1, part)) * song.duration));
    } else if (hovered == SLIDER) session.volume(dragged = pointed(song));
    else if (hovered == SPEAKER) {
      if (song.volume > 0) loud = song.volume;
      session.volume(song.volume > 0 ? 0 : loud);
    } else press(hovered);
    HudCache.dirty = true;
    return true;
  }

  /**
   * Changes the volume with the mouse wheel while the mouse is on the box.
   *
   * @return Whether it was, and the chat should stay where it is.
   */
  public boolean wheel(int direction) {
    Song song = session.current();
    if (!usable || song == null || song.volume < 0 || dragged >= 0 || pointerX < -pad() || pointerX > contentWidth() + pad()
        || pointerY < -pad() || pointerY > contentHeight() + pad()) return false;
    session.volume(Math.max(0, Math.min(1, Math.round((song.volume + direction * STEP) * 100) / 100f)));
    HudCache.dirty = true;
    return true;
  }

  /**
   * Handles a key or mouse button pressed in the game.
   */
  public void key(int code) {
    if (code == 0 || !enabled() || ReplayState.active) return;
    if (code == previousKey.code()) press(PREVIOUS);
    else if (code == toggleKey.code()) press(TOGGLE);
    else if (code == nextKey.code()) press(NEXT);
  }

  private void press(int button) {
    if (button == PREVIOUS) session.previous();
    else if (button == NEXT) session.next();
    else session.toggle();
  }

  private void drawButtons(Song song) {
    float pixels = SapphireFontRenderer.hudPixels, x = firstButton();
    String[] icons = {"skip-back", song.playing ? "pause" : "play", "skip-forward"};
    for (int i = PREVIOUS; i <= NEXT; i++) {
      float left = x + i * BUTTON;
      if (hovered == i) Draw.rounded(left, -2, left + BUTTON, 10, 3, 0x30FFFFFF);
      Glyphs.draw(icons[i], left + (BUTTON - ICON) / 2, 4 - ICON / 2, ICON, !can(song, i) ? 0x50FFFFFF : hovered == i ? 0xFFFFFFFF : 0xFFDAE1ED, pixels);
    }
  }

  private void drawVolume(Song song, float left) {
    float pixels = SapphireFontRenderer.hudPixels, x = firstButton() - BUTTON;
    boolean open = hovered == SPEAKER || hovered == SLIDER;
    if (hovered == SPEAKER) Draw.rounded(x, -2, x + BUTTON, 10, 3, 0x30FFFFFF);
    Glyphs.draw(song.volume > 0 ? "volume-2" : "volume-x", x + (BUTTON - ICON) / 2, 4 - ICON / 2, ICON, open ? 0xFFFFFFFF : 0xFFDAE1ED, pixels);
    if (!open) return;
    float right = sliderEnd(), thick = hovered == SLIDER ? 1 : 0, end = left + Math.round(2 * (right - left) * song.volume) * .5f;
    Draw.rounded(left, 3 - thick, right, 5 + thick, 1 + thick, 0xFF4E545D);
    if (end > left) Draw.rounded(left, 3 - thick, end, 5 + thick, Math.min(1 + thick, (end - left) / 2), progress.get());
  }

  @Override protected void draw(float partialTicks, boolean editor) {
    Song song = editor ? SAMPLE : song();
    if (song == null) return;
    boolean cover = artwork.get() && song.artwork != null;
    long position = editor ? song.position
        : song == recorded ? song.after(HudValues.exactAge(HudValues.SONG) * 50) : song.elapsed(System.nanoTime());
    float left = cover ? 31 : 0, width = contentWidth();
    boolean pressable = usable && !editor && song != recorded;
    boolean volume = pressable && song.volume >= 0;
    // the play button already tells that the song is paused
    boolean mark = !song.playing && !pressable;
    float titleX = left + (mark ? 8 : 0);
    boolean block = minecraftFont.get() || SapphireFontRenderer.minecraft;
    if (song != displayed || position / 1000 != lastSecond || cover != hadCover || blockFont != block || pressable != hadButtons || volume != hadVolume) {
      hadVolume = volume;
      hadButtons = pressable;
      displayed = song;
      lastSecond = position / 1000;
      hadCover = cover;
      blockFont = block;
      time = song.duration > 0 ? clock(position) + " / " + clock(song.duration) : "";
      if (measure(TIME, time) > width - left) time = clock(position);
      if (measure(TIME, time) > width - left) time = "";
      title = fit(TITLE, song == SAMPLE ? T.t(song.title) : song.title, (volume ? firstButton() - BUTTON : pressable ? firstButton() : width) - titleX);
      artist = fit(ARTIST, song == SAMPLE ? T.t(song.artist) : song.artist, width - left - measure(TIME, time) - 4);
    }
    if (cover) drawCover(song.artwork);
    if (pressable) drawButtons(song);
    if (volume) drawVolume(song, left);
    if (mark) {
      Draw.rounded(left, 1, left + 1.5f, 7, 0, 0xFF98C8FF);
      Draw.rounded(left + 3, 1, left + 4.5f, 7, 0, 0xFF98C8FF);
    }
    if (!volume || hovered != SPEAKER && hovered != SLIDER) line(TITLE, title, titleX, 0, textColor.get());
    line(ARTIST, artist, left, 11, 0xFFC8CED6);
    if (song.duration > 0) {
      line(TIME, time, width - measure(TIME, time), 11, 0xFFDAE1ED);
      float thick = pressable && hovered == BAR ? 1 : 0;
      Draw.rounded(left, 24 - thick, width, 26 + thick, 1 + thick, 0xFF4E545D);
      float end = left + Math.round(2 * (width - left) * position / song.duration) * .5f;
      if (end > left) Draw.rounded(left, 24 - thick, end, 26 + thick, Math.min(1 + thick, (end - left) / 2),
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
      // the upload leaves the texture bound and its pixels hard, which looks rough at most sizes
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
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
