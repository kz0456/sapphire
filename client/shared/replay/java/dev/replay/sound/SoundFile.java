package dev.replay.sound;

import dev.replay.adapter.SoundAdapter;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import net.minecraft.util.ResourceLocation;

/**
 * A sound file as it was when it was heard.
 *
 * <p>The game may have other resource packs loaded later.
 */
final class SoundFile {
  final String name;
  private final byte[] data;
  private final IOException problem;

  /**
   * Read a file.
   *
   * <p>Must be called on the client thread.
   */
  SoundFile(SoundAdapter adapter, ResourceLocation file) {
    name = file.toString();
    byte[] read = null;
    IOException why = null;
    try (InputStream in = adapter.open(file)) {
      ByteArrayOutputStream all = new ByteArrayOutputStream(1 << 15);
      byte[] part = new byte[1 << 13];
      for (int n; (n = in.read(part)) > 0;) all.write(part, 0, n);
      read = all.toByteArray();
    } catch (IOException e) {
      why = e;
    }
    data = read;
    problem = why;
  }

  byte[] data() throws IOException {
    if (data == null) throw problem;
    return data;
  }
}
