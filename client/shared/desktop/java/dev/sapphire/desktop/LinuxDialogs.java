package dev.sapphire.desktop;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Opens the dialogs of a Linux desktop, with kdialog on KDE and zenity elsewhere, or whichever is installed.
 *
 * <p>These methods wait for the player, so they must be called from a background thread.
 */
public final class LinuxDialogs {
  private LinuxDialogs() {}

  /**
   * Ask for a file, or for a folder.
   *
   * @param filter Pairs of a name and its patterns, such as {@code Pictures|*.png;*.jpg}. Empty to allow all files.
   * @param start The folder to begin in, or an empty string.
   * @return The chosen path, an empty string if none was chosen, or null if no dialog is installed.
   */
  public static String pick(boolean folder, String title, String filter, String start) {
    return files(folder ? "--getexistingdirectory" : "--getopenfilename", folder ? "--directory" : null, title, filter,
        start.isEmpty() ? "" : start + "/");
  }

  /**
   * Ask where to save a file. The dialog asks before it replaces one.
   *
   * @param filter The same as in {@link #pick}.
   * @param start The suggested name, with the folder to begin in if there is one.
   * @return The same as {@link #pick}.
   */
  public static String save(String title, String filter, String start) {
    // kdialog takes a bare name for a web address
    File file = new File(start);
    if (!file.isAbsolute()) file = new File(System.getProperty("user.home"), start);
    return files("--getsavefilename", "--save", title, filter, file.getPath());
  }

  private static String files(String kind, String option, String title, String filter, String start) {
    String[] filters = filter.isEmpty() ? new String[0] : filter.split("\\|");

    List<String> kde = new ArrayList<>(Arrays.asList("kdialog", "--title", title, kind,
        start.isEmpty() ? System.getProperty("user.home") : start));
    StringBuilder names = new StringBuilder();
    for (int i = 0; i + 1 < filters.length; i += 2)
      names.append(names.length() == 0 ? "" : "\n").append(filters[i]).append(" (").append(filters[i + 1].replace(';', ' ')).append(')');
    if (names.length() > 0) kde.add(names.toString());

    List<String> gtk = new ArrayList<>(Arrays.asList("zenity", "--file-selection", "--title=" + title));
    if (option != null) gtk.add(option);
    if (!start.isEmpty()) gtk.add("--filename=" + start);
    for (int i = 0; i + 1 < filters.length; i += 2) gtk.add("--file-filter=" + filters[i] + " | " + filters[i + 1].replace(';', ' '));

    Answer answer = open(kde, gtk);
    return answer == null ? null : answer.yes ? answer.text.trim() : "";
  }

  /**
   * Ask a question.
   *
   * @return Whether the player agreed, or null if no dialog is installed.
   */
  public static Boolean ask(String title, String question) {
    Answer answer = open(Arrays.asList("kdialog", "--title", title, "--yesno", question),
        Arrays.asList("zenity", "--question", "--no-markup", "--title=" + title, "--text=" + question));
    return answer == null ? null : answer.yes;
  }

  /**
   * Show a warning, and wait until the player closes it.
   */
  public static void warn(String title, String warning) {
    open(Arrays.asList("kdialog", "--title", title, "--sorry", warning),
        Arrays.asList("zenity", "--warning", "--no-markup", "--width=380", "--title=" + title, "--text=" + warning));
  }

  private static final class Answer {
    final boolean yes;
    final String text;

    Answer(boolean yes, String text) {
      this.yes = yes;
      this.text = text;
    }
  }

  private static Answer open(List<String> kde, List<String> gtk) {
    boolean plasma = String.valueOf(System.getenv("XDG_CURRENT_DESKTOP")).toUpperCase(Locale.ROOT).contains("KDE");
    for (List<String> command : plasma ? Arrays.asList(kde, gtk) : Arrays.asList(gtk, kde)) {
      try {
        Process process = new ProcessBuilder(command).redirectError(new File("/dev/null")).start();
        process.getOutputStream().close();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[1024];
        try (InputStream in = process.getInputStream()) {
          for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
        }
        return new Answer(process.waitFor() == 0, new String(out.toByteArray(), StandardCharsets.UTF_8));
      } catch (IOException missing) {
        // this dialog is not installed, try the other one
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        return null;
      }
    }
    return null;
  }
}
