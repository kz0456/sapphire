package dev.replay.ui;

import dev.replay.api.Clip;
import dev.replay.api.Project;
import dev.replay.api.Replays;
import dev.replay.api.ResourcePacks;
import dev.replay.api.Thumbnail;
import dev.replay.ui.kit.Look;
import dev.replay.ui.kit.Ui;
import dev.sapphire.text.T;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * How resource packs are shown, which is their picture and their name without characters that only sort a folder.
 */
final class PackNames {
  private static final Pattern CODES = Pattern.compile("\u00A7.?"),
      FIRST = Pattern.compile("^(?:[^\\p{L}\\p{N}\\[(]|_[0-9a-fk-or](?=[\\p{Lu}\u00A7_]))+"), GAPS = Pattern.compile("\\s+");
  private static final Map<String, String> CLEAN = new HashMap<>();

  private PackNames() {}

  static ResourcePacks all() {
    return Replays.engine().resourcePacks();
  }

  static String folder(String pack) {
    int slash = pack.lastIndexOf('/');
    return slash < 0 ? "" : pack.substring(0, slash);
  }

  /**
   * Returns the name of a pack as it is shown.
   *
   * <p>This is never translated.
   */
  static String shown(String pack) {
    if (CLEAN.size() > 5000) CLEAN.clear();
    return T.raw(CLEAN.computeIfAbsent(pack, PackNames::clean));
  }

  static String clean(String pack) {
    String file = pack.substring(pack.lastIndexOf('/') + 1);
    if (file.length() > 4 && file.toLowerCase(java.util.Locale.ROOT).endsWith(".zip")) file = file.substring(0, file.length() - 4);
    String plain = GAPS.matcher(CODES.matcher(file).replaceAll("")).replaceAll(" ").trim(), name = FIRST.matcher(plain).replaceFirst("");
    return name.isEmpty() ? plain.isEmpty() ? file : plain : name;
  }

  static boolean missing(String pack) {
    return all().find(pack) == null;
  }

  /**
   * Whether none of the packs exist, in which case the clip shows the player's own.
   */
  static boolean allMissing(List<String> packs) {
    if (packs == null || packs.isEmpty()) return false;
    for (String pack : packs) if (!missing(pack)) return false;
    return true;
  }

  static boolean anyMissing(Project project) {
    for (Clip clip : project.clips)
      if (clip.packs != null) for (String pack : clip.packs) if (missing(pack)) return true;
    return false;
  }

  static boolean differ(Project project) {
    for (Clip clip : project.clips) if (!Objects.equals(clip.packs, project.clips.get(0).packs)) return true;
    return false;
  }

  /**
   * Draw the picture of a pack, or a sign if it is gone.
   *
   * @param pack The pack, or null for the game's own.
   */
  static void icon(Ui ui, String pack, float x, float y, float size) {
    if (pack != null && missing(pack)) {
      ui.icon("triangle-alert", x + size * 0.1F, y + size * 0.1F, size * 0.8F, Look.WARN);
      return;
    }
    int pixels = Math.round(size / ui.px);
    Thumbnail picture = all().icon(pack, pixels);
    x = ui.snap(x);
    y = ui.snap(y);
    size = pixels * ui.px;
    if (picture.ready) ui.image(picture.texture, x, y, size, size, Math.min(2.5F, size * 0.17F), 0, 0, 1, 1, -1);
    else ui.fill(x, y, size, size, 2, 0x14FFFFFF);
  }
}
