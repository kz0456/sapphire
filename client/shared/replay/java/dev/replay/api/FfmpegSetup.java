package dev.replay.api;

import java.io.File;

public interface FfmpegSetup {
  enum State { UNKNOWN, FOUND, MISSING, DOWNLOADING }

  State state();

  /**
   * Returns the version of ffmpeg, or null if it was not found.
   */
  String version();

  /**
   * Returns the version of ffmpeg, or null if it was not found.
   */
  File path();
  Job<Boolean> search();

  /**
   * Returns the build which can be downloaded, or null if there is none for this system.
   */
  Offer offer();

  /**
   * Download ffmpeg.
   *
   * <p>Must only be called after the user agreed to exactly this offer.
   */
  Job<File> download(Offer accepted);

  /**
   * A build of ffmpeg and what the user has to be told about it.
   */
  final class Offer extends Value {
    public final String url;
    public final String sha256;
    public final String licence;
    public final String publisher;
    public final long bytes;

    public Offer(String url, String sha256, String licence, String publisher, long bytes) {
      this.url = url;
      this.sha256 = sha256;
      this.licence = licence;
      this.publisher = publisher;
      this.bytes = bytes;
    }

    @Override
    Object[] values() {
      return new Object[] {url, sha256, licence, publisher, bytes};
    }
  }
}
