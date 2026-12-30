package dev.sui.config;

import com.google.gson.JsonObject;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Handles JSON profile files on disk. Independent of Minecraft, so it can be checked directly.
 */
public final class ProfileFiles {
  private final File directory;

  /**
   * What a file is called in messages ("Profile", "Preset").
   */
  private final String kind;

  public ProfileFiles(File directory) {
    this(directory, "Profile");
  }

  public ProfileFiles(File directory, String kind) {
    this.directory = directory;
    this.kind = kind;
  }

  public File directory() {
    return directory;
  }

  /**
   * Returns the saved name that matches {@code name} ignoring case, or null.
   *
   * <p>Windows file names ignore case, so two names that differ only in case are one file.
   */
  public String existing(String name) {
    for (String other : list()) if (other.equalsIgnoreCase(name)) return other;
    return null;
  }

  public List<String> list() {
    File[] files =
        directory.listFiles((dir, name) -> name.toLowerCase(Locale.ROOT).endsWith(".json"));
    if (files == null) return Collections.emptyList();
    Arrays.sort(files, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
    List<String> names = new ArrayList<>();
    for (File file : files) names.add(file.getName().substring(0, file.getName().length() - 5));
    return names;
  }

  public JsonObject load(String name) throws IOException {
    ensureName(name, kind);
    return JsonFiles.read(file(name));
  }

  public void save(String name, JsonObject value) throws IOException {
    ensureName(name, kind);
    JsonFiles.writeAtomic(file(name), value);
  }

  public void create(String name, JsonObject value) throws IOException {
    ensureName(name, kind);
    File target = file(name);
    if (target.exists() || existing(name) != null) throw new IOException(kind + " already exists: " + name);
    JsonFiles.create(target, value);
  }

  public void rename(String from, String to) throws IOException {
    ensureName(from, kind);
    ensureName(to, kind);
    if (from.equals(to)) return;
    File source = file(from), target = file(to);
    if (!source.isFile()) throw new IOException(kind + " does not exist: " + from);
    String clash = existing(to);
    if (clash != null && !clash.equalsIgnoreCase(from)) throw new IOException(kind + " already exists: " + to);
    if (from.equalsIgnoreCase(to)) {
      Path temp = Files.createTempFile(directory.toPath(), "profile-rename-", ".tmp");
      try {
        Files.move(source.toPath(), temp, StandardCopyOption.REPLACE_EXISTING);
      } catch (IOException error) {
        Files.deleteIfExists(temp);
        throw error;
      }
      try {
        Files.move(temp, target.toPath());
      } catch (IOException error) {
        Files.move(temp, source.toPath());
        throw error;
      }
    } else {
      Files.move(source.toPath(), target.toPath());
    }
  }

  public void delete(String name) throws IOException {
    ensureName(name, kind);
    File target = file(name);
    if (target.exists() && !target.delete())
      throw new IOException("Could not delete " + kind.toLowerCase(Locale.ROOT) + ": " + name);
  }

  public File file(String name) {
    return new File(directory, name + ".json");
  }

  public static void ensureName(String name) {
    ensureName(name, "Profile");
  }

  /**
   * Throws if a name is not allowed.
   *
   * <p>Names are 3-40 letters, digits, spaces, _ - [ ], with no space at either end, and must not be reserved by Windows
   * (CON, NUL, COM1...).
   */
  public static void ensureName(String name, String kind) {
    if (name == null
        || name.length() < 3
        || name.length() > 40
        || !name.matches("[a-zA-Z0-9 _\\-\\[\\]]+")
        || !name.trim().equals(name))
      throw new IllegalArgumentException(kind + " names must be 3-40 filename-safe characters");
    if (name.toUpperCase(Locale.ROOT).matches("(CON|PRN|AUX|NUL|COM[0-9]|LPT[0-9])"))
      throw new IllegalArgumentException("Windows does not allow the name " + name);
  }
}
