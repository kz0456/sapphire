package dev.hcfopt.net;

import java.io.ByteArrayOutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.IDN;
import java.net.InetAddress;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import javax.naming.NameNotFoundException;
import javax.naming.NamingEnumeration;
import javax.naming.directory.Attribute;
import javax.naming.directory.Attributes;
import javax.naming.directory.DirContext;
import javax.naming.directory.InitialDirContext;
import javax.naming.spi.InitialContextFactory;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Looks up the {@code _minecraft._tcp.<host>} SRV record of a server with fallbacks.
 *
 * <p>Minecraft asks Java's DNS client once with a timeout of one second, and silently uses port 25565 of the host if that
 * fails. VPNs and DNS proxies such as Cloudflare WARP can break that client. Servers such as minemen.club then resolve
 * to their website, and joining hangs.
 *
 * <p>The system's nameservers are asked first like Minecraft does, followed by a plain UDP query to 1.1.1.1 and 8.8.8.8
 * and the system's again with longer timeouts. An answer of a public resolver is final, including that there is no such
 * record. If they cannot be reached, as many networks block them, this answer of the system is used. Answers are kept
 * per host for ten minutes, and each lookup is logged.
 *
 * <p>Joining a server looks up its address on the game thread as in Minecraft, so the slow last step is left out there.
 */
public final class SrvLookup {
  private static final Logger LOG = LogManager.getLogger("Sapphire DNS");
  private static final String[] PUBLIC_RESOLVERS = {"1.1.1.1", "8.8.8.8"};
  private static final long CACHE_NANOS = 10L * 60 * 1000000000L;

  /**
   * The time both public resolvers have together, and after which the second one is asked too.
   */
  private static final int PUBLIC_MILLIS = 1000, SECOND_AFTER_MILLIS = 300;
  private static final int TYPE_SRV = 33;
  private static final Map<String, Cached> CACHE = new ConcurrentHashMap<String, Cached>();

  /**
   * The time until which only the system is asked, because it answered while the public resolvers did not.
   */
  private static volatile long publicBlockedUntil = System.nanoTime();

  /**
   * Kept once it was found, as Java stops finding it after the first few lookups on 1.7.10.
   */
  private static InitialContextFactory dnsClient;

  private SrvLookup() {}

  private static final class Cached {
    final String[] address;
    final long expires;

    Cached(String[] address) {
      this.address = address;
      this.expires = System.nanoTime() + CACHE_NANOS;
    }
  }

  /**
   * Thrown if the resolver answered that the host has no such record.
   */
  private static final class NoRecord extends Exception {
    NoRecord(String message) {
      super(message, null, false, false);
    }
  }

  /**
   * Returns {target, port} like Minecraft's own lookup, which is {host, "25565"} without a record.
   *
   * @param gameThread Whether the game stands still until this returns.
   */
  public static String[] lookup(String host, boolean gameThread) {
    if (host.matches("[0-9.]+") || host.indexOf(':') >= 0 || host.equalsIgnoreCase("localhost"))
      return new String[] {host, "25565"};
    String key = host.toLowerCase(java.util.Locale.ROOT);
    Cached cached = CACHE.get(key);
    if (cached != null && cached.expires - System.nanoTime() > 0) return cached.address.clone();
    long start = System.nanoTime();
    StringBuilder failures = new StringBuilder();
    String name = "_minecraft._tcp." + host;
    boolean system = !Boolean.getBoolean("sapphire.dns.skipSystem"), noRecord = false;
    if (system) {
      try {
        // Minecraft's own attempt, which is one try of one second
        return found(key, host, jndi(name, 1000, 1), "system DNS", start, failures);
      } catch (NoRecord answer) {
        noRecord = true;
      } catch (Throwable error) {
        failures.append("system DNS: ").append(describe(error)).append("; ");
      }
    }
    if (publicBlockedUntil - System.nanoTime() <= 0) {
      String[] by = {"public DNS"};
      try {
        return found(key, host, udp(name, by), by[0], start, failures);
      } catch (NoRecord answer) {
        return none(key, host, (noRecord ? "system DNS, " : "") + by[0], start, failures);
      } catch (Throwable error) {
        failures.append(by[0]).append(": ").append(describe(error)).append("; ");
        if (noRecord) publicBlockedUntil = System.nanoTime() + CACHE_NANOS;
      }
    }
    if (noRecord) return none(key, host, "system DNS", start, failures);
    if (system && !gameThread) {
      try {
        // a slow resolver gets more time
        return found(key, host, jndi(name, 2500, 2), "system DNS, longer timeout", start, failures);
      } catch (NoRecord answer) {
        return none(key, host, "system DNS, longer timeout", start, failures);
      } catch (Throwable error) {
        failures.append("system DNS, longer timeout: ").append(describe(error)).append("; ");
      }
    }
    LOG.warn("SRV {}: lookup failed, using {}:25565 ({} ms): {}", host, host, millis(start), trim(failures));
    return new String[] {host, "25565"};
  }

  private static String[] none(String key, String host, String path, long start, StringBuilder failures) {
    String[] plain = {host, "25565"};
    CACHE.put(key, new Cached(plain));
    LOG.info("SRV {}: no record ({}), using {}:25565 ({} ms){}", host, path, host, millis(start),
        failures.length() > 0 ? " after " + trim(failures) : "");
    return plain.clone();
  }

  private static String[] found(String key, String host, String[] address, String path, long start, StringBuilder failures) {
    CACHE.put(key, new Cached(address));
    LOG.info("SRV {} -> {}:{} via {} ({} ms){}", host, address[0], address[1], path, millis(start),
        failures.length() > 0 ? " after " + trim(failures) : "");
    return address.clone();
  }

  /**
   * Returns Java's own DNS client, or null if it is not listed as a service (Java 8).
   */
  private static synchronized InitialContextFactory dnsClient() {
    if (dnsClient == null) {
      for (InitialContextFactory each : ServiceLoader.load(InitialContextFactory.class, ClassLoader.getSystemClassLoader()))
        if (each.getClass().getName().equals("com.sun.jndi.dns.DnsContextFactory")) dnsClient = each;
    }
    return dnsClient;
  }

  private static String[] jndi(String name, int timeoutMillis, int retries) throws Exception {
    Hashtable<String, String> env = new Hashtable<String, String>();
    env.put("java.naming.factory.initial", "com.sun.jndi.dns.DnsContextFactory");
    env.put("java.naming.provider.url", "dns:");
    env.put("com.sun.jndi.dns.timeout.initial", Integer.toString(timeoutMillis));
    env.put("com.sun.jndi.dns.timeout.retries", Integer.toString(retries));
    // Java looks for its DNS client through the class loader of the thread, and Fabric's does not lead to it
    Thread thread = Thread.currentThread();
    ClassLoader carried = thread.getContextClassLoader();
    DirContext context;
    thread.setContextClassLoader(ClassLoader.getSystemClassLoader());
    try {
      InitialContextFactory client = dnsClient();
      context = client != null ? (DirContext) client.getInitialContext(env) : new InitialDirContext(env);
    } finally {
      thread.setContextClassLoader(carried);
    }
    try {
      Attributes attributes = context.getAttributes(name, new String[] {"SRV"});
      Attribute srv = attributes.get("srv");
      if (srv == null || srv.size() == 0) throw new NoRecord("no SRV answer");
      List<int[]> order = new ArrayList<int[]>();
      List<String[]> records = new ArrayList<String[]>();
      NamingEnumeration<?> values = srv.getAll();
      while (values.hasMore()) {
        // the format is "priority weight port target"
        String[] parts = values.next().toString().split(" ", 4);
        order.add(new int[] {Integer.parseInt(parts[0]), Integer.parseInt(parts[1])});
        records.add(new String[] {parts[3], parts[2]});
      }
      return records.get(best(order));
    } catch (NameNotFoundException absent) {
      throw new NoRecord("name not found");
    } finally {
      context.close();
    }
  }

  /**
   * Returns the record to use, which has the lowest priority and then the highest weight.
   */
  private static int best(List<int[]> order) {
    int best = 0;
    for (int i = 1; i < order.size(); i++) {
      int[] a = order.get(i), b = order.get(best);
      if (a[0] < b[0] || a[0] == b[0] && a[1] > b[1]) best = i;
    }
    return best;
  }

  /**
   * Ask the public resolvers.
   *
   * @param by Receives the one that answered at index 0.
   */
  private static String[] udp(String name, String[] by) throws Exception {
    int id = ThreadLocalRandom.current().nextInt(0x10000);
    ByteArrayOutputStream query = new ByteArrayOutputStream();
    query.write(id >> 8);
    query.write(id);
    // ask for recursion
    query.write(0x01);
    query.write(0x00);
    query.write(new byte[] {0, 1, 0, 0, 0, 0, 0, 0}, 0, 8);
    for (String label : IDN.toASCII(name).split("\\.")) {
      byte[] bytes = label.getBytes(StandardCharsets.US_ASCII);
      if (bytes.length == 0) continue;
      query.write(bytes.length);
      query.write(bytes, 0, bytes.length);
    }
    query.write(new byte[] {0, 0, TYPE_SRV, 0, 1}, 0, 5);
    byte[] request = query.toByteArray();
    long start = System.nanoTime();
    int asked = 0, sent = 0;
    Exception refused = null;
    InetAddress[] servers = new InetAddress[PUBLIC_RESOLVERS.length];
    DatagramSocket socket = new DatagramSocket();
    try {
      byte[] buffer = new byte[4096];
      while (true) {
        long waited = millis(start);
        if (asked < servers.length && (sent == 0 || waited >= SECOND_AFTER_MILLIS)) {
          servers[asked] = InetAddress.getByName(PUBLIC_RESOLVERS[asked]);
          try {
            socket.send(new DatagramPacket(request, request.length, servers[asked], 53));
            sent++;
          } catch (java.io.IOException unreachable) {
            refused = unreachable;
          }
          asked++;
          continue;
        }
        if (sent == 0) throw refused;
        if (waited >= PUBLIC_MILLIS) throw new java.net.SocketTimeoutException("no answer in " + waited + " ms");
        socket.setSoTimeout((int) ((asked < servers.length ? SECOND_AFTER_MILLIS : PUBLIC_MILLIS) - waited));
        DatagramPacket reply = new DatagramPacket(buffer, buffer.length);
        try {
          socket.receive(reply);
        } catch (java.net.SocketTimeoutException silent) {
          continue;
        }
        int from = -1;
        for (int i = 0; i < asked; i++) if (reply.getAddress().equals(servers[i])) from = i;
        if (from < 0 || reply.getLength() < 12) continue;
        ByteBuffer in = ByteBuffer.wrap(buffer, 0, reply.getLength());
        if ((in.getShort(0) & 0xFFFF) != id) continue;
        by[0] = PUBLIC_RESOLVERS[from];
        try {
          return parse(in);
        } catch (RuntimeException broken) {
          refused = broken;
          sent--;
        }
      }
    } finally {
      socket.close();
    }
  }

  private static String[] parse(ByteBuffer in) throws Exception {
    int flags = in.getShort(2) & 0xFFFF;
    int rcode = flags & 0xF;
    if (rcode == 3) throw new NoRecord("name not found");
    if (rcode != 0) throw new IllegalStateException("DNS error code " + rcode);
    int questions = in.getShort(4) & 0xFFFF, answers = in.getShort(6) & 0xFFFF;
    in.position(12);
    for (int i = 0; i < questions; i++) {
      readName(in);
      in.position(in.position() + 4);
    }
    List<int[]> order = new ArrayList<int[]>();
    List<String[]> records = new ArrayList<String[]>();
    for (int i = 0; i < answers; i++) {
      readName(in);
      int type = in.getShort() & 0xFFFF;
      in.position(in.position() + 6);
      int length = in.getShort() & 0xFFFF;
      int end = in.position() + length;
      if (type == TYPE_SRV) {
        int priority = in.getShort() & 0xFFFF, weight = in.getShort() & 0xFFFF, port = in.getShort() & 0xFFFF;
        order.add(new int[] {priority, weight});
        records.add(new String[] {readName(in) + ".", Integer.toString(port)});
      }
      in.position(end);
    }
    if (records.isEmpty()) throw new NoRecord("no SRV answer");
    return records.get(best(order));
  }

  /**
   * Read a domain name, which can be compressed, at the position of the buffer and move past it.
   */
  private static String readName(ByteBuffer in) {
    StringBuilder name = new StringBuilder();
    int position = in.position(), resume = -1, jumps = 0;
    while (true) {
      int length = in.get(position) & 0xFF;
      if ((length & 0xC0) == 0xC0) {
        if (resume < 0) resume = position + 2;
        if (++jumps > 32) throw new IllegalStateException("DNS name loop");
        position = (length & 0x3F) << 8 | in.get(position + 1) & 0xFF;
        continue;
      }
      if (length == 0) {
        in.position(resume >= 0 ? resume : position + 1);
        return name.toString();
      }
      if (name.length() > 0) name.append('.');
      for (int i = 1; i <= length; i++) name.append((char) (in.get(position + i) & 0xFF));
      position += length + 1;
    }
  }

  private static String describe(Throwable error) {
    return error.getClass().getSimpleName() + (error.getMessage() != null ? " " + error.getMessage() : "");
  }

  private static String trim(StringBuilder failures) {
    return failures.substring(0, Math.max(0, failures.length() - 2));
  }

  private static long millis(long start) {
    return (System.nanoTime() - start) / 1000000L;
  }
}
