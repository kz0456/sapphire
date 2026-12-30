package dev.envoy.net;

import com.google.protobuf.Any;
import com.google.protobuf.DescriptorProtos.FileDescriptorProto;
import com.google.protobuf.DescriptorProtos.FileDescriptorSet;
import com.google.protobuf.Descriptors.FileDescriptor;
import com.google.protobuf.DurationProto;
import com.google.protobuf.DynamicMessage;
import com.google.protobuf.StructProto;
import com.google.protobuf.TimestampProto;
import com.google.protobuf.TypeRegistry;
import com.google.protobuf.util.JsonFormat;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;

/**
 * The public plugin channels.
 *
 * <p>Registering them says nothing about the server or its permissions.
 */
public final class PublicVesper {
    public static final String JSON = "apollo:json";
    private static final String PM = "lunarclient:pm";
    private static final String[] CHANNELS = { VesperProtocol.NIMBUS_CHANNEL, JSON, PM };

    private PublicVesper() { }

    public static boolean isChannel(String name) {
        return VesperProtocol.NIMBUS_CHANNEL.equals(name) || JSON.equals(name);
    }

    public static String registration(byte[] payload) {
        if (payload == null) return "";
        List<String> offered = Arrays.asList(new String(payload, StandardCharsets.UTF_8).split("\0"));
        StringJoiner reply = new StringJoiner("\0");
        for (String channel : CHANNELS) if (offered.contains(channel)) reply.add(channel);
        return reply.toString();
    }

    public static Any decode(String channel, byte[] payload) throws IOException {
        if (!isChannel(channel) || payload == null) return null;
        Any message;
        if (JSON.equals(channel)) {
            Any.Builder builder = Any.newBuilder();
            Schema.PARSER.merge(new String(payload, StandardCharsets.UTF_8), builder);
            message = builder.build();
        } else {
            message = Any.parseFrom(payload);
        }
        String type = VesperProtocol.messageType(message.getTypeUrl());
        if (VesperProtocol.sapphireType(type) == null || !message.getTypeUrl().contains("/")) return null;
        return message;
    }

    public static DynamicMessage unpack(Any envelope) throws IOException {
        String type = VesperProtocol.messageType(envelope.getTypeUrl());
        if (type.startsWith("sapphire.apollo.")) type = "lunarclient." + type.substring("sapphire.".length());
        com.google.protobuf.Descriptors.Descriptor descriptor = Schema.TYPES.find(type);
        if (descriptor == null) throw new IOException("Unknown Apollo type " + type);
        return DynamicMessage.parseFrom(descriptor, envelope.getValue());
    }

    /**
     * Unscramble the descriptors, which are stored in a fixed xorshift stream so that their type names are not plain
     * text in the jar.
     */
    static byte[] unscramble(InputStream stream) throws IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        for (int n; (n = stream.read(buffer)) > 0; ) out.write(buffer, 0, n);
        byte[] data = out.toByteArray();
        int x = 0x5A17C3E9;
        for (int i = 0; i < data.length; i++) {
            x ^= x << 13;
            x ^= x >>> 17;
            x ^= x << 5;
            data[i] ^= (byte) x;
        }
        return data;
    }

    /**
     * The public metadata of the format.
     *
     * <p>Each file is created once in the order of its dependencies, when JSON or a dynamic type is first used.
     */
    private static final class Schema {
        static final TypeRegistry TYPES = load();
        static final JsonFormat.Parser PARSER = JsonFormat.parser().usingTypeRegistry(TYPES);

        private static TypeRegistry load() {
            Map<String, FileDescriptor> files = new HashMap<>();
            for (FileDescriptor file : Arrays.asList(DurationProto.getDescriptor(), StructProto.getDescriptor(),
                    TimestampProto.getDescriptor())) files.put(file.getName(), file);
            TypeRegistry.Builder registry = TypeRegistry.newBuilder();
            try (InputStream stream = PublicVesper.class.getResourceAsStream("v.bin")) {
                if (stream == null) throw new IOException("Missing Apollo protocol descriptors");
                for (FileDescriptorProto file : FileDescriptorSet.parseFrom(unscramble(stream)).getFileList()) {
                    FileDescriptor[] dependencies = new FileDescriptor[file.getDependencyCount()];
                    for (int i = 0; i < dependencies.length; i++) dependencies[i] = files.get(file.getDependency(i));
                    FileDescriptor built = FileDescriptor.buildFrom(file, dependencies);
                    files.put(file.getName(), built);
                    registry.add(built.getMessageTypes());
                }
                return registry.build();
            } catch (Exception failure) {
                throw new IllegalStateException("Cannot load Apollo protocol descriptors", failure);
            }
        }
    }
}
