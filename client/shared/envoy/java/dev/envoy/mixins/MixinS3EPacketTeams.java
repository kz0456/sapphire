package dev.envoy.mixins;

import java.io.IOException;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import net.minecraft.network.PacketBuffer;
import net.minecraft.network.play.server.S3EPacketTeams;

/**
 * Removes the limit of 16 characters from the fields of the Team packet.
 *
 * <p>In vanilla, {@link S3EPacketTeams#readPacketData} reads the prefix and suffix with {@code readStringFromBuffer(16)},
 * which throws a {@code DecoderException} and disconnects the client if a string is longer. Servers may send a longer
 * prefix to Envoy clients, such as a hex color in the {@code §x} format, which they recognize by the registered
 * channels. Envoy does not draw that format, so such a prefix is shown in its last plain color.
 *
 * <p>This covers every read in {@code readPacketData}, where a higher limit has no side effect.
 */
@Mixin(S3EPacketTeams.class)
public class MixinS3EPacketTeams {

    @Redirect(
        method = "readPacketData",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/PacketBuffer;readStringFromBuffer(I)Ljava/lang/String;"),
        require = 0)
    private String envoy$readExpandedTeamText(PacketBuffer input, int vanillaLimit) throws IOException {
        int acceptedLimit = vanillaLimit < Short.MAX_VALUE ? Short.MAX_VALUE : vanillaLimit;
        return input.readStringFromBuffer(acceptedLimit);
    }
}
