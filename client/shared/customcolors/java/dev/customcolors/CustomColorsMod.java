package dev.customcolors;

import dev.customcolors.anim.TextureAnimator;
import dev.customcolors.cit.Cit;
import dev.customcolors.color.ColorLoader;
import dev.customcolors.font.FontPack;
import dev.customcolors.light.LightmapPainter;
import dev.customcolors.mobs.MobSkins;
import dev.customcolors.pack.OwnTextures;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.resources.IReloadableResourceManager;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.client.resources.IResourceManagerReloadListener;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Handles the start, ticks and resource reloads of Custom Colors and Fonts.
 */
public final class CustomColorsMod implements IResourceManagerReloadListener {
    public static final Logger LOG = LogManager.getLogger("customcolors");
    private static final Set<String> REPORTED = new HashSet<String>();
    private static boolean started;

    private CustomColorsMod() {
    }

    /**
     * Invoked once the game has finished starting.
     *
     * <p>Registering the listener runs the first load.
     */
    public static void start(Minecraft mc) {
        if (started) return;
        started = true;
        IResourceManager manager = mc.getResourceManager();
        if (manager instanceof IReloadableResourceManager) {
            ((IReloadableResourceManager) manager).registerReloadListener(new CustomColorsMod());
        }
    }

    public static void tick() {
        Cit.ticks++;
        if (started) {
            TextureAnimator.tick();
        }
    }

    /**
     * Release the pack textures added by this mod before the texture manager reloads.
     */
    public static void beforeTextureReload(TextureManager textures) {
        if (started) {
            OwnTextures.forget(textures);
        }
    }

    @Override
    public void onResourceManagerReload(IResourceManager manager) {
        step("colours", 0);
        step("light maps", 1);
        step("fonts", 2);
        step("animations", 3);
        step("random mobs", 4);
        LOG.info("customcolors: {}", summary());
    }

    private static void step(String what, int which) {
        try {
            if (which == 0) {
                ColorLoader.reload();
            } else if (which == 1) {
                LightmapPainter.reload();
            } else if (which == 2) {
                FontPack.reset();
            } else if (which == 3) {
                TextureAnimator.reload();
            } else {
                MobSkins.reload();
            }
        } catch (Throwable t) {
            LOG.warn("customcolors: could not load pack {}: {}", what, t.toString());
        }
    }

    /**
     * Returns what the selected packs provide in one line. Used by tests.
     */
    public static String summary() {
        return "customcolors " + ColorLoader.summary() + " lightmaps=" + LightmapPainter.count()
            + " unicodePages=" + FontPack.pageCount() + " animations=" + TextureAnimator.count()
            + " mobSkinFiles=" + MobSkins.count() + " customItems=" + Cit.count() + " colours=" + Switches.colours()
            + " randomMobs=" + Switches.randomMobs() + " hdFonts=" + Switches.hdFonts();
    }

    /**
     * Log a failed hook once per place.
     *
     * <p>The hook falls back to vanilla.
     */
    public static void reportOnce(String where, Throwable t) {
        synchronized (REPORTED) {
            if (!REPORTED.add(where)) {
                return;
            }
        }
        LOG.warn("customcolors: {} failed, using vanilla there", where, t);
    }
}
