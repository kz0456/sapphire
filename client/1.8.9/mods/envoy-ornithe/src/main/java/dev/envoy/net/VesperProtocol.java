package dev.envoy.net;

import io.netty.buffer.Unpooled;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.PacketBuffer;
import net.minecraft.network.play.client.C17PacketCustomPayload;
import java.io.IOException;
import java.util.regex.Pattern;

import com.google.protobuf.Any;
import com.google.protobuf.ByteString;
import com.google.protobuf.CodedOutputStream;
import com.google.protobuf.InvalidProtocolBufferException;

public final class VesperProtocol {
    public static final String CHANNEL = "sapphire:apollo";
    public static final String NIMBUS_CHANNEL = "lunar:apollo";
    public static final String REGISTER_CHANNEL = "REGISTER";
    public static final String BRAND_CHANNEL = "MC|Brand";
    public static final String TYPE_URL_PREFIX = "type.googleapis.com/";
    public static final String PLAYER_HANDSHAKE = "lunarclient.apollo.player.v1.PlayerHandshakeMessage";

    private static final int MAX_LEGACY_PAYLOAD = 32767;
    private static final Pattern NIMBUS_TYPE = Pattern.compile("lunarclient\\.apollo(?:\\.[A-Za-z_][A-Za-z0-9_]*)+");
    private static final String MINECRAFT_VERSION = "v1_8";

    private VesperProtocol() {
        throw new AssertionError("No ApolloProtocol instances");
    }

    static void sendPayload(NetworkManager manager, String channel, byte[] data) {
        manager.sendPacket(new C17PacketCustomPayload(channel, new PacketBuffer(Unpooled.wrappedBuffer(data))));
    }

    public static String messageType(String typeUrl) {
        return typeUrl.substring(typeUrl.lastIndexOf('/') + 1);
    }

    public static Any packNimbusMessage(String type, ByteString value) {
        if (!isNimbusType(type) || value == null || value.size() > MAX_LEGACY_PAYLOAD) return null;
        Any message = Any.newBuilder().setTypeUrl(TYPE_URL_PREFIX + type).setValue(value).build();
        return message.getSerializedSize() <= MAX_LEGACY_PAYLOAD ? message : null;
    }

    public static Any parseNimbusMessage(byte[] payload) {
        if (payload == null || payload.length > MAX_LEGACY_PAYLOAD) return null;
        try {
            Any message = Any.parseFrom(payload);
            String url = message.getTypeUrl();
            if (!url.startsWith(TYPE_URL_PREFIX) || !isNimbusType(url.substring(TYPE_URL_PREFIX.length()))) return null;
            return message;
        } catch (InvalidProtocolBufferException ignored) {
            return null;
        }
    }

    public static String sapphireType(String canonicalType) {
        if (!isNimbusType(canonicalType)) return null;
        return "sapphire.apollo" + canonicalType.substring("lunarclient.apollo".length());
    }

    /**
     * The handshake for public servers. It names the game version only, never another client's build or a mod list.
     */
    public static byte[] gameHandshake() {
        ByteString game = encode(output -> output.writeString(1, MINECRAFT_VERSION));
        return packNimbusMessage(PLAYER_HANDSHAKE, encode(output -> output.writeBytes(1, game))).toByteArray();
    }

    private static boolean isNimbusType(String type) {
        return type != null && type.length() <= 256 && NIMBUS_TYPE.matcher(type).matches();
    }

    private static ByteString encode(Fields fields) {
        ByteString.Output bytes = ByteString.newOutput();
        CodedOutputStream output = CodedOutputStream.newInstance(bytes);
        try {
            fields.write(output);
            output.flush();
            return bytes.toByteString();
        } catch (IOException impossible) {
            throw new AssertionError(impossible);
        }
    }

    @FunctionalInterface
    private interface Fields {
        void write(CodedOutputStream output) throws IOException;
    }
}
