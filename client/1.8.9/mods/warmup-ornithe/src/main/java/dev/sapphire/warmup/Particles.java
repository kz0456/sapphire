package dev.sapphire.warmup;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumParticleTypes;

/**
 * Spawns every particle type of the 1.8.9 client around the camera.
 */
final class Particles {
    private Particles() {
    }

    static void spawnAll(Minecraft mc, int tick) {
        double x = mc.thePlayer.posX, y = mc.thePlayer.posY, z = mc.thePlayer.posZ;
        EnumParticleTypes[] types = EnumParticleTypes.values();
        int item = Item.getIdFromItem(tick % 2 == 0 ? Items.diamond_sword : Items.snowball);
        int state = Block.getStateId((tick % 2 == 0 ? Blocks.stone : Blocks.grass).getDefaultState());
        for (int i = 0; i < types.length; i++) {
            double a = i * Math.PI * 2 / types.length + tick * 0.05;
            EnumParticleTypes type = types[i];
            int[] params = type == EnumParticleTypes.ITEM_CRACK ? new int[] {item, 0}
                    : type == EnumParticleTypes.BLOCK_CRACK || type == EnumParticleTypes.BLOCK_DUST ? new int[] {state} : new int[0];
            mc.theWorld.spawnParticle(type, x + Math.cos(a) * 2.5, y + 0.2 * (i % 5), z + Math.sin(a) * 2.5, 0, 0.05, 0, params);
        }
        BlockPos below = new BlockPos(x, WarmupScene.FLOOR, z);
        if (tick % 10 == 0) mc.effectRenderer.addBlockDestroyEffects(below.east(2), Blocks.stone.getDefaultState());
        if (tick % 5 == 0) mc.effectRenderer.addBlockHitEffects(below.west(2), EnumFacing.UP);
    }
}
