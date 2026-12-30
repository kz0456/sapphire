package dev.envoy.mixins;

import dev.envoy.relay.RelayLink;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.multiplayer.PlayerControllerMP;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemBucket;
import net.minecraft.item.ItemStack;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlayerControllerMP.class)
public abstract class MixinRelayPlayerController {
    @Unique
    private static final String RELAY_SEND_QUEUE =
            "Lnet/minecraft/client/network/NetHandlerPlayClient;addToSendQueue(Lnet/minecraft/network/Packet;)V";

    @Inject(method = "attackEntity(Lnet/minecraft/entity/player/EntityPlayer;Lnet/minecraft/entity/Entity;)V",
            at = @At(value = "INVOKE", target = RELAY_SEND_QUEUE), require = 1, allow = 1)
    private void envoy$reportRelayAttack(EntityPlayer player, Entity target, CallbackInfo callback) {
        RelayLink.get().onAttack(player, target);
    }

    @Inject(method = "sendUseItem(Lnet/minecraft/entity/player/EntityPlayer;Lnet/minecraft/world/World;Lnet/minecraft/item/ItemStack;)Z",
            at = @At(value = "INVOKE", target = RELAY_SEND_QUEUE), require = 1, allow = 1)
    private void envoy$reportRelayItemUse(EntityPlayer player, World world, ItemStack stack,
                                           CallbackInfoReturnable<Boolean> callback) {
        RelayLink.get().onUseItem(player);
        relay$reportBucket(player, world, stack);
    }

    @Inject(method = "onPlayerRightClick(Lnet/minecraft/client/entity/EntityPlayerSP;Lnet/minecraft/client/multiplayer/WorldClient;"
            + "Lnet/minecraft/item/ItemStack;Lnet/minecraft/util/BlockPos;Lnet/minecraft/util/EnumFacing;Lnet/minecraft/util/Vec3;)Z",
            at = @At(value = "INVOKE", target = RELAY_SEND_QUEUE), require = 1, allow = 1)
    private void envoy$reportRelayBucketOnBlock(EntityPlayerSP player, WorldClient world, ItemStack stack,
                                                 BlockPos position, EnumFacing side, Vec3 hit,
                                                 CallbackInfoReturnable<Boolean> callback) {
        relay$reportBucket(player, world, stack);
    }

    @Unique
    private static void relay$reportBucket(EntityPlayer player, World world, ItemStack stack) {
        if (!RelayLink.get().wantsBucketUse() || stack == null || !(stack.getItem() instanceof ItemBucket)) return;
        ItemBucket bucket = (ItemBucket) stack.getItem();
        boolean empty = ((RelayItemBucketAccessor) bucket).relay$getContainedBlock() == Blocks.air;
        MovingObjectPosition ray = ((RelayItemRayTraceInvoker) bucket).relay$traceFromPlayer(world, player, empty);
        RelayLink.get().onBucketUse(player, ray);
    }
}
