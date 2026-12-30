package dev.replay.api;

import java.util.List;

public interface Exporter {
  /**
   * Find the available encoders. These are probed once, then cached.
   */
  Job<List<EncoderInfo>> encoders();

  /**
   * Estimate what an export needs from what is known. This is fast.
   */
  ExportEstimate estimate(Project project, ExportSettings settings);

  /**
   * Start an export in the open session, or open one if there is none.
   *
   * <p>Only one job can run at a time. Another one fails with {@code BUSY}. The UI keeps drawing its screen while it runs,
   * and closing the session cancels it.
   */
  ExportJob start(Project project, ExportSettings settings, TitlePainter painter);

  java.io.File folder();

  /**
   * Returns the running export, or null if there is none.
   */
  ExportJob running();
}
