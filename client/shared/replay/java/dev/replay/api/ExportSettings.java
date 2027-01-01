package dev.replay.api;

import java.io.File;
import java.util.List;

/**
 * How a video is made.
 */
public final class ExportSettings extends Value {
  public enum Container { MP4, MKV, MOV, WEBM }

  public enum Codec {
    H264, HEVC, AV1, VP9, PRORES, FFV1;

    public boolean fits(Container c) {
      switch (this) {
        case H264: case HEVC: return c != Container.WEBM;
        case AV1: case VP9: return c != Container.MOV;
        case PRORES: return c == Container.MKV || c == Container.MOV;
        default: return c == Container.MKV;
      }
    }

    /**
     * Whether {@link #targetBytes} and {@link #rate} can be used.
     */
    public boolean canTargetSize() {
      return this != PRORES && this != FFV1;
    }

    /**
     * Whether any encoder keeps every pixel with {@link Rate#LOSSLESS}.
     */
    public boolean canBeLossless() {
      return this == H264 || this == HEVC || this == VP9;
    }

    /**
     * Returns the largest {@link #customQuality}.
     */
    public int worstLevel() {
      return this == AV1 || this == VP9 ? 63 : 51;
    }
  }

  public enum Quality { SMALL, GOOD, HIGH, MASTER }

  /**
   * How the encoder spends its bits, named as in OBS.
   */
  public enum Rate { QUALITY, CQP, VBR, CBR, LOSSLESS }

  public enum Colour { YUV420, YUV422, YUV444, YUV420_10, YUV422_10, YUV444_10 }

  private static final int SHARE_AUDIO_KBPS = 128;

  /**
   * The bits per pixel under which 1080p60 looks worse than 720p60.
   */
  private static final double SHARE_MIN_BITS = 0.04;

  private static final ExportSettings DEFAULTS = new ExportSettings(1920, 1080, 60, 1, Container.MP4, Codec.H264, "",
      Quality.HIGH, 18, Rate.QUALITY, 50_000, 75_000, 0, Colour.YUV420, 2, false, 8, 180, 0, 0, 0, null, false, true, 256, true, true, ViewOptions.defaults(),
      null, null, null);

  /**
   * The width, which is even and from 64 to 16384.
   */
  public final int width;
  public final int height;

  /**
   * The frame rate from 24 to 1000 as a fraction, so 24000/1001 is possible.
   *
   * <p>See {@link #withFps}.
   */
  public final int fpsNum;
  public final int fpsDen;
  public final Container container;
  public final Codec codec;

  /**
   * The name of the {@link EncoderInfo} to use. Empty picks one.
   */
  public final String encoder;
  public final Quality quality;

  /**
   * The level for {@link Rate#CQP} from 0 to 63, where lower is better. Clamped to what the encoder supports.
   */
  public final int customQuality;
  public final Rate rate;

  /**
   * The bit rate of the video for {@link Rate#VBR} and {@link Rate#CBR}.
   */
  public final int kbps;

  /**
   * The bit rate that {@link Rate#VBR} may reach in wild scenes, which is never below {@link #kbps}.
   */
  public final int peakKbps;

  /**
   * The size the file must not exceed, or 0 to go by {@link #rate}.
   */
  public final long targetBytes;
  public final Colour colour;

  /**
   * The time between keyframes, from 0.1 to 60 seconds.
   */
  public final float keyframeSeconds;
  public final boolean blur;

  /**
   * The amount of samples for motion blur, from 2 to 64.
   */
  public final int blurSamples;

  /**
   * The shutter angle from 15 to 360 degrees.
   */
  public final int shutterAngle;

  /**
   * The strength of the Phosphor blur from the Motion Blur mod from 1 to 10, or 0 to blur like a camera.
   */
  public final int phosphor;

  /**
   * The strength of the Unity blur from the Motion Blur mod from 1 to 10, or 0 for none. This replaces the other blurs.
   */
  public final int unity;

  /**
   * The frame rate to blend down from up to 1000, or 0 to not resample. This replaces the other blurs.
   *
   * <p>Each picture is the average of all pictures that a video of this frame rate has in its place, HUD included.
   */
  public final int resample;

  /**
   * The color grading, or null to keep the colors.
   */
  public final Grade grade;

  /**
   * Whether to draw at twice the size.
   */
  public final boolean supersample;
  public final boolean sound;

  /**
   * The audio bit rate from 64 to 512 kbps.
   */
  public final int audioKbps;

  /**
   * Whether {@link ExportJob#preview()} follows the export.
   */
  public final boolean showPreview;

  /**
   * Whether to scale the GUI with the size of the video, instead of keeping the recorded scale.
   */
  public final boolean scaleGui;
  public final ViewOptions view;

  /**
   * The look of each clip for a video made of several projects, or an empty list to use {@link #grade} and
   * {@link #view} for all of them.
   */
  public final List<Style> styles;

  /**
   * The file to write, or null for the default folder and the name of the project.
   */
  public final File file;

  /**
   * Additional arguments for ffmpeg, one per entry.
   */
  public final List<String> extraArguments;

  public ExportSettings(int width, int height, int fpsNum, int fpsDen, Container container, Codec codec,
      String encoder, Quality quality, int customQuality, Rate rate, int kbps, int peakKbps, long targetBytes, Colour colour, float keyframeSeconds,
      boolean blur, int blurSamples, int shutterAngle, int phosphor, int unity, int resample, Grade grade, boolean supersample, boolean sound, int audioKbps,
      boolean showPreview, boolean scaleGui, ViewOptions view, List<Style> styles, File file, List<String> extraArguments) {
    this.width = Limits.even(width);
    this.height = Limits.even(height);
    double fps = (double) fpsNum / Math.max(1, fpsDen);
    this.fpsNum = fps < 23.97 ? 24 : fps > 1000 ? 1000 : fpsNum;
    this.fpsDen = fps < 23.97 || fps > 1000 ? 1 : Math.max(1, fpsDen);
    this.container = container == null ? Container.MP4 : container;
    this.codec = codec == null ? Codec.H264 : codec;
    this.encoder = Limits.text(encoder, 64);
    this.quality = quality == null ? Quality.HIGH : quality;
    this.customQuality = Limits.clamp(customQuality, 0, 63);
    this.rate = rate == null ? Rate.QUALITY : rate;
    this.kbps = Limits.clamp(kbps, 100, 2_000_000);
    this.peakKbps = Math.max(this.kbps, Limits.clamp(peakKbps, 100, 2_000_000));
    this.targetBytes = Math.max(0, targetBytes);
    this.colour = colour == null ? Colour.YUV420 : colour;
    this.keyframeSeconds = Limits.clamp(keyframeSeconds, 0.1F, 60, 2);
    this.blur = blur;
    this.blurSamples = Limits.clamp(blurSamples, 2, 64);
    this.shutterAngle = Limits.clamp(shutterAngle, 15, 360);
    this.phosphor = Limits.clamp(phosphor, 0, 10);
    this.unity = Limits.clamp(unity, 0, 10);
    this.resample = Limits.clamp(resample, 0, 1000);
    this.grade = grade;
    this.supersample = supersample;
    this.sound = sound;
    this.audioKbps = Limits.clamp(audioKbps, 64, 512);
    this.showPreview = showPreview;
    this.scaleGui = scaleGui;
    this.view = view == null ? ViewOptions.defaults() : view;
    this.styles = Limits.list(styles);
    this.file = file;
    this.extraArguments = Limits.list(extraArguments);
  }

  public ExportSettings withWidth(int width) {
    return new ExportSettings(width, height, fpsNum, fpsDen, container, codec, encoder, quality, customQuality, rate, kbps, peakKbps,
        targetBytes, colour, keyframeSeconds, blur, blurSamples, shutterAngle, phosphor, unity, resample, grade, supersample, sound, audioKbps,
        showPreview, scaleGui, view, styles, file, extraArguments);
  }

  public ExportSettings withHeight(int height) {
    return new ExportSettings(width, height, fpsNum, fpsDen, container, codec, encoder, quality, customQuality, rate, kbps, peakKbps,
        targetBytes, colour, keyframeSeconds, blur, blurSamples, shutterAngle, phosphor, unity, resample, grade, supersample, sound, audioKbps,
        showPreview, scaleGui, view, styles, file, extraArguments);
  }

  public ExportSettings withFpsNum(int fpsNum) {
    return new ExportSettings(width, height, fpsNum, fpsDen, container, codec, encoder, quality, customQuality, rate, kbps, peakKbps,
        targetBytes, colour, keyframeSeconds, blur, blurSamples, shutterAngle, phosphor, unity, resample, grade, supersample, sound, audioKbps,
        showPreview, scaleGui, view, styles, file, extraArguments);
  }

  public ExportSettings withFpsDen(int fpsDen) {
    return new ExportSettings(width, height, fpsNum, fpsDen, container, codec, encoder, quality, customQuality, rate, kbps, peakKbps,
        targetBytes, colour, keyframeSeconds, blur, blurSamples, shutterAngle, phosphor, unity, resample, grade, supersample, sound, audioKbps,
        showPreview, scaleGui, view, styles, file, extraArguments);
  }

  public ExportSettings withContainer(Container container) {
    return new ExportSettings(width, height, fpsNum, fpsDen, container, codec, encoder, quality, customQuality, rate, kbps, peakKbps,
        targetBytes, colour, keyframeSeconds, blur, blurSamples, shutterAngle, phosphor, unity, resample, grade, supersample, sound, audioKbps,
        showPreview, scaleGui, view, styles, file, extraArguments);
  }

  public ExportSettings withCodec(Codec codec) {
    return new ExportSettings(width, height, fpsNum, fpsDen, container, codec, encoder, quality, customQuality, rate, kbps, peakKbps,
        targetBytes, colour, keyframeSeconds, blur, blurSamples, shutterAngle, phosphor, unity, resample, grade, supersample, sound, audioKbps,
        showPreview, scaleGui, view, styles, file, extraArguments);
  }

  public ExportSettings withEncoder(String encoder) {
    return new ExportSettings(width, height, fpsNum, fpsDen, container, codec, encoder, quality, customQuality, rate, kbps, peakKbps,
        targetBytes, colour, keyframeSeconds, blur, blurSamples, shutterAngle, phosphor, unity, resample, grade, supersample, sound, audioKbps,
        showPreview, scaleGui, view, styles, file, extraArguments);
  }

  public ExportSettings withQuality(Quality quality) {
    return new ExportSettings(width, height, fpsNum, fpsDen, container, codec, encoder, quality, customQuality, rate, kbps, peakKbps,
        targetBytes, colour, keyframeSeconds, blur, blurSamples, shutterAngle, phosphor, unity, resample, grade, supersample, sound, audioKbps,
        showPreview, scaleGui, view, styles, file, extraArguments);
  }

  public ExportSettings withCustomQuality(int customQuality) {
    return new ExportSettings(width, height, fpsNum, fpsDen, container, codec, encoder, quality, customQuality, rate, kbps, peakKbps,
        targetBytes, colour, keyframeSeconds, blur, blurSamples, shutterAngle, phosphor, unity, resample, grade, supersample, sound, audioKbps,
        showPreview, scaleGui, view, styles, file, extraArguments);
  }

  public ExportSettings withRate(Rate rate) {
    return new ExportSettings(width, height, fpsNum, fpsDen, container, codec, encoder, quality, customQuality, rate, kbps, peakKbps,
        targetBytes, colour, keyframeSeconds, blur, blurSamples, shutterAngle, phosphor, unity, resample, grade, supersample, sound, audioKbps,
        showPreview, scaleGui, view, styles, file, extraArguments);
  }

  public ExportSettings withKbps(int kbps) {
    return new ExportSettings(width, height, fpsNum, fpsDen, container, codec, encoder, quality, customQuality, rate, kbps, peakKbps,
        targetBytes, colour, keyframeSeconds, blur, blurSamples, shutterAngle, phosphor, unity, resample, grade, supersample, sound, audioKbps,
        showPreview, scaleGui, view, styles, file, extraArguments);
  }

  public ExportSettings withPeakKbps(int peakKbps) {
    return new ExportSettings(width, height, fpsNum, fpsDen, container, codec, encoder, quality, customQuality, rate, kbps, peakKbps,
        targetBytes, colour, keyframeSeconds, blur, blurSamples, shutterAngle, phosphor, unity, resample, grade, supersample, sound, audioKbps,
        showPreview, scaleGui, view, styles, file, extraArguments);
  }

  public ExportSettings withTargetBytes(long targetBytes) {
    return new ExportSettings(width, height, fpsNum, fpsDen, container, codec, encoder, quality, customQuality, rate, kbps, peakKbps,
        targetBytes, colour, keyframeSeconds, blur, blurSamples, shutterAngle, phosphor, unity, resample, grade, supersample, sound, audioKbps,
        showPreview, scaleGui, view, styles, file, extraArguments);
  }

  public ExportSettings withColour(Colour colour) {
    return new ExportSettings(width, height, fpsNum, fpsDen, container, codec, encoder, quality, customQuality, rate, kbps, peakKbps,
        targetBytes, colour, keyframeSeconds, blur, blurSamples, shutterAngle, phosphor, unity, resample, grade, supersample, sound, audioKbps,
        showPreview, scaleGui, view, styles, file, extraArguments);
  }

  public ExportSettings withKeyframeSeconds(float keyframeSeconds) {
    return new ExportSettings(width, height, fpsNum, fpsDen, container, codec, encoder, quality, customQuality, rate, kbps, peakKbps,
        targetBytes, colour, keyframeSeconds, blur, blurSamples, shutterAngle, phosphor, unity, resample, grade, supersample, sound, audioKbps,
        showPreview, scaleGui, view, styles, file, extraArguments);
  }

  public ExportSettings withBlur(boolean blur) {
    return new ExportSettings(width, height, fpsNum, fpsDen, container, codec, encoder, quality, customQuality, rate, kbps, peakKbps,
        targetBytes, colour, keyframeSeconds, blur, blurSamples, shutterAngle, phosphor, unity, resample, grade, supersample, sound, audioKbps,
        showPreview, scaleGui, view, styles, file, extraArguments);
  }

  public ExportSettings withBlurSamples(int blurSamples) {
    return new ExportSettings(width, height, fpsNum, fpsDen, container, codec, encoder, quality, customQuality, rate, kbps, peakKbps,
        targetBytes, colour, keyframeSeconds, blur, blurSamples, shutterAngle, phosphor, unity, resample, grade, supersample, sound, audioKbps,
        showPreview, scaleGui, view, styles, file, extraArguments);
  }

  public ExportSettings withShutterAngle(int shutterAngle) {
    return new ExportSettings(width, height, fpsNum, fpsDen, container, codec, encoder, quality, customQuality, rate, kbps, peakKbps,
        targetBytes, colour, keyframeSeconds, blur, blurSamples, shutterAngle, phosphor, unity, resample, grade, supersample, sound, audioKbps,
        showPreview, scaleGui, view, styles, file, extraArguments);
  }

  public ExportSettings withPhosphor(int phosphor) {
    return new ExportSettings(width, height, fpsNum, fpsDen, container, codec, encoder, quality, customQuality, rate, kbps, peakKbps,
        targetBytes, colour, keyframeSeconds, blur, blurSamples, shutterAngle, phosphor, unity, resample, grade, supersample, sound, audioKbps,
        showPreview, scaleGui, view, styles, file, extraArguments);
  }

  public ExportSettings withUnity(int unity) {
    return new ExportSettings(width, height, fpsNum, fpsDen, container, codec, encoder, quality, customQuality, rate, kbps, peakKbps,
        targetBytes, colour, keyframeSeconds, blur, blurSamples, shutterAngle, phosphor, unity, resample, grade, supersample, sound, audioKbps,
        showPreview, scaleGui, view, styles, file, extraArguments);
  }

  public ExportSettings withResample(int resample) {
    return new ExportSettings(width, height, fpsNum, fpsDen, container, codec, encoder, quality, customQuality, rate, kbps, peakKbps,
        targetBytes, colour, keyframeSeconds, blur, blurSamples, shutterAngle, phosphor, unity, resample, grade, supersample, sound, audioKbps,
        showPreview, scaleGui, view, styles, file, extraArguments);
  }

  public ExportSettings withGrade(Grade grade) {
    return new ExportSettings(width, height, fpsNum, fpsDen, container, codec, encoder, quality, customQuality, rate, kbps, peakKbps,
        targetBytes, colour, keyframeSeconds, blur, blurSamples, shutterAngle, phosphor, unity, resample, grade, supersample, sound, audioKbps,
        showPreview, scaleGui, view, styles, file, extraArguments);
  }

  public ExportSettings withSupersample(boolean supersample) {
    return new ExportSettings(width, height, fpsNum, fpsDen, container, codec, encoder, quality, customQuality, rate, kbps, peakKbps,
        targetBytes, colour, keyframeSeconds, blur, blurSamples, shutterAngle, phosphor, unity, resample, grade, supersample, sound, audioKbps,
        showPreview, scaleGui, view, styles, file, extraArguments);
  }

  public ExportSettings withSound(boolean sound) {
    return new ExportSettings(width, height, fpsNum, fpsDen, container, codec, encoder, quality, customQuality, rate, kbps, peakKbps,
        targetBytes, colour, keyframeSeconds, blur, blurSamples, shutterAngle, phosphor, unity, resample, grade, supersample, sound, audioKbps,
        showPreview, scaleGui, view, styles, file, extraArguments);
  }

  public ExportSettings withAudioKbps(int audioKbps) {
    return new ExportSettings(width, height, fpsNum, fpsDen, container, codec, encoder, quality, customQuality, rate, kbps, peakKbps,
        targetBytes, colour, keyframeSeconds, blur, blurSamples, shutterAngle, phosphor, unity, resample, grade, supersample, sound, audioKbps,
        showPreview, scaleGui, view, styles, file, extraArguments);
  }

  public ExportSettings withShowPreview(boolean showPreview) {
    return new ExportSettings(width, height, fpsNum, fpsDen, container, codec, encoder, quality, customQuality, rate, kbps, peakKbps,
        targetBytes, colour, keyframeSeconds, blur, blurSamples, shutterAngle, phosphor, unity, resample, grade, supersample, sound, audioKbps,
        showPreview, scaleGui, view, styles, file, extraArguments);
  }

  public ExportSettings withScaleGui(boolean scaleGui) {
    return new ExportSettings(width, height, fpsNum, fpsDen, container, codec, encoder, quality, customQuality, rate, kbps, peakKbps,
        targetBytes, colour, keyframeSeconds, blur, blurSamples, shutterAngle, phosphor, unity, resample, grade, supersample, sound, audioKbps,
        showPreview, scaleGui, view, styles, file, extraArguments);
  }

  public ExportSettings withView(ViewOptions view) {
    return new ExportSettings(width, height, fpsNum, fpsDen, container, codec, encoder, quality, customQuality, rate, kbps, peakKbps,
        targetBytes, colour, keyframeSeconds, blur, blurSamples, shutterAngle, phosphor, unity, resample, grade, supersample, sound, audioKbps,
        showPreview, scaleGui, view, styles, file, extraArguments);
  }

  public ExportSettings withStyles(List<Style> styles) {
    return new ExportSettings(width, height, fpsNum, fpsDen, container, codec, encoder, quality, customQuality, rate, kbps, peakKbps,
        targetBytes, colour, keyframeSeconds, blur, blurSamples, shutterAngle, phosphor, unity, resample, grade, supersample, sound, audioKbps,
        showPreview, scaleGui, view, styles, file, extraArguments);
  }

  public Grade grade(int clip) {
    return clip < styles.size() ? styles.get(clip).grade : grade;
  }

  public ViewOptions view(int clip) {
    return clip < styles.size() ? styles.get(clip).view : view;
  }

  public ExportSettings withFile(File file) {
    return new ExportSettings(width, height, fpsNum, fpsDen, container, codec, encoder, quality, customQuality, rate, kbps, peakKbps,
        targetBytes, colour, keyframeSeconds, blur, blurSamples, shutterAngle, phosphor, unity, resample, grade, supersample, sound, audioKbps,
        showPreview, scaleGui, view, styles, file, extraArguments);
  }

  public ExportSettings withExtraArguments(List<String> extraArguments) {
    return new ExportSettings(width, height, fpsNum, fpsDen, container, codec, encoder, quality, customQuality, rate, kbps, peakKbps,
        targetBytes, colour, keyframeSeconds, blur, blurSamples, shutterAngle, phosphor, unity, resample, grade, supersample, sound, audioKbps,
        showPreview, scaleGui, view, styles, file, extraArguments);
  }

  public ExportSettings withFps(int fpsNum, int fpsDen) {
    return new ExportSettings(width, height, fpsNum, fpsDen, container, codec, encoder, quality, customQuality, rate, kbps, peakKbps,
        targetBytes, colour, keyframeSeconds, blur, blurSamples, shutterAngle, phosphor, unity, resample, grade, supersample, sound, audioKbps,
        showPreview, scaleGui, view, styles, file, extraArguments);
  }

  public double fps() {
    return (double) fpsNum / fpsDen;
  }

  /**
   * Returns how many pictures of the video the shutter stays open for.
   *
   * <p>Above 60 FPS the angle is relative to 60 FPS. A single picture at 240 FPS would hardly show any blur, and players
   * which show every fourth picture would seem to stutter. Resampling only blends what belongs to one picture.
   */
  public double open() {
    return resample > 0 ? 1 : shutterAngle / 360.0 * Math.max(1, fps() / 60);
  }

  /**
   * Returns how many pictures are drawn for one of the video.
   *
   * <p>When the shutter stays open for several pictures, these share what was drawn.
   */
  public int drawn() {
    if (blur && resample > 0) return (int) Math.max(1, Math.round(resample / fps()));
    return blur && phosphor == 0 && unity == 0 ? (int) Math.ceil(blurSamples / Math.max(1, open())) : 1;
  }

  /**
   * Returns the default settings: 1920x1080 at 60 FPS, MP4 and H.264 in high quality.
   */
  public static ExportSettings defaults() {
    return DEFAULTS;
  }

  /**
   * Returns settings for a small file to share.
   *
   * <p>Uses 1080p60, or 720p60 if the limit is tight for the length.
   *
   * @param look The settings to take the blur, the colors and the visible parts from.
   */
  public static ExportSettings share(Project project, long limitBytes, ExportSettings look) {
    int ticks = project.range == null ? project.duration() : project.range.length();
    double bits = limitBytes * 8.0 / Math.max(0.05, ticks / 20.0) - SHARE_AUDIO_KBPS * 1000;
    ExportSettings s = defaults().withTargetBytes(limitBytes).withAudioKbps(SHARE_AUDIO_KBPS)
        .withBlur(look.blur).withBlurSamples(look.blurSamples).withShutterAngle(look.shutterAngle).withPhosphor(look.phosphor)
        .withUnity(look.unity).withResample(look.resample).withGrade(look.grade).withScaleGui(look.scaleGui).withView(look.view);
    return bits / (1920 * 1080 * 60.0) < SHARE_MIN_BITS ? s.withWidth(1280).withHeight(720) : s;
  }

  @Override
  Object[] values() {
    return new Object[] {width, height, fpsNum, fpsDen, container, codec, encoder, quality, customQuality, rate, kbps, peakKbps,
        targetBytes, colour, keyframeSeconds, blur, blurSamples, shutterAngle, phosphor, unity, resample, grade, supersample, sound, audioKbps,
        showPreview, scaleGui, view, styles, file, extraArguments};
  }
}
