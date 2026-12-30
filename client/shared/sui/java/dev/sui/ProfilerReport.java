package dev.sui;

import dev.sui.Profiler.GpuPhase;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.inventory.GuiChest;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.gui.inventory.GuiInventory;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Date;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * A recording, owned by the game thread until it is saved.
 *
 * <p>Samplers only append while this is the current one, under its lock. When it stops, the writer takes ownership of the
 * original lists, which can hold millions of phase samples. Nothing in here refers to the world, renderer or player.
 */
final class ProfilerReport {
  private static final int INTERVAL_MS = 4;
  private static final int STACK_DEPTH = 64;
  private static final String[] PLAIN = {"java.", "javax.", "sun.", "jdk.", "net.minecraft.", "org.lwjgl.", "org.spongepowered.", "net.fabricmc.", "com.google.", "io.netty.", "org.apache.", "com.mojang.", "org.objectweb."};

  private static volatile ProfilerReport current;
  private static boolean gcListening;
  private final long startMillis = System.currentTimeMillis();
  final long startNanos = System.nanoTime();
  private final long epochOffset = startMillis * 1_000_000L - startNanos;
  private final long[] gcStart = gc();
  private long stopNanos, stopMillis, gcCount, gcMs, heapUsed, heapMax;
  private java.lang.reflect.Method delayRecorder;
  private long delayOffset;
  private long[] delays;

  /**
   * Pages of a fixed size, which avoid boxing each timestamp and copying the recording as it grows.
   */
  private static final class FramePage {
    static final int SIZE = 4096;
    final long[] stamps = new long[SIZE + 1];
    final byte[] screens = new byte[SIZE];
  }

  private final List<FramePage> pages = new ArrayList<>();
  private int frameCount;

  private enum Screen {
    WORLD("World"), INVENTORY("Inventory"), CHEST("Chest"), CONTAINER("Other container"),
    GUI("Other in-game screen"), MENU("Outside world");

    final String label;
    Screen(String label) { this.label = label; }

    static Screen current() {
      Minecraft mc = Minecraft.getMinecraft();
      if (mc.theWorld == null) return MENU;
      GuiScreen gui = mc.currentScreen;
      if (gui == null) return WORLD;
      if (gui instanceof GuiInventory) return INVENTORY;
      if (gui instanceof GuiChest) return CHEST;
      return gui instanceof GuiContainer ? CONTAINER : GUI;
    }
  }

  int frameCount() { return frameCount; }

  void recordFrame(long previous, long now) {
    int slot = frameCount % FramePage.SIZE;
    if (slot == 0) {
      FramePage page = new FramePage();
      page.stamps[0] = previous;
      pages.add(page);
    }
    FramePage page = pages.get(frameCount / FramePage.SIZE);
    page.stamps[slot + 1] = now;
    page.screens[slot] = (byte) Screen.current().ordinal();
    frameCount++;
  }

  private long duration(int i) {
    FramePage page = pages.get(i / FramePage.SIZE);
    int slot = i % FramePage.SIZE;
    return page.stamps[slot + 1] - page.stamps[slot];
  }

  private long stamp(int i) {
    return pages.get(i / FramePage.SIZE).stamps[i % FramePage.SIZE + 1];
  }

  private int screen(int i) {
    return pages.get(i / FramePage.SIZE).screens[i % FramePage.SIZE];
  }

  private PhasePage firstPage, lastPage;
  final List<SceneSample> sceneSamples = new ArrayList<>();
  final List<long[]> vulkanGpu = new ArrayList<>();
  private final List<StackTraceElement[]> samples = new ArrayList<>();
  private final List<Long> sampleTimes = new ArrayList<>();
  private final List<Long> cpuStamps = new ArrayList<>();
  private final List<Map<String, Long>> cpuTotals = new ArrayList<>();
  private final List<HardwareSample> hardwareSamples = new ArrayList<>();
  private final List<long[]> gcPauses = new ArrayList<>();
  private final List<String> gcLabels = new ArrayList<>();
  SceneSample fallbackScene;
  String renderer, sceneError;
  final Map<String, Integer> entities = new HashMap<>(), tiles = new HashMap<>(), blocks = new HashMap<>();
  int entityCount, tileCount, scanned;

  static final class SceneSample {
    long stamp; int entities, renderedEntities, tiles, renderedTiles, particles, chunks, loadedChunks, width, height, distance, maxFps, particleSetting; String blur="unavailable", cape="none";
  }
  private static final class HardwareSample { long stamp; String line, others; HardwareSample(long s,String l,String o){stamp=s;line=l;others=o;} }

  /**
   * The samples of a recording, stored in arrays of a fixed size as there can be millions.
   */
  private static final GpuPhase[] PHASES = GpuPhase.values();
  private static final class PhasePage {
    static final int SIZE = 4096;
    final byte[] phases = new byte[SIZE];
    final long[] frames = new long[SIZE], stamps = new long[SIZE], cpu = new long[SIZE];
    int size;
    long earliest = Long.MAX_VALUE, latest = Long.MIN_VALUE;
    PhasePage next;
  }

  void addPhase(GpuPhase phase, long frame, long stamp, long cpuNanos) {
    PhasePage page = lastPage;
    if (page == null || page.size == PhasePage.SIZE) {
      page = new PhasePage();
      if (lastPage == null) firstPage = page;
      else lastPage.next = page;
      lastPage = page;
    }
    int i = page.size++;
    page.phases[i] = (byte) phase.ordinal();
    page.frames[i] = frame;
    page.stamps[i] = stamp;
    page.cpu[i] = cpuNanos;
    page.earliest = Math.min(page.earliest, stamp);
    page.latest = Math.max(page.latest, stamp);
  }

  /**
   * A cursor for the writer, which lets it read a time slice without copying the samples.
   */
  private final class PhaseCursor {
    private PhasePage page = firstPage;
    private int index;
    GpuPhase phase;
    long frame, stamp, cpuNanos;

    boolean next() {
      return next(Long.MIN_VALUE, Long.MAX_VALUE);
    }

    boolean next(long from, long to) {
      boolean all = from == Long.MIN_VALUE && to == Long.MAX_VALUE;
      while (page != null) {
        if (all || (page.latest >= from && page.earliest < to)) {
          while (index < page.size) {
            int i = index++;
            stamp = page.stamps[i];
            if (!all && (stamp < from || stamp >= to)) continue;
            phase = PHASES[page.phases[i] & 255];
            frame = page.frames[i];
            cpuNanos = page.cpu[i];
            return true;
          }
        }
        page = page.next;
        index = 0;
      }
      return false;
    }
  }

  private ProfilerReport() {}

  static ProfilerReport current() {
    return current;
  }

  static void start() {
    listenGc();
    ProfilerReport report = new ProfilerReport();
    report.startDelays();
    current = report;
    Thread game = Thread.currentThread();
    Thread sampler = new Thread(() -> report.sample(game), "sapphire-profiler");
    sampler.setDaemon(true);
    sampler.start();
    Thread hardware = new Thread(report::sampleHardware, "sapphire-gpu-sampler");
    hardware.setDaemon(true);
    hardware.start();
  }

  private void sample(Thread target) {
    long lastCpu = 0;
    while (current == this) {
      try {
        StackTraceElement[] stack = target.getStackTrace();
        if (stack.length > 0) {
          if (stack.length > STACK_DEPTH * 4) stack = Arrays.copyOf(stack, STACK_DEPTH * 4);
          synchronized (this) {
            if (current != this) return;
            samples.add(stack);
            sampleTimes.add(System.nanoTime());
          }
        }
        long now = System.nanoTime();
        if (now - lastCpu > 250_000_000L) {
          lastCpu = now;
          Map<String, Long> totals = cpu();
          synchronized (this) {
            if (current != this) return;
            cpuStamps.add(now);
            cpuTotals.add(totals);
          }
        }
        Thread.sleep(INTERVAL_MS);
      } catch (InterruptedException e) {
        return;
      } catch (Throwable ignored) {
        // keep sampling
      }
    }
  }

  private void sampleHardware() {
    // register the shutdown hook and start the sleeping writer away from the game thread. an immediate stop can also
    // submit directly, even before this sampler runs
    if (current != this) return;
    Writer.executor.prestartCoreThread();
    while (current == this) {
      HardwareSample sample = readHardware(System.nanoTime());
      synchronized (this) {
        if (current != this) return;
        if (sample != null) hardwareSamples.add(sample);
        try {
          wait(2000L);
        } catch (InterruptedException done) {
          return;
        }
      }
    }
  }

  /**
   * Start measuring delays.
   *
   * <p>A device can expose waits on the CPU even if it has no GPU timestamps.
   */
  private void startDelays() {
    try {
      java.lang.reflect.Method method = Class.forName("yt.ren.astatine.Native").getMethod("frameDelays", boolean.class);
      method.invoke(null, true);
      delayOffset = System.nanoTime() - startNanos;
      delayRecorder = method;
    } catch (ReflectiveOperationException | LinkageError ignored) {
      // older renderers have no native delay recorder
    }
  }

  private void writeDelays(PrintWriter w) {
    if (delays == null || delays.length == 0) return;
    // keep the IDs in step with frame_delays.h. times are relative to this recording
    String[] names = {"Game waiting for renderer", "Idle render worker wake", "Render command batch",
        "Vulkan fence wait", "Vulkan queue submission", "Renderer handing off the frame",
        "Display waiting for Vulkan", "D3D12 copy submission", "DXGI Present", "DXGI Present with VSync",
        "Surface image acquisition", "Vulkan submission preparation", "DXGI frame latency wait", "Waiting for all render work"};
    // see natives.cpp: frames, shown, median and p99 gap, worst gap, late, refresh, held
    long[] seen = new long[8];
    int events = 0;
    for (int i = 1; i + 2 < delays.length; i += 3) {
      if (delays[i] >= 0) {
        events++;
      } else if (delays[i] >= -4) {
        System.arraycopy(delays, i + 1, seen, (int) (-1 - delays[i]) * 2, 2);
      }
    }
    if (seen[1] > 0) {
      double seconds = Math.max((stopNanos - startNanos) / 1e9, 1e-3);
      w.println("== PICTURES ON THE SCREEN ==");
      w.printf(Locale.ROOT, "%.0f of %.0f frames a second were sent to the screen (%.0f Hz). The others were replaced by a newer one.%n",
          seen[1] / seconds, seen[0] / seconds, seen[6] > 0 ? 1e9 / seen[6] : 0);
      w.printf(Locale.ROOT, "time between two pictures: median %.1f ms, p99 %.1f ms, worst %.1f ms%n",
          seen[2] / 1e6, seen[3] / 1e6, seen[4] / 1e6);
      w.printf(Locale.ROOT, "longer than 1.5 screen refreshes: %d (%.1f a second), this is what a player sees as stutter%n",
          seen[5], seen[5] / seconds);
      w.printf(Locale.ROOT, "Windows kept a picture back %d times%n", seen[7]);
      w.println();
    }
    w.println("== NATIVE FRAME DELAYS ==");
    if (delays[0] == 0) {
      w.println("No recorded operation lasted 4 ms or longer.");
      w.println();
      return;
    }
    w.printf(Locale.ROOT, "Longest %d of %d operations lasting at least 4 ms, ordered by start time%n",
        events, delays[0]);
    w.println("Times include scheduling delays. Operations can overlap across threads or contain other operations.");
    w.println("        Start       Duration  Operation");
    for (int i = 1; i + 2 < delays.length; i += 3) {
      int stage = (int) delays[i];
      if (stage < 0) continue;
      String name = stage >= 0 && stage < names.length ? names[stage] : "Unknown operation";
      w.printf(Locale.ROOT, "  %10.3f ms  %9.3f ms  %s%n",
          (delays[i + 1] + delayOffset) / 1e6, delays[i + 2] / 1e6, name);
    }
    w.println();
  }

  void stop() {
    synchronized (this) {
      current = null;
      // release the sleeping hardware sampler and its reference to this recording
      notifyAll();
      stopNanos = System.nanoTime();
      stopMillis = System.currentTimeMillis();
    }
    if (delayRecorder != null) {
      try {
        delays = (long[]) delayRecorder.invoke(null, false);
      } catch (ReflectiveOperationException | LinkageError ignored) {
        // keep the rest of the profile if the snapshot failed
      }
    }
    long[] gc = gc();
    gcCount = gc[0] - gcStart[0];
    gcMs = gc[1] - gcStart[1];
    Runtime runtime = Runtime.getRuntime();
    heapUsed = runtime.totalMemory() - runtime.freeMemory();
    heapMax = runtime.maxMemory();
  }

  static final class Result {
    final String name;
    final Throwable error;
    Result(String name, Throwable error) { this.name = name; this.error = error; }
  }

  private static final ConcurrentLinkedQueue<Result> completed = new ConcurrentLinkedQueue<>();

  static Result pollResult() {
    return completed.poll();
  }

  /**
   * Created lazily, so playing without recording never creates a worker or shutdown hook.
   */
  private static final class Writer implements Runnable {
    static final ThreadPoolExecutor executor = new ThreadPoolExecutor(
        1, 1, 0L, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>(), task -> {
          Thread t = new Thread(task, "sapphire-profile-writer");
          t.setDaemon(true);
          t.setPriority(Thread.MIN_PRIORITY);
          return t;
        });

    static {
      Runtime.getRuntime().addShutdownHook(new Thread(() -> {
        executor.shutdown();
        while (!executor.isTerminated()) {
          try {
            executor.awaitTermination(Long.MAX_VALUE, TimeUnit.NANOSECONDS);
          } catch (InterruptedException ignored) {
            // finish every queued save, even if the user exits immediately
          }
        }
      }, "sapphire-profile-flush"));
    }

    private final ProfilerReport report;
    private final File directory;

    Writer(ProfilerReport report, File directory) {
      this.report = report;
      this.directory = directory;
    }

    @Override public void run() {
      try {
        completed.add(new Result(report.writeFile(directory.toPath()), null));
      } catch (Throwable error) {
        System.err.println("[Sapphire] Could not save profile: " + error);
        completed.add(new Result(null, error));
      }
    }
  }

  void save(File directory) {
    Writer.executor.execute(new Writer(this, directory));
  }

  private String writeFile(Path directory) throws IOException {
    Files.createDirectories(directory);
    String base = "sapphire-profile-" + new SimpleDateFormat("yyyyMMdd-HHmmss").format(new Date(stopMillis));
    Path temp = Files.createTempFile(directory, base, ".part");
    try {
      PrintWriter w = new PrintWriter(temp.toFile(), "UTF-8");
      try (PrintWriter close = w) {
        long seconds = Math.max(1, (stopNanos - startNanos) / 1_000_000_000L);
        writeHeader(w);
        write(w, samples, seconds, gcCount, gcMs);
        pauses(w, gcPauses, gcLabels, vulkanGpu);
        writeDelays(w);
        timeline(w, samples, sampleTimes, cpuStamps, cpuTotals, vulkanGpu);
        lagAnalysis(w, vulkanGpu);
        writeSurroundings(w);
      }
      if (w.checkError()) throw new IOException("Could not finish writing " + temp);
      for (int i = 1; ; i++) {
        String name = base + (i == 1 ? "" : "-" + i) + ".txt";
        try {
          Files.move(temp, directory.resolve(name));
          return name;
        } catch (FileAlreadyExistsException collision) {
          // several recordings may finish in the same second
        }
      }
    } finally {
      Files.deleteIfExists(temp);
    }
  }

  static void addCount(Map<String, Integer> counts, String name, int amount) {
    Integer prior = counts.get(name);
    counts.put(name, prior == null ? amount : prior + amount);
  }

  private void writeSurroundings(PrintWriter w) {
    if (renderer != null) {
      w.println("== WHAT IS AROUND YOU (when you stopped) ==");
      w.println("renderer: " + renderer);
      w.println("entities loaded (" + entityCount + "): " + top(entities, Math.max(1, entityCount), 8));
      w.println("block entities loaded (" + tileCount + "): " + top(tiles, Math.max(1, tileCount), 8));
      w.println("blocks within 32 blocks (" + scanned + " non-air): " + top(blocks, Math.max(1, scanned), 12));
      w.println();
    }
    if (sceneError != null) w.println("(could not read the surroundings: " + sceneError + ")");
  }

  /**
   * Record each pause of the garbage collector while a profile runs.
   *
   * <p>Concurrent cycles ("Cycles") are not pauses and are left out.
   */
  private static void listenGc() {
    if (gcListening) return;
    gcListening = true;
    try {
      final long jvmStart = ManagementFactory.getRuntimeMXBean().getStartTime();
      javax.management.NotificationListener listener = (notification, handback) -> {
        try {
          ProfilerReport report = current;
          if (report == null || !"com.sun.management.gc.notification".equals(notification.getType())) return;
          javax.management.openmbean.CompositeData data = (javax.management.openmbean.CompositeData) notification.getUserData();
          javax.management.openmbean.CompositeData info = (javax.management.openmbean.CompositeData) data.get("gcInfo");
          String name = String.valueOf(data.get("gcName"));
          if (name.contains("Cycles")) return;
          long startMs = jvmStart + ((Number) info.get("startTime")).longValue();
          long duration = ((Number) info.get("duration")).longValue();
          long stamp = startMs * 1_000_000L - report.epochOffset;
          synchronized (report) {
            if (current != report || startMs < report.startMillis) return;
            report.gcPauses.add(new long[] {stamp, duration * 1_000_000L});
            report.gcLabels.add(name + " " + duration + " ms (" + data.get("gcCause") + ")");
          }
        } catch (Throwable ignored) {
          // a collector that reports differently is not listed
        }
      };
      for (GarbageCollectorMXBean bean : ManagementFactory.getGarbageCollectorMXBeans())
        if (bean instanceof javax.management.NotificationEmitter) ((javax.management.NotificationEmitter) bean).addNotificationListener(listener, null, null);
    } catch (Throwable ignored) {
      // collections are not reported on this Java version
    }
  }

  /**
   * Returns the collector pauses that overlap a frame, or an empty string if there are none.
   *
   * @param end When the frame ended, in {@link System#nanoTime} time.
   * @param took How long the frame took, in nanoseconds.
   */
  private static String pausesDuring(long end, long took, List<long[]> pauses, List<String> labels) {
    StringBuilder text = new StringBuilder();
    for (int i = 0; i < pauses.size(); i++) {
      long start = pauses.get(i)[0], stop = start + pauses.get(i)[1];
      // collector times are in whole milliseconds
      if (stop < end - took - 2_000_000L || start > end + 2_000_000L) continue;
      text.append(text.length() == 0 ? "; collector pause: " : ", ").append(labels.get(i));
    }
    return text.toString();
  }

  /**
   * Returns the share of wall time the GPU spent on frames between two Vulkan readings, or -1 without readings.
   */
  private static double vulkanBusy(List<long[]> readings, long from, long to) {
    long[] first = null, last = null;
    for (long[] r : readings) {
      if (r[0] < from || r[0] >= to) continue;
      if (first == null) first = r;
      last = r;
    }
    return first == null || last == first ? -1 : (last[1] - first[1]) * 100.0 / (last[0] - first[0]);
  }

  /**
   * Returns the GPU milliseconds per frame and the share of wall time the GPU was busy between two Vulkan readings, or
   * null without readings.
   */
  private static String vulkanGpuText(List<long[]> readings, long from, long to) {
    long[] first = null, last = null;
    for (long[] r : readings) {
      if (r[0] < from || r[0] >= to) continue;
      if (first == null) first = r;
      last = r;
    }
    if (first == null || last == first || last[2] <= first[2]) return null;
    double perFrame = (last[1] - first[1]) / (double) (last[2] - first[2]) / 1e6;
    double busy = (last[1] - first[1]) * 100.0 / (last[0] - first[0]);
    return String.format(Locale.ROOT, "GPU %.3f ms per frame, busy %.0f%% of the time (Vulkan frame timestamps)", perFrame, busy);
  }

  private HardwareSample readHardware(long now) {
    try {
      String q=runCommand(new String[]{"nvidia-smi","--query-gpu=utilization.gpu,utilization.memory,clocks.sm,clocks.max.sm,power.draw,temperature.gpu,clocks_throttle_reasons.active","--format=csv,noheader,nounits"});
      // a stop or restart while the first process ran makes this poll obsolete
      if (current != this || q == null || q.trim().isEmpty()) return null;
      String p = runCommand(new String[]{"nvidia-smi", "pmon", "-c", "1", "-s", "u"});
      // the bundled JVM uses pid@host. this game cannot be reliably told apart from other Java processes without the
      // pid
      String vm = ManagementFactory.getRuntimeMXBean().getName();
      int at = vm.indexOf('@');
      int pid = at < 1 ? 0 : parseInt(vm.substring(0, at));
      return new HardwareSample(now, q.trim(), otherGpuPrograms(p, pid));
    } catch (Throwable ignored) {
      return null;
    }
  }

  static String otherGpuPrograms(String sample, int pid) {
    if (sample == null || pid <= 0) return "unavailable";
    StringBuilder result = new StringBuilder();
    for (String line : sample.split("\\r?\\n")) {
      line = line.trim();
      if (line.isEmpty() || line.startsWith("#")) continue;
      String[] fields = line.split("\\s+");
      if (fields.length < 8) continue;
      int process = parseInt(fields[1]);
      if (process <= 0 || process == pid) continue;
      int usage = Math.max(parseInt(fields[3]), parseInt(fields[4]));
      if (usage <= 0) continue;
      if (result.length() > 0) result.append(", ");
      result.append(fields[fields.length - 1]).append(' ').append(usage).append('%');
    }
    return result.length() == 0 ? "none" : result.toString();
  }

  private static int parseInt(String s){try{return Integer.parseInt(s);}catch(Throwable ignored){return 0;}}
  private static String runCommand(String[] command) throws Exception { Process p=new ProcessBuilder(command).redirectErrorStream(true).start(); if(!p.waitFor(1500,java.util.concurrent.TimeUnit.MILLISECONDS)){p.destroy();return null;} BufferedReader r=new BufferedReader(new InputStreamReader(p.getInputStream(),"UTF-8"));StringBuilder b=new StringBuilder();String line;while((line=r.readLine())!=null)b.append(line).append('\n');return p.exitValue()==0?b.toString():null; }

  private void writeHeader(PrintWriter w){w.println("== SETTINGS / SCENE HEADER ==");SceneSample s=sceneSamples.isEmpty()?fallbackScene:sceneSamples.get(sceneSamples.size()-1);if(s!=null)writeSceneLine(w,"",s);HardwareSample h=hardwareSamples.isEmpty()?null:hardwareSamples.get(hardwareSamples.size()-1);if(h!=null)w.println("GPU hardware: "+hardwareText(h));else w.println("GPU hardware: nvidia-smi unavailable or no NVIDIA GPU");w.println();}
  private static void writeSceneLine(PrintWriter w,String prefix,SceneSample s){w.println(prefix+"scene: entities "+s.entities+" loaded / "+s.renderedEntities+" rendered, tile entities "+s.tiles+" / "+s.renderedTiles+", particles "+s.particles+", chunks "+s.chunks+" rendered / "+s.loadedChunks+" loaded");w.println(prefix+"settings: "+s.width+"x"+s.height+", distance "+s.distance+", max fps "+s.maxFps+", particles "+s.particleSetting+", motion blur "+s.blur+", cape "+s.cape);}
  private static String hardwareText(HardwareSample h){return h.line+" [gpu%, memory%, clock, max clock, watts, C, throttle], other programs: "+h.others;}

  private void write(PrintWriter w, List<StackTraceElement[]> taken, long seconds, long gcCount, long gcMs) {
    int n = taken.size();
    w.println("Sapphire FPS profile - " + seconds + " s, " + n + " stack samples every " + INTERVAL_MS + " ms, " + frameCount + " frames");
    w.println("java " + System.getProperty("java.version") + ", heap used " + heapUsed / 1048576 + " MB of " + heapMax / 1048576 + " MB");
    w.println("garbage collection during the run: " + gcCount + " runs, " + gcMs + " ms total (" + (gcMs * 100 / (seconds * 1000)) + "% of the time)");
    w.println();
    if (frameCount != 0) {
      long[] sorted = new long[frameCount];
      long total = 0;
      for (int i = 0; i < sorted.length; i++) {
        sorted[i] = duration(i);
        total += sorted[i];
      }
      Arrays.sort(sorted);
      double avg = total / (double) sorted.length / 1e6;
      w.printf("frame time: avg %.2f ms (%.0f fps), median %.2f ms, 1%% low %.0f fps, worst %.1f ms%n", avg, 1000 / avg, sorted[sorted.length / 2] / 1e6, 1e9 / sorted[(int) Math.min(sorted.length - 1, sorted.length * 0.99)], sorted[sorted.length - 1] / 1e6);
      int over25 = 0, over50 = 0, over4 = 0, over8 = 0, over16 = 0;
      for (long t : sorted) {
        if (t > 4_000_000L) over4++;
        if (t > 8_000_000L) over8++;
        if (t > 16_000_000L) over16++;
        if (t > 25_000_000L) over25++;
        if (t > 50_000_000L) over50++;
      }
      w.println("frames over 25 ms: " + over25 + ", over 50 ms: " + over50);
      w.printf(Locale.ROOT, "frame time percentiles: p90 %.2f ms, p99 %.2f ms, p99.9 %.2f ms; slowest 1%% of frames average %.0f fps, slowest 0.1%% average %.0f fps%n",
          percentile(sorted, 0.90) / 1e6, percentile(sorted, 0.99) / 1e6, percentile(sorted, 0.999) / 1e6, slowestFps(sorted, 0.01), slowestFps(sorted, 0.001));
      w.println("frames over 4 ms: " + over4 + ", over 8 ms: " + over8 + ", over 16 ms: " + over16);
      writeScreens(w, sorted);
      w.println();
    }
    writePhases(w, "CPU time per rendered frame", Long.MIN_VALUE, Long.MAX_VALUE);
    if (n == 0) {
      w.println("no samples were taken");
      return;
    }
    Map<String, Integer> leaf = new HashMap<>(), owner = new HashMap<>(), inclusive = new HashMap<>();
    for (StackTraceElement[] stack : taken) {
      leaf.merge(describe(stack[0]), 1, Integer::sum);
      String who = "vanilla / JDK / libraries";
      for (StackTraceElement e : stack) {
        String pkg = modPackage(e.getClassName());
        if (pkg != null) {
          who = pkg;
          break;
        }
      }
      owner.merge(who, 1, Integer::sum);
      Set<String> seen = new HashSet<>();
      for (StackTraceElement e : stack) {
        String key = describe(e);
        if (seen.add(key)) inclusive.merge(key, 1, Integer::sum);
      }
    }
    section(w, "WHERE THE GAME THREAD IS RIGHT NOW (self time, top of the stack)", leaf, n, 25);
    section(w, "WHICH MOD IS ON THE STACK (the first non-vanilla package from the top; 'vanilla' means no mod code was active)", owner, n, 20);
    section(w, "WHAT IS RUNNING (inclusive: the method is anywhere on the stack, so parents add up past 100%)", inclusive, n, 45);
    w.println("Time in Native.present can include waiting for the renderer. Check native frame delays for overlapping waits.");
    w.println("JVM sampling occurs at safepoints. Treat small differences as noise.");
  }

  /**
   * Writes the frame rate and the busiest methods and mods for every 10 seconds, to see when and why it dropped.
   */
  private void timeline(PrintWriter w, List<StackTraceElement[]> taken, List<Long> sampleStamps, List<Long> cpuTimes, List<Map<String, Long>> cpuSnapshots, List<long[]> gpuReadings) {
    long length = 10_000_000_000L;
    int segments = (int) Math.max(1, ((stopNanos - startNanos) + length - 1) / length);
    w.println("== TIMELINE (10 second slices) ==");
    for (int seg = 0; seg < segments; seg++) {
      long from = startNanos + seg * length, to = from + length;
      long total = 0, worst = 0;
      int count = 0;
      for (int i = 0; i < frameCount; i++) {
        long at = stamp(i);
        if (at < from || at >= to) continue;
        long d = duration(i);
        total += d;
        worst = Math.max(worst, d);
        count++;
      }
      Map<String, Integer> leaf = new HashMap<>(), owner = new HashMap<>(), parts = new HashMap<>();
      int n = 0;
      for (int i = 0; i < taken.size(); i++) {
        long at = sampleStamps.get(i);
        if (at < from || at >= to) continue;
        n++;
        StackTraceElement[] stack = taken.get(i);
        leaf.merge(describe(stack[0]), 1, Integer::sum);
        String who = "vanilla";
        for (StackTraceElement e : stack) {
          String pkg = modPackage(e.getClassName());
          if (pkg != null) {
            who = pkg;
            break;
          }
        }
        owner.merge(who, 1, Integer::sum);
        Set<String> seen = new HashSet<>();
        for (StackTraceElement e : stack) {
          String name = e.getClassName();
          if ((name.contains("astatine") || name.contains("envoy") || name.contains("sui") || name.contains("motionblur")) && seen.add(describe(e))) parts.merge(describe(e), 1, Integer::sum);
        }
      }
      if (count == 0) {
        w.printf("%3d-%3d s: no frames%n", seg * 10, seg * 10 + 10);
        continue;
      }
      double avg = total / (double) count / 1e6;
      w.printf("%3d-%3d s: %.0f fps (avg %.2f ms, worst %.1f ms)%n", seg * 10, seg * 10 + 10, 1000 / avg, avg, worst / 1e6);
      w.println("      self:  " + top(leaf, n, 3));
      w.println("      mods:  " + top(owner, n, 3));
      w.println("      inside: " + top(parts, n, 3));
      writePhases(w, "      CPU", from, to);
      String vulkan = vulkanGpuText(gpuReadings, from, to);
      if (vulkan != null) w.println("      Vulkan " + vulkan);
      SceneSample ss=sceneAt(to);if(ss!=null)writeSceneLine(w,"      ",ss);
      HardwareSample hs=hardwareAt(to);if(hs!=null)w.println("      hardware: "+hardwareText(hs));
      Map<String, Long> before = cpuAt(cpuTimes, cpuSnapshots, from), after = cpuAt(cpuTimes, cpuSnapshots, to);
      if (before != null && after != null && after != before) {
        List<Map.Entry<String, Long>> busy = new ArrayList<>();
        for (Map.Entry<String, Long> e : after.entrySet()) {
          long delta = e.getValue() - (before.containsKey(e.getKey()) ? before.get(e.getKey()) : 0L);
          if (delta > 0) busy.add(new java.util.AbstractMap.SimpleEntry<>(e.getKey(), delta));
        }
        busy.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
        StringBuilder line = new StringBuilder("      cpu by thread (100% = one core): ");
        for (int i = 0; i < Math.min(5, busy.size()); i++) {
          if (i > 0) line.append(" | ");
          line.append(String.format("%.0f%% %s", busy.get(i).getValue() * 100.0 / length, busy.get(i).getKey()));
        }
        w.println(line);
      }
    }
    w.println();
  }

  private static double percentile(long[] sorted, double q) {
    return sorted.length == 0 ? 0 : sorted[(int) Math.min(sorted.length - 1, (long) (sorted.length * q))];
  }

  /**
   * Returns the frame rate over the slowest share of frames (their average frame time). This is the usual "1% low" of
   * benchmarks.
   */
  private static double slowestFps(long[] sorted, double share) {
    if (sorted.length == 0) return 0;
    int k = Math.max(1, (int) Math.round(sorted.length * share));
    long sum = 0;
    for (int i = sorted.length - k; i < sorted.length; i++) sum += sorted[i];
    return 1e9 * k / sum;
  }

  /**
   * Writes every collector pause in the recording, and the GPU's share of the frame.
   */
  private void pauses(PrintWriter w, List<long[]> pauses, List<String> labels, List<long[]> gpuReadings) {
    String gpu = vulkanGpuText(gpuReadings, Long.MIN_VALUE, Long.MAX_VALUE);
    w.println("Vulkan: " + (gpu == null ? "no GPU frame timestamps were read" : gpu) + ". The phases below only have CPU times.");
    w.println();
    w.println("== GARBAGE COLLECTION PAUSES (the game stands still for each) ==");
    if (pauses.isEmpty()) w.println("none");
    long longest = 0;
    for (int i = 0; i < pauses.size(); i++) {
      longest = Math.max(longest, pauses.get(i)[1]);
      if (i < 40) w.printf(Locale.ROOT, "  at %.6f s: %s%n", (pauses.get(i)[0] - startNanos) / 1e9, labels.get(i));
    }
    if (pauses.size() > 40) w.println("  ... " + (pauses.size() - 40) + " more");
    if (!pauses.isEmpty()) w.printf(Locale.ROOT, "  %d pauses, longest %.0f ms%n", pauses.size(), longest / 1e6);
    w.println();
  }

  private static final class PhaseTotals {
    long cpu;
    final BitSet frameIds = new BitSet();
  }

  private void writePhases(PrintWriter w, String prefix, long from, long to) {
    EnumMap<GpuPhase, PhaseTotals> totals = new EnumMap<>(GpuPhase.class);
    PhaseCursor sample = new PhaseCursor();
    while (sample.next(from, to)) {
      PhaseTotals total = totals.computeIfAbsent(sample.phase, ignored -> new PhaseTotals());
      total.cpu += sample.cpuNanos;
      // a phase can run several times per frame
      total.frameIds.set(Math.toIntExact(sample.frame));
    }
    if (totals.isEmpty()) {
      w.println(prefix + ": no phases were timed");
      return;
    }
    StringBuilder line = new StringBuilder(prefix).append(": ");
    long used = 0;
    boolean first = true;
    for (GpuPhase phase : totals.keySet()) {
      PhaseTotals total = totals.get(phase);
      double count = total.frameIds.cardinality();
      if (!first) line.append(" | ");
      first = false;
      line.append(String.format(Locale.ROOT, "%s %.3f ms", phase.label, total.cpu / count / 1e6));
      if (phase != GpuPhase.FRAME && phase != GpuPhase.TILE_ENTITIES && phase != GpuPhase.BLOCK_OUTLINE) used += total.cpu;
    }
    w.println(line);
    PhaseTotals frame = totals.get(GpuPhase.FRAME);
    if (frame == null) return;
    double nf = frame.frameIds.cardinality();
    double cpu = Math.max(0, frame.cpu - used) / nf / 1e6;
    w.printf(Locale.ROOT, "%s UNACCOUNTED: %.3f ms (FRAME minus non-nested phases)%n", prefix, cpu);
  }

  private SceneSample sceneAt(long time){SceneSample best=null;for(SceneSample s:sceneSamples)if(s.stamp<=time)best=s;return best;}
  private HardwareSample hardwareAt(long time){HardwareSample best=null;for(HardwareSample s:hardwareSamples)if(s.stamp<=time)best=s;return best;}

  private void lagAnalysis(PrintWriter w, List<long[]> gpuReadings) {
    w.println("== LAG ANALYSIS ==");
    long slice = 10_000_000_000L;
    int count = (int) Math.max(1, (stopNanos - startNanos + slice - 1) / slice);
    double[] fps = new double[count];
    for (int seg = 0; seg < count; seg++) {
      long total = 0, from = startNanos + seg * slice, to = from + slice;
      int n = 0;
      for (int i = 0; i < frameCount; i++) {
        if (stamp(i) < from || stamp(i) >= to) continue;
        total += duration(i);
        n++;
      }
      fps[seg] = n == 0 ? 0 : 1e9 * n / total;
    }
    double[] sorted = fps.clone();
    Arrays.sort(sorted);
    double median = sorted[sorted.length / 2];
    boolean found = false;
    // all slow slices use the same baseline, so it is only summed once
    long[] normalCpu = new long[PHASES.length];
    int[] normalCount = new int[PHASES.length];
    for (PhaseCursor s = new PhaseCursor(); s.next();) {
      int segment = (int) ((s.stamp - startNanos) / slice);
      if (segment < 0 || segment >= fps.length || fps[segment] < median * .60) continue;
      int phase = s.phase.ordinal();
      normalCpu[phase] += s.cpuNanos;
      normalCount[phase]++;
    }
    for (int seg = 0; seg < count; seg++) {
      if (fps[seg] <= 0 || fps[seg] >= median * .60) continue;
      found = true;
      long from = startNanos + seg * slice, to = from + slice;
      long[] cpus = new long[PHASES.length];
      int[] ns = new int[PHASES.length];
      for (PhaseCursor s = new PhaseCursor(); s.next(from, to);) {
        int i = s.phase.ordinal();
        cpus[i] += s.cpuNanos;
        ns[i]++;
      }
      GpuPhase growCpu = null;
      double bestCr = 0;
      // a multiple of a nearly free phase can look large. rank by the actual extra time and skip changes smaller than
      // the precision of the report
      double extraCpu = 0.005;
      for (GpuPhase p : PHASES) {
        if (ns[p.ordinal()] == 0) continue;
        double cpu = phaseAverage(p, ns, cpus);
        double nc = phaseAverage(p, normalCount, normalCpu);
        if (nc > 0 && cpu - nc > extraCpu) { extraCpu = cpu - nc; bestCr = cpu / nc; growCpu = p; }
      }
      HardwareSample h = hardwareAt(to);
      SceneSample sc = sceneAt(to);
      w.printf(Locale.ROOT, "%d-%d s: %.0f fps vs median %.0f (%.0f%% lower)%n", seg * 10, seg * 10 + 10, fps[seg], median, 100 * (1 - fps[seg] / median));
      if (growCpu != null) {
        double cur = phaseAverage(growCpu, ns, cpus), base = phaseAverage(growCpu, normalCount, normalCpu);
        w.printf(Locale.ROOT, "  CPU growth: %s %.2f ms vs %.2f normal (+%.2f ms, x%.1f)%n", growCpu.label, cur, base, cur - base, bestCr);
      }
      if (sc != null) writeSceneLine(w, "  ", sc);
      if (h != null) w.println("  hardware change: " + hardwareText(h));
      double vkBusy = vulkanBusy(gpuReadings, from, to);
      // another active process in a coarse sample does not prove why a frame was late
      String conclusion = vkBusy >= 90 ? String.format(Locale.ROOT, "Vulkan rendering occupied %.0f%% of this interval", vkBusy)
          : "No clear cause. Check native frame delays, GC pauses and game thread samples.";
      w.println("  conclusion: " + conclusion);
    }
    if (!found) w.println("No 10-second slice fell below 60% of the median slice FPS.");
    writeWorstFrames(w);
  }

  /**
   * Write the times of each screen.
   *
   * <p>This reuses the scratch space for percentiles on the writer thread after the full distribution was calculated.
   */
  private void writeScreens(PrintWriter w, long[] scratch) {
    w.println();
    w.println("== FRAME TIMES BY SCREEN (ms, including frame limits) ==");
    for (Screen type : Screen.values()) {
      int n = 0, over4 = 0, entries = 0;
      long worstEntry = 0;
      for (int i = 0; i < frameCount; i++) {
        if (screen(i) != type.ordinal()) continue;
        long d = duration(i);
        scratch[n++] = d;
        if (d > 4_000_000L) over4++;
        if (i > 0 && screen(i - 1) != type.ordinal()) {
          entries++;
          worstEntry = Math.max(worstEntry, d);
        }
      }
      if (n == 0) continue;
      Arrays.sort(scratch, 0, n);
      w.printf(Locale.ROOT, "%s: %d frames, median %.3f, p99 %.3f, p99.9 %.3f, worst %.3f, %d over 4 ms",
          type.label, n, scratch[n / 2] / 1e6, scratch[(int) (n * 0.99)] / 1e6,
          scratch[(int) (n * 0.999)] / 1e6, scratch[n - 1] / 1e6, over4);
      if (entries != 0) w.printf(Locale.ROOT, ", %d entries, worst first frame %.3f", entries, worstEntry / 1e6);
      w.println();
    }
  }

  private void writeWorstFrames(PrintWriter w) {
    // only select the ten entries that get printed. ties keep the earlier frame, which matches a stable sort without
    // boxing and sorting every index
    int[] order = new int[Math.min(10, frameCount)];
    for (int i = 0; i < frameCount; i++) {
      long duration = duration(i);
      int pos = Math.min(i, order.length);
      while (pos > 0 && duration > duration(order[pos - 1])) {
        if (pos < order.length) order[pos] = order[pos - 1];
        pos--;
      }
      if (pos < order.length) order[pos] = i;
    }
    w.println("10 worst single frames:");
    for (int i : order) {
      long stamp = stamp(i), duration = duration(i);
      w.printf(Locale.ROOT, "  %.2f ms at %.6f s%s%s%n", duration / 1e6, (stamp - startNanos) / 1e9,
          " (" + Screen.values()[screen(i)].label + ")", pausesDuring(stamp, duration, gcPauses, gcLabels));
    }
    w.println();
  }

  private static double phaseAverage(GpuPhase phase, int[] counts, long[] totals) {
    int i = phase.ordinal();
    return counts[i] == 0 ? 0 : totals[i] / (double) counts[i] / 1e6;
  }

  private static String top(Map<String, Integer> counts, int total, int limit) {
    List<Map.Entry<String, Integer>> entries = new ArrayList<>(counts.entrySet());
    entries.sort((a, b) -> b.getValue() - a.getValue());
    StringBuilder out = new StringBuilder();
    for (int i = 0; i < Math.min(limit, entries.size()); i++) {
      if (i > 0) out.append(" | ");
      out.append(String.format("%.0f%% %s", entries.get(i).getValue() * 100.0 / Math.max(1, total), entries.get(i).getKey()));
    }
    return out.toString();
  }

  private static void section(PrintWriter w, String title, Map<String, Integer> counts, int total, int limit) {
    w.println("== " + title + " ==");
    List<Map.Entry<String, Integer>> entries = new ArrayList<>(counts.entrySet());
    entries.sort((a, b) -> b.getValue() - a.getValue());
    for (int i = 0; i < Math.min(limit, entries.size()); i++) {
      Map.Entry<String, Integer> e = entries.get(i);
      w.printf("%5.1f%%  %s%n", e.getValue() * 100.0 / total, e.getKey());
    }
    w.println();
  }

  private static String describe(StackTraceElement e) {
    return e.getClassName() + "." + e.getMethodName();
  }

  /**
   * Returns the first three package segments of a class, or null if it belongs to vanilla, the JDK or a core library.
   */
  private static String modPackage(String className) {
    for (String prefix : PLAIN) if (className.startsWith(prefix)) return null;
    String[] parts = className.split("\\.");
    if (parts.length <= 1) return null;
    return parts.length >= 4 ? parts[0] + "." + parts[1] + "." + parts[2] : parts[0] + "." + parts[1];
  }

  /**
   * Returns the CPU time used so far by every live thread.
   *
   * <p>Times are summed by thread name with the numbers removed, so "Worker-3" and "Worker-4" are one group.
   */
  private Map<String, Long> cpu() {
    Map<String, Long> out = new HashMap<>();
    try {
      java.lang.management.ThreadMXBean bean = ManagementFactory.getThreadMXBean();
      long[] ids = bean.getAllThreadIds();
      java.lang.management.ThreadInfo[] infos = bean.getThreadInfo(ids, 1);
      for (int i = 0; i < ids.length; i++) {
        if (infos[i] == null) continue;
        long time = bean.getThreadCpuTime(ids[i]);
        if (time < 0) continue;
        String name = infos[i].getThreadName().replaceAll("[0-9]+", "#");
        // a native thread the JVM only knows by its default name, as it has no Java code on it. this is
        // the render thread
        if (name.equals("Thread-#") && infos[i].getStackTrace().length == 0) name = "Thread-# (native: Astatine render thread)";
        out.merge(name, time, Long::sum);
      }
    } catch (Throwable ignored) {
      // thread timing is not available
    }
    return out;
  }

  private static Map<String, Long> cpuAt(List<Long> stamps, List<Map<String, Long>> totals, long time) {
    Map<String, Long> best = null;
    for (int i = 0; i < stamps.size(); i++) if (stamps.get(i) <= time) best = totals.get(i);
    return best;
  }

  private static long[] gc() {
    long count = 0, ms = 0;
    for (GarbageCollectorMXBean bean : ManagementFactory.getGarbageCollectorMXBeans()) {
      // concurrent collectors (ZGC) also report their cycles, which run beside the game. only pauses count here.
      if (bean.getName().contains("Cycles")) continue;
      if (bean.getCollectionCount() > 0) count += bean.getCollectionCount();
      if (bean.getCollectionTime() > 0) ms += bean.getCollectionTime();
    }
    return new long[] {count, ms};
  }

}
