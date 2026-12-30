package dev.replay.api;

/**
 * Paints a title over the picture, in the preview and in exports.
 *
 * <p>The projection is in pixels with the origin at the top left, and blending is enabled.
 */
public interface TitlePainter {
  void paint(Title title, int width, int height, float opacity);
}
