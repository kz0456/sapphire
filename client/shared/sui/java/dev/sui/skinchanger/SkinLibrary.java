package dev.sui.skinchanger;

import dev.sapphire.text.T;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.sui.Sui;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Session;

/**
 * The Skin Changer's library: skins saved by name, added from a player name, an image link or an image file, and
 * applied to the signed-in account through Mojang's skin API. It is shared by both game versions (game/skins.json).
 * Mojang requests run on one worker thread; their results are applied on the game thread.
 */
public final class SkinLibrary {
  /**
   * A saved skin.
   *
   * <p>Its URL is that of a Mojang texture, so the game's skin cache can load it.
   */
  public static final class Saved {
    public String name, url;
    public boolean slim, favorite;

    Saved(String name, String url, boolean slim) {
      this.name = name;
      this.url = url;
      this.slim = slim;
    }

    public String hash() { return url.substring(url.lastIndexOf('/') + 1); }
  }

  private static final Pattern PLAYER_NAME = Pattern.compile("[A-Za-z0-9_]{1,16}");
  private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
  private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(task -> {
    Thread thread = new Thread(task, "Sapphire skin changer");
    thread.setDaemon(true);
    return thread;
  });

  /**
   * A cape the Minecraft account owns.
   */
  public static final class Cape {
    public final String id, name, url;

    Cape(String id, String name, String url) {
      this.id = id;
      this.name = name;
      this.url = url;
    }
  }

  private static List<Cape> capes = new ArrayList<Cape>();
  private static String activeCape;
  private static boolean capeBusy;
  private static List<Saved> skins;
  private static String activeUrl;
  private static boolean busy, checking;
  private static String status = "";
  private static boolean statusError;
  private static long statusAt;

  private SkinLibrary() {}

  /**
   * Returns the saved skins, with favorites first and otherwise in the order they were added.
   *
   * <p>Must be called on the render thread.
   */
  public static List<Saved> skins() {
    load();
    List<Saved> out = new ArrayList<Saved>(skins.size());
    for (Saved skin : skins) if (skin.favorite) out.add(skin);
    for (Saved skin : skins) if (!skin.favorite) out.add(skin);
    return out;
  }

  /**
   * Returns the saved skin the account wears, or null.
   */
  public static Saved equipped() {
    if (activeUrl == null) return null;
    String hash = activeUrl.substring(activeUrl.lastIndexOf('/') + 1);
    for (Saved skin : skins()) if (skin.hash().equals(hash)) return skin;
    return null;
  }

  /**
   * Returns the capes the account owns, as Mojang last listed them.
   *
   * <p>This is a new list whenever they change.
   */
  public static List<Cape> capes() { return capes; }

  /**
   * Returns the ID of the Minecraft cape the account wears, or null.
   */
  public static String activeCape() { return activeCape; }

  public static boolean busy() { return busy || capeBusy; }

  public static boolean checking() { return checking; }

  /**
   * Returns the last message for the player. Empty once it is old.
   */
  public static String status() {
    return System.currentTimeMillis() - statusAt < 8000 ? status : "";
  }

  public static boolean statusError() { return statusError; }

  /**
   * Ask Mojang which skin and cape the account wears.
   *
   * <p>The skin is saved if it is not in the library yet.
   */
  public static void refresh() {
    load();
    String token = token();
    if (token == null || checking) return;
    checking = true;
    run(() -> {
      SkinApi.Profile profile = SkinApi.profile(token);
      SkinApi.Skin skin = profile.skin;
      return () -> {
        checking = false;
        List<Cape> owned = new ArrayList<Cape>();
        activeCape = null;
        for (SkinApi.Cape cape : profile.capes) {
          owned.add(new Cape(cape.id, cape.name, cape.url));
          if (cape.active) activeCape = cape.id;
        }
        capes = owned;
        activeUrl = skin == null ? null : skin.url;
        if (skin != null) keep(new Saved("My skin", skin.url, skin.slim));
      };
    }, message -> checking = false);
  }

  /**
   * Add a skin from a player name, a link to an image or the path of an image.
   *
   * <p>A link or file is applied right away.
   */
  public static void add(String text) {
    String input = text == null ? "" : text.trim();
    if (input.isEmpty()) return;
    if (input.startsWith("http://") || input.startsWith("https://")) {
      upload(() -> SkinApi.download(input), false, "New skin");
      return;
    }
    File file = new File(input.replace("\"", ""));
    if (file.isFile()) {
      String lower = file.getName().toLowerCase(Locale.ROOT);
      if (!lower.endsWith(".png") && !lower.endsWith(".jpg") && !lower.endsWith(".jpeg")) {
        say("Invalid skin file type: use .png or .jpg to upload a skin", true);
        return;
      }
      upload(() -> Files.readAllBytes(file.toPath()), false, "New skin");
      return;
    }
    if (!PLAYER_NAME.matcher(input).matches()) {
      say("Couldn't add that skin: type a player name, an image link or a file path", true);
      return;
    }
    if (busy) {
      say("Your skin is still being changed, please wait a moment.", true);
      return;
    }
    busy = true;
    run(() -> {
      SkinApi.Skin skin = SkinApi.player(input);
      return () -> {
        busy = false;
        added(new Saved(input, skin.url, skin.slim));
      };
    }, message -> {
      busy = false;
      say(T.f("Couldn't add that skin: %s", T.t(message)), true);
    });
  }

  /**
   * Upload a saved skin to the account.
   */
  public static void apply(Saved skin) {
    if (skin == null) return;
    upload(() -> SkinApi.download(skin.url), skin.slim, null);
  }

  /**
   * Wear a cape the account owns, or none if null.
   */
  public static void wearCape(String id) {
    if (java.util.Objects.equals(id, activeCape)) return;
    String token = token();
    if (token == null) return;
    if (capeBusy) {
      say("Your cape is still being changed, please wait a moment.", true);
      return;
    }
    capeBusy = true;
    run(() -> {
      SkinApi.wearCape(token, id);
      return () -> {
        capeBusy = false;
        activeCape = id;
        say(id == null ? "Cape taken off" : "Cape changed", false);
      };
    }, message -> {
      capeBusy = false;
      say(T.f("Couldn't change your cape: %s", T.t(message)), true);
    });
  }

  /**
   * Change the arm model of a skin.
   *
   * <p>This also updates the account if it wears the skin.
   */
  public static void setSlim(Saved skin, boolean slim) {
    if (skin == null || skin.slim == slim) return;
    if (skin == equipped()) {
      if (busy) {
        say("Your skin is still being changed, please wait a moment.", true);
        return;
      }
      skin.slim = slim;
      save();
      upload(() -> SkinApi.download(skin.url), slim, null);
      return;
    }
    skin.slim = slim;
    save();
  }

  public static void rename(Saved skin, String name) {
    String trimmed = name == null ? "" : name.trim();
    if (skin == null || trimmed.isEmpty()) return;
    skin.name = trimmed.length() > 32 ? trimmed.substring(0, 32) : trimmed;
    save();
  }

  public static void favorite(Saved skin) {
    if (skin == null) return;
    skin.favorite = !skin.favorite;
    save();
  }

  /**
   * Remove a skin from the library.
   *
   * <p>The one the account wears cannot be removed, so there is always a saved skin.
   */
  public static void delete(Saved skin) {
    if (skin == null || skin == equipped()) return;
    load();
    skins.remove(skin);
    save();
  }

  private interface Request { Runnable call() throws Exception; }

  private interface Bytes { byte[] get() throws Exception; }

  /**
   * Upload an image.
   *
   * @param name The name to save a new image under once Mojang accepts it, or null.
   */
  private static void upload(Bytes image, boolean slim, String name) {
    String token = token();
    if (token == null) return;
    if (busy) {
      say("Your skin is still being changed, please wait a moment.", true);
      return;
    }
    UUID player = Minecraft.getMinecraft().getSession().getProfile().getId();
    busy = true;
    say("Changing your skin...", false);
    run(() -> {
      SkinApi.Skin skin = SkinApi.upload(token, slim, image.get());
      return () -> {
        busy = false;
        activeUrl = skin.url;
        OwnSkin.set(player, skin.url, skin.slim);
        if (name != null) added(new Saved(name, skin.url, skin.slim));
        else say("Skin changed", false);
      };
    }, message -> {
      busy = false;
      say(name != null ? T.f("Couldn't add that skin: %s", T.t(message)) : message, true);
    });
  }

  private static void run(Request request, java.util.function.Consumer<String> failed) {
    WORKER.execute(() -> {
      Runnable result;
      try {
        result = request.call();
      } catch (SkinApi.Failure failure) {
        String message = failure.getMessage();
        result = () -> failed.accept(message);
      } catch (Throwable error) {
        Sui.reportOnce("skin changer request", error);
        String message = error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
        result = () -> failed.accept(T.f("Unexpected error: %s", message));
      }
      Runnable done = result;
      Minecraft.getMinecraft().addScheduledTask(() -> {
        try {
          done.run();
        } catch (Throwable error) {
          Sui.reportOnce("skin changer result", error);
        }
      });
    });
  }

  private static void added(Saved skin) {
    if (keep(skin) == skin) say(T.f("Added %s!", skin.name), false);
    else say("You already had that skin saved!", false);
  }

  /**
   * Save a skin unless one with the same texture is already saved.
   *
   * @return The skin in the library.
   */
  private static Saved keep(Saved skin) {
    load();
    for (Saved known : skins) if (known.hash().equals(skin.hash())) return known;
    skins.add(skin);
    save();
    return skin;
  }

  private static void say(String message, boolean error) {
    status = message;
    statusError = error;
    statusAt = System.currentTimeMillis();
  }

  /**
   * Returns the Minecraft token of the account, or null if the game was started without one, which the launcher never
   * does.
   */
  private static String token() {
    Session session = Minecraft.getMinecraft().getSession();
    String token = session == null ? null : session.getToken();
    return token == null || token.length() < 32 ? null : token;
  }

  private static File file() {
    File game = Minecraft.getMinecraft().mcDataDir.getAbsoluteFile();
    File shared = game.getParentFile();
    return new File(shared != null && "game".equals(shared.getName()) ? shared : game, "skins.json");
  }

  private static void load() {
    if (skins != null) return;
    skins = new ArrayList<Saved>();
    File file = file();
    if (!file.isFile()) return;
    try {
      JsonElement root = new JsonParser().parse(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
      JsonElement list = root.isJsonObject() ? root.getAsJsonObject().get("skins") : null;
      if (list == null || !list.isJsonArray()) return;
      for (JsonElement element : list.getAsJsonArray()) {
        if (!element.isJsonObject()) continue;
        JsonObject o = element.getAsJsonObject();
        String name = text(o, "name"), url = text(o, "url");
        if (name == null || url == null || !url.startsWith("https://")) continue;
        Saved skin = new Saved(name, url, "slim".equals(text(o, "model")));
        skin.favorite = o.has("favorite") && o.get("favorite").getAsBoolean();
        skins.add(skin);
      }
    } catch (Throwable error) {
      Sui.reportOnce("skin changer load", error);
    }
  }

  private static void save() {
    if (skins == null) return;
    JsonArray list = new JsonArray();
    for (Saved skin : skins) {
      JsonObject o = new JsonObject();
      o.addProperty("name", skin.name);
      o.addProperty("url", skin.url);
      o.addProperty("model", skin.slim ? "slim" : "classic");
      if (skin.favorite) o.addProperty("favorite", true);
      list.add(o);
    }
    JsonObject root = new JsonObject();
    root.addProperty("version", 1);
    root.add("skins", list);
    File file = file(), temporary = new File(file.getPath() + ".tmp");
    try {
      Files.write(temporary.toPath(), GSON.toJson(root).getBytes(StandardCharsets.UTF_8));
      Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
    } catch (Throwable error) {
      Sui.reportOnce("skin changer save", error);
    }
  }

  private static String text(JsonObject o, String key) {
    JsonElement value = o.get(key);
    return value != null && value.isJsonPrimitive() ? value.getAsString() : null;
  }
}
