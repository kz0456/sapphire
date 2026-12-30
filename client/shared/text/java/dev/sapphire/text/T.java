package dev.sapphire.text;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.Collator;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;

/**
 * Translates text to the game's language, using the files in assets/sapphire/words.
 *
 * <p>Compiled into every mod that shows text. Only the first copy is loaded.
 */
public final class T {
  private T() {}

  private static final String[] LANGUAGES = {"es", "fr", "pl", "ja", "ko", "zh"};
  private static final String[] FILES = {"menu", "settings", "video", "hud", "clips", "screens", "messages", "waypoints", "search"};

  /**
   * The rows of features that are not part of the client.
   */
  private static volatile String[] added = {};

  private static final char HARD_SPACE = '\u00a0';

  private static volatile String seen, code = "en";
  private static volatile Map<String, String> words = Collections.emptyMap();
  private static final Map<String, String> folded = new java.util.concurrent.ConcurrentHashMap<>();
  private static volatile int generation;

  /**
   * Returns one of en, es, fr, pl, ja, ko and zh.
   */
  public static String language() {
    refresh();
    return code;
  }

  /**
   * Returns a number that changes with the language, for what is laid out once and kept.
   */
  public static int generation() {
    refresh();
    return generation;
  }

  /**
   * Whether the language is Japanese, Korean or Chinese, whose dense letters need more pixels.
   */
  public static boolean dense() {
    refresh();
    return code.equals("ja") || code.equals("ko") || code.equals("zh");
  }

  private static void refresh() {
    Minecraft mc = Minecraft.getMinecraft();
    String now = mc == null || mc.gameSettings == null ? null : mc.gameSettings.language;
    if (now != seen) use(now);
  }

  /**
   * Add rows in the format of the word lists.
   */
  public static synchronized void add(String... rows) {
    added = rows;
    if (!code.equals("en")) words = load(code);
    folded.clear();
    generation++;
  }

  /**
   * Switch to a language of the game such as es_MX.
   *
   * <p>Only called when refreshing and by tests.
   */
  static synchronized void use(String game) {
    String before = code;
    seen = game;
    code = "en";
    if (game != null) {
      String wanted = game.toLowerCase(Locale.ROOT);
      // traditional Chinese has other characters and words
      for (String known : LANGUAGES) if (wanted.startsWith(known + "_") && (!known.equals("zh") || wanted.equals("zh_cn"))) code = known;
    }
    if (code.equals(before)) return;
    words = code.equals("en") ? Collections.<String, String>emptyMap() : load(code);
    folded.clear();
    generation++;
  }

  static Map<String, String> load(String language) {
    int column = 1 + java.util.Arrays.asList(LANGUAGES).indexOf(language);
    Map<String, String> out = new HashMap<>(4096);
    for (String file : FILES) {
      try (InputStream in = T.class.getResourceAsStream("/assets/sapphire/words/" + file + ".txt")) {
        if (in == null) continue;
        BufferedReader lines = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        for (String line; (line = lines.readLine()) != null; ) add(out, line, column);
      } catch (IOException unreadable) {
      }
    }
    for (String line : added) add(out, line, column);
    return out;
  }

  private static void add(Map<String, String> out, String line, int column) {
    if (line.isEmpty() || line.startsWith("#")) return;
    String[] row = line.split("\\|", -1);
    if (row.length <= column) return;
    String word = row[column].trim();
    if (!word.isEmpty()) out.put(row[0].trim().replace("\\n", "\n"), word.replace("\\n", "\n").replace('~', HARD_SPACE));
  }

  /**
   * Returns the text in the language of the game, or the text itself if it is unknown.
   *
   * <p>Color and style codes at its start are kept.
   */
  public static String t(String english) {
    refresh();
    if (words.isEmpty() || english == null || english.isEmpty()) return english;
    int from = 0;
    while (from + 1 < english.length() && english.charAt(from) == '\u00a7') from += 2;
    if (from == 0) {
      String word = words.get(english);
      return word == null ? english : word;
    }
    String word = words.get(english.substring(from));
    return word == null ? english : english.substring(0, from) + word;
  }

  /**
   * Returns a word that needs a different translation in one place, or the usual one.
   *
   * <p>The word lists contain it as {@code Default{profile}}.
   */
  public static String in(String place, String english) {
    refresh();
    String word = words.get(english + '{' + place + '}');
    return word == null ? t(english) : word;
  }

  /**
   * Returns a sentence with other text inserted as it is, such as {@code T.f("Only for %s: %s", parent, value)}.
   */
  public static String f(String english, Object... parts) {
    return String.format(Locale.ROOT, t(english), parts);
  }

  /**
   * Returns a counted thing.
   *
   * <p>The English text has both forms with one first, such as {@code T.n(clips, "%d clip / %d clips")}. Polish has a
   * third for 5 and up, while Japanese, Korean and Chinese have one.
   */
  public static String n(int count, String english) {
    String[] forms = t(english).split(" / ");
    int form = count == 1 ? 0 : 1;
    if (code.equals("fr") && count == 0) form = 0;
    if (code.equals("pl") && count != 1) form = count % 10 >= 2 && count % 10 <= 4 && (count % 100 < 12 || count % 100 > 14) ? 1 : 2;
    return forms[Math.min(form, forms.length - 1)].replace("%d", Integer.toString(count));
  }

  /**
   * Marks text someone typed, such as the name of a profile, to be shown as it is even if it is also one of our words.
   */
  public static String raw(String name) {
    refresh();
    return words.isEmpty() || name == null || !words.containsKey(name) ? name : name + "\u00a7r";
  }

  /**
   * Returns a number written with a point in the way the language writes it.
   */
  public static String number(String number) {
    refresh();
    boolean comma = code.equals("fr") || code.equals("pl") || code.equals("es") && !"es_MX".equalsIgnoreCase(seen);
    return comma ? number.replace('.', ',') : number;
  }

  /**
   * Returns a percentage such as "50%", with the space Spanish and French put before the sign.
   */
  public static String percent(String number) {
    refresh();
    return number(number) + (code.equals("fr") || code.equals("es") ? HARD_SPACE + "%" : "%");
  }

  /**
   * Whether typed text finds something called {@code english}, either in English or in the language of the game.
   */
  public static boolean finds(String english, String typed) {
    if (english == null) return false;
    String query = fold(typed);
    if (fold(english).contains(query)) return true;
    String word = t(english);
    return word != english && fold(word).contains(query);
  }

  /**
   * Returns text in lower case, without accents and with one width of letters and one kind of kana.
   *
   * <p>This way, "reglages" finds "Réglages".
   */
  public static String fold(String text) {
    String known = folded.get(text);
    if (known != null) return known;
    boolean plain = true;
    for (int i = 0; i < text.length() && plain; i++) plain = text.charAt(i) < 128;
    String out;
    if (plain) {
      out = text.toLowerCase(Locale.ROOT);
    } else {
      String apart = Normalizer.normalize(text, Normalizer.Form.NFKD).toLowerCase(Locale.ROOT);
      StringBuilder kept = new StringBuilder(apart.length());
      for (int i = 0; i < apart.length(); i++) {
        char c = apart.charAt(i);
        if (c >= '\u0300' && c <= '\u036f') continue;
        // Korean letters stay separate, so a syllable that is only half typed is found too
        kept.append(c == '\u0142' ? 'l' : c >= '\u3041' && c <= '\u3096' ? (char) (c + 0x60) : c);
      }
      out = kept.toString();
    }
    if (folded.size() > 4096) folded.clear();
    folded.put(text, out);
    return out;
  }

  /**
   * Sorts by the shown words in the order of the language's alphabet.
   */
  public static Comparator<String> order() {
    refresh();
    if (code.equals("en")) return String.CASE_INSENSITIVE_ORDER;
    Collator collator = Collator.getInstance(code.equals("zh") ? Locale.SIMPLIFIED_CHINESE : new Locale(code));
    return (a, b) -> collator.compare(t(a), t(b));
  }

  /**
   * Measures how wide a text is.
   */
  public interface Measure {
    float of(String text);
  }

  private static final String NOT_FIRST = "。、，．・：；？！）」』】》〉”’…ー～ぁぃぅぇぉっゃゅょァィゥェォッャュョ,.:;?!)%";
  private static final String NOT_LAST = "（「『【《〈“‘(";

  /**
   * Break text into lines at spaces, and between Chinese or Japanese characters where the language allows it.
   */
  public static List<String> wrap(String text, float room, Measure measure) {
    List<String> out = new ArrayList<>();
    for (String part : text.split("\n", -1)) {
      String line = "";
      int at = 0;
      while (at < part.length()) {
        int end = next(part, at);
        String piece = part.substring(at, end);
        if (!line.isEmpty() && measure.of(line + trimEnd(piece)) > room) {
          out.add(trimEnd(line));
          line = piece;
        } else {
          line += piece;
        }
        at = end;
      }
      out.add(trimEnd(line));
    }
    return out;
  }

  private static int next(String text, int from) {
    for (int i = from + 1; i < text.length(); i++) {
      char before = text.charAt(i - 1), after = text.charAt(i);
      if (before == ' ' && after != ' ') return i;
      if ((ideograph(before) || ideograph(after)) && after != ' ' && after != HARD_SPACE && before != HARD_SPACE
          && NOT_FIRST.indexOf(after) < 0 && NOT_LAST.indexOf(before) < 0) return i;
    }
    return text.length();
  }

  /**
   * Whether a character stands alone.
   *
   * <p>Korean ones do not, as there are spaces between the words.
   */
  private static boolean ideograph(char c) {
    return c >= '\u3000' && c <= '\u9fff' && !(c >= '\u3130' && c <= '\u318f') || c >= '\uff00' && c <= '\uffef';
  }

  private static String trimEnd(String line) {
    int end = line.length();
    while (end > 0 && line.charAt(end - 1) == ' ') end--;
    return line.substring(0, end);
  }
}
