package dev.replay.adapter;

/**
 * The code that differs between Minecraft versions.
 *
 * <p>Each adapter is the class {@code dev.replay.v.<interface>Impl} of the version's own mod, with a public constructor
 * without arguments. An adapter that does not exist stays null.
 */
public final class Adapters {
  public static final WireAdapter wire = find(WireAdapter.class);
  public static final CaptureAdapter capture = find(CaptureAdapter.class);
  public static final WorldAdapter world = find(WorldAdapter.class);
  public static final RenderAdapter render = find(RenderAdapter.class);
  public static final SoundAdapter sound = find(SoundAdapter.class);
  public static final PackAdapter packs = find(PackAdapter.class);

  private Adapters() {}

  private static <T> T find(Class<T> type) {
    try {
      return type.cast(Class.forName("dev.replay.v." + type.getSimpleName() + "Impl").getConstructor().newInstance());
    } catch (ClassNotFoundException e) {
      return null;
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException(type.getSimpleName() + " cannot be created", e);
    }
  }
}
