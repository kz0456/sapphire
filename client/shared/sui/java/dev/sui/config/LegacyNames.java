package dev.sui.config;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;






public final class LegacyNames {
  private static final String[][] FILES = {
      {"config/sapphire-migrations.txt", "config/sapphire-migrations.txt"},
      {"config/sapphire-soundtweaks.txt", "config/sapphire-soundtweaks.txt"},
      {"config/sapphire-staff-keys.txt", "config/sapphire-staff-keys.txt"},
      {"logs/sapphire-stalls.log", "logs/sapphire-stalls.log"},
      {"logs/sapphire-stalls.old.log", "logs/sapphire-stalls.old.log"},
      {"config/cbui.json", "config/sui.json"},
      {"config/cbui-hudprofile", "config/sui-hudprofile"},
      {"config/cbui-hudprofile.log", "config/sui-hudprofile.log"},
  };

  /**
   * Pairs of prefixes. Files starting with the first are renamed to start with the second.
   */
  private static final String[][] PREFIXES = {
      {"config", "sapphire-profile-", "sapphire-profile-"},
      {"logs", "sapphire-debug-", "sapphire-debug-"},
  };
  private static final String OLD_FOLDER = "sapphire", NEW_FOLDER = "sapphire";
  private static final String OLD_MENU_KEY = "key_Open sapphire module menu:", NEW_MENU_KEY = "key_Open Sapphire module menu:";

  /**
   * The old cape selection, which is removed along with its folder if that is empty.
   */
  private static final String OLD_CAPE_FILE = "config/sapphire-cosmetics.json", OLD_CAPE_FOLDER = "sapphire-cosmetics";

  private LegacyNames() {}

  public static void migrate(File game) {
    for (String[] pair : FILES) {
      try { move(new File(game, pair[0]), new File(game, pair[1])); } catch (Throwable ignored) { }
    }
    for (String[] rule : PREFIXES) {
      try {
        File dir = new File(game, rule[0]);
        String[] names = dir.list();
        if (names != null) for (String name : names)
          if (name.startsWith(rule[1])) move(new File(dir, name), new File(dir, rule[2] + name.substring(rule[1].length())));
      } catch (Throwable ignored) { }
    }
    try { mergeFolder(new File(game, OLD_FOLDER), new File(game, NEW_FOLDER)); } catch (Throwable ignored) { }
    try { mergeFolder(new File(game, "config/cbui"), new File(game, "config/sui")); } catch (Throwable ignored) { }
    try { renameMenuKey(new File(game, "options.txt")); } catch (Throwable ignored) { }
    try {
      new File(game, OLD_CAPE_FILE).delete();
      File library = new File(game, OLD_CAPE_FOLDER);
      String[] inside = library.list();
      if (library.isDirectory() && inside != null && inside.length == 0) library.delete();
    } catch (Throwable ignored) { }
  }

  /**
   * Renames a file. When both exist the newer name wins and the old file is left alone.
   */
  private static void move(File old, File fresh) {
    if (!old.exists() || fresh.exists()) return;
    File parent = fresh.getParentFile();
    if (parent != null) parent.mkdirs();
    old.renameTo(fresh);
  }

  /**
   * Moves every entry of a folder into another, then removes the old one once it is empty.
   *
   * <p>This is recursive and never overwrites.
   */
  private static void mergeFolder(File old, File fresh) {
    if (!old.isDirectory()) return;
    if (!fresh.exists()) { if (old.renameTo(fresh)) return; fresh.mkdirs(); }
    String[] names = old.list();
    if (names != null) for (String name : names) {
      File from = new File(old, name), to = new File(fresh, name);
      if (from.isDirectory() && to.isDirectory()) mergeFolder(from, to);
      else move(from, to);
    }
    String[] left = old.list();
    if (left != null && left.length == 0) old.delete();
  }

  /**
   * Keep the menu key the player chose when its saved name changed.
   */
  private static void renameMenuKey(File options) throws Exception {
    if (!options.isFile()) return;
    List<String> lines = Files.readAllLines(options.toPath(), StandardCharsets.UTF_8);
    boolean hasNew = false, changed = false;
    for (String line : lines) if (line.startsWith(NEW_MENU_KEY)) hasNew = true;
    List<String> out = new ArrayList<String>(lines.size());
    for (String line : lines) {
      if (line.startsWith(OLD_MENU_KEY)) {
        changed = true;
        if (!hasNew) out.add(NEW_MENU_KEY + line.substring(OLD_MENU_KEY.length()));
      } else out.add(line);
    }
    if (changed) Files.write(options.toPath(), out, StandardCharsets.UTF_8);
  }
}
