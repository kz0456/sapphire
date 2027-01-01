package dev.replay.export;

import dev.replay.api.EncoderInfo;
import dev.replay.api.ExportSettings;
import dev.replay.api.ExportSettings.Codec;
import dev.replay.api.ExportSettings.Colour;
import dev.replay.api.ExportSettings.Rate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The video encoders of ffmpeg which are used, and their arguments.
 */
final class Encoder {
  private enum Kind { NVENC, AMF, QSV, VAAPI, X264, OPENH264, X265, SVT, VPX, PRORES, FFV1 }

  /**
   * All encoders in the order they are tried.
   */
  static final List<Encoder> ALL = here(Arrays.asList(
      new Encoder("h264_nvenc", Codec.H264, Kind.NVENC, 1, 51, 4096, "yuv420p", null, "yuv444p", null, null, null),
      new Encoder("h264_amf", Codec.H264, Kind.AMF, 0, 51, 4096, "nv12", null, null, null, null, null),
      new Encoder("h264_qsv", Codec.H264, Kind.QSV, 1, 51, 4096, "nv12", null, null, null, null, null),
      new Encoder("h264_vaapi", Codec.H264, Kind.VAAPI, 1, 51, 4096, "nv12", null, null, null, null, null),
      new Encoder("libx264", Codec.H264, Kind.X264, 0, 51, 16384, "yuv420p", "yuv422p", "yuv444p", "yuv420p10le",
          "yuv422p10le", "yuv444p10le"),
      new Encoder("libopenh264", Codec.H264, Kind.OPENH264, 1, 51, 3840, "yuv420p", null, null, null, null, null),
      new Encoder("hevc_nvenc", Codec.HEVC, Kind.NVENC, 1, 51, 8192, "yuv420p", null, "yuv444p", "p010le", null, null),
      new Encoder("hevc_amf", Codec.HEVC, Kind.AMF, 0, 51, 8192, "nv12", null, null, "p010le", null, null),
      new Encoder("hevc_qsv", Codec.HEVC, Kind.QSV, 1, 51, 8192, "nv12", null, null, "p010le", null, null),
      new Encoder("hevc_vaapi", Codec.HEVC, Kind.VAAPI, 1, 51, 8192, "nv12", null, null, "p010le", null, null),
      new Encoder("libx265", Codec.HEVC, Kind.X265, 0, 51, 16384, "yuv420p", "yuv422p", "yuv444p", "yuv420p10le",
          "yuv422p10le", "yuv444p10le"),
      new Encoder("av1_nvenc", Codec.AV1, Kind.NVENC, 1, 63, 8192, "yuv420p", null, null, "p010le", null, null),
      new Encoder("av1_amf", Codec.AV1, Kind.AMF, 0, 63, 8192, "nv12", null, null, "p010le", null, null),
      new Encoder("av1_qsv", Codec.AV1, Kind.QSV, 1, 51, 8192, "nv12", null, null, "p010le", null, null),
      new Encoder("av1_vaapi", Codec.AV1, Kind.VAAPI, 1, 63, 8192, "nv12", null, null, "p010le", null, null),
      new Encoder("libsvtav1", Codec.AV1, Kind.SVT, 1, 63, 16384, "yuv420p", null, null, "yuv420p10le", null, null),
      new Encoder("libvpx-vp9", Codec.VP9, Kind.VPX, 0, 63, 16384, "yuv420p", "yuv422p", "yuv444p", "yuv420p10le",
          "yuv422p10le", "yuv444p10le"),
      new Encoder("prores_ks", Codec.PRORES, Kind.PRORES, 0, 0, 16384, null, null, null, null, "yuv422p10le",
          "yuv444p10le"),
      new Encoder("ffv1", Codec.FFV1, Kind.FFV1, 0, 0, 16384, "yuv420p", "yuv422p", "yuv444p", "yuv420p10le",
          "yuv422p10le", "yuv444p10le")));

  /**
   * Leaves out the encoders which do not exist on this system.
   */
  private static List<Encoder> here(List<Encoder> encoders) {
    boolean linux = System.getProperty("os.name", "").startsWith("Linux");
    List<Encoder> found = new ArrayList<>();
    // Fedora leaves x264 out of its ffmpeg and has OpenH264 instead
    for (Encoder encoder : encoders)
      if (linux || encoder.kind != Kind.VAAPI && encoder.kind != Kind.OPENH264) found.add(encoder);
    return Collections.unmodifiableList(found);
  }

  final String name;
  final Codec codec;
  final boolean hardware;
  private final Kind kind;
  private final int best;
  private final int worst;
  private final int maxWidth;
  private final Map<Colour, String> formats = new EnumMap<>(Colour.class);

  private Encoder(String name, Codec codec, Kind kind, int best, int worst, int maxWidth, String... formats) {
    this.name = name;
    this.codec = codec;
    this.kind = kind;
    this.best = best;
    this.worst = worst;
    this.maxWidth = maxWidth;
    hardware = kind == Kind.NVENC || kind == Kind.AMF || kind == Kind.QSV || kind == Kind.VAAPI;
    for (Colour colour : Colour.values())
      if (formats[colour.ordinal()] != null) this.formats.put(colour, formats[colour.ordinal()]);
  }

  /**
   * Returns the encoders which can do the job with the best first.
   *
   * <p>Starts with the wanted one, followed by those of the graphics card and then the slow ones.
   */
  static List<Encoder> candidates(ExportSettings settings, boolean softwareOnly) {
    List<Encoder> found = new ArrayList<>();
    for (Encoder encoder : ALL)
      if (encoder.codec == settings.codec && encoder.formats.containsKey(settings.colour)
          && !(softwareOnly && encoder.hardware) && (!lossless(settings) || encoder.canBeLossless())) found.add(encoder.name.equals(settings.encoder) ? 0 : found.size(), encoder);
    return found;
  }

  EncoderInfo info(boolean works) {
    return new EncoderInfo(name, codec, hardware, works, maxWidth, 1000, formats.keySet());
  }

  Colour firstColour() {
    return formats.keySet().iterator().next();
  }

  /**
   * Whether the settings ask the encoder to keep every pixel.
   */
  private static boolean lossless(ExportSettings settings) {
    return settings.rate == Rate.LOSSLESS && settings.targetBytes == 0 && settings.codec.canTargetSize();
  }

  private boolean canBeLossless() {
    return codec.canBeLossless() && (kind == Kind.NVENC || kind == Kind.X264 || kind == Kind.X265 || kind == Kind.VPX);
  }

  /**
   * Returns the arguments between the input and the output file.
   *
   * @param bitRate The bit rate, or 0 to go by quality.
   */
  List<String> arguments(ExportSettings settings, long bitRate) {
    List<String> a = new ArrayList<>();
    if (kind == Kind.VAAPI) add(a, "-init_hw_device", "vaapi");
    add(a, "-an", "-vf", "scale=out_color_matrix=bt709:out_range=tv,format=" + formats.get(settings.colour)
        + ",setparams=color_primaries=bt709:color_trc=bt709:colorspace=bt709:range=tv"
        + (kind == Kind.VAAPI ? ",hwupload" : ""),
        "-c:v", name);
    if (kind != Kind.FFV1 && kind != Kind.PRORES)
      add(a, "-g", String.valueOf(Math.max(1, Math.round(settings.keyframeSeconds * settings.fps()))));
    String q = String.valueOf(quality(settings));
    boolean size = bitRate > 0, lossless = lossless(settings), exact = settings.rate == Rate.CQP && !size;
    boolean even = size && settings.targetBytes == 0 && settings.rate == Rate.CBR;
    switch (kind) {
      case NVENC:
        add(a, "-preset", "p5", "-tune", lossless ? "lossless" : "hq", "-rc", even ? "cbr" : lossless || exact ? "constqp" : "vbr");
        if (size) limits(a, settings, bitRate);
        else if (lossless || exact) add(a, "-qp", lossless ? "0" : q);
        else add(a, "-cq", q, "-b:v", "0");
        if (codec == Codec.H264 && !lossless) add(a, "-bf", "2");
        if (codec == Codec.H264 && !lossless && !exact) add(a, "-spatial-aq", "1");
        break;
      case AMF:
        add(a, "-quality", "quality", "-rc", even ? "cbr" : size ? "vbr_peak" : "cqp");
        if (size) limits(a, settings, bitRate);
        else add(a, "-qp_i", q, "-qp_p", q);
        if (!size && codec == Codec.H264) add(a, "-qp_b", q);
        break;
      case QSV:
        add(a, "-preset", "slow");
        if (size) limits(a, settings, bitRate);
        else if (exact) add(a, "-q:v", q);
        else add(a, "-global_quality", q);
        break;
      case VAAPI:
        add(a, "-rc_mode", even ? "CBR" : size ? "VBR" : "CQP");
        if (size) limits(a, settings, bitRate);
        else add(a, "-global_quality", q);
        break;
      case X264:
      case X265:
        add(a, "-preset", kind == Kind.X264 ? "medium" : "fast");
        if (size) limits(a, settings, bitRate);
        else if (kind == Kind.X264 && lossless) add(a, "-qp", "0");
        else if (!lossless) add(a, exact ? "-qp" : "-crf", q);
        if (kind == Kind.X264 && even) add(a, "-x264-params", "nal-hrd=cbr:force-cfr=1");
        if (kind == Kind.X265) add(a, "-x265-params", "log-level=error" + (lossless ? ":lossless=1" : even ? ":strict-cbr=1" : ""));
        break;
      case OPENH264:
        add(a, "-profile:v", "high");
        if (size) add(a, "-rc_mode", "bitrate", "-b:v", String.valueOf(bitRate));
        else add(a, "-rc_mode", "quality", "-qmin", q, "-qmax", q, "-b:v", "100M");
        break;
      case SVT:
        // this encoder refuses -maxrate next to a bit rate
        add(a, "-preset", "8", size ? "-b:v" : exact ? "-qp" : "-crf", size ? String.valueOf(bitRate) : q);
        if (even) add(a, "-svtav1-params", "rc=2:pred-struct=1");
        break;
      case VPX:
        add(a, "-row-mt", "1", "-deadline", "good", "-cpu-used", "4");
        if (size) limits(a, settings, bitRate);
        else if (lossless) add(a, "-lossless", "1");
        else add(a, "-crf", q, "-b:v", "0");
        if (exact) add(a, "-qmin", q, "-qmax", q);
        break;
      case PRORES:
        add(a, "-profile:v", settings.colour == Colour.YUV444_10 ? "4" : "3");
        break;
      default:
        add(a, "-level", "3", "-slices", "16", "-g", "1");
    }
    if (codec == Codec.HEVC) add(a, "-tag:v", "hvc1");
    a.addAll(settings.extraArguments);
    return a;
  }

  private static void limits(List<String> a, ExportSettings settings, long bitRate) {
    boolean fits = settings.targetBytes > 0, even = !fits && settings.rate == Rate.CBR;
    long peak = fits ? bitRate * 3 / 2 : even ? bitRate : Math.max(bitRate, settings.peakKbps * 1000L);
    if (even) add(a, "-minrate", String.valueOf(bitRate));
    add(a, "-b:v", String.valueOf(bitRate), "-maxrate", String.valueOf(peak), "-bufsize", String.valueOf(even ? bitRate : Math.max(peak, bitRate * 2)));
  }

  private static void add(List<String> list, String... values) {
    Collections.addAll(list, values);
  }

  private int quality(ExportSettings settings) {
    int q = settings.customQuality;
    if (settings.rate != Rate.CQP) {
      int[] by = codec == Codec.H264 ? new int[] {28, 23, 18, 12}
          : codec == Codec.HEVC ? new int[] {30, 25, 20, 14}
          : codec == Codec.AV1 ? new int[] {40, 32, 26, 18} : new int[] {40, 34, 28, 18};
      q = by[settings.quality.ordinal()];
    }
    q = Math.max(best, Math.min(worst, q));
    return (kind == Kind.AMF || kind == Kind.VAAPI) && codec == Codec.AV1 ? 4 * q : q;
  }

  /**
   * Returns the extension of the file which is written while the pictures arrive.
   *
   * <p>MP4 keeps frame times exactly.
   */
  String videoSuffix() {
    return kind == Kind.PRORES ? ".mov" : kind == Kind.FFV1 ? ".mkv" : ".mp4";
  }
}
