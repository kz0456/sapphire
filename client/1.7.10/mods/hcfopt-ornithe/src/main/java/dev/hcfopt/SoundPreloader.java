package dev.hcfopt;

import net.minecraft.client.audio.ISoundEventAccessor;
import net.minecraft.client.audio.SoundEventAccessor;
import net.minecraft.client.audio.SoundEventAccessorComposite;
import net.minecraft.client.audio.SoundManager;
import net.minecraft.client.audio.SoundPoolEntry;
import net.minecraft.util.ResourceLocation;
import paulscode.sound.ICodec;
import paulscode.sound.SoundBuffer;
import paulscode.sound.SoundSystem;
import paulscode.sound.SoundSystemConfig;
import paulscode.sound.codecs.CodecJOrbis;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.URL;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Decodes every sound that is not streamed on a separate thread once the sound system is up, and hands the PCM to
 * paulscode.
 *
 * <p>paulscode decodes a sound the first time it plays, while holding a lock that every call from the game thread also
 * takes. The first hit, step or bow sound of a fight then holds up a tick.
 *
 * <p>The decode uses the same codec, settings and identifier as paulscode, outside the lock. Sounds are queued one at a
 * time, so the command thread never holds the lock for long.
 */
public final class SoundPreloader {
    private static volatile SoundSystem started;
    private static volatile SoundSystem finished;
    private static Field systemField;

    private static Method urlMethod;
    private static boolean failed;

    private SoundPreloader() {
    }

    /**
     * Exposes the {@code loaded} flag of the SoundManager.
     */
    public interface Loaded {
        boolean hcfopt$loaded();
    }

    private interface Source {
        /**
         * Whether this is still the live, loaded sound system.
         */
        boolean current(SoundSystem system);

        URL url(ResourceLocation location);
    }

    /**
     * Whether every sound of the current sound system that is not streamed is decoded and handed to paulscode.
     *
     * <p>Used by the warm-up run. The preload starts by itself on the first sound update.
     */
    public static boolean allSoundsDecoded() {
        SoundSystem system = started;
        return system != null && finished == system;
    }

    /**
     * Returns true once per new sound system instance.
     *
     * <p>Must be called on the game thread, on every sound update.
     */
    public static boolean wanted(SoundManager manager) {
        if (failed || !HcfOptMod.config().masterEnabled) return false;
        try {
            SoundSystem system = system(manager);
            return system != null && system != started;
        } catch (Throwable t) {
            failed = true;
            HcfOptMod.problemOnce("sound preloader layout", t);
            return false;
        }
    }

    private static SoundSystem system(SoundManager manager) throws Exception {
        if (systemField == null) {
            Field system = null;
            Method url = null;
            for (Field field : SoundManager.class.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())) continue;
                if (SoundSystem.class.isAssignableFrom(field.getType())) {
                    if (system != null) throw new IllegalStateException("two sound system fields");
                    system = field;
                }
            }
            for (Method method : SoundManager.class.getDeclaredMethods()) {
                if (Modifier.isStatic(method.getModifiers()) && method.getReturnType() == URL.class
                        && method.getParameterTypes().length == 1 && method.getParameterTypes()[0] == ResourceLocation.class) {
                    url = method;
                }
            }
            if (system == null || url == null) throw new IllegalStateException("sound manager layout");
            system.setAccessible(true);
            url.setAccessible(true);
            urlMethod = url;
            systemField = system;
        }
        return (SoundSystem) systemField.get(manager);
    }

    /**
     * Starts decoding every sound of the registry that is not streamed.
     *
     * <p>Must be called on the game thread.
     */
    public static void start(final SoundManager manager, Iterable<?> events) throws Exception {
        final SoundSystem system = system(manager);
        if (system == null || system == started) return;
        started = system;
        final Map<String, ResourceLocation> wanted = new LinkedHashMap<String, ResourceLocation>();
        for (Object event : events) {
            if (!(event instanceof SoundEventAccessorComposite)) continue;
            for (Object accessor : pool((SoundEventAccessorComposite) event)) {
                if (!(accessor instanceof SoundEventAccessor)) continue;
                SoundPoolEntry entry = ((SoundEventAccessor) accessor).m_01622548();
                if (entry == null || entry.isStreamingSound()) continue;
                ResourceLocation location = entry.getSoundPoolEntryLocation();
                wanted.put(location.toString(), location);
            }
        }
        final Source source = new Source() {
            @Override
            public boolean current(SoundSystem candidate) {
                try {
                    return ((Loaded) manager).hcfopt$loaded() && systemField.get(manager) == candidate;
                } catch (Throwable t) {
                    return false;
                }
            }

            @Override
            public URL url(ResourceLocation location) {
                try {
                    return (URL) urlMethod.invoke(null, location);
                } catch (Throwable t) {
                    return null;
                }
            }
        };
        Thread thread = new Thread(new Runnable() {
            @Override
            public void run() {
                preload(system, wanted, source);
            }
        }, "Sapphire sound preloader");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY + 1);
        thread.start();
    }
    private static List<?> pool(SoundEventAccessorComposite composite) {
        List<ISoundEventAccessor> pool = ((PoolAccess) composite).hcfopt$pool();
        return pool == null ? new ArrayList<Object>() : new ArrayList<Object>(pool);
    }

    /**
     * Exposes the sounds of a SoundEventAccessorComposite.
     */
    public interface PoolAccess {
        List<ISoundEventAccessor> hcfopt$pool();
    }

    /**
     * A codec that can write successive packets into one buffer owned by the preloader.
     */
    public interface BufferedCodec {
        SoundBuffer hcfopt$readAll(PcmBuffer pcm);
    }

    public static final class PcmBuffer extends ByteArrayOutputStream {
        public void discardPage(int start) {
            count = start;
        }
    }

    private static void preload(SoundSystem system, Map<String, ResourceLocation> wanted, Source source) {
        long start = System.nanoTime();
        long bytes = 0;
        int count = 0;
        PcmBuffer pcm = new PcmBuffer();
        try {
            for (Map.Entry<String, ResourceLocation> sound : wanted.entrySet()) {
                if (!source.current(system)) return;
                String identifier = sound.getKey();
                ICodec codec = SoundSystemConfig.getCodec(identifier);
                if (codec == null) continue;
                SoundBuffer buffer;
                try {
                    codec.reverseByteOrder(true);
                    URL url = source.url(sound.getValue());
                    if (url == null || !codec.initialize(url)) continue;
                    buffer = codec instanceof BufferedCodec && codec.getClass() == CodecJOrbis.class
                            ? ((BufferedCodec) codec).hcfopt$readAll(pcm) : codec.readAll();
                } catch (Throwable t) {
                    // left for paulscode to load and report
                    continue;
                } finally {
                    try {
                        codec.cleanup();
                    } catch (Throwable ignored) {
                        // a bad resource must not interrupt preloading the remaining sounds
                    }
                }
                if (buffer == null || buffer.audioData == null || buffer.audioFormat == null) continue;
                if (!source.current(system)) return;
                system.loadSound(buffer.audioData, buffer.audioFormat, identifier);
                bytes += buffer.audioData.length;
                count++;
                // one buffer per pass of the command thread, so the game thread never waits behind a batch
                Thread.sleep(1L);
            }
        } catch (InterruptedException ignored) {
            return;
        } catch (Throwable t) {
            HcfOptMod.problemOnce("sound preloader", t);
            return;
        }
        finished = system;
        HcfOptMod.LOG.info("Sound preloader decoded {} sounds ({} MB PCM) in {} ms", count, bytes >> 20,
                (System.nanoTime() - start) / 1_000_000L);
    }
}
