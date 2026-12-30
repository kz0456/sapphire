package dev.replay.v;

import dev.replay.adapter.ScreenState;
import dev.replay.mixin.play.BookAccessor;
import dev.replay.mixin.play.ChatAccessor;
import dev.replay.mixin.play.ContainerAccessor;
import dev.replay.mixin.play.CreativeAccessor;
import dev.replay.mixin.play.CreativeListAccessor;
import dev.replay.mixin.play.SignAccessor;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.gui.GuiDownloadTerrain;
import net.minecraft.client.gui.GuiGameOver;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiScreenBook;
import net.minecraft.client.gui.GuiScreenDemo;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.gui.GuiWinGame;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.gui.inventory.GuiContainerCreative;
import net.minecraft.client.gui.inventory.GuiEditSign;
import net.minecraft.client.gui.inventory.GuiInventory;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.init.Items;
import net.minecraft.inventory.ContainerPlayer;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;
import net.minecraft.tileentity.TileEntitySign;
import net.minecraft.util.BlockPos;
import net.minecraft.util.ChatComponentText;

/**
 * The screens of the recorded player.
 *
 * <p>Only valid during ReplayState.scene, when mc.currentScreen is the replayed one.
 */
public final class ReplayScreens {
  private static final Minecraft mc = Minecraft.getMinecraft();

  private ReplayScreens() {}

  /**
   * Performs Minecraft.displayGuiScreen for the scene, without touching the window, mouse and sounds of the viewer.
   */
  public static void show(GuiScreen next) {
    GuiScreen old = mc.currentScreen;
    if (old != null) old.onGuiClosed();
    // a recording has no loading screen, and the others would never end
    if (next instanceof GuiDownloadTerrain || next instanceof GuiWinGame || next instanceof GuiScreenDemo) next = null;
    if (next == null && mc.thePlayer != null && mc.thePlayer.getHealth() <= 0) next = new GuiGameOver();
    mc.currentScreen = next;
    if (next == null) return;
    ScaledResolution size = new ScaledResolution(mc);
    next.setWorldAndResolution(mc, size.getScaledWidth(), size.getScaledHeight());
  }

  static void close() {
    if (mc.thePlayer != null) mc.thePlayer.openContainer = mc.thePlayer.inventoryContainer;
    if (mc.currentScreen != null) show(null);
  }

  static void open(int kind, ScreenState state) {
    GuiScreen now = mc.currentScreen;
    if (!matches(kind, now)) {
      GuiScreen next = create(kind);
      if (next == null) close();
      else show(next);
    }
    apply(state);
  }

  private static boolean matches(int kind, GuiScreen now) {
    switch (kind) {
      case ScreenState.INVENTORY: return now instanceof GuiInventory;
      case ScreenState.CREATIVE: return now instanceof GuiContainerCreative;
      case ScreenState.CHAT: return now instanceof GuiChat;
      case ScreenState.PAUSE: return now instanceof GuiIngameMenu;
      case ScreenState.DEATH: return now instanceof GuiGameOver;
      case ScreenState.BOOK: return now instanceof GuiScreenBook;
      case ScreenState.SIGN: return now instanceof GuiEditSign;
      // opened by its packet
      case ScreenState.CONTAINER: return now instanceof GuiContainer
          && !(((GuiContainer) now).inventorySlots instanceof ContainerPlayer) && !(now instanceof GuiContainerCreative);
      default: return now == null;
    }
  }

  /**
   * Creates a screen, or returns null when it cannot be shown.
   */
  private static GuiScreen create(int kind) {
    switch (kind) {
      case ScreenState.INVENTORY: return new GuiInventory(mc.thePlayer);
      case ScreenState.CREATIVE: return new GuiContainerCreative(mc.thePlayer);
      case ScreenState.CHAT: return new GuiChat();
      case ScreenState.PAUSE: return new GuiIngameMenu();
      case ScreenState.DEATH: return new GuiGameOver();
      case ScreenState.BOOK:
        ItemStack book = mc.thePlayer.getHeldItem();
        if (book == null || book.getItem() != Items.writable_book && book.getItem() != Items.written_book) return null;
        return new GuiScreenBook(mc.thePlayer, book, book.getItem() == Items.writable_book);
      case ScreenState.SIGN:
        TileEntitySign sign = new TileEntitySign();
        sign.setPos(BlockPos.ORIGIN);
        sign.setWorldObj(mc.theWorld);
        return new GuiEditSign(sign);
      default: return null;
    }
  }

  static void apply(ScreenState s) {
    mc.gameSettings.showDebugInfo = s.debug;
    mc.gameSettings.hideGUI = s.hudHidden;
    KeyBinding.setKeyBindState(mc.gameSettings.keyBindPlayerList.getKeyCode(), s.tabList);
    ChatAccessor chat = (ChatAccessor) mc.ingameGUI.getChatGUI();
    chat.play$scrollPos(Math.max(0, Math.min(chat.play$drawnChatLines().size(), s.chatScroll)));
    GuiScreen now = mc.currentScreen;
    if (now == null || !matches(s.kind, now)) return;
    if (now instanceof GuiScreenBook) book((BookAccessor) now, s);
    else if (now instanceof GuiEditSign) sign((SignAccessor) now, s);
    else fields(now, s);
    if (now instanceof GuiContainerCreative) creative((GuiContainerCreative) now, s);
    if (now instanceof GuiContainer) drag((GuiContainer) now, s);
  }

  /**
   * Returns every text field, class by class from the screen's own up, in declared order.
   */
  public static List<GuiTextField> textFields(GuiScreen screen) {
    List<GuiTextField> found = new ArrayList<>();
    for (Class<?> type = screen.getClass(); type != null && type != GuiScreen.class; type = type.getSuperclass()) {
      for (Field field : type.getDeclaredFields()) {
        if (!GuiTextField.class.isAssignableFrom(field.getType())) continue;
        try {
          field.setAccessible(true);
          GuiTextField value = (GuiTextField) field.get(screen);
          if (value != null) found.add(value);
        } catch (IllegalAccessException | RuntimeException e) {
          // the screen draws without the text
        }
      }
    }
    return found;
  }

  private static void fields(GuiScreen screen, ScreenState s) {
    if (s.texts.length == 0) return;
    List<GuiTextField> fields = textFields(screen);
    for (int i = 0; i < fields.size() && i < s.texts.length; i++) {
      GuiTextField field = fields.get(i);
      if (!field.getText().equals(s.texts[i])) {
        field.setText(s.texts[i]);
        if (screen instanceof GuiContainerCreative) ((CreativeAccessor) screen).play$search();
      }
      if (i < s.scrolls.length) field.setCursorPosition(s.scrolls[i]);
    }
  }

  private static void creative(GuiContainerCreative screen, ScreenState s) {
    if (s.creativeTab < 0 || s.creativeTab >= CreativeTabs.creativeTabArray.length) return;
    CreativeAccessor tabs = (CreativeAccessor) screen;
    if (screen.getSelectedTabIndex() != s.creativeTab) {
      tabs.play$tab(CreativeTabs.creativeTabArray[s.creativeTab]);
      fields(screen, s);
    }
    tabs.play$currentScroll(s.creativeScroll);
    ((CreativeListAccessor) screen.inventorySlots).play$scrollTo(s.creativeScroll);
  }

  private static void drag(GuiContainer screen, ScreenState s) {
    ContainerAccessor drag = (ContainerAccessor) screen;
    Set<Slot> slots = drag.play$dragSplittingSlots();
    if (slots.isEmpty() && s.dragSlots.length == 0) return;
    slots.clear();
    for (int slot : s.dragSlots)
      if (slot >= 0 && slot < screen.inventorySlots.inventorySlots.size()) slots.add(screen.inventorySlots.getSlot(slot));
    drag.play$dragSplitting(!slots.isEmpty());
    drag.play$dragSplittingLimit(s.dragMode);
    drag.play$updateDrag();
  }

  private static void sign(SignAccessor screen, ScreenState s) {
    for (int i = 0; i < 4 && i < s.texts.length; i++) screen.play$tileSign().signText[i] = new ChatComponentText(s.texts[i]);
    if (s.scrolls.length > 0) screen.play$editLine(s.scrolls[0] & 3);
  }

  private static void book(BookAccessor screen, ScreenState s) {
    if (s.texts.length > 1) {
      NBTTagList pages = new NBTTagList();
      for (int i = 1; i < s.texts.length; i++) pages.appendTag(new NBTTagString(s.texts[i]));
      screen.play$bookPages(pages);
      screen.play$bookTotalPages(pages.tagCount());
    }
    if (s.texts.length > 0) screen.play$bookTitle(s.texts[0]);
    if (s.scrolls.length > 0 && s.texts.length > 1) screen.play$currPage(Math.max(0, Math.min(s.texts.length - 2, s.scrolls[0])));
    screen.play$bookGettingSigned(s.scrolls.length > 1 && s.scrolls[1] != 0);
    screen.play$updateButtons();
  }
}
