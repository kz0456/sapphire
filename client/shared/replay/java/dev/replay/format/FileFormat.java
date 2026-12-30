package dev.replay.format;

import java.io.File;
import java.io.IOException;

/**
 * The format behind {@link Storage}.
 */
public final class FileFormat implements Storage {
  @Override
  public ReplayFile open(File file) throws IOException {
    return new ReplayReader(file);
  }

  @Override
  public RecordingFile create(File file, FileInfo info) throws IOException {
    return ReplayWriter.create(file, info);
  }

  @Override
  public Ring ring() {
    return new RingStore();
  }

  @Override
  public LogWriter log(SegmentStore target) {
    return new BlockWriter(target);
  }

  @Override
  public ChunkCopy chunkCopy() {
    return new ChunkCopyStore();
  }
}
