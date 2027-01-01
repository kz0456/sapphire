package dev.replay.api;

import java.util.Set;

/**
 * A video encoder of the ffmpeg which was found.
 */
public final class EncoderInfo extends Value {
  /**
   * The name ffmpeg uses, such as h264_nvenc.
   */
  public final String name;
  public final ExportSettings.Codec codec;
  public final boolean hardware;

  /**
   * Whether a test picture could be encoded.
   */
  public final boolean works;
  public final int maxWidth;
  public final int maxFps1080;

  /**
   * The color formats it can write.
   */
  public final Set<ExportSettings.Colour> colours;

  /**
   * Whether it can keep every pixel.
   */
  public boolean canBeLossless() {
    return codec.canBeLossless() && (name.startsWith("lib") || name.endsWith("_nvenc"));
  }

  public EncoderInfo(String name, ExportSettings.Codec codec, boolean hardware, boolean works, int maxWidth,
      int maxFps1080, Set<ExportSettings.Colour> colours) {
    this.name = name;
    this.codec = codec;
    this.hardware = hardware;
    this.works = works;
    this.maxWidth = maxWidth;
    this.maxFps1080 = maxFps1080;
    this.colours = Limits.enums(ExportSettings.Colour.class, colours);
  }

  @Override
  Object[] values() {
    return new Object[] {name, codec, hardware, works, maxWidth, maxFps1080, colours};
  }
}
