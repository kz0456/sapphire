package dev.replay.engine;

import dev.replay.api.EngineListener;
import dev.replay.api.EngineSettings;
import dev.replay.api.Exporter;
import dev.replay.api.FfmpegSetup;
import dev.replay.api.Highlights;
import dev.replay.api.Library;
import dev.replay.api.Player;
import dev.replay.api.Projects;
import dev.replay.api.RecordingControl;
import dev.replay.api.ReplayEngine;
import dev.replay.api.ReplayError;
import dev.replay.api.ResourcePacks;
import dev.replay.api.Thumbnails;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public final class EngineImpl implements ReplayEngine, EngineContext {
  public static final Logger LOG = LogManager.getLogger("Clips");

  /**
   * The class of each package, in the order they start.
   *
   * <p>To add a part, only its class has to be created.
   */
  static final String[] PARTS = {
    "dev.replay.library.StoragePart",
    "dev.replay.record.RecordPart",
    "dev.replay.play.PlayPart",
    "dev.replay.sound.SoundPart",
    "dev.replay.export.ExportPart",
    "dev.replay.ui.UiPart"
  };

  /**
   * The parts with made-up data behind the same API.
   *
   * <p>Used with {@code -Dsapphire.replayFake=true}.
   */
  static final String[] FAKE_PARTS = {"dev.replay.engine.FakeEngine", "dev.replay.ui.UiPart"};

  private static final Class<?>[] SERVICES = {RecordingControl.class, Highlights.class, Library.class, Projects.class,
      Player.class, Exporter.class, FfmpegSetup.class, Thumbnails.class, ResourcePacks.class};

  private static EngineImpl instance;

  private final Map<Class<?>, Object> services = new ConcurrentHashMap<>();
  private final Map<Class<?>, Object> missing = new ConcurrentHashMap<>();
  private final List<Part> parts = new ArrayList<>();
  private final Loop loop = new Loop(LOG);
  private final Events events = new Events(loop);
  private final ThreadPoolExecutor files;
  private final File folder;
  private final SettingsStore store;
  private volatile EngineSettings settings = EngineSettings.defaults();
  private ReplayError startupError;

  EngineImpl(File folder) {
    this.folder = folder;
    store = new SettingsStore(folder);
    files = new ThreadPoolExecutor(1, 1, 10, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), task -> {
      Thread thread = new Thread(task, "Replay files");
      thread.setDaemon(true);
      return thread;
    });
    files.allowCoreThreadTimeOut(true);
  }

  /**
   * Returns the engine. Never null.
   *
   * <p>It has no parts before the mod has started, so everything does nothing.
   */
  public static EngineImpl instance() {
    if (instance == null) instance = new EngineImpl(new File("replays"));
    return instance;
  }

  static void start(File folder, String[] partNames) {
    instance = new EngineImpl(folder);
    instance.load(partNames);
  }

  void load(String[] partNames) {
    try {
      settings = store.load();
    } catch (IOException e) {
      LOG.warn("Using the default clip settings", e);
    }
    for (String name : partNames) {
      try {
        Part part = (Part) Class.forName(name).getConstructor().newInstance();
        part.start(this);
        parts.add(part);
      } catch (ClassNotFoundException e) {
        // the class does not exist yet, or one it needs is missing
        if (!name.equals(e.getMessage())) failed(name, e);
      } catch (Exception | LinkageError e) {
        failed(name, e);
      }
    }
    if (startupError != null) return;
    List<String> absent = new ArrayList<>();
    for (Class<?> type : SERVICES) if (!services.containsKey(type)) absent.add(type.getSimpleName());
    if (!absent.isEmpty()) startupError = new ReplayError(ReplayError.Code.INTERNAL, "Missing: " + absent, 0);
  }

  private void failed(String part, Throwable why) {
    LOG.error("{} did not start", part, why);
    if (startupError == null) startupError = new ReplayError(ReplayError.Code.INTERNAL, part + ": " + why, 0);
  }

  /**
   * Invoked once per game loop.
   */
  public static void loop() {
    if (instance != null) instance.loop.run();
  }

  void runLoop() {
    loop.run();
  }

  /**
   * Invoked when the game closes.
   */
  public static void shutdown() {
    if (instance != null) instance.close();
  }

  void close() {
    for (Part part : parts) {
      try {
        part.shutdown();
      } catch (Exception | LinkageError e) {
        LOG.error("{} did not shut down", part.getClass().getName(), e);
      }
    }
    files.shutdown();
    try {
      if (!files.awaitTermination(3, TimeUnit.SECONDS)) LOG.warn("Clip files were still being written");
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }

  @Override
  public boolean available() {
    return startupError == null && !parts.isEmpty();
  }

  @Override
  public ReplayError startupError() {
    return startupError == null && parts.isEmpty() ? ReplayError.of(ReplayError.Code.INTERNAL) : startupError;
  }

  @Override
  public File folder() {
    return folder;
  }

  @Override
  public EngineSettings settings() {
    return settings;
  }

  @Override
  public void settings(EngineSettings next) {
    EngineSettings before = settings;
    if (next == null || next.equals(before)) return;
    settings = next;
    for (Part part : parts) {
      try {
        part.settingsChanged(before, next);
      } catch (Exception | LinkageError e) {
        LOG.error("{} did not take new settings", part.getClass().getName(), e);
      }
    }
    events.settingsChanged(next);
    files.execute(() -> {
      // a newer save is queued
      if (settings != next) return;
      try {
        store.save(next);
      } catch (IOException e) {
        LOG.error("Clip settings were not saved", e);
      }
    });
  }

  @Override
  public <T> void provide(Class<T> type, T service) {
    services.put(type, service);
  }

  @Override
  public <T> T find(Class<T> type) {
    return type.cast(services.get(type));
  }

  private <T> T service(Class<T> type) {
    Object service = services.get(type);
    if (service == null) service = missing.computeIfAbsent(type, t -> Missing.service(t, loop, folder));
    return type.cast(service);
  }

  @Override
  public void post(Runnable task) {
    loop.execute(task);
  }

  @Override
  public EngineListener events() {
    return events;
  }

  @Override
  public <T> WorkJob<T> job() {
    return new WorkJob<>(loop);
  }

  @Override
  public <T> WorkJob<T> failed(ReplayError error) {
    WorkJob<T> job = job();
    job.fail(error);
    return job;
  }

  @Override
  public boolean recordingForbidden() {
    return ServerRule.forbidsRecording();
  }

  @Override
  public Executor files() {
    return files;
  }

  @Override
  public RecordingControl recording() {
    return service(RecordingControl.class);
  }

  @Override
  public Highlights highlights() {
    return service(Highlights.class);
  }

  @Override
  public Library library() {
    return service(Library.class);
  }

  @Override
  public Projects projects() {
    return service(Projects.class);
  }

  @Override
  public Player player() {
    return service(Player.class);
  }

  @Override
  public Exporter exporter() {
    return service(Exporter.class);
  }

  @Override
  public FfmpegSetup ffmpeg() {
    return service(FfmpegSetup.class);
  }

  @Override
  public Thumbnails thumbnails() {
    return service(Thumbnails.class);
  }

  @Override
  public ResourcePacks resourcePacks() {
    return service(ResourcePacks.class);
  }

  @Override
  public void addListener(EngineListener listener) {
    events.add(listener);
  }

  @Override
  public void removeListener(EngineListener listener) {
    events.remove(listener);
  }
}
