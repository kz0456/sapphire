package dev.sui.hud;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.sui.Sui;
import dev.sui.config.JsonFiles;
import java.io.File;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;

/**
 * The "Hold to show" key of each HUD module, stored in {@code config/sui/hold-keys.json} as the name of the module and
 * the key code.
 *
 * <p>Mouse buttons are -100 plus the button, as in Controls. This has its own file because the main config does not read
 * key settings back. Whether a key is currently held is never saved.
 */
public final class HoldKeys {
  private static Map<String, Integer> keys;

  private HoldKeys() {}

  private static File file() {
    return new File(Minecraft.getMinecraft().mcDataDir, "config/sui/hold-keys.json");
  }

  private static synchronized Map<String, Integer> keys() {
    if (keys != null) return keys;
    keys = new HashMap<String, Integer>();
    try {
      File f = file();
      if (f.isFile())
        for (Map.Entry<String, JsonElement> e : JsonFiles.read(f).entrySet()) keys.put(e.getKey(), e.getValue().getAsInt());
    } catch (Throwable error) {
      Sui.reportOnce("hold keys load", error);
    }
    // these keys were saved under the name of a card before it was renamed
    dev.sui.config.CardRenames.moveCards(keys);
    return keys;
  }

  /**
   * Returns the hold key of a module, or 0 if it has none.
   */
  public static int get(String module) {
    Integer code = keys().get(module);
    return code == null ? 0 : code;
  }

  /**
   * Set the hold key of a module and write the file.
   *
   * @param code The key, or 0 to clear it.
   */
  public static synchronized void set(String module, int code) {
    Map<String, Integer> map = keys();
    Integer old = code == 0 ? map.remove(module) : map.put(module, code);
    if (old != null && old == code) return;
    if (old == null && code == 0) return;
    try {
      JsonObject root = new JsonObject();
      for (Map.Entry<String, Integer> e : map.entrySet()) root.addProperty(e.getKey(), e.getValue());
      File f = file();
      if (!f.getParentFile().isDirectory()) f.getParentFile().mkdirs();
      JsonFiles.writeAtomic(f, root);
    } catch (Throwable error) {
      Sui.reportOnce("hold keys save", error);
    }
  }
}
