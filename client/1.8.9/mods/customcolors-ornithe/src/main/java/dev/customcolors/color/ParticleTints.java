package dev.customcolors.color;

import dev.customcolors.core.Palette;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.particle.EntityFX;
import net.minecraft.util.BlockPos;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;

/**
 * Provides the colors of particles and experience orbs from the lists of packs.
 *
 * <p>-1 keeps vanilla's color.
 */
public final class ParticleTints {
    private static final BlockPos.MutableBlockPos SPOT = new BlockPos.MutableBlockPos();

    private ParticleTints() {
    }

    /**
     * Returns the water color at the position of a particle, such as rain splashes and water drips.
     */
    public static int water(World world, double x, double y, double z) {
        Palette p = ColorLoader.current().water;
        if (p == null || world == null) {
            return -1;
        }
        SPOT.set(MathHelper.floor_double(x), MathHelper.floor_double(y), MathHelper.floor_double(z));
        return BlockTints.at(world, SPOT, p);
    }

    /**
     * Returns the color of a lava drip that is {@code age} ticks old.
     */
    public static int lavaDrop(int age) {
        Palette p = ColorLoader.current().lavaDrop;
        return p == null ? -1 : p.entry(age);
    }

    /**
     * Returns a random entry of the mycelium list.
     */
    public static int mycelium() {
        Palette p = ColorLoader.current().mycelium;
        return p == null ? -1 : p.entry(ThreadLocalRandom.current().nextInt(p.size()));
    }

    /**
     * Returns the color of an experience orb.
     *
     * <p>It goes from the first entry to the last and back in about 628 ms, which is the time of vanilla's own pulse.
     */
    public static int xpOrb(int orbTimer, float partialTicks) {
        Palette p = ColorLoader.current().xpOrb;
        if (p == null) {
            return -1;
        }
        float phase = (orbTimer + partialTicks) / 2.0F;
        return p.along((MathHelper.sin(phase) + 1.0F) * 0.5F);
    }

    public static void paint(EntityFX fx, int rgb) {
        fx.setRBGColorF(((rgb >> 16) & 255) / 255.0F, ((rgb >> 8) & 255) / 255.0F, (rgb & 255) / 255.0F);
    }
}
