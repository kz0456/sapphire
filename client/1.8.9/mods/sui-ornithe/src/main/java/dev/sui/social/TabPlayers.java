package dev.sui.social;

import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetworkPlayerInfo;

final class TabPlayers {
  static void collect(Minecraft mc, Set<Object> visible) {
    if (mc.getNetHandler() == null) return;
    for (NetworkPlayerInfo row : mc.getNetHandler().getPlayerInfoMap()) {
      if (row.getGameProfile() != null && row.getGameProfile().getId() != null)
        visible.add(row.getGameProfile().getId());
    }
  }
}
