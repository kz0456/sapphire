package dev.sui.social;

import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.WString;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.win32.StdCallLibrary;
import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.Channels;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * The local connection to the Discord app that Rich Presence uses, which is a named pipe on Windows and a Unix socket
 * on Linux.
 *
 * <p>A message is a frame of its opcode (int, little-endian), its length (int, little-endian) and JSON. Nothing leaves the
 * computer from here, as the Discord app shows the status itself. Must be used from a single thread.
 */
public final class DiscordIpc implements AutoCloseable {
  private static final int HANDSHAKE = 0, FRAME = 1, CLOSE = 2, PING = 3, PONG = 4;

  private final AutoCloseable handle;
  private final DataInputStream in;
  private final OutputStream out;

  private DiscordIpc(AutoCloseable handle, InputStream in, OutputStream out) {
    this.handle = handle;
    this.in = new DataInputStream(in);
    this.out = out;
  }

  /**
   * Connect with an application ID.
   *
   * @return The connection, or null if Discord is not running or cannot be reached.
   */
  public static DiscordIpc open(String appId) {
    for (int i = 0; i < 10; i++) {
      DiscordIpc ipc = null;
      try {
        ipc = connect(i);
        if (ipc == null) continue;
        JsonObject hello = new JsonObject();
        hello.addProperty("v", 1);
        hello.addProperty("client_id", appId);
        ipc.sendJson(HANDSHAKE, hello);
        Frame reply = ipc.read();
        if (reply.op == FRAME && "READY".equals(str(reply.json(), "evt"))) return ipc;
        ipc.close();
      } catch (Exception e) {
        if (ipc != null) ipc.close();
      }
    }
    return null;
  }

  /**
   * The name of the pipe or socket before its number.
   *
   * <p>Tests replace this, so they never reach the real Discord.
   */
  private static final String NAME = System.getProperty("sapphire.discordIpc", "discord-ipc-");

  private static DiscordIpc connect(int index) throws Exception {
    String os = System.getProperty("os.name", "").toLowerCase();
    if (os.contains("win")) {
      return connectWindows("\\\\.\\pipe\\" + NAME + index);
    }
    // a Unix socket in the runtime or temp folder on Linux, including Flatpak and Snap installs of Discord. these need
    // Java 16 or newer and are used by reflection, so the mod still loads on older versions without a status
    String[] roots = {System.getenv("XDG_RUNTIME_DIR"), System.getenv("TMPDIR"), System.getenv("TMP"), System.getenv("TEMP"), "/tmp"};
    String[] subs = {"", "app/com.discordapp.Discord/", "snap.discord/", "app/dev.vencord.Vesktop/"};
    for (String root : roots) {
      if (root == null || root.isEmpty()) continue;
      for (String sub : subs) {
        File socket = new File(root, sub + NAME + index);
        if (!socket.exists()) continue;
        Object address = Class.forName("java.net.UnixDomainSocketAddress").getMethod("of", String.class).invoke(null, socket.getPath());
        Object family = java.net.StandardProtocolFamily.class.getMethod("valueOf", String.class).invoke(null, "UNIX");
        java.nio.channels.SocketChannel channel = (java.nio.channels.SocketChannel) java.nio.channels.SocketChannel.class
            .getMethod("open", java.net.ProtocolFamily.class).invoke(null, family);
        try {
          channel.connect((java.net.SocketAddress) address);
        } catch (IOException refused) {
          channel.close();
          continue;
        }
        return new DiscordIpc(channel, Channels.newInputStream(channel), Channels.newOutputStream(channel));
      }
    }
    return null;
  }

  private interface Kernel32 extends StdCallLibrary {
    Kernel32 INSTANCE = (Kernel32) Native.loadLibrary("kernel32", Kernel32.class);

    Pointer CreateFileW(WString name, int access, int share, Pointer security,
                        int disposition, int flags, Pointer template);
    boolean PeekNamedPipe(Pointer pipe, Pointer buffer, int size, Pointer read, IntByReference available, Pointer remaining);
    boolean ReadFile(Pointer pipe, byte[] buffer, int size, IntByReference read, Pointer overlapped);
    boolean WriteFile(Pointer pipe, byte[] buffer, int size, IntByReference written, Pointer overlapped);
    boolean CloseHandle(Pointer handle);
  }

  private static DiscordIpc connectWindows(String name) {
    Kernel32 kernel = Kernel32.INSTANCE;
    int readWrite = 0xc0000000;
    int openExisting = 3;
    Pointer pipe = kernel.CreateFileW(new WString(name), readWrite, 0, null, openExisting, 0, null);
    if (pipe == null || Pointer.nativeValue(pipe) == -1L) return null;

    InputStream in = new InputStream() {
      private final IntByReference available = new IntByReference();
      private final IntByReference read = new IntByReference();
      private final byte[] single = new byte[1];

      @Override public int read() throws IOException {
        return read(single, 0, 1) == 0 ? -1 : single[0] & 0xff;
      }

      @Override public int read(byte[] bytes, int offset, int length) throws IOException {
        if (length == 0) return 0;
        // a synchronous read of a named pipe can stay blocked after Discord stops responding
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (true) {
          if (!kernel.PeekNamedPipe(pipe, null, 0, null, available, null)) throw pipeError("read");
          int count = Math.min(length, available.getValue());
          if (count > 0) {
            byte[] target = offset == 0 ? bytes : new byte[count];
            if (!kernel.ReadFile(pipe, target, count, read, null)) throw pipeError("read");
            int received = read.getValue();
            if (offset != 0) System.arraycopy(target, 0, bytes, offset, received);
            return received == 0 ? -1 : received;
          }
          if (System.nanoTime() - deadline >= 0) throw new SocketTimeoutException("Discord did not reply");
          try {
            Thread.sleep(10L);
          } catch (InterruptedException stop) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("Interrupted while reading from Discord");
          }
        }
      }
    };
    OutputStream out = new OutputStream() {
      private final IntByReference written = new IntByReference();

      @Override public void write(int b) throws IOException { write(new byte[] {(byte) b}); }

      @Override public void write(byte[] bytes, int offset, int length) throws IOException {
        byte[] data = offset == 0 ? bytes : java.util.Arrays.copyOfRange(bytes, offset, offset + length);
        if (!kernel.WriteFile(pipe, data, length, written, null) || written.getValue() != length) throw pipeError("write");
      }
    };
    return new DiscordIpc(() -> kernel.CloseHandle(pipe), in, out);
  }

  private static IOException pipeError(String operation) {
    return new IOException("Discord pipe " + operation + " failed (" + Native.getLastError() + ")");
  }

  /**
   * Show an activity, or none if null, and wait for Discord to confirm it.
   */
  public void setActivity(JsonObject activity, long pid) throws IOException {
    JsonObject args = new JsonObject();
    args.addProperty("pid", pid);
    args.add("activity", activity == null ? JsonNull.INSTANCE : activity);
    String nonce = UUID.randomUUID().toString();
    JsonObject frame = new JsonObject();
    frame.addProperty("cmd", "SET_ACTIVITY");
    frame.add("args", args);
    frame.addProperty("nonce", nonce);
    sendJson(FRAME, frame);
    while (true) {
      Frame reply = read();
      if (reply.op != FRAME) continue;
      JsonObject message = reply.json();
      if (!nonce.equals(str(message, "nonce"))) continue;
      if ("ERROR".equals(str(message, "evt"))) {
        JsonObject error = message.getAsJsonObject("data");
        throw new ActivityRejected(error == null ? null : str(error, "code"));
      }
      if ("SET_ACTIVITY".equals(str(message, "cmd"))) return;
    }
  }

  /**
   * Detect a restart of Discord even while the status stays the same.
   */
  public void ping() throws IOException {
    String nonce = UUID.randomUUID().toString();
    JsonObject request = new JsonObject();
    request.addProperty("nonce", nonce);
    sendJson(PING, request);
    while (true) {
      Frame reply = read();
      if (reply.op == PONG && nonce.equals(str(reply.json(), "nonce"))) return;
    }
  }

  private void sendJson(int op, JsonObject body) throws IOException {
    send(op, body.toString().getBytes(StandardCharsets.UTF_8));
  }

  private void send(int op, byte[] data) throws IOException {
    ByteBuffer frame = ByteBuffer.allocate(8 + data.length).order(ByteOrder.LITTLE_ENDIAN);
    frame.putInt(op).putInt(data.length).put(data);
    out.write(frame.array());
    out.flush();
  }

  private Frame read() throws IOException {
    while (true) {
      int op = Integer.reverseBytes(in.readInt());
      int length = Integer.reverseBytes(in.readInt());
      if (length < 0 || length > 1 << 20) throw new IOException("Bad frame from Discord");
      byte[] data = new byte[length];
      in.readFully(data);
      if (op == CLOSE) throw new IOException("Discord closed the connection");
      if (op != PING) return new Frame(op, data);
      send(PONG, data);
    }
  }

  private static final class Frame {
    final int op;
    final byte[] data;

    Frame(int op, byte[] data) {
      this.op = op;
      this.data = data;
    }

    JsonObject json() {
      return new JsonParser().parse(new String(data, StandardCharsets.UTF_8)).getAsJsonObject();
    }
  }

  public static final class ActivityRejected extends IOException {
    ActivityRejected(String code) {
      super(code == null ? "Discord rejected the activity" : "Discord rejected the activity (" + code + ")");
    }
  }

  private static String str(JsonObject o, String key) {
    return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : null;
  }

  @Override public void close() {
    try { handle.close(); } catch (Exception ignored) { }
  }

  /**
   * Returns the ID of this process, which Discord uses to connect the status to the game.
   */
  public static long pid() {
    try {
      Class<?> type = Class.forName("java.lang.ProcessHandle");
      Object handle = type.getMethod("current").invoke(null);
      return (Long) type.getMethod("pid").invoke(handle);
    } catch (Throwable java8) {
      String name = java.lang.management.ManagementFactory.getRuntimeMXBean().getName();
      try { return Long.parseLong(name.substring(0, name.indexOf('@'))); } catch (RuntimeException e) { return 0; }
    }
  }
}
