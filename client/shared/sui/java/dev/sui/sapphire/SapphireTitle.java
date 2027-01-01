package dev.sui.sapphire;

import dev.sui.gui.Emblem;
import dev.sapphire.text.T;
import dev.sui.gui.Glyphs;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.input.Keyboard;

/**
 * The title screen, with every button where the game has it.
 *
 * <p>Mods and the Wardrobe replace Realms, the current account is shown at the top and Sapphire's logo is where the game's
 * would be. The gem of the splash screen settles there when the game opens. The game screen that hosts this draws the
 * panorama and passes the input. The buttons and the account list are laid out in GUI units, and the sign-in panel in
 * menu units, which are {@link #scale} GUI units.
 */
public final class SapphireTitle {
  public static final int OPTIONS = 0, SINGLEPLAYER = 1, MULTIPLAYER = 2, QUIT = 4, LANGUAGE = 5, MODS = 8, WARDROBE = 9,
      SEND_LOGS = 10, ACCOUNTS = 11;

  /**
   * The picture button to the right of Quit.
   *
   * <p>It picks a background from the PC or adjusts the one picked before, and a right click steps through the included ones.
   */
  private static final int BACKGROUND = 6;

  /**
   * The buttons of the sign-in panel.
   *
   * <p>These are only used for hovering, and the game screen never sees them.
   */
  private static final int LINK_OPEN = 12, LINK_CANCEL = 13;
  private static final float MIN_LAYOUT_HEIGHT = 222;
  private static final ResourceLocation LANGUAGE_ICON = new ResourceLocation("sapphire", "ui/icons/language.png");
  private static final ResourceLocation BACKGROUND_ICON = new ResourceLocation("sapphire", "ui/icons/background.png");
  private static final ResourceLocation LOGO = new ResourceLocation("sapphire", "ui/logo.png");

  /**
   * The blurred shadow of the logo, on a canvas one and a half times as wide.
   */
  private static final ResourceLocation SHADOW = new ResourceLocation("sapphire", "ui/logo-shadow.png");

  /**
   * The order of the buttons for the keyboard, ending with the account.
   */
  private static final int[] ORDER = {SINGLEPLAYER, MULTIPLAYER, MODS, WARDROBE, LANGUAGE, OPTIONS, QUIT, BACKGROUND, ACCOUNTS};
  private static final int ACCOUNT_ROWS = 6;

  /**
   * The rows of the account list that add an account. These are set slightly apart.
   */
  private static final String ADD_LINK = "Add account (link)";
  private static final float ROW = 16, ROW_GAP = 1, PADDING = 3, APART = 3, FACE = 12, STATUS = 7.5F;

  /**
   * The size of the logo, how far its middle is above the first button, and the sizes of the text, all in GUI units.
   */
  private static final float GEM = 56, LOGO_LIFT = 45, LABEL = 9.5F, FOOT = 8;
  private static final String COPYRIGHT = "Copyright Mojang AB. Do not distribute!";
  private static long firstTitleFrame;

  public interface Actions {
    void run(int id);
  }

  public static final class Button {
    public final int id;
    public final String label;
    public final float x, y, w, h;

    Button(int id, float x, float y, float w, float h, String label) {
      this.id = id;
      this.x = Math.round(x);
      this.y = Math.round(y);
      this.w = w;
      this.h = h;
      this.label = label;
    }

    boolean contains(float px, float py) {
      return px >= x && py >= y && px < x + w && py < y + h;
    }
  }

  private final List<Button> buttons = new ArrayList<>();
  private final Motion[] hover = new Motion[16];
  private final Actions actions;
  private long opened;
  private final Motion reveal = new Motion(0), linkReveal = new Motion(0), noteReveal = new Motion(0);

  /**
   * The line over Options, which is kept while it fades out.
   */
  private String note = "";

  /**
   * The code that is shown, which is kept while the panel fades out after the sign-in ends.
   */
  private AccountBridge.Link shownLink;
  private long copiedAt;
  private boolean accountsOpen, keyboardList;

  /**
   * Whether hovering opened the list, which then closes shortly after the pointer leaves, and whether the pointer is on
   * the button.
   */
  private boolean hoverList, overAccount = true;
  private long lastOver;
  private int accountFirst, accountFocus, accountPressed = -1;
  private Button accountButton;
  private float listRight, listBase, listWidth, listTop, pointerX, pointerY;
  private AccountBridge.Account current;
  private List<AccountBridge.Account> accounts = Collections.emptyList();
  private int focus = -1, pressed = -1, mouseButton = -1;
  private int width, height;
  private float scale = 1, menuWidth, menuHeight, pixels = 2;

  public SapphireTitle(Actions actions) {
    this.actions = actions;
    for (int i = 0; i < hover.length; i++) hover[i] = Motion.light();
  }

  /**
   * Lay out the menu for a screen of {@code width} x {@code height} GUI units.
   */
  public void init(int width, int height) {
    Minecraft mc = Minecraft.getMinecraft();
    // this fades in from black once, and is simply there when returning from another screen
    if (opened == 0) opened = System.nanoTime();
    focus = pressed = mouseButton = -1;
    accountsOpen = keyboardList = false;
    accountPressed = -1;
    reveal.reset(0);
    linkReveal.reset(AccountBridge.link() != null ? 1 : 0);
    for (Motion state : hover) state.reset(0);
    this.width = width;
    this.height = height;
    int factor = Gfx.guiScale();
    float cap = Math.max(2F, mc.displayHeight / 540F);
    scale = Math.min(Math.min(width / 216F, height / MIN_LAYOUT_HEIGHT), cap / factor);
    menuWidth = width / scale;
    menuHeight = height / scale;
    pixels = scale * factor;
    accountButton = null;
    placeAccount(mc.getSession().getUsername());
    listBase = listTop = accountButton.y + accountButton.h + 3;
    syncAccounts();
    if (AccountBridge.busy()) openAccounts(false);
    float left = width / 2F - 100, top = height / 4 + 48;
    buttons.clear();
    buttons.add(new Button(SINGLEPLAYER, left, top, 200, 20, I18n.format("menu.singleplayer")));
    buttons.add(new Button(MULTIPLAYER, left, top + 24, 200, 20, I18n.format("menu.multiplayer")));
    buttons.add(new Button(MODS, left, top + 48, 98, 20, "Mods"));
    buttons.add(new Button(WARDROBE, left + 102, top + 48, 98, 20, "Wardrobe"));
    buttons.add(new Button(OPTIONS, left, top + 84, 98, 20, I18n.format("menu.options")));
    buttons.add(new Button(QUIT, left + 102, top + 84, 98, 20, I18n.format("menu.quit")));
    buttons.add(new Button(LANGUAGE, left - 24, top + 84, 20, 20, ""));
    buttons.add(new Button(BACKGROUND, left + 204, top + 84, 20, 20, ""));
    buttons.add(new Button(SEND_LOGS, 2, height - 25, Type.width("Send logs", FOOT) + 6, 11, "Send logs"));
  }

  /**
   * Place the current account at the top, with its face and name in a box just wide enough for them.
   */
  private void placeAccount(String name) {
    name = name == null ? "" : name;
    if (accountButton != null && name.equals(accountButton.label)) return;
    accountButton = new Button(ACCOUNTS, 5, 5, snap(Type.width(T.raw(name), LABEL)) + 27, 20, name);
  }

  public List<Button> buttons() {
    return buttons;
  }

  public void draw(int mouseX, int mouseY, String username) {
    if (accounts != AccountBridge.accounts()) syncAccounts();
    long now = System.nanoTime();
    boolean linking = AccountBridge.link() != null;
    if (keyboardList && (pointerX != mouseX || pointerY != mouseY)) keyboardList = false;
    pointerX = mouseX;
    pointerY = mouseY;
    hoverAccounts(linking, now);
    // the buttons do not react under the code panel or the open account list
    boolean covered = linking || accountsOpen && overList(pointerX, pointerY);
    int mx = covered ? -1000 : mouseX, my = covered ? -1000 : mouseY;
    backdrop(now);
    dev.sui.gui.SapphireCosmetics.prepare();

    float unit = 1F / Gfx.guiScale();
    boolean resting = false;
    if (firstTitleFrame != 0 && now - firstTitleFrame >= 750000000L) {
      float dots = Gfx.guiScale();
      resting = Emblem.at("title", Emblem.Kind.LOGO, (logoLeft() + GEM / 2) * dots, logoY() * dots, GEM * dots, true);
    }
    float away = (float) Emblem.away(30, .6) * .13F;
    for (Button button : buttons) {
      if (button.id == SEND_LOGS) continue;
      // the buttons spring out of the logo when it comes back
      boolean apart = away != 0;
      if (apart) {
        Gfx.push();
        Gfx.translate((width / 2F - button.x - button.w / 2) * away, (logoY() - button.y - button.h / 2) * away);
      }
      float inset = plate(button, mx, my, now);
      if (button.id == LANGUAGE || button.id == BACKGROUND)
        Images.draw(button.id == LANGUAGE ? LANGUAGE_ICON : BACKGROUND_ICON, button.x + 4 + inset, button.y + 4 + inset, 12, 1 / unit, -1);
      else Type.label(button.label, button.x + button.w / 2, button.y + button.h / 2 + inset, LABEL, -1);
      if (apart) Gfx.pop();
    }
    drawNote(mx, my, now);
    placeAccount(username);
    plate(accountButton, mx, my, now);
    face(current, accountButton.x + 5, accountButton.y + 4, 12, 1, Gfx.guiScale());
    Type.left(T.raw(accountButton.label), accountButton.x + 20, accountButton.y + accountButton.h / 2, LABEL, -1);

    boolean over = buttons.get(buttons.size() - 1).contains(mx, my);
    Type.shadow("Send logs", 5, height - 23, FOOT, over ? 0xFFFFFFFF : 0xB0FFFFFF);
    Type.shadow("Sapphire " + Gfx.VERSION, 5, height - 12, FOOT, 0xB0FFFFFF);
    Type.shadow(COPYRIGHT, width - 5 - Type.width(COPYRIGHT, FOOT), height - 12, FOOT, 0xB0FFFFFF);

    boolean intro = firstTitleFrame == 0 || now - firstTitleFrame < 750000000L;
    if (resting) Emblem.beneath();
    if (intro || resting) logoShadow(Theme.ease((now - firstTitleFrame) / 750000000F));
    // during the intro, the cover of the splash screen fades while its logo settles in its place
    Gfx.push();
    Gfx.scale(scale);
    float title = placeLogo(now, intro || resting);
    Gfx.pop();
    float progress = title * (float) reveal.update(accountsOpen ? 1 : 0, .18, now);
    listTop = listBase - (1 - progress) * 3;
    if (progress > .01F) drawAccounts(progress);
    if (linking) shownLink = AccountBridge.link();
    float shown = title * (float) linkReveal.update(linking ? 1 : 0, .2, now);
    if (shown > .01F && shownLink != null) drawLink(shownLink, shown, mouseX / scale, mouseY / scale, now);
    else if (!linking) shownLink = null;
  }

  /**
   * Draw the line over Options, which says what the picture button does while it is hovered and how its work
   * progresses.
   */
  private void drawNote(int mx, int my, long now) {
    String text = dev.sui.gui.CustomBackground.status();
    boolean over = focused() == BACKGROUND;
    for (Button b : buttons) over |= b.id == BACKGROUND && b.contains(mx, my);
    if (text == null && over) text = dev.sui.gui.BackgroundScreen.adjustable() ? "Edit background" : "Choose a background";
    if (text != null) note = text;
    float shown = (float) noteReveal.update(text == null ? 0 : 1, .15, now);
    if (shown < .02F || note.isEmpty()) return;
    float y = height / 4 + 48 + 76;
    int alpha = Math.round(255 * shown) << 24;
    if (alpha >>> 24 < 8) return;
    Type.label(note, width / 2F + .5F, y + .5F, FOOT, Math.round(160 * shown) << 24);
    Type.label(note, width / 2F, y, FOOT, alpha | 0xFFFFFF);
  }

  /**
   * Draw the plate of a button, which lights up when hovered or selected with the keyboard.
   *
   * @return How far the press moves its label.
   */
  private float plate(Button b, int mx, int my, long now) {
    boolean inside = b.contains(mx, my), open = b.id == ACCOUNTS && accountsOpen;
    float hot = (float) hover[b.id].light(inside || open || focused() == b.id, now);
    float inset = pressed == b.id && inside ? .5F : 0;
    Soft.button(b.x + inset, b.y + inset, b.w - 2 * inset, b.h - 2 * inset, hot, false, focused() == b.id, true);
    return inset;
  }

  private static float snap(float value) {
    return (float) Math.round(value * Gfx.guiScale()) / Gfx.guiScale();
  }

  /**
   * Draw a soft shadow under the logo, which makes it stand out from a bright sky.
   */
  private void logoShadow(float strength) {
    if (firstTitleFrame == 0 || strength <= 0) return;
    float size = GEM * 1.5F;
    // the game discards anything fainter than a tenth, which is most of a soft shadow
    org.lwjgl.opengl.GL11.glAlphaFunc(516, 0);
    Images.draw(SHADOW, logoLeft() - GEM / 4, logoY() - size / 2, size, Gfx.guiScale(), tint(0xFFFFFF, strength));
    org.lwjgl.opengl.GL11.glAlphaFunc(516, .1F);
  }

  private float logoLeft() {
    return snap((width - GEM) / 2);
  }

  /**
   * Returns the vertical middle of the logo.
   */
  private float logoY() {
    return height / 4 + 48 - LOGO_LIFT;
  }

  private float linkWidth() { return Math.min(286, menuWidth - 16); }
  private boolean linkQr() { return linkWidth() >= 250; }
  private float linkLeft() { return (menuWidth - linkWidth()) / 2; }
  private float linkTop() { return (menuHeight - 136) / 2; }
  private float linkColumn() { return linkWidth() - 28 - (linkQr() ? 96 + 16 : 0); }

  /**
   * Returns a button of the sign-in panel.
   *
   * <p>Both together are as wide as the code above them, up to 152.
   */
  private Button linkButton(int id) {
    float x0 = linkLeft() + 14, top = linkTop() + 136 - 14 - 20;
    return id == LINK_OPEN ? new Button(LINK_OPEN, x0, top, 92, 20, "") : new Button(LINK_CANCEL, x0 + 98, top, Math.min(54, linkColumn() - 98), 20, "");
  }

  private void drawLink(AccountBridge.Link link, float progress, float x, float y, long now) {
    float w = linkWidth(), h = 136, left = linkLeft(), top = linkTop() + (1 - progress) * 6, px = 1 / pixels;
    boolean qr = linkQr();
    float qrSize = 96, column = linkColumn(), x0 = left + 14;
    long millis = link.left();
    float share = link.total <= 0 ? 0 : (float) millis / link.total;
    Button open = linkButton(LINK_OPEN), cancel = linkButton(LINK_CANCEL);
    float shift = top - linkTop();
    Gfx.push();
    Gfx.scale(scale);
    Soft.rect(0, 0, menuWidth, menuHeight, tint(0x05070B, .6F * progress));
    Soft.shape(left, top + 6, w, h, 9, 0, 16, 0, .5F * progress);
    Soft.rounded(left, top, w, h, 9, tint(0x11151C, .99F * progress), px);
    Soft.outline(left, top, w, h, 9, px, tint(0x3D4553, progress));
    Soft.rounded(x0, top + 44, column, 30, 6, tint(0x0A0E15, progress), px);
    Soft.outline(x0, top + 44, column, 30, 6, px, tint(0x2C3442, progress));
    Soft.rounded(x0, top + 92, column, 2.5F, 1.25F, tint(0x262C38, progress), px);
    if (share > 0) Soft.rounded(x0, top + 92, Math.max(2.5F, column * share), 2.5F, 1.25F, tint(Theme.ACCENT, progress), px);
    float hotOpen = (float) hover[LINK_OPEN].light(open.contains(x, y - shift) && millis > 0, now);
    float hotCancel = (float) hover[LINK_CANCEL].light(cancel.contains(x, y - shift), now);
    Soft.button(open.x, open.y + shift, open.w, open.h, hotOpen, true, false, millis > 0);
    if (millis > 0) Soft.shape(open.x, open.y + shift, open.w, open.h, 5, -.4F, .65F, Theme.ACCENT, (.5F + .25F * hotOpen) * progress);
    Soft.button(cancel.x, cancel.y + shift, cancel.w, cancel.h, hotCancel, false, false, true);
    // the QR code on white, with a quiet zone of two modules
    if (qr) {
      float qx = left + w - 14 - qrSize, qy = top + 16;
      Soft.rounded(qx, qy, qrSize, qrSize, 6, tint(0xFFFFFF, progress), px);
      // the four modules of white margin the QR standard asks for, which phone cameras need to find the code on the
      // dark panel
      int n = link.qr.length;
      float module = qrSize / (n + 8), quiet = 4 * module;
      for (int row = 0; row < n; row++)
        for (int col = 0; col < n; ) {
          if (!link.qr[row][col]) {
            col++;
            continue;
          }
          int run = col;
          while (run < n && link.qr[row][run]) run++;
          Soft.rect(qx + quiet + col * module, qy + quiet + row * module, (run - col) * module, module, tint(0x000000, progress));
          col = run;
        }
    }
    Gfx.pop();

    int text = tint(Theme.TEXT, progress), muted = tint(Theme.MUTED, progress);
    fitted("§lSign in with Microsoft", x0, top + 16, 9.5F, column, text);
    fitted(T.f("Go to %s and enter:", link.page), x0, top + 33, 7.5F, column, muted);
    float codeSize = Math.min(15 * scale, 15 * scale * (column - 12) * scale / Math.max(1, Type.width("§l" + link.code, 15 * scale)));
    Type.label("§l" + link.code, (x0 + column / 2) * scale, (top + 59) * scale, codeSize, text);
    long seconds = (millis + 999) / 1000;
    fitted(millis > 0 ? T.f("Code expires in %s", String.format("%d:%02d", seconds / 60, seconds % 60)) : "The code expired",
        x0, top + 84, 7, column, muted);
    boolean copied = copiedAt != 0 && now - copiedAt < 2_500_000_000L;
    Type.label(copied ? "Copied, opening..." : "Copy and open", (open.x + open.w / 2) * scale,
        (open.y + shift + open.h / 2) * scale, 8 * scale, tint(millis > 0 ? 0xFFFFFF : Theme.DIM, progress));
    Type.label("Cancel", (cancel.x + cancel.w / 2) * scale, (cancel.y + shift + cancel.h / 2) * scale, 8 * scale, text);
    if (qr) Type.label("Or scan with your phone", (left + w - 14 - qrSize / 2) * scale, (top + 16 + qrSize + 9) * scale,
        6.5F * scale, muted);
  }

  private void syncAccounts() {
    accounts = AccountBridge.accounts();
    current = null;
    accountFirst = 0;
    accountFocus = accountPressed = -1;
    listWidth = accountButton.w;
    for (int i = 0; i < accounts.size(); i++) {
      AccountBridge.Account account = accounts.get(i);
      listWidth = Math.max(listWidth, (float) Math.ceil(Type.width(T.raw(account.name), LABEL)) + 38);
      if (account.selected) {
        current = account;
        selectAccountRow(i);
      }
    }
    if (AccountBridge.canAdd()) listWidth = Math.max(listWidth, (float) Math.ceil(Math.max(Type.width(ADD_LINK, LABEL), Type.width("Add account", LABEL))) + 25);
    listRight = accountButton.x + listWidth;
  }

  /**
   * Returns the number of rows below the accounts.
   *
   * <p>These add an account, or cancel while something is running.
   */
  private int footerRows() { return AccountBridge.busy() ? 1 : AccountBridge.canAdd() ? 2 : 0; }
  private boolean hasFooter() { return footerRows() > 0; }
  private int shownAccounts() {
    // reserve both rows for adding and the status even if no account can be added, as a running operation must never
    // change the scroll range of a long list
    int fit = (int) ((height - listBase - 2 * PADDING - APART - 14) / rowStep()) - 2;
    return Math.min(accounts.size(), Math.max(1, Math.min(ACCOUNT_ROWS, fit)));
  }
  private float rowStep() { return ROW + ROW_GAP; }
  private float listHeight() {
    int rows = shownAccounts() + footerRows();
    return 2 * PADDING + rows * rowStep() - ROW_GAP + (hasFooter() ? APART : 0) + (AccountBridge.status() == null ? 0 : 12);
  }

  private float footerTop() { return listTop + PADDING + shownAccounts() * rowStep() + APART; }

  private int accountAt(float x, float y) {
    if (x < listRight - listWidth + PADDING || x >= listRight - PADDING || y < listTop + PADDING) return -1;
    if (y >= footerTop()) {
      int footer = (int) ((y - footerTop()) / rowStep());
      return footer < footerRows() ? accounts.size() + footer : -1;
    }
    int row = (int) ((y - listTop - PADDING) / rowStep());
    return row < shownAccounts() && !AccountBridge.busy() ? accountFirst + row : -1;
  }

  private boolean overList(float x, float y) {
    return x >= listRight - listWidth && x < listRight && y >= listTop && y < listTop + listHeight();
  }

  private int highlightedAccount() {
    return keyboardList ? accountFocus : accountAt(pointerX, pointerY);
  }

  private static int tint(int rgb, float alpha) {
    return Math.round(255 * alpha) << 24 | rgb;
  }

  /**
   * Draw the account list.
   *
   * <p>Accounts are gray and the rows that add one are blue, which tells them apart.
   */
  private void drawAccounts(float progress) {
    float left = listRight - listWidth, height = listHeight(), dots = Gfx.guiScale(), px = 1 / dots;
    float middle = left + 11, textLeft = left + 20, inner = listWidth - 2 * PADDING;
    int rows = shownAccounts(), hovered = highlightedAccount();
    Soft.shape(left, listTop + 2, listWidth, height, 5, 0, 8, 0, .4F * progress);
    Soft.rounded(left, listTop, listWidth, height, 5, tint(0x11151C, .97F * progress), px);
    Soft.outline(left, listTop, listWidth, height, 5, px, tint(0x343C4A, progress));
    for (int row = 0; row < rows; row++) {
      int i = accountFirst + row;
      AccountBridge.Account account = accounts.get(i);
      float top = listTop + PADDING + row * rowStep(), cy = top + ROW / 2;
      float light = (account.selected ? .08F : 0) + (i == hovered ? .06F : 0);
      if (light > 0) Soft.rounded(left + PADDING, top, inner, ROW, 3, tint(0xFFFFFF, light * progress), px);
      face(account, middle - FACE / 2, cy - FACE / 2, FACE, progress, dots);
      name(T.raw(account.name), textLeft, cy, LABEL, listRight - PADDING - 2 - textLeft - (account.selected ? 11 : 0),
          tint(account.selected || i == hovered ? 0xFFFFFF : 0xCDD3DE, progress));
      if (account.selected) Glyphs.draw("check", listRight - PADDING - 10, cy - 4, 8, tint(0x6FA3FF, progress), dots);
    }
    if (rows < accounts.size()) {
      float track = rows * rowStep() - ROW_GAP;
      float thumb = Math.max(4, track * rows / accounts.size());
      float top = listTop + PADDING + (track - thumb) * accountFirst / (accounts.size() - rows);
      Soft.rounded(listRight - 2.25F, top, 1.5F, thumb, .75F, tint(0x8A96AB, progress), px);
    }
    boolean busy = AccountBridge.busy();
    for (int f = 0; f < footerRows(); f++) {
      float top = footerTop() + f * rowStep(), cy = top + ROW / 2;
      boolean hot = hovered == accounts.size() + f;
      if (busy) Soft.rounded(left + PADDING, top, inner, ROW, 3, tint(0xFFFFFF, (hot ? .14F : .08F) * progress), px);
      else Soft.rounded(left + PADDING, top, inner, ROW, 3, tint(hot ? 0x26477A : 0x1C3458, progress), px);
      int color = tint(busy ? 0xFFFFFF : hot ? 0xD3E5FF : 0xA9CEFF, progress);
      Glyphs.draw(busy ? "x" : f == 0 ? "plus" : "key", middle - 4, cy - 4, 8, color, dots);
      name(busy ? "Cancel" : f == 0 ? "Add account" : ADD_LINK, textLeft, cy, LABEL, listRight - PADDING - 2 - textLeft, color);
    }
    if (AccountBridge.status() != null)
      name(AccountBridge.status(), left + 7, listTop + height - PADDING - 5, STATUS, listWidth - 14, tint(Theme.MUTED, progress));
  }

  /**
   * Draw a line of the account list, scaled down if it would not fit.
   */
  private static void name(String text, float x, float cy, float size, float space, int color) {
    size = Math.min(size, size * space / Math.max(1, Type.width(text, size)));
    Type.left(Type.cut(text, size, space + 1), x, cy, size, color);
  }

  private void fitted(String text, float x, float cy, float em, float space, int color) {
    float size = em * scale;
    float width = Type.width(text, size);
    if (width > space * scale) size *= space * scale / width;
    Type.left(Type.cut(text, size, space * scale + 1), x * scale, cy * scale, size, color);
  }

  private void closeAccounts() {
    accountsOpen = keyboardList = false;
    accountPressed = -1;
  }

  /**
   * Open the list when the pointer enters the account button, and close it shortly after it leaves both.
   */
  private void hoverAccounts(boolean linking, long now) {
    boolean over = accountButton.contains(pointerX, pointerY), entered = over && !overAccount;
    overAccount = over;
    if (linking || AccountBridge.busy()) {
      lastOver = now;
      return;
    }
    if (entered && !accountsOpen && mouseButton == -1) {
      openAccounts(false);
      hoverList = true;
    }
    // a message in the list stays until it is clicked away
    if (over || overList(pointerX, pointerY) || mouseButton != -1 || keyboardList || AccountBridge.status() != null) lastOver = now;
    else if (accountsOpen && hoverList && now - lastOver > 250000000L) closeAccounts();
  }

  private void openAccounts(boolean keyboard) {
    accountsOpen = true;
    hoverList = false;
    keyboardList = keyboard;
    if (AccountBridge.busy()) {
      accountFocus = accounts.size();
      return;
    }
    accountFirst = 0;
    accountFocus = -1;
    for (int i = 0; i < accounts.size(); i++) if (accounts.get(i).selected) {
      selectAccountRow(i);
      break;
    }
    AccountBridge.clearStatus();
  }

  private void selectAccountRow(int i) {
    accountFocus = i;
    if (i >= accounts.size()) return;
    if (i < accountFirst) accountFirst = i;
    else if (i >= accountFirst + shownAccounts()) accountFirst = i - shownAccounts() + 1;
  }

  private void switchAccount(int i) {
    if (AccountBridge.busy()) {
      if (i == accounts.size()) AccountBridge.cancel();
      return;
    }
    if (i == accounts.size() + 1) {
      AccountBridge.requestLink();
      accountFocus = accounts.size();
      return;
    }
    AccountBridge.Account account = i == accounts.size() ? null : accounts.get(i);
    if (account != null && account.selected) closeAccounts();
    else {
      AccountBridge.request(account);
      accountFocus = accounts.size();
    }
  }

  public boolean scroll(int amount) {
    if (!accountsOpen || amount == 0) return false;
    if (AccountBridge.busy()) return true;
    accountPressed = -1;
    int maximum = Math.max(0, accounts.size() - shownAccounts());
    accountFirst = Math.min(maximum, Math.max(0, accountFirst + (amount > 0 ? -1 : 1)));
    accountFocus = -1;
    return true;
  }

  /**
   * Darken the panorama, mostly at the bottom, to keep the text on it readable.
   *
   * <p>It fades in from black.
   */
  private void backdrop(long now) {
    float progress = Theme.out((now - opened) / 520000000F);
    Soft.rect(0, 0, width, height, tint(0x000000, 1 - .8F * progress));
    Soft.gradient(0, height - 40, width, 40, 0x00000000, 0x50000000);
  }

  /**
   * Draw the cover, the light and the logo of the intro.
   *
   * @param here Whether the logo is in its place, and not on its way from another screen.
   * @return The progress of the logo, from 0 to 1.
   */
  private float placeLogo(long now, boolean here) {
    Minecraft mc = Minecraft.getMinecraft();
    if (firstTitleFrame == 0) firstTitleFrame = now;
    float progress = Theme.ease((now - firstTitleFrame) / 750000000F);
    float unit = Prism.splashScale(mc.displayWidth, mc.displayHeight) * menuWidth / mc.displayWidth;
    float held = 1 - progress;
    if (held > 0) {
      Soft.rect(0, 0, menuWidth, menuHeight, Math.round(255 * held) << 24 | Theme.INK);
      Prism.draw(0, 0, menuWidth, menuHeight, held);
    }
    float size = 2 * Prism.LOGO_RADIUS * unit * held + GEM / scale * progress;
    float cx = menuWidth / 2 * held + (logoLeft() + GEM / 2) / scale * progress;
    float cy = (menuHeight / 2 - Prism.LOGO_LIFT * unit) * held + logoY() / scale * progress;
    // while the logo moves, its texture is resampled in steps of 8 device pixels, and at its final size afterwards
    float devicePx = size * pixels;
    if (held > 0) devicePx = Math.max(8, Math.round(devicePx / 8) * 8);
    if (here) Images.draw(LOGO, cx - size / 2, cy - size / 2, size, devicePx / size, -1);
    return progress;
  }

  /**
   * The faces of accounts that are not in use, as textures. They arrive as colors.
   */
  private static final java.util.Map<int[], ResourceLocation> HEADS = new java.util.IdentityHashMap<>();

  /**
   * Draw the face of an account with rounded corners and a slight shadow.
   *
   * @param dots The device pixels per unit.
   */
  private void face(AccountBridge.Account account, float x, float y, float size, float alpha, float dots) {
    // between two device pixels, the last row would show the skin below the face
    x = Math.round(x * dots) / dots;
    y = Math.round(y * dots) / dots;
    Soft.shape(x, y + .5F, size, size, size * .22F, 0, 1.5F, 0, .35F * alpha);
    Minecraft mc = Minecraft.getMinecraft();
    int color = tint(0xFFFFFF, alpha);
    if (account != null && account.head != null) {
      ResourceLocation head = HEADS.get(account.head);
      if (head == null) {
        java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(8, 8, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < 64; i++) image.setRGB(i % 8, i / 8, 0xFF000000 | account.head[i]);
        head = mc.getTextureManager().getDynamicTextureLocation("sapphire_head", new net.minecraft.client.renderer.texture.DynamicTexture(image));
        HEADS.put(account.head, head);
      }
      mc.getTextureManager().bindTexture(head);
      roundedPicture(x, y, size, 0, 0, 1, 1, color, dots);
      return;
    }
    ResourceLocation skin = account == null || account.selected ? Gfx.ownSkin() : Gfx.STEVE;
    mc.getTextureManager().bindTexture(skin);
    float top = Gfx.faceTop(skin);
    roundedPicture(x, y, size, .125F, top, .125F, top, color, dots);
    roundedPicture(x, y, size, .625F, top, .125F, top, color, dots);
  }

  /**
   * Draw a part of the bound texture on a square with rounded corners, in rows of whole device pixels.
   */
  private static void roundedPicture(float x, float y, float size, float u, float v, float uw, float vh, int color, float dots) {
    int n = Math.max(1, Math.round(size * dots));
    float radius = n * .22F;
    for (int row = 0; row < n; ) {
      float inset = inset(row, n, radius);
      int end = row + 1;
      while (end < n && inset(end, n, radius) == inset) end++;
      int whole = (int) Math.ceil(inset);
      strip(x, y, size, u, v, uw, vh, whole, n - whole, row, end, n, color);
      float edge = whole - inset;
      if (edge > 0) {
        int soft = Math.round((color >>> 24) * edge) << 24 | color & 0xFFFFFF;
        strip(x, y, size, u, v, uw, vh, whole - 1, whole, row, end, n, soft);
        strip(x, y, size, u, v, uw, vh, n - whole, n - whole + 1, row, end, n, soft);
      }
      row = end;
    }
  }

  private static float inset(int row, int n, float radius) {
    float into = radius - Math.min(row + .5F, n - row - .5F);
    return into <= 0 ? 0 : radius - (float) Math.sqrt(radius * radius - into * into);
  }

  private static void strip(float x, float y, float size, float u, float v, float uw, float vh, float left, float right, float top,
      float bottom, float n, int color) {
    Gfx.texturedQuad(x + size * left / n, y + size * top / n, size * (right - left) / n, size * (bottom - top) / n,
        u + uw * left / n, v + vh * top / n, u + uw * right / n, v + vh * bottom / n, color);
  }

  private int focused() {
    return focus < 0 ? -1 : ORDER[focus];
  }

  public void press(int mouseX, int mouseY, int button) {
    if (mouseButton != -1 && mouseButton != button) return;
    float x = mouseX / scale, y = mouseY / scale;
    focus = pressed = mouseButton = -1;
    accountPressed = -1;
    if (AccountBridge.link() != null) {
      // the code panel takes every click
      for (int id : new int[] {LINK_OPEN, LINK_CANCEL})
        if (button == 0 && linkButton(id).contains(x, y)) {
          mouseButton = button;
          pressed = id;
        }
      return;
    }
    if (button == 0 && accountButton.contains(mouseX, mouseY)) {
      mouseButton = button;
      pressed = ACCOUNTS;
      return;
    }
    if (accountsOpen && overList(mouseX, mouseY)) {
      mouseButton = button;
      keyboardList = false;
      if (button == 0) accountPressed = accountAt(mouseX, mouseY);
      return;
    }
    if (AccountBridge.busy()) return;
    closeAccounts();
    for (Button b : buttons)
      if (b.contains(mouseX, mouseY)) {
        mouseButton = button;
        pressed = b.id;
        return;
      }
  }

  public void release(int mouseX, int mouseY, int button) {
    if (mouseButton == -1 || button != mouseButton) return;
    float x = mouseX / scale, y = mouseY / scale;
    int id = pressed;
    mouseButton = pressed = -1;
    if (AccountBridge.link() != null) {
      if ((id == LINK_OPEN || id == LINK_CANCEL) && linkButton(id).contains(x, y)) linkAction(id);
      return;
    }
    if (id == ACCOUNTS && accountButton.contains(mouseX, mouseY)) {
      Gfx.click();
      if (!accountsOpen) {
        openAccounts(false);
        hoverList = true;
      }
      return;
    }
    int row = accountPressed;
    accountPressed = -1;
    if (accountsOpen && row >= 0 && row == accountAt(mouseX, mouseY)) {
      Gfx.click();
      switchAccount(row);
      return;
    }
    for (Button b : buttons)
      if (b.id == id && b.contains(mouseX, mouseY)) {
        if (id == BACKGROUND) {
          Gfx.click();
          if (button == 1) dev.sui.gui.MenuBackground.step();
          else dev.sui.gui.BackgroundScreen.open();
        } else activate(b.id);
        return;
      }
  }

  /**
   * Handle a key.
   *
   * <p>Tab and the arrows move between the visible controls, and Enter or Space presses one.
   * @return Whether the key was used.
   */
  public boolean key(int key) {
    if (AccountBridge.link() != null) {
      if (key == Keyboard.KEY_ESCAPE) linkAction(LINK_CANCEL);
      else if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) linkAction(LINK_OPEN);
      return true;
    }
    boolean arrow = key == Keyboard.KEY_UP || key == Keyboard.KEY_DOWN || key == Keyboard.KEY_HOME || key == Keyboard.KEY_END;
    if (!accountsOpen && focused() == ACCOUNTS && arrow)
      openAccounts(true);
    if (accountsOpen) {
      if (AccountBridge.busy()) {
        if (key == Keyboard.KEY_ESCAPE || (keyboardList && (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER)))
          AccountBridge.cancel();
        return true;
      }
      if (key == Keyboard.KEY_ESCAPE || key == Keyboard.KEY_TAB) {
        closeAccounts();
        return true;
      }
      if (arrow && !accounts.isEmpty()) {
        int row = highlightedAccount();
        if (row < 0) row = accountFocus;
        keyboardList = true;
        int step = key == Keyboard.KEY_UP ? -1 : 1;
        int count = accounts.size() + footerRows();
        int i = row < 0 ? accountFirst : (row + step + count) % count;
        selectAccountRow(key == Keyboard.KEY_HOME ? 0 : key == Keyboard.KEY_END ? count - 1 : i);
        return true;
      }
      if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER || key == Keyboard.KEY_SPACE) {
        int row = highlightedAccount();
        if (row >= 0) switchAccount(row);
        else keyboardList = true;
        return true;
      }
      if (key == Keyboard.KEY_LEFT || key == Keyboard.KEY_RIGHT) closeAccounts();
    }
    if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER || key == Keyboard.KEY_SPACE) {
      int id = focused();
      if (id == ACCOUNTS) {
        Gfx.click();
        openAccounts(true);
        return true;
      }
      for (Button b : buttons)
        if (b.id == id) {
          activate(id);
          return true;
        }
      return false;
    }
    boolean shift = Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT);
    int dir;
    if (key == Keyboard.KEY_TAB) dir = shift ? -1 : 1;
    else if (key == Keyboard.KEY_DOWN || key == Keyboard.KEY_RIGHT) dir = 1;
    else if (key == Keyboard.KEY_UP || key == Keyboard.KEY_LEFT) dir = -1;
    else return false;
    for (int step = 0; step < ORDER.length; step++) {
      focus = focus < 0 ? (dir > 0 ? 0 : ORDER.length - 1) : (focus + dir + ORDER.length) % ORDER.length;
      if (focused() == ACCOUNTS && (accounts.size() > 1 || hasFooter())) return true;
      for (Button b : buttons) if (b.id == focused()) return true;
    }
    return true;
  }

  private void linkAction(int id) {
    AccountBridge.Link link = AccountBridge.link();
    if (link == null) return;
    Gfx.click();
    if (id == LINK_CANCEL) AccountBridge.cancel();
    else if (link.left() > 0) {
      AccountBridge.openLink();
      copiedAt = System.nanoTime();
    }
  }

  private void activate(int id) {
    Gfx.click();
    if (id == BACKGROUND) dev.sui.gui.BackgroundScreen.open();
    else actions.run(id);
  }
}
