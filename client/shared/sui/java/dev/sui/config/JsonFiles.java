package dev.sui.config;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

public final class JsonFiles {
  public static JsonObject read(File source) throws IOException {
    try (Reader reader = Files.newBufferedReader(source.toPath(), StandardCharsets.UTF_8)) {
      return new JsonParser().parse(reader).getAsJsonObject();
    }
  }

  public static void writeAtomic(File destination, JsonObject root) throws IOException {
    write(destination, root, true);
  }

  static void create(File destination, JsonObject root) throws IOException {
    write(destination, root, false);
  }

  /**
   * Copies a file next to itself, unless such a copy with the same bytes is already there.
   *
   * <p>The copy is named after {@code source} plus {@code suffix}, and is numbered when that is taken by a different file.
   */
  static File keepCopy(File source, String suffix) throws IOException {
    Path from = source.toPath().toAbsolutePath();
    byte[] bytes = Files.readAllBytes(from);
    String base = from.getFileName().toString() + suffix;
    Path to = from.resolveSibling(base);
    for (int n = 2; Files.exists(to); n++) {
      if (java.util.Arrays.equals(bytes, Files.readAllBytes(to))) return to.toFile();
      to = from.resolveSibling(base + "-" + n);
    }
    Files.write(to, bytes, StandardOpenOption.CREATE_NEW);
    return to.toFile();
  }

  private static void write(File destination, JsonObject root, boolean replace) throws IOException {
    Path target = destination.toPath().toAbsolutePath();
    Files.createDirectories(target.getParent());
    Path temp = Files.createTempFile(target.getParent(), target.getFileName().toString(), ".tmp");
    try {
      try (Writer writer = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
        new GsonBuilder().setPrettyPrinting().create().toJson(root, writer);
      }
      if (replace) {
        try {
          Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException unsupported) {
          Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
        }
      } else {
        Files.move(temp, target);
      }
    } finally {
      Files.deleteIfExists(temp);
    }
  }

  private JsonFiles() {}
}
