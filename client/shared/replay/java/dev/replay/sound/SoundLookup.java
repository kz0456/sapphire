package dev.replay.sound;

import dev.replay.adapter.ResolvedSound;
import dev.replay.adapter.SoundAdapter;
import dev.replay.api.SoundGroup;
import dev.replay.mixin.sound.SoundEventAccessor;
import dev.replay.mixin.sound.SoundHandlerAccessor;
import dev.replay.mixin.sound.SoundManagerAccessor;
import java.io.IOException;
import java.io.InputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.ITickableSound;
import net.minecraft.client.audio.PositionedSound;
import net.minecraft.client.audio.SoundCategory;
import net.minecraft.client.audio.SoundEventAccessorComposite;
import net.minecraft.client.audio.SoundHandler;
import net.minecraft.client.audio.SoundPoolEntry;
import net.minecraft.util.ResourceLocation;

/**
 * The part of {@link SoundAdapter} that is the same for both versions of Minecraft.
 */
public abstract class SoundLookup implements SoundAdapter {
  protected abstract SoundPoolEntry pick(SoundEventAccessorComposite event);
  protected abstract void tick(ITickableSound sound);

  private static final class Entry {
    final SoundPoolEntry file;
    final SoundCategory category;

    Entry(SoundPoolEntry file, SoundCategory category) {
      this.file = file;
      this.category = category;
    }
  }

  private static SoundHandler handler() {
    return Minecraft.getMinecraft().getSoundHandler();
  }

  @Override
  public ResolvedSound resolve(ISound sound, long seed) {
    SoundEventAccessorComposite event = handler().getSound(sound.getSoundLocation());
    if (event == null) return null;
    ((SoundEventAccessor) event).sound$random().setSeed(seed);
    SoundPoolEntry file = pick(event);
    if (file == null || file == SoundHandler.missing_sound) return null;
    ResolvedSound r = new ResolvedSound();
    r.entry = new Entry(file, event.getSoundCategory());
    r.file = file.getSoundPoolEntryLocation();
    r.streamed = file.isStreamingSound();
    r.loop = sound.canRepeat() && sound.getRepeatDelay() == 0;
    r.attenuated = placed(sound);
    r.range = 16 * Math.max(1, sound.getVolume());
    r.group = group(event.getSoundCategory(), r.attenuated);
    state(sound, r);
    return r;
  }

  private static void state(ISound sound, ResolvedSound r) {
    Entry entry = (Entry) r.entry;
    SoundManagerAccessor manager = (SoundManagerAccessor) ((SoundHandlerAccessor) handler()).sound$manager();
    r.volume = manager.sound$volume(sound, entry.file, entry.category);
    r.pitch = manager.sound$pitch(sound, entry.file);
    r.x = sound.getXPosF();
    r.y = sound.getYPosF();
    r.z = sound.getZPosF();
  }

  @Override
  public boolean update(ISound sound, ResolvedSound now) {
    if (!(sound instanceof ITickableSound)) return true;
    ITickableSound moving = (ITickableSound) sound;
    tick(moving);
    if (moving.isDonePlaying()) return false;
    state(sound, now);
    return true;
  }

  public static SoundGroup group(SoundCategory category, boolean placed) {
    switch (category) {
      case MUSIC: return SoundGroup.MUSIC;
      case RECORDS: return SoundGroup.RECORDS;
      default:
    }
    if (!placed) return SoundGroup.INTERFACE;
    switch (category) {
      case WEATHER: return SoundGroup.WEATHER;
      case BLOCKS: return SoundGroup.BLOCKS;
      case MOBS: return SoundGroup.HOSTILE;
      case ANIMALS: return SoundGroup.NEUTRAL;
      case PLAYERS: return SoundGroup.PLAYERS;
      default: return SoundGroup.AMBIENT;
    }
  }

  @Override
  public InputStream open(ResourceLocation file) throws IOException {
    return Minecraft.getMinecraft().getResourceManager().getResource(file).getInputStream();
  }

  @Override
  public void play(String name, float x, float y, float z, float volume, float pitch, boolean ui) {
    handler().playSound(new LoggedSound(new ResourceLocation(name), x, y, z, volume, pitch, ui));
  }

  @Override
  public void stopAll() {
    handler().stopSounds();
  }

  @Override
  public boolean ready() {
    return ((SoundManagerAccessor) ((SoundHandlerAccessor) handler()).sound$manager()).sound$ready();
  }

  @Override
  public void pause(boolean paused) {
    if (paused) handler().pauseSounds();
    else handler().resumeSounds();
  }

  /**
   * Whether a sound has a place, unlike a click in a menu.
   *
   * <p>This is found by name, as the class file of 1.7.10 hides the type from the compiler.
   */
  public static boolean placed(ISound sound) {
    return !sound.getAttenuationType().name().equals("NONE");
  }

  @SuppressWarnings({"unchecked", "rawtypes"})
  private static <T> T named(T any, String name) {
    return (T) Enum.valueOf(((Enum) any).getDeclaringClass(), name);
  }

  /**
   * A sound that only the recorded client made.
   */
  private static final class LoggedSound extends PositionedSound {
    LoggedSound(ResourceLocation name, float x, float y, float z, float volume, float pitch, boolean ui) {
      super(name);
      this.volume = volume;
      this.pitch = pitch;
      xPosF = x;
      yPosF = y;
      zPosF = z;
      if (ui) attenuationType = named(attenuationType, "NONE");
    }
  }
}
