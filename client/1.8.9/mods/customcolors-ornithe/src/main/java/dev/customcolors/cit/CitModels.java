package dev.customcolors.cit;

import com.google.gson.JsonObject;
import dev.customcolors.CustomColorsMod;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockPart;
import net.minecraft.client.renderer.block.model.BlockPartFace;
import net.minecraft.client.renderer.block.model.FaceBakery;
import net.minecraft.client.renderer.block.model.ItemCameraTransforms;
import net.minecraft.client.renderer.block.model.ItemModelGenerator;
import net.minecraft.client.renderer.block.model.ModelBlock;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.resources.model.BuiltInModel;
import net.minecraft.client.resources.model.IBakedModel;
import net.minecraft.client.resources.model.ModelRotation;
import net.minecraft.client.resources.model.SimpleBakedModel;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemArmor;
import net.minecraft.item.ItemPotion;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;

/**
 * Builds the 1.8.9 item models of custom item rules, each the first time it is drawn.
 */
public final class CitModels {
    private static final FaceBakery FACES = new FaceBakery();
    private static final ItemModelGenerator FLAT = new ItemModelGenerator();

    /**
     * The pixels of the game's own pictures that pack models use, as the game drops them once its models are built.
     */
    private static final Map<String, List<int[][]>> KEPT = new HashMap<String, List<int[][]>>();

    private CitModels() {
    }

    /**
     * Keeps the pixels of every picture the rules use.
     *
     * <p>Must be called after the atlas is built.
     */
    public static void keep(TextureMap atlas, Set<String> names) {
        KEPT.clear();
        for (String name : names) {
            TextureAtlasSprite sprite = atlas.getAtlasSprite(new ResourceLocation(name).toString());
            if (!(sprite instanceof PackSprite) && !sprite.hasAnimationMetadata() && sprite.getFrameCount() > 0) {
                KEPT.put(name, Collections.singletonList(sprite.getFrameTextureData(0)));
            }
        }
    }

    /**
     * Returns the model to draw instead of {@code base}.
     *
     * @param state The picture of a drawn bow or cast rod ({@code bow_pulling_0}), or null for the item at rest.
     */
    public static IBakedModel model(ItemStack stack, IBakedModel base, String state) {
        try {
            CitLook look = Cit.item(stack);
            if (look == null || base == null) {
                return base;
            }
            IBakedModel made = (IBakedModel) look.made.get(base);
            if (made == null) {
                // stays when the lines below fail
                look.made.put(base, base);
                made = make(look, stack, base, state);
                look.made.put(base, made);
            }
            look.drawn();
            return made;
        } catch (Throwable t) {
            CustomColorsMod.reportOnce("custom item models", t);
            return base;
        }
    }

    private static IBakedModel make(CitLook look, ItemStack stack, IBakedModel base, String state) {
        String[] names = state != null ? new String[] {state} : pictures(stack, base);
        CitModel model = look.modelFor(names[0]);
        if (model != null) {
            return bake(look, model, base);
        }
        boolean named = false;
        for (String name : names) {
            named |= look.sprites.containsKey(name);
        }
        JsonObject textures = new JsonObject();
        String first = null;
        if (named) {
            for (int i = 0; i < names.length; i++) {
                String own = look.sprites.get(names[i]);
                String sprite = own != null ? own : "items/" + names[i];
                if (!look.draws(sprite(sprite))) {
                    return base;
                }
                textures.addProperty("layer" + i, sprite);
                first = first == null ? sprite : first;
            }
        } else if (look.sprite != null && look.draws(sprite(look.sprite))) {
            first = look.sprite;
            textures.addProperty("layer0", first);
        } else {
            return base;
        }
        if (base.isGui3d() && !base.isBuiltInRenderer()) {
            return new SimpleBakedModel.Builder(base, sprite(first)).makeBakedModel();
        }
        JsonObject json = new JsonObject();
        json.addProperty("parent", CitModel.FLAT);
        json.add("textures", textures);
        IBakedModel made = bake(flat(ModelBlock.deserialize(json.toString())), base.isBuiltInRenderer() ? flatTransforms() : base.getItemCameraTransforms());
        if (named && names.length > 1) {
            keepLayers(look, names, base, made.getGeneralQuads());
        }
        return made;
    }

    /**
     * Restores the game's own quads for the layers the rule does not name.
     *
     * <p>A quad's tint number is its layer.
     */
    private static void keepLayers(CitLook look, String[] names, IBakedModel base, List<BakedQuad> quads) {
        List<BakedQuad> made = new ArrayList<BakedQuad>(quads);
        quads.clear();
        for (int i = 0; i < names.length; i++) {
            for (BakedQuad quad : look.sprites.containsKey(names[i]) ? made : base.getGeneralQuads()) {
                if (quad.getTintIndex() == i) {
                    quads.add(quad);
                }
            }
        }
    }

    /**
     * Returns the names of the pictures an item is made of, lowest layer first.
     */
    private static String[] pictures(ItemStack stack, IBakedModel base) {
        Item item = stack.getItem();
        if (item == Items.potionitem) {
            return new String[] {"potion_overlay", ItemPotion.isSplash(stack.getMetadata()) ? "potion_bottle_splash" : "potion_bottle_drinkable"};
        }
        TextureAtlasSprite sprite = base.getParticleTexture();
        String name = sprite == null ? "" : CitPaths.name(sprite.getIconName());
        boolean overlaid = item == Items.spawn_egg || item == Items.firework_charge
            || item instanceof ItemArmor && ((ItemArmor) item).getArmorMaterial() == ItemArmor.ArmorMaterial.LEATHER;
        return overlaid ? new String[] {name, name + "_overlay"} : new String[] {name};
    }

    private static IBakedModel bake(CitLook look, CitModel model, IBakedModel base) {
        ModelBlock whole = null;
        ModelBlock child = null;
        for (JsonObject json : model.chain) {
            ModelBlock block = ModelBlock.deserialize(json.toString());
            if (child == null) {
                whole = block;
            } else {
                Map<ResourceLocation, ModelBlock> parents = new HashMap<ResourceLocation, ModelBlock>();
                parents.put(child.getParentLocation(), block);
                child.getParentFromMap(parents);
            }
            child = block;
        }
        if (CitModel.GAME_DRAWN.equals(model.root)) {
            return base.isBuiltInRenderer() ? new BuiltInModel(whole.getAllTransforms()) : base;
        }
        for (String name : model.sprites()) {
            if (!look.draws(sprite(name))) {
                return base;
            }
        }
        if (model.root != null && model.layers().isEmpty()) {
            return base;
        }
        if (model.root == null) {
            return bake(whole, whole.getAllTransforms());
        }
        for (String name : model.layers()) {
            if (KEPT.containsKey(name)) {
                sprite(name).setFramesTextureData(new ArrayList<int[][]>(KEPT.get(name)));
            }
        }
        ModelBlock shaped = flat(whole);
        for (String name : model.layers()) {
            if (KEPT.containsKey(name)) {
                sprite(name).clearFramesTextureData();
            }
        }
        return bake(shaped, whole.getAllTransforms());
    }

    private static ModelBlock flat(ModelBlock layers) {
        return FLAT.makeItemModel(atlas(), layers);
    }

    private static IBakedModel bake(ModelBlock block, ItemCameraTransforms transforms) {
        List<BakedQuad> loose = new ArrayList<BakedQuad>();
        List<List<BakedQuad>> sides = new ArrayList<List<BakedQuad>>();
        for (int i = 0; i < EnumFacing.values().length; i++) {
            sides.add(new ArrayList<BakedQuad>());
        }
        TextureAtlasSprite particle = block.isTexturePresent("particle") ? sprite(block.resolveTextureName("particle")) : null;
        for (BlockPart part : block.getElements()) {
            for (Map.Entry<EnumFacing, BlockPartFace> entry : part.mapFaces.entrySet()) {
                BlockPartFace face = entry.getValue();
                TextureAtlasSprite sprite = sprite(block.resolveTextureName(face.texture));
                BakedQuad quad = FACES.makeBakedQuad(part.positionFrom, part.positionTo, face, sprite, entry.getKey(),
                    ModelRotation.X0_Y0, part.partRotation, false, part.shade);
                (face.cullFace == null ? loose : sides.get(face.cullFace.ordinal())).add(quad);
                particle = particle == null ? sprite : particle;
            }
        }
        return new SimpleBakedModel(loose, sides, block.isAmbientOcclusion(), block.isGui3d(), particle, transforms);
    }

    private static ItemCameraTransforms flatTransforms() {
        return Minecraft.getMinecraft().getRenderItem().getItemModelMesher().getItemModel(new ItemStack(Items.paper)).getItemCameraTransforms();
    }

    private static TextureMap atlas() {
        return Minecraft.getMinecraft().getTextureMapBlocks();
    }

    private static TextureAtlasSprite sprite(String name) {
        return atlas().getAtlasSprite(new ResourceLocation(name).toString());
    }
}
