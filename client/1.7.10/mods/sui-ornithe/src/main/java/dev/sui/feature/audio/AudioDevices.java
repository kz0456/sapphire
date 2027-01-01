package dev.sui.feature.audio;

import dev.sapphire.text.T;
import dev.sui.Sui;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.SoundManager;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Keeps the game's sound on the chosen device, or on the system's default.
 *
 * <p>A device that comes back is picked up again. Until then, sound plays on the default. Minecraft 1.8.9 gets this from
 * SoundFix.
 */
public final class AudioDevices {
  private AudioDevices() {}

  private static final Logger LOG = LogManager.getLogger("Sapphire");
  private static final String PREFIX = "OpenAL Soft on ";

  /**
   * The time between two looks at the devices, in milliseconds.
   */
  private static final long INTERVAL = 1000;

  private static final Object WAKE = new Object();

  /**
   * The chosen device, or an empty string for the system's default.
   */
  private static volatile String chosen = "";

  private static volatile List<String> connected = Collections.emptyList();
  private static volatile SoundManager manager;
  private static Thread thread;

  // only used on the thread
  private static List<String> seen;
  private static String playing;
  private static long known;
  private static boolean silent;
  private static List<String> restartedWith;

  /**
   * Start looking after the sound of this manager.
   */
  public static synchronized void watch(SoundManager sounds) {
    manager = sounds;
    if (thread != null) return;
    thread = new Thread(AudioDevices::run, "Sapphire audio devices");
    thread.setDaemon(true);
    thread.start();
  }

  public static String chosen() {
    return chosen;
  }

  public static void choose(String device) {
    synchronized (WAKE) {
      chosen = device;
      WAKE.notifyAll();
    }
  }

  /**
   * Choose the next device in the list, which starts with the system's default.
   */
  public static void chooseNext() {
    List<String> devices = connected;
    int next = devices.indexOf(chosen) + 1;
    choose(next < devices.size() ? devices.get(next) : "");
  }

  public static String label() {
    String device = chosen;
    if (device.isEmpty()) device = T.t("System Default");
    else if (device.startsWith(PREFIX)) device = device.substring(PREFIX.length());
    return T.f("Device: %s", device);
  }

  private static void run() {
    try {
      OpenAlDevice device = new OpenAlDevice();
      while (true) {
        String wanted = chosen;
        check(device, wanted);
        synchronized (WAKE) {
          if (wanted.equals(chosen)) WAKE.wait(INTERVAL);
        }
      }
    } catch (Throwable error) {
      Sui.reportOnce("audio devices", error);
    }
  }

  private static void check(OpenAlDevice device, String wanted) throws ReflectiveOperationException {
    List<String> before = seen, now = device.connected();
    seen = connected = now;
    if (now.isEmpty()) return;
    long current = device.current();
    if (current == 0) {
      restart(now);
      return;
    }
    silent = false;
    restartedWith = null;

    if (current != known) {
      known = current;
      playing = "";
    }
    String target = now.contains(wanted) ? wanted : "";
    boolean lost = device.lost(current);
    boolean changed = before != null && !now.equals(before);
    // a device that was away counts as new, even if the system already moved the sound back to it
    boolean returned = changed && (target.isEmpty() ? !now.get(0).equals(before.get(0)) : !before.contains(target));
    if (!lost && !returned && target.equals(playing)) return;

    boolean moved = device.move(current, target.isEmpty() ? null : target);
    if (!moved && !target.isEmpty() && device.lost(current)) {
      target = "";
      moved = device.move(current, null);
    }
    // a device that is still connected but cannot be opened is tried again once the list changes
    if (moved || !lost) playing = target;
    if (moved) LOG.info("Sound plays on {}", device.name(current));
    else if (!lost || changed) LOG.warn("Could not move the sound to {}", target.isEmpty() ? "the default device" : target);
  }

  /**
   * Start the sound again if it found no device when it started.
   *
   * <p>The sound is also gone for a moment while it loads, so this waits until it is missing twice.
   */
  private static void restart(List<String> devices) {
    SoundManager sounds = manager;
    if (!((Loaded) sounds).sui$loaded()) {
      silent = false;
      return;
    }
    if (!silent) {
      silent = true;
      return;
    }
    if (devices.equals(restartedWith)) return;
    restartedWith = devices;
    LOG.info("Starting the sound again, as a device was connected");
    Minecraft.getMinecraft().addScheduledTask(sounds::reloadSoundSystem);
  }

  /**
   * Whether the sound manager has finished starting.
   */
  public interface Loaded {
    boolean sui$loaded();
  }
}
