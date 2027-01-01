package dev.replay.api;

/**
 * How the picture of a project looks.
 */
public final class Style extends Value {
  /**
   * The color grading, or null to keep the colors.
   *
   * <p>A project does not store what keeps its color, as that is up to the Color Grading mod.
   */
  public final Grade grade;
  public final ViewOptions view;

  public Style(Grade grade, ViewOptions view) {
    this.grade = grade;
    this.view = view == null ? ViewOptions.defaults() : view;
  }

  public Style withGrade(Grade grade) {
    return new Style(grade, view);
  }

  public Style withView(ViewOptions view) {
    return new Style(grade, view);
  }

  @Override
  Object[] values() {
    return new Object[] {grade, view};
  }
}
