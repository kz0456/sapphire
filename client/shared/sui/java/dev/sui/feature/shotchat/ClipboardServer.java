package dev.sui.feature.shotchat;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * Copies screenshots to the Windows clipboard through one hidden PowerShell that stays open.
 *
 * <p>The game runs Java headless, so Java's own clipboard throws a {@code HeadlessException}, and starting a new
 * PowerShell for every copy took a second or two. This one is started with the first screenshot and then copies a PNG
 * file for each line it is sent.
 */
final class ClipboardServer {
  private static final String SCRIPT =
      "$ErrorActionPreference = 'Stop'\n"
          + "Add-Type -AssemblyName System.Windows.Forms\n"
          + "Add-Type -AssemblyName System.Drawing\n"
          + "[Console]::Out.WriteLine('ready')\n"
          + "while ($true) {\n"
          + "  $path = [Console]::In.ReadLine()\n"
          + "  if ($path -eq $null) { break }\n"
          + "  try {\n"
          + "    $bytes = [System.IO.File]::ReadAllBytes($path)\n"
          + "    $picture = [System.Drawing.Image]::FromStream((New-Object System.IO.MemoryStream(,$bytes)))\n"
          + "    $data = New-Object System.Windows.Forms.DataObject\n"
          + "    $data.SetImage($picture)\n"
          + "    $data.SetData('PNG', $false, (New-Object System.IO.MemoryStream(,$bytes)))\n"
          + "    [System.Windows.Forms.Clipboard]::SetDataObject($data, $true)\n"
          + "    $picture.Dispose()\n"
          + "    [Console]::Out.WriteLine('ok')\n"
          + "  } catch {\n"
          + "    [Console]::Out.WriteLine('error ' + $_.Exception.Message)\n"
          + "  }\n"
          + "}\n";

  private static Process process;
  private static BufferedWriter in;
  private static BufferedReader out;

  private ClipboardServer() {}

  static boolean windows() {
    return System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("win");
  }

  /**
   * Starts the helper if it is not running. Called with the first screenshot, so the first copy is fast too.
   */
  static synchronized void warm() {
    try {
      start();
    } catch (Throwable ignored) {
      // copying falls back to a one-off PowerShell
    }
  }

  private static void start() throws IOException {
    if (process != null && process.isAlive()) return;
    String encoded = Base64.getEncoder().encodeToString(SCRIPT.getBytes(StandardCharsets.UTF_16LE));
    ProcessBuilder pb = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-STA",
        "-WindowStyle", "Hidden", "-ExecutionPolicy", "Bypass", "-EncodedCommand", encoded);
    pb.redirectErrorStream(true);
    process = pb.start();
    in = new BufferedWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
    out = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
    String first = out.readLine();
    if (first == null || !first.trim().endsWith("ready")) {
      process.destroy();
      process = null;
      throw new IOException("the clipboard helper did not start");
    }
  }

  /**
   * Copy a PNG file to the clipboard.
   */
  static synchronized void copy(File file) throws IOException {
    start();
    in.write(file.getAbsolutePath());
    in.newLine();
    in.flush();
    String answer = out.readLine();
    if (answer == null) {
      process = null;
      throw new IOException("the clipboard helper stopped");
    }
    if (!answer.trim().equals("ok")) throw new IOException(answer.trim().replaceFirst("^error ", ""));
  }
}
