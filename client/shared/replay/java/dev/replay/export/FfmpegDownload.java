package dev.replay.export;

import dev.replay.api.FfmpegSetup.Offer;
import dev.replay.api.Job;
import dev.replay.api.ReplayError;
import dev.replay.api.ReplayError.Code;
import dev.replay.engine.EngineImpl;
import dev.replay.engine.WorkJob;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Enumeration;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Downloads the offered build, checks its size and hash and extracts the program and its license.
 */
final class FfmpegDownload {
  private static final int TRIES = 4;

  /**
   * The address of the same files on Sapphire's own server, for networks which cannot reach the publisher.
   */
  private static final String COPIES = "https://sapphireclient.com/downloads/ffmpeg/";
  private static final long LARGEST = 400L << 20;

  static final class Failed extends IOException {
    final ReplayError error;

    Failed(Code code, String detail, long number) {
      super(detail);
      error = new ReplayError(code, detail, number);
    }
  }

  private final Offer offer;
  private final File target;
  private final WorkJob<File> job;

  FfmpegDownload(Offer offer, File replays, WorkJob<File> job) {
    this.offer = offer;
    this.job = job;
    target = folder(replays, offer);
  }

  static File folder(File replays, Offer offer) {
    return new File(replays, "tools/ffmpeg-" + offer.sha256.substring(0, 8));
  }

  File run() throws IOException, GeneralSecurityException {
    File tools = target.getParentFile();
    Files.createDirectories(tools.toPath());
    long needed = offer.bytes + LARGEST;
    if (tools.getUsableSpace() < needed) throw new Failed(Code.DISK_LOW, "", needed);
    File temp = Files.createTempDirectory(tools.toPath(), "new-").toFile();
    try {
      File zip = new File(temp, "download.zip");
      fetch(zip);
      check(zip);
      File unpacked = new File(temp, "ffmpeg");
      Files.createDirectory(unpacked.toPath());
      unpack(zip, unpacked);
      if (Ffmpeg.check(new File(unpacked, "ffmpeg.exe")) == null)
        throw new Failed(Code.DOWNLOAD_FAILED, "The downloaded program does not start", 0);
      stopped();
      // this one is broken, as a working one would have been found
      Trash.delete(target);
      Files.move(unpacked.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE);
      return new File(target, "ffmpeg.exe");
    } finally {
      Trash.delete(temp);
    }
  }

  private void stopped() throws Failed {
    if (job.state() != Job.State.RUNNING) throw new Failed(Code.DOWNLOAD_FAILED, "Cancelled", 0);
  }

  /**
   * Download the file, continuing where it broke off.
   *
   * <p>This is tried a few times, switching between the publisher and the copy.
   */
  private void fetch(File zip) throws IOException {
    String copy = COPIES + offer.url.substring(offer.url.lastIndexOf('/') + 1);
    for (int left = TRIES; zip.length() < offer.bytes; left--) {
      URL from = new URL((TRIES - left) % 2 == 0 ? offer.url : copy);
      try {
        read(from, zip);
        if (zip.length() < offer.bytes) throw new IOException("It ended after " + zip.length() + " bytes");
      } catch (Failed e) {
        throw e;
      } catch (IOException e) {
        stopped();
        EngineImpl.LOG.warn("ffmpeg from {} broke off at {} bytes: {}", from.getHost(), zip.length(), String.valueOf(e));
        if (left <= 1) throw new Failed(Code.DOWNLOAD_FAILED, String.valueOf(e), 0);
      }
    }
  }

  private void read(URL from, File zip) throws IOException {
    long have = zip.length();
    HttpURLConnection connection = (HttpURLConnection) from.openConnection();
    connection.setConnectTimeout(10_000);
    connection.setReadTimeout(20_000);
    if (have > 0) connection.setRequestProperty("Range", "bytes=" + have + "-");
    try (InputStream in = connection.getInputStream()) {
      int status = connection.getResponseCode();
      boolean goesOn = have > 0 && status == HttpURLConnection.HTTP_PARTIAL;
      if (status != HttpURLConnection.HTTP_OK && !goesOn) throw new IOException("Answer " + status);
      if (!goesOn) have = 0;
      long started = System.nanoTime(), first = have;
      try (OutputStream out = new FileOutputStream(zip, goesOn)) {
        byte[] buffer = new byte[1 << 16];
        for (int n; (n = in.read(buffer)) > 0;) {
          stopped();
          have += n;
          if (have > offer.bytes) throw new Failed(Code.HASH_MISMATCH, "Larger than expected", 0);
          out.write(buffer, 0, n);
          job.progress(0.93 * have / offer.bytes);
          job.eta((System.nanoTime() - started) / 1_000_000 * (offer.bytes - have) / Math.max(1, have - first));
        }
      }
    } finally {
      connection.disconnect();
    }
  }

  private void check(File zip) throws IOException, GeneralSecurityException {
    MessageDigest digest = MessageDigest.getInstance("SHA-256");
    try (InputStream in = new FileInputStream(zip)) {
      byte[] buffer = new byte[1 << 16];
      for (int n; (n = in.read(buffer)) > 0;) digest.update(buffer, 0, n);
    }
    StringBuilder hash = new StringBuilder();
    for (byte b : digest.digest()) hash.append(String.format("%02x", b));
    if (!hash.toString().equals(offer.sha256)) throw new Failed(Code.HASH_MISMATCH, hash.toString(), 0);
    job.progress(0.95);
  }

  private void unpack(File zip, File folder) throws IOException {
    boolean program = false;
    try (ZipFile file = new ZipFile(zip)) {
      for (Enumeration<? extends ZipEntry> entries = file.entries(); entries.hasMoreElements();) {
        ZipEntry entry = entries.nextElement();
        String name = entry.getName();
        if (name.endsWith("/bin/ffmpeg.exe")) {
          copy(file, entry, new File(folder, "ffmpeg.exe"), LARGEST);
          program = true;
        } else if (name.endsWith("/LICENSE.txt")) {
          copy(file, entry, new File(folder, "LICENSE.txt"), 1 << 20);
        }
      }
    }
    if (!program) throw new Failed(Code.DOWNLOAD_FAILED, "No ffmpeg.exe inside", 0);
    job.progress(0.99);
  }

  private void copy(ZipFile zip, ZipEntry entry, File target, long most) throws IOException {
    try (InputStream in = zip.getInputStream(entry); OutputStream out = new FileOutputStream(target)) {
      byte[] buffer = new byte[1 << 16];
      long size = 0;
      for (int n; (n = in.read(buffer)) > 0; out.write(buffer, 0, n)) {
        stopped();
        if ((size += n) > most) throw new Failed(Code.DOWNLOAD_FAILED, "Too large: " + entry.getName(), 0);
      }
    }
  }
}
