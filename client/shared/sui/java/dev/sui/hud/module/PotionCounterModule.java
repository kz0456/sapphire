package dev.sui.hud.module;

import dev.sapphire.text.T;
import dev.sui.hud.Anchor;
import dev.sui.hud.Setting;
import java.util.List;
import net.minecraft.init.Items;
import net.minecraft.item.ItemPotion;
import net.minecraft.item.ItemStack;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;

/**
 * Shows how many splash healing potions are in the inventory as "12 pots", or bowls of mushroom stew as "3 soups".
 *
 * <p>The count is updated on the tick and never while drawing. Speed and fire resistance potions can be added to the line,
 * and the text can turn red below a chosen count.
 */
public final class PotionCounterModule extends LabelModule {
  private static final String POTIONS = "Potions", SOUP = "Soup";
  private final Setting.Choice counted = grouped("Display", add(Setting.tip(new Setting.Choice("Count", POTIONS, POTIONS, SOUP), "Healing potions or bowls of mushroom stew")));
  private final Setting.Toggle splashOnly = grouped("Display", add(new Setting.Toggle("Splash potions only", true, "Leave drinkable healing potions out of the count")));
  private final Setting.Toggle numbersOnly = grouped("Display", add(new Setting.Toggle("Numbers only", false, "Show just the count (12) instead of \"12 pots\"")));
  private final Setting.Slider warnBelow = grouped("Warning", add(new Setting.Slider("Warn below", 0, 0, 36, 1, "Turn the text red when you hold fewer than this (0: never)")));
  private final Setting.Color warnColor = grouped("Warning", adv(new Setting.Color("Warning color", 0xFFFF5555, "Colour of the text when the count is low")));
  private final Setting.Toggle showSpeed = grouped("Also count", add(new Setting.Toggle("Count speed potions", false, "Add your speed potions to the line")));
  private final Setting.Toggle showFireRes = grouped("Also count", add(new Setting.Toggle("Count fire resistance potions", false, "Add your fire resistance potions to the line")));

  private int main = -1, speed = -1, fireRes = -1;

  /**
   * The settings the text was created with.
   */
  private String builtMode;
  private boolean builtNumbers, builtSpeed, builtFire;
  private int builtLanguage = -1;

  public PotionCounterModule() { super("Potion counter", false, Anchor.CENTER_LEFT, 5, 0, "0 pots"); }

  /**
   * Builds the list without waiting for the next tick, as the replay may be paused.
   */
  @Override protected void replayJumped() { tick(); }

  @Override public void tick() {
    String mode = counted.get();
    boolean soup = SOUP.equals(mode), splash = splashOnly.get();
    int m = 0, s = 0, f = 0;
    if (mc.thePlayer != null) {
      for (ItemStack stack : mc.thePlayer.inventory.mainInventory) {
        if (stack == null) continue;
        if (stack.getItem() == Items.mushroom_stew) {
          if (soup) m += stack.stackSize;
          continue;
        }
        if (!(stack.getItem() instanceof ItemPotion)) continue;
        List<PotionEffect> effects = ((ItemPotion) stack.getItem()).getEffects(stack);
        if (effects == null) continue;
        boolean thrown = ItemPotion.isSplash(stack.getMetadata());
        for (PotionEffect effect : effects) {
          int id = effect.getPotionID();
          if (id == Potion.heal.id) {
            if (!soup && (thrown || !splash)) m += stack.stackSize;
          } else if (id == Potion.moveSpeed.id) s += stack.stackSize;
          else if (id == Potion.fireResistance.id) f += stack.stackSize;
        }
      }
    }
    boolean numbers = numbersOnly.get(), withSpeed = showSpeed.get(), withFire = showFireRes.get();
    if (m == main && s == speed && f == fireRes && mode == builtMode && numbers == builtNumbers && withSpeed == builtSpeed && withFire == builtFire && T.generation() == builtLanguage) return;
    main = m;
    speed = s;
    fireRes = f;
    builtMode = mode;
    builtNumbers = numbers;
    builtSpeed = withSpeed;
    builtFire = withFire;
    builtLanguage = T.generation();
    StringBuilder text = new StringBuilder().append(numbers ? "" + m : T.n(m, soup ? "%d soup / %d soups" : "%d pot / %d pots"));
    if (withSpeed) text.append("  ").append(numbers ? "" + s : T.f("%d speed", s));
    if (withFire) text.append("  ").append(numbers ? "" + f : T.f("%d fire res", f));
    String shown = text.toString();
    // the HUD editor shows the same text, so the box is as wide there as on the HUD
    sample(shown);
    label(shown);
  }

  @Override protected int labelColor() {
    return main >= 0 && main < warnBelow.get() ? warnColor.get() : textColor.get();
  }
}
