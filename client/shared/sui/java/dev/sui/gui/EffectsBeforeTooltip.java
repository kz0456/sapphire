package dev.sui.gui;

/**
 * Draws the inventory's potion effect list before the item tooltip instead of after it.
 *
 * <p>Vanilla draws the list once the whole inventory, tooltip included, is done, so the boxes covered the tooltip.
 * Implemented on {@code InventoryEffectRenderer} by a mixin.
 */
public interface EffectsBeforeTooltip {
  /**
   * Invoked by {@code GuiContainer} right before it draws the tooltip.
   */
  void sui$drawEffectsBeforeTooltip();
}
