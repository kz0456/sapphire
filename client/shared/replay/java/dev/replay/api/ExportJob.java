package dev.replay.api;

import java.io.File;

public interface ExportJob extends Job<File> {
  ExportProgress status();

  SceneFrame preview();
}
