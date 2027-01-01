package dev.replay.library;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.replay.api.SourceId;
import dev.replay.engine.EngineContext;
import dev.replay.engine.EngineImpl;
import dev.replay.format.Json;
import dev.replay.format.SafeFiles;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What the player decided about the files, which are names, favorites, earlier folders and the last project. Stored in
 * library.json.
 *
 * <p>Can be used from any thread. Two games can share the folder, so saving only changes what was changed here.
 */
public final class LibraryState {
  private final EngineContext context;
  private final Path file;
  private final Map<String, Entry> entries = new HashMap<>();

  /**
   * The folders which were chosen for clips before the current one.
   */
  private final Set<String> folders = new LinkedHashSet<>();
  private String lastProject;
  private boolean loaded, saving, projectChanged;

  /**
   * What was changed since the last save.
   */
  private final Set<String> changed = new HashSet<>();

  private static final class Entry {
    String name = "";
    boolean favourite;
  }

  public LibraryState(EngineContext context) {
    this.context = context;
    file = context.folder().toPath().resolve("library.json");
  }

  private void load() {
    if (loaded) return;
    loaded = true;
    read();
  }

  /**
   * Take over what another game has written in the meantime.
   */
  synchronized void reread() {
    loaded = true;
    Map<String, Entry> own = new HashMap<>();
    for (String id : changed) own.put(id, entries.get(id));
    Map<String, Entry> known = new HashMap<>(entries);
    String project = lastProject;
    entries.clear();
    lastProject = null;
    if (!read()) {
      // the file is gone or damaged, so only what is known here can be used
      entries.clear();
      entries.putAll(known);
      lastProject = project;
      return;
    }
    own.forEach((id, entry) -> {
      if (entry == null) entries.remove(id);
      else entries.put(id, entry);
    });
    if (projectChanged) lastProject = project;
  }

  /**
   * Read the state from the disk.
   *
   * @return Whether there was something to read.
   */
  private boolean read() {
    if (!Files.isRegularFile(file)) return false;
    try {
      JsonObject json = Json.parse(Files.readAllBytes(file), 16 << 20);
      lastProject = Json.text(json, "lastProject", null, 64);
      JsonElement earlier = json.get("folders");
      if (earlier != null && earlier.isJsonArray())
        for (JsonElement one : earlier.getAsJsonArray()) if (one.isJsonPrimitive()) folders.add(one.getAsString());
      for (Map.Entry<String, JsonElement> e : Json.object(json, "files").entrySet()) {
        if (!e.getValue().isJsonObject()) continue;
        Entry entry = entry(e.getKey());
        entry.name = Json.text(e.getValue().getAsJsonObject(), "name", "", 64);
        entry.favourite = Json.flag(e.getValue().getAsJsonObject(), "favourite", false);
      }
      return true;
    } catch (IOException e) {
      EngineImpl.LOG.error("The names and favourites of the clips cannot be read; the file is kept as library.json.damaged", e);
      try {
        SafeFiles.move(file, file.resolveSibling("library.json.damaged"));
      } catch (IOException again) {
        EngineImpl.LOG.error("It could not be renamed", again);
      }
      return false;
    }
  }

  private Entry entry(String id) {
    return entries.computeIfAbsent(id, k -> new Entry());
  }

  synchronized String name(SourceId id) {
    load();
    Entry entry = entries.get(id.value);
    return entry == null ? "" : entry.name;
  }

  synchronized boolean favourite(SourceId id) {
    load();
    Entry entry = entries.get(id.value);
    return entry != null && entry.favourite;
  }

  synchronized void name(SourceId id, String name) {
    load();
    entry(id.value).name = name;
    changed.add(id.value);
    save();
  }

  synchronized void favourite(SourceId id, boolean on) {
    load();
    entry(id.value).favourite = on;
    changed.add(id.value);
    save();
  }

  synchronized void forget(SourceId id) {
    load();
    if (entries.remove(id.value) == null) return;
    changed.add(id.value);
    save();
  }

  synchronized List<String> folders() {
    load();
    return new ArrayList<>(folders);
  }

  /**
   * Remember a folder, as its clips stay there when another is chosen.
   */
  synchronized void folder(String folder) {
    load();
    if (!folder.trim().isEmpty() && folders.add(folder.trim())) save();
  }

  public synchronized String lastProject() {
    load();
    return lastProject;
  }

  public synchronized void lastProject(String name) {
    load();
    if (java.util.Objects.equals(name, lastProject)) return;
    lastProject = name;
    projectChanged = true;
    save();
  }

  private void save() {
    if (saving) return;
    saving = true;
    context.files().execute(() -> {
      Set<String> sent = new HashSet<>();
      try {
        SafeFiles.write(file, json(sent));
      } catch (IOException e) {
        synchronized (this) {
          changed.addAll(sent);
        }
        EngineImpl.LOG.error("The names and favourites of the clips were not saved", e);
      }
    });
  }

  private synchronized byte[] json(Set<String> sent) {
    saving = false;
    reread();
    sent.addAll(changed);
    changed.clear();
    projectChanged = false;
    JsonObject json = new JsonObject();
    json.addProperty("format", 1);
    if (lastProject != null) json.addProperty("lastProject", lastProject);
    if (!folders.isEmpty()) {
      JsonArray earlier = new JsonArray();
      for (String folder : folders) earlier.add(new JsonPrimitive(folder));
      json.add("folders", earlier);
    }
    JsonObject files = new JsonObject();
    entries.forEach((id, entry) -> {
      if (entry.name.isEmpty() && !entry.favourite) return;
      JsonObject o = new JsonObject();
      o.addProperty("name", entry.name);
      o.addProperty("favourite", entry.favourite);
      files.add(id, o);
    });
    json.add("files", files);
    return json.toString().getBytes(StandardCharsets.UTF_8);
  }
}
