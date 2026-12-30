package dev.envoy;

import dev.envoy.module.beam.BeamState;
import dev.envoy.module.border.BorderState;
import dev.envoy.module.coloredfire.ColoredFireState;
import dev.envoy.module.cooldown.CooldownState;
import dev.envoy.module.hologram.HologramState;
import dev.envoy.module.nametag.AdventureText.Run;
import dev.envoy.module.nametag.NametagState;
import dev.envoy.module.team.HypixelTeamClient;
import dev.envoy.module.team.TeamState;
import dev.envoy.module.tntcountdown.TntCountdownState;
import dev.envoy.module.waypoint.LocalWaypoints;
import dev.envoy.module.waypoint.VesperMarkers;
import dev.envoy.module.waypoint.WaypointController;
import dev.envoy.module.waypoint.WaypointState;
import dev.sapphire.replay.HudValues;
import dev.sapphire.replay.ReplayMods;
import dev.sapphire.replay.ReplayState;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

/**
 * Records what a server shows through Apollo, such as waypoints, teammates and holograms, as a replay has no server to
 * send it again.
 *
 * <p>Each kind is a single text with a line for each thing that is shown, and is only recorded when it changed. A kind
 * that is switched off is not recorded.
 */
final class ReplayScene {
    private static final int FIRST = HudValues.WAYPOINTS, FAMILIES = HudValues.SERVER_COOLDOWNS - FIRST + 1;

    /**
     * The most a list can hold to leave room for its last entry. What does not fit is left out.
     */
    private static final int FULL = HudValues.LONGEST_LIST - 1;
    private static final char FIELD = '\t', THING = '\n', LINE = '\u0001', RUN = '\u0002', COLOR = '\u0003';

    private static final StringBuilder out = new StringBuilder();
    private static final Set<UUID> loaded = new HashSet<>();
    private static final List<WaypointState.Waypoint> points = new ArrayList<>();

    /**
     * The texts with the real times of what runs on by itself. These stay the same while nothing new begins.
     */
    private static final String[] running = new String[FAMILIES];

    private static final String[] applied = new String[FAMILIES];
    private static final long[] appliedAt = new long[FAMILIES];
    private static boolean following;
    private static int generation, revision;
    private static Set<String> hidden = Collections.emptySet();

    private ReplayScene() { }

    /**
     * Invoked once per tick during a recording.
     */
    static void record() {
        Minecraft game = Minecraft.getMinecraft();
        if (game.theWorld == null || game.thePlayer == null) return;
        loaded.clear();
        for (Object player : game.theWorld.playerEntities) loaded.add(((EntityPlayer) player).getUniqueID());

        if (EnvoySettings.waypoints && WaypointController.visible()) waypoints();
        tell(HudValues.WAYPOINTS);
        if (EnvoySettings.teamView && EnvoySettings.teamViewVesper) team();
        tell(HudValues.TEAM);
        if (EnvoySettings.teamView && EnvoySettings.teamViewHypixel) party(game);
        tell(HudValues.PARTY);
        if (EnvoySettings.beams && !BeamState.isEmpty()) for (BeamState.Beam beam : BeamState.all()) {
            int start = out.length();
            add(beam.x).add(beam.y).add(beam.z).add(beam.argb).end(start);
        }
        tell(HudValues.BEAMS);
        if (EnvoySettings.holograms) holograms();
        tell(HudValues.HOLOGRAMS);
        if (EnvoySettings.nametags) nametags(game);
        tell(HudValues.NAMETAGS);
        if (EnvoySettings.coloredFire && !ColoredFireState.isEmpty()) for (UUID player : loaded) {
            int rgb = ColoredFireState.colorOrZero(player), start = out.length();
            if (rgb != 0) add(player).add(rgb).end(start);
        }
        tell(HudValues.FIRE);

        for (int id : new int[] {HudValues.BORDERS, HudValues.TNT, HudValues.SERVER_COOLDOWNS}) {
            timed(id, 0);
            if (out.length() == 0) {
                HudValues.show(id, null);
            } else if (HudValues.shown(id) == null || !running[id - FIRST].contentEquals(out)) {
                running[id - FIRST] = out.toString();
                out.setLength(0);
                timed(id, HudValues.gameMillis());
                HudValues.begin(id, out.toString());
            }
            out.setLength(0);
        }
    }

    private static void tell(int id) {
        if (out.length() == 0) HudValues.show(id, null);
        else {
            String before = HudValues.shown(id);
            if (before == null || !before.contentEquals(out)) HudValues.show(id, out.toString());
        }
        out.setLength(0);
    }

    /**
     * Record a kind with its times relative to a moment.
     *
     * @param now The moment, or below 0 for the real times.
     */
    private static void timed(int id, long now) {
        if (id == HudValues.BORDERS && EnvoySettings.border) {
            for (BorderState.Border border : BorderState.all()) {
                int start = out.length();
                for (double edge : border.origin) add(edge);
                for (double edge : border.destination) add(edge);
                // one that stands still has no start
                add(border.animationLength == 0 ? 0 : border.animationStart - now).add(border.animationLength).add(border.argb).end(start);
            }
        } else if (id == HudValues.TNT && EnvoySettings.tntCountdown) {
            for (TntCountdownState.Countdown timer : TntCountdownState.all()) {
                int start = out.length();
                add(timer.entityId).add(timer.uuid).add(timer.startMillis - now).add(timer.durationMillis).end(start);
            }
        } else if (id == HudValues.SERVER_COOLDOWNS && EnvoySettings.cooldowns) {
            for (CooldownState.Entry entry : CooldownState.active()) {
                int start = out.length();
                add(entry.startMillis - now).add(entry.durationMillis).add(entry.icon == null ? 0 : Item.getIdFromItem(entry.icon.getItem()))
                    .add(entry.icon == null ? 0 : entry.icon.getMetadata()).add(entry.circleStartArgb).add(entry.circleEndArgb)
                    .add(entry.circleEdgeArgb).add(entry.textArgb).add(entry.name).end(start);
            }
        }
    }

    private static void waypoints() {
        points.clear();
        if (EnvoySettings.waypointShowServer) {
            points.addAll(WaypointState.all());
            VesperMarkers.appendTo(points);
        }
        int server = points.size();
        points.addAll(LocalWaypoints.currentMarkers());
        for (int i = 0; i < points.size(); i++) {
            WaypointState.Waypoint point = points.get(i);
            if (point.hidden || !WaypointState.inCurrentWorld(point) || i >= server && !point.seen) continue;
            int start = out.length();
            boolean rules = point.usesNimbusRules();
            add(point.x).add(point.isServerRally() ? point.markerY : point.y).add(point.z).add(point.colorArgb)
                .add((point.showBeam ? 1 : 0) | (rules ? 2 : 0)).add(point.name);
            WaypointState.Style style = point.style;
            if (style != null) add((style.showText ? 1 : 0) | (style.showDistance ? 2 : 0) | (style.onlyLookingNear ? 4 : 0)
                | (style.showIcon ? 8 : 0) | (style.boxBorder ? 16 : 0) | (style.textShadow ? 32 : 0))
                .add(style.iconScale).add(style.labelScale).add(style.padding);
            end(start);
        }
        points.clear();
    }

    private static void team() {
        for (TeamState.Member member : TeamState.members()) {
            // the marker of a loaded player follows them
            boolean place = member.hasLocationInCurrentWorld() && !loaded.contains(member.uuid);
            int start = out.length();
            add(member.uuid).add(place ? member.x : 0).add(place ? member.y : 0).add(place ? member.z : 0)
                .add((place ? 1 : 0) | (member.nimbus ? 2 : 0)).add(member.markerArgb).runs(member.name).end(start);
        }
    }

    private static void party(Minecraft game) {
        boolean party = HypixelTeamClient.hasPartyMembers();
        for (Object entry : game.theWorld.playerEntities) {
            String name = ((EntityPlayer) entry).getGameProfile().getName();
            boolean match = HypixelTeamClient.isMatchMember(name);
            int start = out.length();
            if (match || party && HypixelTeamClient.isPartyMember(name)) add(match ? 1 : 0).add(name).end(start);
        }
    }

    private static void holograms() {
        if (HologramState.isEmpty()) return;
        for (HologramState.Hologram hologram : HologramState.all()) {
            int start = out.length();
            add(hologram.x).add(hologram.y).add(hologram.z).add((hologram.showThroughWalls ? 1 : 0)
                | (hologram.showShadow ? 2 : 0) | (hologram.showBackground ? 4 : 0)).lines(hologram.lines).end(start);
        }
    }

    private static void nametags(Minecraft game) {
        for (Object entry : game.theWorld.playerEntities) {
            UUID player = ((EntityPlayer) entry).getUniqueID();
            List<List<Run>> lines = NametagState.get(player);
            int start = out.length();
            if (lines != null) add(player).lines(lines).end(start);
        }
    }

    /**
     * The fields of one thing, which return themselves so that they can be written one after the other.
     */
    private static final Fields FIELDS = new Fields();

    private static Fields add(long number) { return FIELDS.add(number); }
    private static Fields add(double number) { return FIELDS.add(number); }
    private static Fields add(UUID id) { return FIELDS.add(id); }
    private static void end(int start) { FIELDS.end(start); }

    private static final class Fields {
        Fields add(long number) {
            out.append(number).append(FIELD);
            return this;
        }

        Fields add(double number) {
            // most of them are whole numbers, which are faster
            if (number == (long) number) return add((long) number);
            out.append(number).append(FIELD);
            return this;
        }

        Fields add(UUID id) {
            if (id != null) out.append(id.getMostSignificantBits()).append(' ').append(id.getLeastSignificantBits());
            out.append(FIELD);
            return this;
        }

        Fields add(String text) {
            text(text);
            out.append(FIELD);
            return this;
        }

        Fields lines(List<List<Run>> lines) {
            add(lines.size());
            for (int i = 0; i < lines.size(); i++) {
                if (i > 0) out.append(LINE);
                line(lines.get(i));
            }
            out.append(FIELD);
            return this;
        }

        Fields runs(List<Run> line) {
            line(line);
            out.append(FIELD);
            return this;
        }

        private void line(List<Run> line) {
            for (int i = 0; i < line.size(); i++) {
                if (i > 0) out.append(RUN);
                out.append(line.get(i).rgb).append(COLOR);
                text(line.get(i).display);
            }
        }

        private void text(String text) {
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                out.append(c < ' ' ? ' ' : c);
            }
        }

        void end(int start) {
            out.append(THING);
            if (out.length() > FULL) out.setLength(start);
        }
    }

    /**
     * Apply what was recorded.
     *
     * <p>This runs before anything is drawn, so that nothing is left from before a jump.
     */
    static void follow() {
        if (!ReplayState.active) {
            if (following) clear();
            following = false;
            return;
        }
        if (!following || generation != ReplayState.generation) {
            following = true;
            generation = ReplayState.generation;
            clear();
        } else if (revision == HudValues.revision && hidden == ReplayMods.hidden()) return;
        revision = HudValues.revision;
        hidden = ReplayMods.hidden();
        for (int i = 0; i < FAMILIES; i++) {
            String value = HudValues.replayed(FIRST + i), mod = value == null ? null : mod(FIRST + i);
            if (mod != null) {
                ReplayMods.add(mod, true);
                if (hidden.contains(mod)) value = null;
            }
            long since = HudValues.startMillis(FIRST + i);
            if (value == applied[i] && (value == null || since == appliedAt[i])) continue;
            applied[i] = value;
            appliedAt[i] = since;
            try {
                apply(FIRST + i, value == null ? "" : value, HudValues.gameMillis() - since);
            } catch (RuntimeException damaged) {
                // these texts come from a file
                apply(FIRST + i, "", 0);
            }
        }
    }

    /**
     * Returns the mod in the menu that draws a kind, if it is on.
     */
    private static String mod(int id) {
        if (id == HudValues.WAYPOINTS) return EnvoySettings.waypoints ? "Waypoints" : null;
        return (id == HudValues.TEAM || id == HudValues.PARTY) && EnvoySettings.teamView ? "Team View" : null;
    }

    private static void clear() {
        for (int i = 0; i < FAMILIES; i++) {
            applied[i] = null;
            apply(FIRST + i, "", 0);
        }
        WaypointState.resetConnection();
        TeamState.reset();
    }

    private static void apply(int id, String value, long age) {
        List<String[]> things = things(value);
        switch (id) {
            case HudValues.WAYPOINTS: {
                List<WaypointState.Waypoint> all = new ArrayList<>();
                for (String[] f : things) {
                    int flags = whole(f[4]);
                    WaypointState.Style style = null;
                    if (f.length > 9) {
                        int s = whole(f[6]);
                        style = new WaypointState.Style((s & 1) != 0, (s & 2) != 0, (s & 4) != 0, (s & 8) != 0, (s & 16) != 0,
                            (s & 32) != 0, (float) number(f[7]), (float) number(f[8]), (float) number(f[9]));
                    }
                    all.add(new WaypointState.Waypoint(f[5], whole(f[0]), number(f[1]), whole(f[2]), whole(f[3]), (flags & 1) != 0,
                        style, false, true, null, (flags & 2) != 0));
                }
                WaypointState.replay(all);
                break;
            }
            case HudValues.TEAM: {
                List<TeamState.Update> all = new ArrayList<>();
                boolean nimbus = false;
                for (String[] f : things) {
                    int flags = whole(f[4]);
                    nimbus = (flags & 2) != 0;
                    all.add(new TeamState.Update(uuid(f[0]), number(f[1]), number(f[2]), number(f[3]), null, (flags & 1) != 0,
                        whole(f[5]), runs(f[6])));
                }
                TeamState.update(all, nimbus);
                break;
            }
            case HudValues.PARTY: {
                Set<String> team = new HashSet<>(), party = new HashSet<>();
                for (String[] f : things) (f[0].equals("1") ? team : party).add(f[1]);
                HypixelTeamClient.replay(team, party);
                break;
            }
            case HudValues.BEAMS:
                BeamState.resetAll();
                for (int i = 0; i < things.size(); i++) {
                    String[] f = things.get(i);
                    BeamState.display(String.valueOf(i), new BeamState.Beam(whole(f[0]), whole(f[1]), whole(f[2]), whole(f[3])));
                }
                break;
            case HudValues.BORDERS: {
                Map<String, BorderState.Border> all = new HashMap<>();
                for (String[] f : things) {
                    double[] from = new double[4], to = new double[4];
                    for (int i = 0; i < 4; i++) {
                        from[i] = number(f[i]);
                        to[i] = number(f[i + 4]);
                    }
                    long start = HudValues.gameMillis() - age + Long.parseLong(f[8]);
                    all.put(String.valueOf(all.size()), new BorderState.Border(from, to, start, Math.max(0, Long.parseLong(f[9])), whole(f[10])));
                }
                BorderState.replay(all);
                break;
            }
            case HudValues.HOLOGRAMS:
                HologramState.resetAll();
                for (int i = 0; i < things.size(); i++) {
                    String[] f = things.get(i);
                    int flags = whole(f[3]);
                    HologramState.display(String.valueOf(i), new HologramState.Hologram(number(f[0]), number(f[1]), number(f[2]),
                        lines(f[4], f[5]), (flags & 1) != 0, (flags & 2) != 0, (flags & 4) != 0));
                }
                break;
            case HudValues.NAMETAGS:
                NametagState.resetAll();
                for (String[] f : things) NametagState.override(uuid(f[0]), lines(f[1], f[2]));
                break;
            case HudValues.FIRE:
                ColoredFireState.resetAll();
                for (String[] f : things) ColoredFireState.override(uuid(f[0]), whole(f[1]));
                break;
            case HudValues.TNT:
                TntCountdownState.clear();
                for (String[] f : things) TntCountdownState.add(new TntCountdownState.Countdown(whole(f[0]), f[1].isEmpty() ? null : uuid(f[1]),
                    HudValues.gameMillis() - age + Long.parseLong(f[2]), Long.parseLong(f[3])));
                break;
            default:
                CooldownState.resetAll();
                for (String[] f : things) {
                    Item item = Item.getItemById(whole(f[2]));
                    CooldownState.display(f[8], Long.parseLong(f[1]), item == null || whole(f[2]) == 0 ? null : new ItemStack(item, 1, whole(f[3])),
                        whole(f[4]), whole(f[5]), whole(f[6]), whole(f[7]), age - Long.parseLong(f[0]));
                }
        }
    }

    private static List<String[]> things(String value) {
        if (value.isEmpty()) return Collections.emptyList();
        List<String[]> all = new ArrayList<>();
        for (String thing : value.split("\n")) all.add(thing.split("\t", -1));
        return all;
    }

    private static int whole(String text) { return Integer.parseInt(text); }

    private static double number(String text) {
        double number = Double.parseDouble(text);
        if (Double.isNaN(number) || Double.isInfinite(number)) throw new NumberFormatException(text);
        return number;
    }

    private static UUID uuid(String text) {
        int middle = text.indexOf(' ');
        return new UUID(Long.parseLong(text.substring(0, middle)), Long.parseLong(text.substring(middle + 1)));
    }

    private static List<List<Run>> lines(String count, String text) {
        List<List<Run>> lines = new ArrayList<>();
        // having no lines hides the name, which is different from one empty line
        if (!count.equals("0")) for (String line : text.split(String.valueOf(LINE), -1)) lines.add(runs(line));
        return lines;
    }

    private static List<Run> runs(String line) {
        List<Run> runs = new ArrayList<>();
        if (!line.isEmpty()) for (String run : line.split(String.valueOf(RUN), -1)) {
            int color = run.indexOf(COLOR);
            runs.add(new Run(run.substring(color + 1), whole(run.substring(0, color))));
        }
        return runs;
    }
}
