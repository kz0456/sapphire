package dev.sapphire.warmup;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;

/**
 * Spawns every particle type of the 1.7.10 client around the camera.
 */
final class Particles {
    static final String[] NAMES = {"bubble", "suspended", "depthsuspend", "townaura", "crit", "magicCrit", "smoke", "mobSpell",
            "mobSpellAmbient", "spell", "instantSpell", "witchMagic", "note", "portal", "enchantmenttable", "explode", "flame", "lava",
            "footstep", "splash", "wake", "largesmoke", "cloud", "reddust", "snowballpoof", "dripWater", "dripLava", "snowshovel", "slime",
            "heart", "angryVillager", "happyVillager", "largeexplode", "hugeexplosion", "fireworksSpark"};

    private Particles() {
    }

    static void spawnAll(Minecraft mc, int tick) {
        double x = mc.thePlayer.posX, y = mc.thePlayer.posY, z = mc.thePlayer.posZ;
        for (int i = 0; i < NAMES.length; i++) {
            double a = i * Math.PI * 2 / NAMES.length + tick * 0.05;
            mc.theWorld.spawnParticle(NAMES[i], x + Math.cos(a) * 2.5, y + 0.2 * (i % 5), z + Math.sin(a) * 2.5, 0, 0.05, 0);
        }
        int item = Item.getIdFromItem(tick % 2 == 0 ? Items.diamond_sword : Items.snowball);
        int block = Block.getIdFromBlock(tick % 2 == 0 ? Blocks.stone : Blocks.grass);
        mc.theWorld.spawnParticle("iconcrack_" + item, x + 1, y, z + 1, 0, 0.1, 0);
        mc.theWorld.spawnParticle("blockcrack_" + block + "_0", x - 1, y, z + 1, 0, 0.1, 0);
        mc.theWorld.spawnParticle("blockdust_" + block + "_0", x + 1, y, z - 1, 0, 0.1, 0);
        // the effect renderer's own block break and hit effects
        if (tick % 10 == 0) mc.effectRenderer.addBlockDestroyEffects((int) Math.floor(x) + 2, WarmupScene.FLOOR, (int) Math.floor(z), Blocks.stone, 0);
        if (tick % 5 == 0) mc.effectRenderer.addBlockHitEffects((int) Math.floor(x) - 2, WarmupScene.FLOOR, (int) Math.floor(z), 1);
    }
}
