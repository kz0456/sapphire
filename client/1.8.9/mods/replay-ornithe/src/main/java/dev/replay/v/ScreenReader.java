package dev.replay.v;

import dev.replay.adapter.ScreenState;
import dev.replay.mixin.play.ChatAccessor;
import dev.replay.mixin.play.ContainerAccessor;
import dev.replay.mixin.play.SignAccessor;
import dev.replay.mixin.record.BookReader;
import dev.replay.mixin.record.ContainerReader;
import dev.replay.mixin.record.CreativeReader;
import dev.replay.mixin.record.SignReader;
import dev.replay.record.Secrets;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.gui.GuiGameOver;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiScreenBook;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.gui.inventory.GuiContainerCreative;
import net.minecraft.client.gui.inventory.GuiEditSign;
import net.minecraft.client.gui.inventory.GuiInventory;
import net.minecraft.inventory.Slot;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.IChatComponent;

/**
 * Reads which screen is open and what is in it.
 */
final class ScreenReader {
  private static final int[] NO_NUMBERS = {};
  private static final String[] NO_TEXTS = {};

  private ScreenReader() {}

  static void read(Minecraft mc, ScreenState s) {
    GuiScreen screen = mc.currentScreen;
    s.kind = kind(screen);
    s.type = screen == null ? "" : screen.getClass().getName();
    s.debug = mc.gameSettings.showDebugInfo;
    s.hudHidden = mc.gameSettings.hideGUI;
    s.tabList = mc.gameSettings.keyBindPlayerList.isKeyDown();
    s.chatScroll = ((ChatAccessor) mc.ingameGUI.getChatGUI()).play$scrollPos();
    s.creativeTab = s.dragMode = 0;
    s.creativeScroll = 0;
    s.dragSlots = NO_NUMBERS;
    s.texts = NO_TEXTS;
    s.scrolls = NO_NUMBERS;
    if (screen == null || s.kind == ScreenState.OTHER) return;
    if (s.kind == ScreenState.SIGN) sign((GuiEditSign) screen, s);
    else if (s.kind == ScreenState.BOOK) book((BookReader) screen, s);
    else fields(screen, s);
    if (screen instanceof GuiContainerCreative) {
      s.creativeTab = ((GuiContainerCreative) screen).getSelectedTabIndex();
      s.creativeScroll = ((CreativeReader) screen).record$currentScroll();
    }
    if (screen instanceof GuiContainer) drag((GuiContainer) screen, s);
  }

  private static int kind(GuiScreen screen) {
    if (screen == null) return ScreenState.NONE;
    if (screen instanceof GuiInventory) return ScreenState.INVENTORY;
    if (screen instanceof GuiContainerCreative) return ScreenState.CREATIVE;
    if (screen instanceof GuiContainer) return ((GuiContainer) screen).inventorySlots.windowId == 0 ? ScreenState.OTHER : ScreenState.CONTAINER;
    if (screen instanceof GuiChat) return ScreenState.CHAT;
    if (screen instanceof GuiIngameMenu) return ScreenState.PAUSE;
    if (screen instanceof GuiGameOver) return ScreenState.DEATH;
    if (screen instanceof GuiScreenBook) return ScreenState.BOOK;
    if (screen instanceof GuiEditSign) return ScreenState.SIGN;
    return ScreenState.OTHER;
  }

  private static void fields(GuiScreen screen, ScreenState s) {
    List<GuiTextField> fields = TextFields.of(screen);
    if (fields.isEmpty()) return;
    s.texts = new String[fields.size()];
    s.scrolls = new int[fields.size()];
    for (int i = 0; i < s.texts.length; i++) {
      s.texts[i] = Secrets.redact(fields.get(i).getText());
      s.scrolls[i] = Math.min(s.texts[i].length(), fields.get(i).getCursorPosition());
    }
  }

  private static void sign(GuiEditSign screen, ScreenState s) {
    IChatComponent[] lines = ((SignAccessor) screen).play$tileSign().signText;
    s.texts = new String[lines.length];
    for (int i = 0; i < lines.length; i++) s.texts[i] = lines[i] == null ? "" : lines[i].getUnformattedText();
    s.scrolls = new int[] {((SignReader) screen).record$editLine()};
  }

  private static void book(BookReader screen, ScreenState s) {
    NBTTagList pages = screen.record$bookPages();
    int count = pages == null ? 0 : pages.tagCount();
    s.texts = new String[count + 1];
    s.texts[0] = screen.record$bookTitle() == null ? "" : screen.record$bookTitle();
    for (int i = 0; i < count; i++) s.texts[i + 1] = pages.getStringTagAt(i);
    s.scrolls = new int[] {screen.record$currPage(), screen.record$bookGettingSigned() ? 1 : 0};
  }

  private static void drag(GuiContainer screen, ScreenState s) {
    ContainerReader drag = (ContainerReader) screen;
    if (!drag.record$dragSplitting()) return;
    s.dragMode = drag.record$dragSplittingLimit();
    s.dragSlots = new int[((ContainerAccessor) screen).play$dragSplittingSlots().size()];
    int i = 0;
    for (Slot slot : ((ContainerAccessor) screen).play$dragSplittingSlots()) s.dragSlots[i++] = slot.slotNumber;
  }
}
