package dev.hcfopt.mixin;

import dev.hcfopt.FastUuid;
import net.minecraft.client.particle.EntityFX;
import net.minecraft.entity.Entity;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.UUID;

/**
 * Gives client-side entities their random UUID without the JDK's synchronized SecureRandom.
 *
 * <p>On the client that UUID is never sent, saved or compared outside the session, and players overwrite it with their
 * profile's. Entities of the integrated server, whose UUIDs are saved, keep SecureRandom.
 */
@Mixin(Entity.class)
abstract class EntityUuidMixin {
    @Redirect(method = "<init>", at = @At(value = "INVOKE", target = "Ljava/util/UUID;randomUUID()Ljava/util/UUID;"), require = 0)
    private UUID hcfopt$clientUuid(World world) {
        return (Object) this instanceof EntityFX || world != null && world.isRemote ? FastUuid.random() : UUID.randomUUID();
    }
}