package dev.sui.social;

import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiPlayerInfo;

final class TabPlayers {
  static void collect(Minecraft mc, Set<Object> visible) {
    if (mc.thePlayer == null || mc.thePlayer.sendQueue == null) return;
    for (Object row : mc.thePlayer.sendQueue.playerInfoList) {
      if (!(row instanceof GuiPlayerInfo)) continue;
      String name = ((GuiPlayerInfo) row).name;
      if (name != null && !name.equals("?") && name.equals(SafeText.playerName(name))) visible.add(name);
    }
  }
}
