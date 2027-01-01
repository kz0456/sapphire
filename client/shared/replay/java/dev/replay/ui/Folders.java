package dev.replay.ui;

import dev.replay.api.LibraryItem;
import dev.replay.api.Replays;
import dev.replay.ui.kit.ClipsScreen;
import dev.replay.ui.kit.Menu;
import dev.sapphire.text.T;
import dev.sui.Sui;
import dev.sui.feature.Features;
import dev.sui.feature.clips.ClipsModule;
import java.io.File;

/**
 * Where clips, recordings and finished videos are saved.
 */
final class Folders {
  private Folders() {}

  static File clips() {
    return Replays.engine().library().folder(LibraryItem.Kind.CLIP);
  }

  static void chooseClips() {
    Desktop.pickFolder(T.t("Save clips and recordings in"), clips(), picked -> {
      if (picked != null) clips(picked.getAbsolutePath());
    });
  }

  private static void clips(String folder) {
    ClipsModule module = Features.get(ClipsModule.class);
    if (module == null) return;
    module.folder.set(folder);
    Replays.engine().settings(Replays.engine().settings().withClipFolder(folder));
    if (Sui.config() != null) Sui.config().save(Sui.hud());
  }

  private static File videos() {
    return Replays.engine().exporter().folder();
  }

  private static void chooseVideos() {
    Desktop.pickFolder(T.t("Save videos in"), videos(), picked -> {
      if (picked != null) videos(picked.getAbsolutePath());
    });
  }

  private static void videos(String folder) {
    Replays.engine().settings(Replays.engine().settings().withExportFolder(folder));
  }

  /**
   * Create the menu for the folder of clips and recordings.
   */
  static Menu clipsMenu(ClipsScreen screen) {
    return menu(screen, clips(), Folders::chooseClips, Replays.engine().settings().clipFolder.isEmpty() ? null : () -> clips(""));
  }

  /**
   * Create the menu for the folder of finished videos.
   */
  static Menu videosMenu(ClipsScreen screen) {
    return menu(screen, videos(), Folders::chooseVideos, Replays.engine().settings().exportFolder.isEmpty() ? null : () -> videos(""));
  }

  private static Menu menu(ClipsScreen screen, File folder, Runnable choose, Runnable reset) {
    Menu menu = new Menu(screen).item("Choose a folder", "folder", Words.folder(folder), true, choose)
        .item("Open the folder", "eye", null, true, () -> Desktop.open(folder));
    if (reset != null) menu.item("Use the usual folder", "rotate-ccw", null, true, reset);
    return menu;
  }
}
