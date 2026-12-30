package dev.sui.sapphire;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.sui.gui.SapphireMainMenu;
import dev.sui.social.SapphireNet;
import java.io.BufferedReader;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Session;

/**
 * Talks to the launcher, which owns the sign-in.
 *
 * <p>Only its private pipe carries the resulting Minecraft identity.
 */
final class AccountBridge {
  static final class Account {
    final String id, name;
    final boolean selected;
    final int[] head;

    Account(String id, String name, boolean selected, JsonElement pixels) {
      this.id = id;
      this.name = name;
      this.selected = selected;
      this.head = readHead(pixels);
    }

    private static int[] readHead(JsonElement pixels) {
      if (pixels == null || !pixels.isJsonPrimitive() || !pixels.getAsJsonPrimitive().isString()) return null;
      String hex = pixels.getAsString();
      if (hex.length() != 384 || !hex.matches("[0-9a-f]+")) return null;
      int[] rgb = new int[64];
      for (int i = 0; i < rgb.length; i++) rgb[i] = Integer.parseInt(hex.substring(i * 6, i * 6 + 6), 16);
      return rgb;
    }
  }

  /**
   * A sign-in code to enter on Microsoft's page (microsoft.com/link), along with the QR code of the page.
   */
  static final class Link {
    final String code, page;
    final long expiresAt, total;
    final boolean[][] qr;

    Link(String code, String page, long total, boolean[][] qr) {
      this.code = code;
      this.page = page;
      this.total = total;
      this.expiresAt = System.currentTimeMillis() + total;
      this.qr = qr;
    }

    long left() { return Math.max(0, expiresAt - System.currentTimeMillis()); }
  }

  private static final String ADD = "add", ADD_LINK = "add-link";
  private static final FileOutputStream output = new FileOutputStream(FileDescriptor.out);
  private static List<Account> accounts;
  private static String channel, pending, status;
  private static boolean canAdd;
  private static Link link;

  private AccountBridge() { }

  static List<Account> accounts() {
    if (accounts == null) {
      Minecraft mc = Minecraft.getMinecraft();
      accounts = Collections.singletonList(new Account("", mc.getSession().getUsername(), true, null));
      if ("stdio".equals(System.getProperty("sapphire.accountBridge"))) {
        Thread reader = new Thread(() -> listen(mc), "Sapphire launcher accounts");
        reader.setDaemon(true);
        reader.start();
      }
    }
    return accounts;
  }

  static boolean canAdd() { return canAdd; }
  static boolean busy() { return pending != null; }

  /**
   * Returns the code to show while adding an account by link, or null.
   */
  static Link link() { return link; }
  private static boolean adding() { return ADD.equals(pending) || ADD_LINK.equals(pending); }
  static String status() { return status; }
  static void clearStatus() { if (!busy()) status = null; }

  private static void listen(Minecraft mc) {
    BufferedReader reader = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
    try {
      String line;
      while ((line = reader.readLine()) != null) {
        JsonObject data = new JsonParser().parse(line).getAsJsonObject();
        mc.addScheduledTask(() -> receive(mc, data));
      }
    } catch (IOException | RuntimeException ignored) {
      // never include a private response of the launcher in a game log or crash report
    } finally {
      mc.addScheduledTask(AccountBridge::disconnected);
    }
  }

  private static void disconnected() {
    if (busy()) status = "Launcher disconnected";
    pending = channel = null;
    link = null;
    canAdd = false;
    for (Account account : accounts) if (account.selected) accounts = Collections.singletonList(account);
  }

  private static void receive(Minecraft mc, JsonObject data) {
    if (data.has("link")) {
      // the sign-in code arrives while the sign-in continues. the final answer follows
      if (ADD_LINK.equals(pending)) {
        try {
          link = readLink(data.getAsJsonObject("link"));
          status = "Waiting for sign-in...";
        } catch (RuntimeException ignored) {
          cancel();
        }
      }
      return;
    }
    try {
      if (data.has("error")) {
        String code = data.get("error").getAsString();
        status = "auth-canceled".equals(code) ? "Canceled"
            : "auth-required".equals(code) ? "Sign in again"
            : "auth-expired".equals(code) ? "The code expired"
            : "auth-denied".equals(code) ? "Sign-in declined"
            : "profile-limit".equals(code) ? "Account limit reached"
            : adding() ? "Sign-in failed" : "Could not switch accounts";
        return;
      }
      String selected = data.get("selected").getAsString();
      List<Account> updated = new ArrayList<>();
      Account active = null;
      for (JsonElement entry : data.getAsJsonArray("accounts")) {
        JsonObject object = entry.getAsJsonObject();
        String id = object.get("id").getAsString();
        String name = object.get("name").getAsString();
        if (!name.matches("[A-Za-z0-9_]{1,16}") || !id.matches("(?:microsoft|local):[a-f0-9]{32}")) continue;
        Account account = new Account(id, name, id.equals(selected), object.get("head"));
        updated.add(account);
        if (account.selected) active = account;
      }
      if (active == null) throw new IllegalArgumentException();
      boolean add = data.get("canAdd").getAsBoolean();
      if (data.has("channel")) {
        if (channel != null || !active.name.equals(mc.getSession().getUsername())) throw new IllegalArgumentException();
        channel = data.get("channel").getAsString();
      } else {
        if (pending == null || (!adding() && !selected.equals(pending))
            || !(mc.currentScreen instanceof SapphireMainMenu) || mc.theWorld != null) {
          status = "Return to the main menu";
          return;
        }
        JsonObject identity = data.getAsJsonObject("identity");
        String uuid = identity.get("auth_uuid").getAsString();
        String type = identity.get("auth_user_type").getAsString();
        String token = identity.get("auth_access_token").getAsString();
        if (!active.name.equals(identity.get("auth_player_name").getAsString())
            || !(("mojang".equals(type) && selected.equals("microsoft:" + uuid) && !token.isEmpty())
              || ("legacy".equals(type) && selected.equals("local:" + uuid) && "0".equals(token))))
          throw new IllegalArgumentException();
        Session session = new Session(active.name, uuid, token, type);
        ((SessionTarget) mc).sui$replaceSession(session);
        SapphireNet.accountChanged();
      }
      accounts = updated;
      canAdd = add;
      status = null;
    } catch (RuntimeException | LinkageError ignored) {
      status = "Could not switch accounts";
    } finally {
      pending = null;
      link = null;
    }
  }

  private static Link readLink(JsonObject data) {
    String code = data.get("code").getAsString();
    if (!code.matches("[A-Za-z0-9-]{4,16}")) throw new IllegalArgumentException();
    java.net.URI uri = java.net.URI.create(data.get("uri").getAsString());
    if (!"https".equals(uri.getScheme()) || uri.getHost() == null) throw new IllegalArgumentException();
    String path = uri.getPath() == null ? "" : uri.getPath().replaceAll("/$", "");
    String page = uri.getHost().replaceFirst("^www\\.", "") + path;
    long total = Math.max(0, Math.min(3_600_000L, data.get("expiresIn").getAsLong()));
    com.google.gson.JsonArray rows = data.getAsJsonArray("qr");
    int size = rows.size();
    if (size < 21 || size > 177) throw new IllegalArgumentException();
    boolean[][] qr = new boolean[size][size];
    for (int y = 0; y < size; y++) {
      String row = rows.get(y).getAsString();
      if (row.length() != size) throw new IllegalArgumentException();
      for (int x = 0; x < size; x++) qr[y][x] = row.charAt(x) == '1';
    }
    return new Link(code, page, total, qr);
  }

  static void request(Account account) {
    if (busy() || channel == null || (account == null ? !canAdd : account.selected || !accounts.contains(account))) return;
    pending = account == null ? ADD : account.id;
    status = account == null ? "Sign in with Microsoft" : "Switching account...";
    send(pending);
  }

  /**
   * Add an account with a code entered at microsoft.com/link on any device.
   */
  static void requestLink() {
    if (busy() || channel == null || !canAdd) return;
    pending = ADD_LINK;
    status = "Getting a code...";
    send(pending);
  }

  /**
   * Copy the code and open Microsoft's page in the browser. The launcher does both.
   */
  static void openLink() {
    if (link != null) send("link-open");
  }

  static void cancel() {
    if (busy()) {
      status = "Canceling...";
      send("cancel");
    }
  }

  private static void send(String action) {
    try {
      // write a complete frame directly to the pipe, bypassing the log redirect of the game
      String request = "\nsapphire-accounts:" + channel + " " + action + "\n";
      output.write(request.getBytes(StandardCharsets.UTF_8));
      output.flush();
    } catch (IOException error) {
      disconnected();
    }
  }
}
