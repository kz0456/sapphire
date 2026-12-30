package dev.sui.hud.module;

import net.minecraft.entity.Entity;

public final class DirectionModule extends CompassStrip {
  @Override protected boolean everyFrame() { return true; }
  @Override protected boolean playerListOpen() { return mc.gameSettings.keyBindPlayerList.getIsKeyPressed(); }
  @Override protected Entity camera() { return mc.renderViewEntity; }
}
