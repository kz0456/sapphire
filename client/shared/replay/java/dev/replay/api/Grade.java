package dev.replay.api;

public final class Grade extends Value {
  /**
   * The saturation in percent, from 0 to 200.
   */
  public final int saturation;

  /**
   * The brightness in percent, from 50 to 150.
   */
  public final int brightness;

  /**
   * The brightness in percent, from 50 to 150.
   */
  public final int contrast;

  /**
   * The gamma in percent, from 50 to 200.
   */
  public final int gamma;

  /**
   * The hue shift from -180 to 180 degrees.
   */
  public final int hue;

  /**
   * The temperature from -100 to 100.
   */
  public final int temperature;

  /**
   * Whether names above players keep their own colors.
   */
  public final boolean keepNametags;

  /**
   * Whether the flash of a player who was hit keeps its own color.
   */
  public final boolean keepHurt;

  public Grade(int saturation, int brightness, int contrast, int gamma, int hue, int temperature, boolean keepNametags,
      boolean keepHurt) {
    this.saturation = Limits.clamp(saturation, 0, 200);
    this.brightness = Limits.clamp(brightness, 50, 150);
    this.contrast = Limits.clamp(contrast, 50, 150);
    this.gamma = Limits.clamp(gamma, 50, 200);
    this.hue = Limits.clamp(hue, -180, 180);
    this.temperature = Limits.clamp(temperature, -100, 100);
    this.keepNametags = keepNametags;
    this.keepHurt = keepHurt;
  }

  /**
   * Returns the values in the order of the mod's sliders.
   */
  public int[] sliders() {
    return new int[] {saturation, brightness, contrast, gamma, hue, temperature};
  }

  /**
   * Whether this changes nothing.
   */
  public boolean neutral() {
    return saturation == 100 && brightness == 100 && contrast == 100 && gamma == 100 && hue == 0 && temperature == 0;
  }

  @Override
  Object[] values() {
    return new Object[] {saturation, brightness, contrast, gamma, hue, temperature, keepNametags, keepHurt};
  }
}
