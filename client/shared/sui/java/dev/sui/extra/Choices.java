package dev.sui.extra;

/**
 * A row of small buttons on a module's page, of which any number can be on.
 */
public abstract class Choices {
  public final String name;
  public final int perLine;

  protected Choices(String name, int perLine) {
    this.name = name;
    this.perLine = perLine;
  }

  public abstract int count();

  public abstract String label(int i);

  public abstract boolean on(int i);

  public abstract void press(int i);

  /**
   * What is chosen in a few words, shown on a button that unfolds the choices. They are always shown when this is null.
   */
  public String summary() { return null; }
}
