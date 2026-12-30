package dev.replay.format;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Reads untrusted JSON.
 *
 * <p>The size and depth are limited, and values of the wrong type use defaults.
 */
public final class Json {
  private static final int DEPTH = 32;

  private Json() {}

  public static JsonObject parse(byte[] utf8, int maxBytes) throws IOException {
    if (utf8.length > maxBytes) throw Format.damaged("JSON of " + utf8.length + " bytes");
    int depth = 0;
    boolean text = false;
    for (int i = 0; i < utf8.length; i++) {
      byte c = utf8[i];
      if (text) {
        if (c == '\\') i++;
        else if (c == '"') text = false;
      } else if (c == '"') {
        text = true;
      } else if (c == '{' || c == '[') {
        if (++depth > DEPTH) throw Format.damaged("JSON is too deep");
      } else if (c == '}' || c == ']') {
        depth--;
      }
    }
    try {
      JsonElement json = new JsonParser().parse(new String(utf8, StandardCharsets.UTF_8));
      if (json.isJsonObject()) return json.getAsJsonObject();
    } catch (RuntimeException e) {
      throw Format.damaged(e.toString());
    }
    throw Format.damaged("not a JSON object");
  }

  public static String text(JsonObject o, String name, String otherwise, int max) {
    try {
      String text = o.get(name).getAsString();
      return text.length() > max ? text.substring(0, max) : text;
    } catch (RuntimeException e) {
      return otherwise;
    }
  }

  public static double number(JsonObject o, String name, double otherwise) {
    try {
      double number = o.get(name).getAsDouble();
      return Double.isNaN(number) || Double.isInfinite(number) ? otherwise : number;
    } catch (RuntimeException e) {
      return otherwise;
    }
  }

  public static float real(JsonObject o, String name, float otherwise) {
    try {
      float number = o.get(name).getAsFloat();
      return Float.isNaN(number) || Float.isInfinite(number) ? otherwise : number;
    } catch (RuntimeException e) {
      return otherwise;
    }
  }

  public static int whole(JsonObject o, String name, int otherwise) {
    double number = number(o, name, otherwise);
    return number < Integer.MIN_VALUE || number > Integer.MAX_VALUE ? otherwise : (int) number;
  }

  public static long big(JsonObject o, String name, long otherwise) {
    try {
      return o.get(name).getAsLong();
    } catch (RuntimeException e) {
      return otherwise;
    }
  }

  public static boolean flag(JsonObject o, String name, boolean otherwise) {
    try {
      return o.get(name).getAsBoolean();
    } catch (RuntimeException e) {
      return otherwise;
    }
  }

  /**
   * Returns the engine. Never null.
   */
  public static JsonObject object(JsonObject o, String name) {
    JsonElement e = o.get(name);
    return e != null && e.isJsonObject() ? e.getAsJsonObject() : new JsonObject();
  }
}
