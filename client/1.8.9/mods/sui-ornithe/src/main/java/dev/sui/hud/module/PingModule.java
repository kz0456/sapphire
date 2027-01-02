package dev.sui.hud.module;

import dev.sapphire.replay.HudValues;
import dev.sapphire.text.T;
import dev.sui.hud.Anchor;
import dev.sui.hud.Setting;
import dev.sui.render.Draw;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.Future;
import java.util.concurrent.ExecutionException;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.client.network.OldServerPinger;

/**
 * Shows the ping to the current server, such as "Ping: 48 ms".
 *
 * <p>The server is asked directly on a background thread like in the server list, or "Tab list" reads the number the
 * server reports. Until the first answer this is the server list's number, or "...". The number can be the mean of a
 * few answers and can carry the change after a jump, like "48 ms (+35%)". Nothing is drawn in singleplayer.
 *
 * <p>The module lays itself out (see {@link PingMath#layout}).
 */
public final class PingModule extends ValueModule {
  static final String SERVER = "Server ping", TAB = "Tab list", LATEST = "Latest", AVERAGE = "Average";
  private static final String DEFAULT_FORMAT = "{value} {label}", UNIT = "ms", SAMPLE = "48";
  private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(new ThreadFactory() {
    @Override public Thread newThread(Runnable task) {
      Thread thread = new Thread(task, "Sapphire ping");
      thread.setDaemon(true);
      return thread;
    }
  });

  private final Setting.Choice source = grouped("Ping", add(Setting.tip(new Setting.Choice("Source", SERVER, SERVER, TAB),
      "Server ping: Sapphire pings the server itself. Tab list: the number the server reports")));
  private final Setting.Slider interval = grouped("Ping", add(new Setting.Slider("Update interval (s)", 5, 1, 120, 1,
      "How often the server is pinged")));
  private final Setting.Toggle dynamic = grouped("Number color", add(new Setting.Toggle("Color by ping", true,
      "Colour the number by how high the ping is")));
  private final Setting.Color numberColor = grouped("Number color", adv(new Setting.Color("Number color", 0xFFFFFF55,
      "Used while Color by ping is off, and before the first answer")));
  private final Setting.Color lowColor = grouped("Number color", adv(new Setting.Color("Low ping color", 0xFF55FF55, "Under 65 ms")));
  private final Setting.Color mediumColor = grouped("Number color", adv(new Setting.Color("Medium ping color", 0xFFFFFF55, "65 to 119 ms")));
  private final Setting.Color highColor = grouped("Number color", adv(new Setting.Color("High ping color", 0xFFFF5555, "120 to 249 ms")));
  private final Setting.Color extremeColor = grouped("Number color", adv(new Setting.Color("Extreme ping color", 0xFFAA0000, "250 ms and up")));
  private final Setting.Slider lowLimit = grouped("Number color", adv(new Setting.Slider("Below", 65, 0, 1000, 1, "Use the low color below this ping")));
  private final Setting.Slider highLimit = grouped("Number color", adv(new Setting.Slider("At or above", 120, 0, 1000, 1, "Use the high color from this ping")));
  private final Setting.Slider extremeLimit = grouped("Number color", adv(new Setting.Slider("Extreme from", 250, 0, 1000, 1, "Use the extreme color from this ping")));
  private final Setting.Choice mode = grouped("Ping", add(Setting.tip(new Setting.Choice("Ping mode", LATEST, LATEST, AVERAGE),
      "Latest: the last answer. Average: the mean of a few answers")));
  private final Setting.Slider samples = grouped("Ping", adv(new Setting.Slider("Average of", 3, 2, 20, 1,
      "How many answers go into one average")));
  private final Setting.Toggle spikes = grouped("Spikes", add(new Setting.Toggle("Spike warning", false,
      "Show the change after the number when the ping jumps, like (+35%)")));
  private final Setting.Slider mediumSpike = grouped("Spikes", adv(new Setting.Slider("Medium spike (%)", 20, 1, 200, 1, "A jump of this many percent is shown")));
  private final Setting.Slider largeSpike = grouped("Spikes", adv(new Setting.Slider("Large spike (%)", 50, 1, 200, 1, "From this many percent the large color is used")));
  private final Setting.Color mediumSpikeColor = grouped("Spikes", adv(new Setting.Color("Medium spike color", 0xFFFF9100, "Colour of a medium jump")));
  private final Setting.Color largeSpikeColor = grouped("Spikes", adv(new Setting.Color("Large spike color", 0xFFFF0000, "Colour of a large jump")));
  private final Setting.Toggle icon = grouped("Icon", add(new Setting.Toggle("Icon", false, "Show signal bars above the text")));
  private final Setting.Toggle iconShadow = grouped("Icon", adv(new Setting.Toggle("Icon shadow", true, "A dark shadow behind the bars")));
  private final Setting.Toggle iconByPing = grouped("Icon", adv(new Setting.Toggle("Color icon by ping", false, "Lit bars take the number's color")));
  private final Setting.Color iconColor = grouped("Icon", adv(new Setting.Color("Icon color", 0xFF00FF1B, "Colour of the lit bars")));
  private final Setting.Color iconBackColor = grouped("Icon", adv(new Setting.Color("Icon background color", 0xFF606060, "Colour of the unlit bars")));
  private final Setting.Color prefixColor = grouped("Text", adv(new Setting.Color("Prefix color", 0xFFFFFFFF, "Colour of the text in front of the number")));

  /**
   * The Format setting, which this module reads itself to color the pieces separately.
   */
  private Setting.Text format;

  private String address;
  private Future<Integer> probe;

  /**
   * The schedule, last answer, average and jump for the server and source in use.
   */
  private final PingMath.Tracker tracker = new PingMath.Tracker();

  /**
   * The drawn pieces: "[", the text before the number, the number, the jump, the text after it, and "]".
   */
  private String open = "", head = "", mid = "", jump = "", tail = "", close = "";
  private String shown = "";
  private int spike, shownPing = -1, headWidth, midWidth, jumpWidth, tailWidth, openWidth;
  private PingMath.Layout layout = new PingMath.Layout();

  /**
   * Whether the pieces were last built for the HUD editor's sample.
   */
  private boolean sampled;

  public PingModule() {
    super("Ping", false, Anchor.TOP_RIGHT, -5, 27, UNIT, SAMPLE, new Range(1000, 1, 50, GREEN, 150, RED), false);
    defaultFormat("Ping: {value} {label}");
    // the box follows the text, but a saved width still applies
    boxWidth.makeDefault(0f);
    for (Setting<?> setting : settings())
      if (setting instanceof Setting.Text && setting.name().equals("Format")) format = (Setting.Text) setting;
  }

  @Override protected boolean offInReplay() { return true; }
  @Override protected int recordedAs() { return HudValues.PING; }
  @Override protected boolean alwaysRecorded() { return true; }

  /**
   * Records the ping, and the jump while one is shown: "48" or "48 35".
   */
  @Override protected void record(boolean seen) {
    if (!seen) HudValues.show(HudValues.PING, null);
    else if (jump.isEmpty()) HudValues.show(HudValues.PING, shownPing);
    else HudValues.show(HudValues.PING, shownPing + " " + spike);
  }

  @Override protected void showRecorded(String value) {
    int space = value.indexOf(' ');
    if (space >= 0) spike = Integer.parseInt(value.substring(space + 1));
    present(Integer.parseInt(space < 0 ? value : value.substring(0, space)), space >= 0 && spikes.get());
  }

  /**
   * Measures the ping when it is due (see {@link PingMath.Schedule}): on the first tick, once a second until there is
   * an answer, then at the chosen interval.
   *
   * <p>The result is kept until the server or the source changes.
   */
  @Override public void tick() {
    ServerData current = mc.theWorld == null ? null : mc.getCurrentServerData();
    address = current == null ? null : current.serverIP;
    String from = source.get();
    boolean server = !TAB.equals(from);
    if (tracker.rekey(address == null ? null : address + "\n" + from)) {
      dropProbe();
      // the number the server list measured shows until the first answer
      if (address != null && server) tracker.seed((int) Math.max(-1L, Math.min(current.pingToServer, 99999L)));
    }
    if (address == null) {
      // only the HUD editor draws it now, so it is sized for the sample from the start, or the box would jump on every
      // tick
      present(Integer.parseInt(SAMPLE), false);
      sampled = true;
      return;
    }
    long clock = System.currentTimeMillis();
    if (probe != null && probe.isDone()) {
      try {
        tracker.answer(probe.get(), clock, Math.round(samples.get()), mediumSpike.get());
      } catch (InterruptedException interrupted) {
        Thread.currentThread().interrupt();
      } catch (ExecutionException failed) {
        // keep the last successful measurement when the server does not answer
      }
      probe = null;
    }
    if (tracker.tick(Math.round(interval.get()))) {
      if (!server) {
        tracker.answer(tabPing(), clock, Math.round(samples.get()), mediumSpike.get());
      } else if (probe == null) {
        // one ping at a time
        final String host = address;
        probe = WORKER.submit(() -> measure(host));
      }
    }
    spike = tracker.spike();
    present(tracker.shown(AVERAGE.equals(mode.get())), tracker.spiked(clock) && spikes.get());
  }

  /**
   * Reads the tab list, as the server is only asked for a module that is on.
   */
  @Override protected void tickForRecording() {
    ServerData current = mc.theWorld == null ? null : mc.getCurrentServerData();
    address = current == null ? null : current.serverIP;
    spike = 0;
    if (address != null) present(tabPing(), false);
  }

  @Override public void enabled(boolean value) {
    super.enabled(value);
    if (!value) {
      dropProbe();
      tracker.rekey(null);
    }
  }

  private void dropProbe() {
    if (probe != null) probe.cancel(true);
    probe = null;
  }

  /**
   * Measures the ping of a server.
   *
   * <p>A single worker owns the vanilla pinger until the reply, cancellation or timeout.
   */
  private static int measure(String host) throws Exception {
    OldServerPinger pinger = new OldServerPinger();
    ServerData server = new ServerData("", host, false);
    server.pingToServer = -1L;
    long started = System.nanoTime();
    try {
      pinger.ping(server);
      while (System.nanoTime() - started < 10_000_000_000L) {
        pinger.pingPendingNetworks();
        if (server.pingToServer >= 0) return (int) Math.min(server.pingToServer, Integer.MAX_VALUE);
        Thread.sleep(15);
      }
      return -1;
    } finally {
      pinger.clearPendingNetworks();
    }
  }

  /**
   * Returns the ping that the server reports in the tab list, or -1 when it is not known.
   */
  public static int tabPing() {
    net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getMinecraft();
    NetHandlerPlayClient net = mc.getNetHandler();
    if (net == null || mc.thePlayer == null) return -1;
    net.minecraft.client.network.NetworkPlayerInfo info = net.getPlayerInfo(mc.thePlayer.getUniqueID());
    return info == null ? -1 : info.getResponseTime();
  }

  /**
   * Whether there is a background or border, and therefore a box for the padding to keep the text away from.
   */
  @Override protected boolean padded() {
    return background.get() || border.get();
  }

  /**
   * Builds the pieces and sizes the box for them.
   *
   * @param ping The ping, or -1 for no answer yet.
   */
  private void present(int ping, boolean withJump) {
    sampled = false;
    shownPing = ping;
    number = ping < 0 ? Double.NaN : ping;
    build(ping < 0 ? "..." : Integer.toString(ping), withJump ? " (" + (spike > 0 ? "+" : "") + spike + "%)" : "");
  }

  @Override protected void restyled() {
    if (sampled) build(SAMPLE, "");
    else present(shownPing, !jump.isEmpty());
  }

  private void build(String value, String jumpText) {
    String pattern = format == null || format.get().trim().isEmpty() ? DEFAULT_FORMAT : T.t(format.get());
    int at = pattern.indexOf("{value}");
    if (at < 0) {
      head = fill(pattern, value);
      mid = tail = "";
      jumpText = "";
    } else {
      head = fill(pattern.substring(0, at), value);
      String rest = pattern.substring(at + 7);
      // the unit belongs to the number in "{value} {label}"
      boolean unit = rest.startsWith(" {label}");
      mid = unit ? value + " " + UNIT : value;
      tail = fill(unit ? rest.substring(8) : rest, value);
    }
    jump = jumpText;
    String mode = brackets == null ? LabelModule.BRACKETS_OFF : brackets.get();
    boolean boxed = background.get();
    boolean bracketed = (LabelModule.BRACKETS_ALWAYS.equals(mode) || LabelModule.BRACKETS_NO_BOX.equals(mode) && !boxed)
        && !head.startsWith("[");
    open = bracketed ? "[" : "";
    close = bracketed ? "]" : "";
    shown = open + head + mid + jump + tail + close;
    openWidth = textWidth(open);
    headWidth = textWidth(head);
    midWidth = textWidth(mid);
    jumpWidth = textWidth(jump);
    tailWidth = textWidth(tail);
    layout = PingMath.layout(boxed, icon.get(), bracketed, pad(), openWidth + headWidth + midWidth + jumpWidth + tailWidth + textWidth(close),
        boxWidth.get(), boxHeight.get(), lineHeight());
    size(layout.width, layout.height);
  }

  private static String fill(String pattern, String value) {
    return pattern.replace("{value}", value).replace("{label}", UNIT);
  }

  /**
   * Whether there is no server to ping, or the hide rule applies.
   */
  @Override protected boolean nothingToShow() {
    return address == null && !fromRecording() || super.nothingToShow();
  }

  private int pingColor(int ping) {
    if (ping < 0 || !dynamic.get()) return numberColor.get();
    int step = PingMath.step(ping, lowLimit.get(), highLimit.get(), extremeLimit.get());
    return step == 0 ? lowColor.get() : step == 1 ? mediumColor.get() : step == 2 ? highColor.get() : extremeColor.get();
  }

  @Override protected int labelColor() {
    return pingColor(shownPing);
  }

  @Override protected void draw(float partialTicks, boolean editor) {
    int ping = shownPing;
    if (editor && address == null) {
      // a sample number for the HUD editor outside a server
      ping = Integer.parseInt(SAMPLE);
      if (!sampled) {
        build(SAMPLE, "");
        sampled = true;
      }
    }
    if (icon.get()) drawBars(ping);
    float x = layout.textX + inkShift(), y = layout.textY + inkShift();
    text(open, x, y, textColor.get());
    x += openWidth;
    text(head, x, y, prefixColor.get());
    x += headWidth;
    text(mid, x, y, pingColor(ping));
    x += midWidth;
    if (!jump.isEmpty()) text(jump, x, y, Math.abs(spike) >= largeSpike.get() ? largeSpikeColor.get() : mediumSpikeColor.get());
    x += jumpWidth;
    text(tail, x, y, textColor.get());
    text(close, x + tailWidth, y, textColor.get());
  }

  /**
   * Draws five bars, 2 wide and 2 apart, 4 to 12 high, of which the first {@link PingMath#bars} are lit.
   */
  private void drawBars(int ping) {
    int lit = PingMath.bars(ping);
    int on = iconByPing.get() ? pingColor(ping) : iconColor.get(), off = iconBackColor.get();
    float left = layout.iconCenter - 10, bottom = layout.iconBottom;
    for (int pass = iconShadow.get() ? 0 : 1; pass < 2; pass++) {
      for (int i = 0; i < 5; i++) {
        int color = i < lit ? on : off;
        // the shadow is the bar's color at a quarter of its brightness, one down and one right
        if (pass == 0) color = color & 0xFF000000 | (color & 0xFCFCFC) >> 2;
        float x = left + 4 * i + (pass == 0 ? 1 : 0), top = bottom - 4 - 2 * i + (pass == 0 ? 1 : 0);
        Draw.rect(x, top, x + 2, bottom + (pass == 0 ? 1 : 0), color);
      }
    }
  }
}