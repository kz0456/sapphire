package dev.envoy.module.waypoint;

import com.google.protobuf.Any;
import com.google.protobuf.ByteString;
import com.google.protobuf.CodedInputStream;
import com.google.protobuf.WireFormat;
import dev.envoy.Envoy;
import dev.envoy.net.VesperNetwork;
import dev.envoy.net.VesperProtos;

/**
 * Receives waypoint messages of Apollo and stores what the renderer needs.
 */
public final class WaypointModule {
    private static final String DISPLAY = "sapphire.apollo.waypoint.v1.DisplayWaypointMessage";
    private static final String REMOVE = "sapphire.apollo.waypoint.v1.RemoveWaypointMessage";
    private static final String RESET = "sapphire.apollo.waypoint.v1.ResetWaypointsMessage";
    private static final String SHOW = "sapphire.apollo.waypoint.v1.ShowWaypointMessage";
    private static final String HIDE = "sapphire.apollo.waypoint.v1.HideWaypointMessage";
    private static final String PLAYER_WORLD = "sapphire.apollo.player.v1.UpdatePlayerWorldMessage";
    private static boolean vesperEnabled = true;

    private WaypointModule() { }

    public static void register(VesperNetwork network) {
        VesperMarkers.register(network);
        network.register(DISPLAY, WaypointModule::acceptDisplay);
        network.register(REMOVE, message -> changeNamed(message, NameAction.REMOVE));
        network.register(RESET, message -> WaypointState.reset(VesperProtos.isNimbus(message)));
        network.register(SHOW, message -> changeNamed(message, NameAction.SHOW));
        network.register(HIDE, message -> changeNamed(message, NameAction.HIDE));
        network.register(PLAYER_WORLD, WaypointModule::acceptWorld);
    }

    public static void setVesperEnabled(boolean enabled) {
        if (vesperEnabled == enabled) return;
        vesperEnabled = enabled;
        WaypointState.reset(true);
    }

    private static void acceptDisplay(Any envelope) throws Exception {
        boolean nimbus = VesperProtos.isNimbus(envelope);
        if (nimbus && !vesperEnabled) return;
        DisplayPacket packet = decodeDisplay(envelope.getValue().newCodedInput());
        if (packet.location == null || (!nimbus && packet.name == null)) return;
        String name = packet.name == null ? "" : packet.name;
        int color = packet.color != null ? packet.color : nimbus ? 0 : 0xFFFFFFFF;
        WaypointState.Waypoint waypoint = new WaypointState.Waypoint(name,
            packet.location.x, packet.location.y, packet.location.z, color,
            packet.beam, packet.style,
            packet.hidden, packet.preventRemoval, packet.location.world, nimbus);
        WaypointState.display(waypoint);
        if (waypoint.isServerRally()) {
            Envoy.LOGGER.info("[Waypoint] rally '{}' at ({}, {}, {}) in '{}', player world '{}'", name,
                packet.location.x, packet.location.y, packet.location.z, packet.location.world, WaypointState.currentWorld);
        } else Envoy.LOGGER.debug("[Waypoint] display '{}' ({}, {}, {}) world={} beam={}", name,
            packet.location.x, packet.location.y, packet.location.z, packet.location.world, packet.beam);
    }

    private static DisplayPacket decodeDisplay(CodedInputStream input) throws Exception {
        DisplayPacket packet = new DisplayPacket();
        int tag;
        while ((tag = input.readTag()) != 0) {
            switch (WireFormat.getTagFieldNumber(tag)) {
                case 1: packet.name = input.readStringRequireUtf8(); break;
                case 2: packet.location = decodeLocation(input.readBytes()); break;
                case 3: packet.color = VesperProtos.parseColorArgb(input.readBytes()); break;
                case 4: packet.preventRemoval = input.readBool(); break;
                case 5: packet.hidden = input.readBool(); break;
                case 6: packet.beam = input.readBool(); break;
                case 9: packet.style = decodeStyle(input.readBytes()); break;
                default: input.skipField(tag);
            }
        }
        return packet;
    }

    private static Location decodeLocation(ByteString bytes) throws Exception {
        Location location = new Location();
        CodedInputStream input = bytes.newCodedInput();
        int tag;
        while ((tag = input.readTag()) != 0) {
            switch (WireFormat.getTagFieldNumber(tag)) {
                case 1: location.world = input.readStringRequireUtf8(); break;
                case 2: location.x = input.readSInt32(); break;
                case 3: location.y = input.readSInt32(); break;
                case 4: location.z = input.readSInt32(); break;
                default: input.skipField(tag);
            }
        }
        return location;
    }

    private static WaypointState.Style decodeStyle(ByteString bytes) throws Exception {
        boolean text = false, near = false, icon = false, borders = false, shadow = false, distance = false;
        float iconScale = 0, labelScale = 0, padding = 0;
        CodedInputStream input = bytes.newCodedInput();
        int tag;
        while ((tag = input.readTag()) != 0) {
            switch (WireFormat.getTagFieldNumber(tag)) {
                case 1: text = input.readBool(); break;
                case 2: near = input.readBool(); break;
                case 3: icon = input.readBool(); break;
                case 4: iconScale = input.readFloat(); break;
                case 5: labelScale = input.readFloat(); break;
                case 6: padding = input.readFloat(); break;
                case 7: borders = input.readBool(); break;
                case 8: shadow = input.readBool(); break;
                case 9: distance = input.readBool(); break;
                default: input.skipField(tag);
            }
        }
        return new WaypointState.Style(text, distance, near, icon, borders, shadow, iconScale, labelScale, padding);
    }

    private static void acceptWorld(Any envelope) throws Exception {
        String world = readFirstString(envelope);
        if (world == null && !VesperProtos.isNimbus(envelope)) return;
        WaypointState.currentWorld = world;
        Envoy.LOGGER.debug("[Waypoint] player world is '{}'", world);
    }

    private static void changeNamed(Any envelope, NameAction action) throws Exception {
        boolean nimbus = VesperProtos.isNimbus(envelope);
        if (nimbus && !vesperEnabled) return;
        String name = readFirstString(envelope);
        if (name == null && !nimbus) return;
        if (name == null) name = "";
        if (action == NameAction.REMOVE) {
            WaypointState.removeNamed(name, nimbus);
        } else {
            WaypointState.setHidden(name, action == NameAction.HIDE, nimbus);
        }
    }

    private static String readFirstString(Any envelope) throws Exception {
        CodedInputStream input = envelope.getValue().newCodedInput();
        String result = null;
        int tag;
        while ((tag = input.readTag()) != 0) {
            if (WireFormat.getTagFieldNumber(tag) == 1) result = input.readStringRequireUtf8();
            else input.skipField(tag);
        }
        return result;
    }

    private enum NameAction { REMOVE, SHOW, HIDE }

    private static final class DisplayPacket {
        String name;
        Location location;
        Integer color;
        boolean preventRemoval;
        boolean hidden;
        boolean beam;
        WaypointState.Style style;
    }

    private static final class Location {
        String world;
        int x;
        int y;
        int z;
    }

}
