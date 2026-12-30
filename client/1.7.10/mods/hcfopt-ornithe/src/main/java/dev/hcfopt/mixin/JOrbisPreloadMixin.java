package dev.hcfopt.mixin;

import dev.hcfopt.SoundPreloader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import paulscode.sound.ICodec;
import paulscode.sound.SoundBuffer;
import paulscode.sound.codecs.CodecJOrbis;

/**
 * Joins the decoded bytes of a sound directly for the preloader.
 *
 * <p>JOrbis copies the entire page for each packet, then the entire sound for each page. Its packet decoding, conversion
 * and page boundaries are kept.
 */
@Mixin(value = CodecJOrbis.class, remap = false)
abstract class JOrbisPreloadMixin implements ICodec, SoundPreloader.BufferedCodec {
    @Unique private SoundPreloader.PcmBuffer hcfopt$pcm;

    @Shadow private byte[] readBytes() { throw new AssertionError(); }
    @Shadow private static byte[] appendByteArrays(byte[] previous, byte[] packet, int length) {
        throw new AssertionError();
    }

    @Override
    public SoundBuffer hcfopt$readAll(SoundPreloader.PcmBuffer pcm) {
        pcm.reset();
        hcfopt$pcm = pcm;
        try {
            while (!endOfStream()) {
                int start = pcm.size();
                byte[] page = readBytes();
                if (page == null) {
                    // the codec can reject a page after converting some of its packets
                    pcm.discardPage(start);
                } else if (pcm.size() == start) {
                    // a decoder without the optional packet hook returned a complete page
                    pcm.write(page, 0, page.length);
                }
            }
            return pcm.size() == 0 ? null : new SoundBuffer(pcm.toByteArray(), getAudioFormat());
        } finally {
            hcfopt$pcm = null;
        }
    }

    @Redirect(method = "readBytes", at = @At(value = "INVOKE",
            target = "Lpaulscode/sound/codecs/CodecJOrbis;appendByteArrays([B[BI)[B"), require = 0)
    private byte[] hcfopt$appendPacket(byte[] previous, byte[] packet, int length) {
        if (hcfopt$pcm == null) return appendByteArrays(previous, packet, length);
        if (packet == null || packet.length == 0 || length <= 0) return previous;
        hcfopt$pcm.write(packet, 0, Math.min(length, packet.length));
        // readBytes forwards this value to the next append and ultimately returns it as the page
        return packet;
    }
}
