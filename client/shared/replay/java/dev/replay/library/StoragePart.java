package dev.replay.library;

import dev.replay.adapter.Adapters;
import dev.replay.api.EngineSettings;
import dev.replay.api.Library;
import dev.replay.api.Projects;
import dev.replay.api.Thumbnails;
import dev.replay.engine.EngineContext;
import dev.replay.engine.Part;
import dev.replay.format.FileFormat;
import dev.replay.format.Storage;
import dev.replay.project.ProjectStore;

/**
 * The part for files, which are the format, the library, the projects and the thumbnails.
 */
public final class StoragePart implements Part {
  private LibraryState state;
  private LibraryStore library;

  @Override
  public void start(EngineContext context) {
    state = new LibraryState(context);
    Bin bin = new RecycleBin();
    library = new LibraryStore(context, state, bin, Adapters.wire == null ? 0 : Adapters.wire.protocol());
    ProjectStore projects = new ProjectStore(context, state, bin, id -> library.locate(id) != null);
    PictureCache pictures = new PictureCache(context, library::locate);
    library.connect(projects, pictures);
    context.provide(Storage.class, new FileFormat());
    context.provide(Library.class, library);
    context.provide(LibraryIntake.class, library);
    context.provide(Projects.class, projects);
    context.provide(Thumbnails.class, pictures);
  }

  @Override
  public void settingsChanged(EngineSettings before, EngineSettings now) {
    if (!before.clipFolder.equals(now.clipFolder)) state.folder(before.clipFolder);
    if (!before.clipFolder.equals(now.clipFolder) || before.clipFolderLimitBytes != now.clipFolderLimitBytes) library.refresh();
  }
}
