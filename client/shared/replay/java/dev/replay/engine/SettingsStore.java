package dev.replay.engine;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.replay.api.EngineSettings;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;

/**
 * Stores {@link EngineSettings} in settings.json.
 *
 * <p>The fields are read from the class, whose constructor takes them in the order they are declared. A new setting does
 * not have to be added here. Missing or invalid values use the default.
 */
final class SettingsStore {
  private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

  private final Path file;

  SettingsStore(File folder) {
    file = new File(folder, "settings.json").toPath();
  }

  /**
   * Load the settings. Returns the defaults if there is no file.
   */
  EngineSettings load() throws IOException {
    if (!Files.isRegularFile(file)) return EngineSettings.defaults();
    JsonElement json;
    try {
      json = new JsonParser().parse(new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
    } catch (RuntimeException e) {
      throw new IOException(file.getFileName() + " is damaged", e);
    }
    return fromJson(json.isJsonObject() ? json.getAsJsonObject() : new JsonObject());
  }

  void save(EngineSettings settings) throws IOException {
    Files.createDirectories(file.getParent());
    Path next = file.resolveSibling("settings.json.tmp");
    try (FileChannel out = FileChannel.open(next, StandardOpenOption.CREATE, StandardOpenOption.WRITE,
        StandardOpenOption.TRUNCATE_EXISTING)) {
      ByteBuffer text = ByteBuffer.wrap(GSON.toJson(toJson(settings)).getBytes(StandardCharsets.UTF_8));
      while (text.hasRemaining()) out.write(text);
      out.force(true);
    }
    Files.move(next, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
  }

  static JsonObject toJson(EngineSettings settings) {
    JsonObject json = new JsonObject();
    for (Field field : fields()) json.add(field.getName(), GSON.toJsonTree(get(field, settings), field.getGenericType()));
    return json;
  }

  static EngineSettings fromJson(JsonObject json) {
    List<Object> values = new ArrayList<>();
    for (Field field : fields()) {
      Object value = null;
      try {
        value = GSON.fromJson(json.get(field.getName()), field.getGenericType());
      } catch (RuntimeException ignored) {
        // the default is used
      }
      values.add(value == null ? get(field, EngineSettings.defaults()) : value);
    }
    try {
      Constructor<?> constructor = EngineSettings.class.getConstructors()[0];
      return (EngineSettings) constructor.newInstance(values.toArray());
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException(e);
    }
  }

  private static List<Field> fields() {
    List<Field> fields = new ArrayList<>();
    for (Field field : EngineSettings.class.getDeclaredFields())
      if (!Modifier.isStatic(field.getModifiers()) && !field.isSynthetic()) fields.add(field);
    return fields;
  }

  private static Object get(Field field, EngineSettings from) {
    try {
      return field.get(from);
    } catch (IllegalAccessException e) {
      throw new IllegalStateException(e);
    }
  }
}
