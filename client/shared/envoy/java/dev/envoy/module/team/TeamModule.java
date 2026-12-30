package dev.envoy.module.team;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import com.google.protobuf.Any;
import com.google.protobuf.ByteString;
import com.google.protobuf.CodedInputStream;
import com.google.protobuf.WireFormat;
import dev.envoy.Envoy;
import dev.envoy.module.nametag.AdventureText;
import dev.envoy.net.VesperNetwork;
import dev.envoy.net.VesperProtos;

public final class TeamModule {
    private static final String UPDATE = "sapphire.apollo.team.v1.UpdateTeamMembersMessage";
    private static final String RESET = "sapphire.apollo.team.v1.ResetTeamMembersMessage";
    private static boolean vesperEnabled = true;
    private TeamModule() { }

    public static void register(VesperNetwork network) {
        network.register(UPDATE, TeamModule::acceptRoster);
        network.register(RESET, message -> TeamState.reset());
    }

    public static void setVesperEnabled(boolean enabled) {
        if (vesperEnabled == enabled) return;
        vesperEnabled = enabled;
        TeamState.reset();
    }

    private static void acceptRoster(Any envelope) throws Exception {
        boolean nimbus = VesperProtos.isNimbus(envelope);
        if (nimbus && !vesperEnabled) return;
        List<TeamState.Update> replacement = decodeRoster(envelope.getValue().newCodedInput(), nimbus);
        TeamState.update(replacement, nimbus);
        Envoy.LOGGER.debug("[TeamView] {} teammate(s)", replacement.size());
    }

    private static List<TeamState.Update> decodeRoster(CodedInputStream wire, boolean nimbus) throws Exception {
        List<TeamState.Update> roster = new ArrayList<>();
        for (int tag = wire.readTag(); tag != 0; tag = wire.readTag()) {
            if (WireFormat.getTagFieldNumber(tag) != 1) { wire.skipField(tag); continue; }
            TeamState.Update member = MemberDraft.decode(wire.readBytes(), nimbus).finish();
            if (member != null) roster.add(member);
        }
        return roster;
    }

    private static final class MemberDraft {
        UUID id;
        Position position;
        Integer color;
        ByteString legacyLabel;
        List<AdventureText.Run> label;

        static MemberDraft decode(ByteString bytes, boolean nimbus) throws Exception {
            MemberDraft result = new MemberDraft();
            CodedInputStream wire = bytes.newCodedInput();
            for (int tag = wire.readTag(); tag != 0; tag = wire.readTag()) {
                switch (WireFormat.getTagFieldNumber(tag)) {
                    case 1: result.id = VesperProtos.parseUuid(wire.readBytes()); break;
                    case 2:
                        if (nimbus) wire.skipField(tag);
                        else result.legacyLabel = wire.readBytes();
                        break;
                    case 3: result.position = Position.decode(wire.readBytes()); break;
                    case 4: result.color = VesperProtos.parseColorArgb(wire.readBytes()); break;
                    case 5:
                        String json = wire.readStringRequireUtf8();
                        if (!json.isEmpty()) {
                            result.label = nimbus ? AdventureText.parseComponent(json) : AdventureText.parse(json);
                        }
                        break;
                    default: wire.skipField(tag);
                }
            }
            return result;
        }

        TeamState.Update finish() throws Exception {
            if (id == null) return null;
            if (label == null && legacyLabel != null) {
                String text = readComponent(legacyLabel, 0);
                if (!text.isEmpty()) label = Collections.singletonList(new AdventureText.Run(text, 0xFFFFFF));
            }
            if (position == null || !position.isFinite()) return new TeamState.Update(id, 0, 0, 0, null, false, color, label);
            return new TeamState.Update(id, position.x, position.y, position.z, position.world, true, color, label);
        }
    }

    private static String readComponent(ByteString bytes, int depth) throws Exception {
        if (depth >= 16) return "";
        String content = "";
        StringBuilder children = new StringBuilder();
        CodedInputStream wire = bytes.newCodedInput();
        for (int tag = wire.readTag(); tag != 0; tag = wire.readTag()) {
            switch (WireFormat.getTagFieldNumber(tag)) {
                case 1: content = wire.readString(); break;
                case 4: children.append(readComponent(wire.readBytes(), depth + 1)); break;
                default: wire.skipField(tag);
            }
        }
        return content + children;
    }

    private static final class Position {
        double x, y, z;
        String world;
        boolean isFinite() { return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z); }
        static Position decode(ByteString bytes) throws Exception {
            Position point = new Position();
            CodedInputStream wire = bytes.newCodedInput();
            for (int tag = wire.readTag(); tag != 0; tag = wire.readTag()) {
                switch (WireFormat.getTagFieldNumber(tag)) {
                    case 1: point.world = wire.readStringRequireUtf8(); break;
                    case 2: point.x = wire.readDouble(); break;
                    case 3: point.y = wire.readDouble(); break;
                    case 4: point.z = wire.readDouble(); break;
                    default: wire.skipField(tag);
                }
            }
            return point;
        }
    }
}
