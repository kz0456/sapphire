package dev.replay.api;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

/**
 * Checks ranges and copies collections for the data classes. Nothing in here throws for an invalid value.
 */
final class Limits {
  private Limits() {}

  static int clamp(int value, int min, int max) {
    return value < min ? min : value > max ? max : value;
  }

  static float clamp(float value, float min, float max, float whenNaN) {
    return value != value ? whenNaN : value < min ? min : value > max ? max : value;
  }

  static int step(int value, int min, int max, int step) {
    return min + (clamp(value, min, max) - min + step / 2) / step * step;
  }

  static int even(int value) {
    return clamp(value, 64, 16384) + 1 & ~1;
  }

  static float finite(float value) {
    return Float.isNaN(value) || Float.isInfinite(value) ? 0 : value;
  }

  static double coordinate(double value) {
    return value != value ? 0 : Math.max(-3.2e7, Math.min(3.2e7, value));
  }

  static String text(String value, int max) {
    return value == null ? "" : value.length() > max ? value.substring(0, max) : value;
  }

  static <T> List<T> list(Collection<? extends T> values) {
    if (values == null || values.isEmpty()) return Collections.emptyList();
    List<T> copy = new ArrayList<>(values);
    copy.removeIf(Objects::isNull);
    return Collections.unmodifiableList(copy);
  }

  /**
   * Returns the names of resource packs without duplicates. The topmost one is kept.
   */
  static List<String> packs(List<String> names) {
    if (names == null) return null;
    LinkedHashSet<String> once = new LinkedHashSet<>();
    for (String name : names) {
      if (name == null || name.isEmpty() || name.length() > 1024) continue;
      once.remove(name);
      if (once.size() < 64) once.add(name);
    }
    return list(once);
  }

  static <E extends Enum<E>> Set<E> enums(Class<E> type, Collection<E> values) {
    Set<E> copy = EnumSet.noneOf(type);
    if (values != null) for (E e : values) if (e != null) copy.add(e);
    return Collections.unmodifiableSet(copy);
  }

  static <E extends Enum<E>, V> Map<E, V> map(Class<E> type, Map<E, V> values) {
    Map<E, V> copy = new EnumMap<>(type);
    if (values != null) values.forEach((k, v) -> { if (k != null && v != null) copy.put(k, v); });
    return Collections.unmodifiableMap(copy);
  }

  /**
   * Returns the volumes clamped from 0 to 2.
   *
   * <p>A volume of 1 is left out, so clips which sound the same are equal.
   */
  static Map<SoundGroup, Float> volumes(Map<SoundGroup, Float> values) {
    Map<SoundGroup, Float> copy = new EnumMap<>(SoundGroup.class);
    map(SoundGroup.class, values).forEach((k, v) -> {
      float volume = clamp(v, 0, 2, 1);
      if (volume != 1) copy.put(k, volume);
    });
    return Collections.unmodifiableMap(copy);
  }

  /**
   * Returns the keys sorted by tick. If two keys have the same tick, the later one in the list is kept.
   */
  static List<CameraKey> keys(Collection<CameraKey> values) {
    if (values == null || values.isEmpty()) return Collections.emptyList();
    TreeMap<Integer, CameraKey> sorted = new TreeMap<>();
    for (CameraKey key : values) if (key != null) sorted.put(key.tick, key);
    return list(sorted.values());
  }
}
