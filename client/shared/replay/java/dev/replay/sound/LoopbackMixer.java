package dev.replay.sound;

import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.util.IdentityHashMap;
import java.util.Map;
import org.lwjgl.openal.AL10;

/**
 * Mixes with OpenAL Soft without a sound card, which sounds like the live game.
 *
 * <p>The context is only current on this thread, so the game's own sound goes on. The device functions only exist in LWJGL
 * 3, which the mod is not compiled against.
 */
final class LoopbackMixer implements Mixer {
  private static final int[] ATTRIBUTES = {
    0x1990, 0x1501,                              // ALC_FORMAT_CHANNELS_SOFT, stereo
    0x1991, 0x1406,                              // ALC_FORMAT_TYPE_SOFT, float
    0x1007, RATE,                                // ALC_FREQUENCY
    0x1010, 1024,                                // ALC_MONO_SOURCES
    0x1011, 64,                                  // ALC_STEREO_SOURCES
    0x1992, 1,                                   // ALC_HRTF_SOFT, or a sound beside the head is silent in the other ear
    0x199A, 0,                                   // ALC_OUTPUT_LIMITER_SOFT
    0
  };
  private static final int AL_SOURCE_RELATIVE = 0x202, AL_SAMPLE_OFFSET = 0x1025, AL_DIRECT_CHANNELS = 0x1033;

  private final Method render, destroy, closeDevice, threadContext, threadCapabilities;
  private long device;
  private long context;
  private FloatBuffer samples = floats(4096);
  private final FloatBuffer look = floats(6);
  private final Map<Pcm, Integer> buffers = new IdentityHashMap<>();
  private final Map<Integer, Boolean> sources = new java.util.HashMap<>();

  LoopbackMixer() throws ReflectiveOperationException {
    Class<?> loopback = Class.forName("org.lwjgl.openal.SOFTLoopback"), alc = Class.forName("org.lwjgl.openal.ALC10");
    Class<?> caps = Class.forName("org.lwjgl.openal.ALCapabilities"), deviceCaps = Class.forName("org.lwjgl.openal.ALCCapabilities");
    Class<?> al = Class.forName("org.lwjgl.openal.AL");
    render = loopback.getMethod("alcRenderSamplesSOFT", long.class, FloatBuffer.class, int.class);
    destroy = alc.getMethod("alcDestroyContext", long.class);
    closeDevice = alc.getMethod("alcCloseDevice", long.class);
    threadContext = Class.forName("org.lwjgl.openal.EXTThreadLocalContext").getMethod("alcSetThreadContext", long.class);
    threadCapabilities = al.getMethod("setCurrentThread", caps);
    try {
      device = (Long) loopback.getMethod("alcLoopbackOpenDeviceSOFT", ByteBuffer.class).invoke(null, (Object) null);
      if (device == 0) throw new IllegalStateException("No loopback device");
      Object known = Class.forName("org.lwjgl.openal.ALC").getMethod("createCapabilities", long.class).invoke(null, device);
      IntBuffer attributes = ByteBuffer.allocateDirect(ATTRIBUTES.length * 4).order(ByteOrder.nativeOrder()).asIntBuffer();
      attributes.put(ATTRIBUTES).flip();
      context = (Long) alc.getMethod("alcCreateContext", long.class, IntBuffer.class).invoke(null, device, attributes);
      if (context == 0) throw new IllegalStateException("No loopback context");
      if (!(Boolean) threadContext.invoke(null, context)) throw new IllegalStateException("The context cannot be used");
      threadCapabilities.invoke(null, al.getMethod("createCapabilities", deviceCaps).invoke(null, known));
      AL10.alGetError();
      AL10.alListener3f(AL10.AL_POSITION, 0, 0, 0);
    } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
      close();
      throw e;
    }
  }

  private static FloatBuffer floats(int n) {
    return ByteBuffer.allocateDirect(n * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
  }

  private int buffer(Pcm pcm) {
    Integer known = buffers.get(pcm);
    if (known != null) return known;
    int buffer = AL10.alGenBuffers();
    ShortBuffer data = ByteBuffer.allocateDirect(pcm.data.length * 2).order(ByteOrder.nativeOrder()).asShortBuffer();
    data.put(pcm.data).flip();
    AL10.alBufferData(buffer, pcm.channels == 1 ? AL10.AL_FORMAT_MONO16 : AL10.AL_FORMAT_STEREO16, data, pcm.rate);
    buffers.put(pcm, buffer);
    return buffer;
  }

  @Override
  public Object add(Pcm pcm, boolean loop, double offsetSeconds, float gain, float pitch, float[] place) {
    int source = AL10.alGenSources();
    if (AL10.alGetError() != 0 || source == 0) return null;
    AL10.alSourcei(source, AL10.AL_BUFFER, buffer(pcm));
    AL10.alSourcei(source, AL10.AL_LOOPING, loop ? 1 : 0);
    AL10.alSourcei(source, AL_SOURCE_RELATIVE, 0);
    // the distance is already part of the gain, as in the game
    AL10.alSourcef(source, AL10.AL_ROLLOFF_FACTOR, 0);
    AL10.alSourcef(source, AL10.AL_MAX_GAIN, 16);
    if (pcm.channels == 2) AL10.alSourcei(source, AL_DIRECT_CHANNELS, 1);
    int offset = (int) Math.round(offsetSeconds * pcm.rate);
    if (offset > 0) AL10.alSourcei(source, AL_SAMPLE_OFFSET, loop ? offset % pcm.frames() : Math.min(offset, pcm.frames() - 1));
    set(source, gain, pitch, place);
    AL10.alSourcePlay(source);
    if (AL10.alGetError() != 0) {
      AL10.alDeleteSources(source);
      return null;
    }
    sources.put(source, true);
    return source;
  }

  @Override
  public void set(Object source, float gain, float pitch, float[] place) {
    int id = (Integer) source;
    AL10.alSourcef(id, AL10.AL_GAIN, gain);
    AL10.alSourcef(id, AL10.AL_PITCH, pitch);
    if (place == null) {
      AL10.alSourcei(id, AL_SOURCE_RELATIVE, 1);
      AL10.alSource3f(id, AL10.AL_POSITION, 0, 0, 0);
    } else {
      AL10.alSource3f(id, AL10.AL_POSITION, place[0], place[1], place[2]);
    }
  }

  @Override
  public void remove(Object source) {
    int id = (Integer) source;
    if (sources.remove(id) == null) return;
    AL10.alSourceStop(id);
    AL10.alDeleteSources(id);
  }

  @Override
  public void turn(float[] forward, float[] up) {
    look.clear();
    look.put(forward).put(up).flip();
    AL10.alListener(AL10.AL_ORIENTATION, look);
  }

  @Override
  public void render(float[] out, int frames) {
    if (samples.capacity() < frames * 2) samples = floats(frames * 2);
    samples.clear();
    call(render, device, samples, frames);
    samples.get(out, 0, frames * 2);
  }

  private static void call(Method method, Object... arguments) {
    try {
      method.invoke(null, arguments);
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException(e);
    }
  }

  @Override
  public void close() {
    if (context != 0) {
      for (Integer source : new java.util.ArrayList<>(sources.keySet())) remove(source);
      for (Integer buffer : buffers.values()) AL10.alDeleteBuffers(buffer);
      buffers.clear();
      call(threadContext, 0L);
      call(threadCapabilities, (Object) null);
      call(destroy, context);
      context = 0;
    }
    if (device != 0) call(closeDevice, device);
    device = 0;
  }
}
