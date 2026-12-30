package dev.customcolors.cit;

import dev.customcolors.CustomColorsMod;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.item.ItemStack;
import net.minecraft.util.IIcon;

/**
 * The pictures of custom item rules on 1.7.10.
 *
 * <p>Items are flat here, and the ones drawn as blocks keep their look.
 */
public final class CitIcons {
    private static final int ITEM_ATLAS = 1;

    private CitIcons() {
    }

    /**
     * Returns the picture to draw instead of {@code icon}.
     *
     * @param pass The layer of items made of two pictures.
     */
    public static IIcon icon(ItemStack stack, IIcon icon, int pass) {
        try {
            CitLook look = icon == null || icon instanceof PackSprite ? null : Cit.item(stack);
            if (look == null || stack.getItemSpriteNumber() != ITEM_ATLAS) {
                return icon;
            }
            IIcon made = (IIcon) look.made.get(icon);
            if (made == null) {
                look.made.put(icon, made = make(look, stack, icon, pass));
            }
            look.drawn();
            return made;
        } catch (Throwable t) {
            CustomColorsMod.reportOnce("custom item icons", t);
            return icon;
        }
    }

    private static IIcon make(CitLook look, ItemStack stack, IIcon icon, int pass) {
        String name = icon.getIconName();
        String sprite;
        CitModel model = look.modelFor(name);
        if (model != null) {
            List<String> layers = CitModel.FLAT.equals(model.root) ? model.layers() : null;
            if (layers == null || layers.isEmpty()) {
                return icon;
            }
            sprite = layers.get(Math.min(pass, layers.size() - 1));
        } else {
            sprite = look.sprites.get(name);
            // if the rule only names one of the two pictures, the item keeps the other
            if (sprite == null && (look.sprites.isEmpty() || !stack.getItem().requiresMultipleRenderPasses())) {
                sprite = look.sprite;
            }
        }
        if (sprite == null) {
            return icon;
        }
        TextureAtlasSprite own = ((TextureMap) Minecraft.getMinecraft().getTextureManager().getTexture(TextureMap.locationItemsTexture)).getAtlasSprite(sprite);
        return look.draws(own) ? own : icon;
    }
}
