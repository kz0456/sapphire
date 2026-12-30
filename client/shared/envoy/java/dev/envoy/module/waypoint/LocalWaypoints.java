package dev.envoy.module.waypoint;

import dev.sapphire.replay.ReplayState;
import dev.sapphire.text.T;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.envoy.Envoy;
import dev.envoy.EnvoySettings;
import dev.envoy.platform.WaypointPlatform;
import net.minecraft.client.Minecraft;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The waypoints of the player, saved by server and dimension.
 */
public final class LocalWaypoints {
    public enum Kind { PERSONAL, QUICK, DEATH }

    public static final class Waypoint {
        public String id;
        public String name;
        public int x;
        public int y;
        public int z;
        public int colorArgb;
        public boolean visible;
        public int dimension;
        public long createdTime;
        private Kind kind;
        String world;
        private String groupId;
        public WaypointAppearance appearance;

        public Waypoint() { }

        public Waypoint(String id, String name, int x, int y, int z, int colorArgb,
                        boolean visible, int dimension, long createdTime, Kind kind) {
            this.id = id;
            this.name = name;
            this.x = x;
            this.y = y;
            this.z = z;
            this.colorArgb = colorArgb;
            this.visible = visible;
            this.dimension = dimension;
            this.createdTime = createdTime;
            this.kind = kind;
        }

        public Waypoint copy() {
            Waypoint copy = new Waypoint(id, name, x, y, z, colorArgb, visible, dimension, createdTime, kind);
            copy.world = world;
            copy.groupId = groupId;
            copy.appearance = appearance == null ? null : appearance.copy();
            return copy;
        }

        public String groupId() { return groupId; }

        public Kind kind() {
            if (kind != null) return kind;
            // waypoints saved before kinds were added only identify a death by its generated name
            return name != null && name.startsWith("Death (") ? Kind.DEATH : Kind.PERSONAL;
        }
    }

    public static final class Group {
        public String id;
        public String name;
        public boolean visible = true;
        public WaypointAppearance appearance;
        String world;

        Group copy() {
            Group copy = new Group();
            copy.id = id;
            copy.name = name;
            copy.visible = visible;
            copy.world = world;
            copy.appearance = appearance == null ? null : appearance.copy();
            return copy;
        }
    }

    /* Field names are the on-disk JSON schema. */
    private static final class Data {
        Map<String, Map<String, List<Waypoint>>> servers =
            new HashMap<String, Map<String, List<Waypoint>>>();
        Map<String, Map<String, Group>> groups = new HashMap<String, Map<String, Group>>();
    }

    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private static Data data = new Data();
    private static File file;
    private static MarkerSnapshot markers;

    /**
     * The markers of one server and dimension.
     *
     * <p>Saving or reloading its source list makes them outdated.
     */
    private static final class MarkerSnapshot {
        final List<Waypoint> source;
        final String world;
        final boolean deaths, textShadow;
        final List<WaypointState.Waypoint> visible;

        MarkerSnapshot(List<Waypoint> source, String world, boolean deaths, boolean textShadow,
                       List<WaypointState.Waypoint> visible) {
            this.source = source;
            this.world = world;
            this.deaths = deaths;
            this.textShadow = textShadow;
            this.visible = Collections.unmodifiableList(visible);
        }
    }

    private LocalWaypoints() { }

    public static synchronized void init(File configDir) {
        file = new File(new File(configDir, "envoy"), "waypoints.json");
        load();
    }

    public static synchronized void load() {
        markers = null;
        data = readStore();
    }

    private static Data readStore() {
        if (file == null || !file.isFile()) return new Data();
        try (FileReader reader = new FileReader(file)) {
            Data parsed = JSON.fromJson(reader, Data.class);
            if (parsed == null || parsed.servers == null) return new Data();
            if (parsed.groups == null) parsed.groups = new HashMap<String, Map<String, Group>>();
            return parsed;
        } catch (Exception failure) {
            Envoy.LOGGER.warn("[Waypoints] corrupt store; backing it up and starting empty", failure);
            backupBrokenStore();
            return new Data();
        }
    }

    private static void backupBrokenStore() {
        try {
            Files.copy(file.toPath(), new File(file.getPath() + ".bak").toPath(),
                StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception failure) {
            Envoy.LOGGER.warn("[Waypoints] could not create backup: {}", failure.toString());
        }
    }

    public static synchronized void save() {
        markers = null;
        if (file == null) return;
        File parent = file.getParentFile();
        if (parent != null) parent.mkdirs();
        File staging = new File(file.getPath() + ".tmp");
        if (!writeStagingFile(staging)) return;
        try {
            try {
                Files.move(staging.toPath(), file.toPath(),
                    StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException | FileAlreadyExistsException unsupported) {
                Files.move(staging.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception failure) {
            Envoy.LOGGER.warn("[Waypoints] could not replace store: {}", failure.toString());
        }
    }

    private static boolean writeStagingFile(File staging) {
        try (FileWriter writer = new FileWriter(staging)) {
            JSON.toJson(data, writer);
            return true;
        } catch (Exception failure) {
            Envoy.LOGGER.warn("[Waypoints] could not write: {}", failure.toString());
            return false;
        }
    }

    public static synchronized Waypoint add(String name, int x, int y, int z, int colorArgb) {
        return add(name, x, y, z, colorArgb, Kind.PERSONAL);
    }

    public static synchronized Waypoint add(String name, int x, int y, int z, int colorArgb, Kind kind) {
        return add(name, x, y, z, colorArgb, kind, null, null);
    }

    public static synchronized Waypoint add(String name, int x, int y, int z, int colorArgb, Kind kind,
                                             String groupId, WaypointAppearance appearance) {
        Group group = requireGroup(groupId);
        Waypoint created = new Waypoint(UUID.randomUUID().toString(), name, x, y, z, colorArgb,
            true, currentDimension(), System.currentTimeMillis(), kind);
        created.world = currentWorld();
        created.groupId = group == null ? null : group.id;
        created.appearance = appearance == null ? null : appearance.copy();
        listForCurrentContext(true).add(created);
        save();
        return created.copy();
    }

    public static synchronized void update(Waypoint changed) {
        update(changed, changed.groupId);
    }

    public static synchronized void update(Waypoint changed, String groupId) {
        Waypoint stored = findById(changed.id);
        if (stored == null) return;
        Group group = requireGroup(groupId);
        stored.kind = stored.kind();
        stored.name = changed.name;
        stored.x = changed.x;
        stored.y = changed.y;
        stored.z = changed.z;
        stored.colorArgb = changed.colorArgb;
        stored.visible = changed.visible;
        stored.groupId = group == null ? null : group.id;
        stored.appearance = changed.appearance == null ? null : changed.appearance.copy();
        save();
    }

    public static synchronized boolean remove(String id) {
        List<Waypoint> waypoints = listForCurrentContext(false);
        for (java.util.Iterator<Waypoint> it = waypoints.iterator(); it.hasNext();) {
            Waypoint waypoint = it.next();
            if (same(waypoint.id, id) && inCurrentWorld(waypoint)) {
                it.remove();
                save();
                return true;
            }
        }
        return false;
    }

    public static synchronized boolean removeByName(String name) {
        Waypoint waypoint = findByName(name);
        return waypoint != null && remove(waypoint.id);
    }

    public static synchronized boolean toggleByName(String name) {
        Waypoint waypoint = findByName(name);
        if (waypoint == null) throw new IllegalArgumentException(T.f("No waypoint named %s", name));
        waypoint.visible = !waypoint.visible;
        save();
        return waypoint.visible;
    }

    public static synchronized void setVisible(String id, boolean visible) {
        Waypoint waypoint = findById(id);
        if (waypoint == null) return;
        waypoint.visible = visible;
        save();
    }

    /**
     * Whether a marker is visible in this world. The render pass is skipped otherwise.
     */
    public static boolean hasCurrent() {
        return !currentMarkers().isEmpty();
    }

    public static synchronized List<Waypoint> current() {
        List<Waypoint> snapshot = new ArrayList<Waypoint>();
        for (Waypoint waypoint : listForCurrentContext(false)) {
            if (inCurrentWorld(waypoint)) snapshot.add(waypoint.copy());
        }
        return snapshot;
    }

    public static synchronized List<Group> groups() {
        List<Group> snapshot = new ArrayList<Group>();
        for (Group group : groupsForCurrentServer(false).values()) {
            if (inCurrentWorld(group.world)) snapshot.add(group.copy());
        }
        return snapshot;
    }

    public static synchronized Group group(String id) {
        Group group = findGroup(id);
        return group == null ? null : group.copy();
    }

    public static synchronized String exportGroup(String id, boolean includeMembers) {
        Group group = requireGroup(id);
        String server = currentServer();
        WaypointGroupExchange.Bundle bundle = new WaypointGroupExchange.Bundle(group, exchangeServer(server));
        Map<String, List<Waypoint>> dimensions = data.servers.get(server);
        if (includeMembers && dimensions != null) {
            for (List<Waypoint> waypoints : dimensions.values())
                for (Waypoint waypoint : waypoints)
                    if (id.equals(waypoint.groupId)) bundle.members.add(new WaypointGroupExchange.Member(waypoint, bundle.server));
        }
        return WaypointGroupExchange.write(bundle);
    }

    public static synchronized int importGroups(String text) {
        List<WaypointGroupExchange.Bundle> bundles = WaypointGroupExchange.read(text, currentDimension());
        Map<String, Set<String>> known = new HashMap<String, Set<String>>();
        int changes = 0;
        for (WaypointGroupExchange.Bundle bundle : bundles) {
            String origin = importServer(bundle.server);
            if (!bundle.server.isEmpty() || bundle.members.isEmpty())
                changes += placeGroup(origin, bundle.group, true);
            for (WaypointGroupExchange.Member member : bundle.members) {
                String server = member.server.isEmpty() ? origin : importServer(member.server);
                Set<String> ids = known.computeIfAbsent(server, LocalWaypoints::waypointIds);
                if (!ids.add(member.point.id)) continue;
                changes += placeGroup(server, bundle.group, server.equals(origin));
                member.point.groupId = bundle.group.id;
                waypoints(server, member.point.dimension, true).add(member.point);
                changes++;
            }
        }
        if (changes > 0) save();
        return changes;
    }

    private static Set<String> waypointIds(String server) {
        Set<String> ids = new HashSet<String>();
        Map<String, List<Waypoint>> dimensions = data.servers.get(server);
        if (dimensions != null)
            for (List<Waypoint> waypoints : dimensions.values())
                for (Waypoint waypoint : waypoints) ids.add(waypoint.id);
        return ids;
    }

    private static int placeGroup(String server, Group group, boolean originalScope) {
        Map<String, Group> groups = groupsForServer(server, true);
        if (groups.containsKey(group.id)) return 0;
        Group copy = group.copy();
        // members on another server have worlds of their own
        if (!originalScope) copy.world = null;
        groups.put(copy.id, copy);
        return 1;
    }

    private static String importServer(String server) {
        if (server.isEmpty()) return currentServer();
        if (server.startsWith("mp:")) return "server:" + server.substring(3).toLowerCase(Locale.ROOT);
        if (server.startsWith("sp:")) {
            String local = currentServer();
            if (server.equals(exchangeServer(local))) return local;
            return "singleplayer:" + server.substring(3);
        }
        return server;
    }

    private static String exchangeServer(String server) {
        if (server.startsWith("server:")) return "mp:" + server.substring(7);
        if (server.startsWith("singleplayer:")) {
            Minecraft minecraft = Minecraft.getMinecraft();
            if (minecraft.getIntegratedServer() != null) return "sp:" + minecraft.getIntegratedServer().getWorldName();
            return "sp:" + server.substring(13);
        }
        return server;
    }

    public static synchronized Group saveGroup(Group changes) {
        String name = changes.name == null ? "" : changes.name.trim();
        if (name.isEmpty() || name.length() > 64) throw new IllegalArgumentException("Enter a group name up to 64 characters");
        Group stored = requireGroup(changes.id);
        for (Group group : groupsForCurrentServer(false).values()) {
            if (group != stored && inCurrentWorld(group.world) && name.equalsIgnoreCase(group.name)) {
                throw new IllegalArgumentException("A group with that name already exists");
            }
        }
        if (stored == null) {
            stored = new Group();
            stored.id = UUID.randomUUID().toString();
            stored.world = currentWorld();
            groupsForCurrentServer(true).put(stored.id, stored);
        }
        stored.name = name;
        stored.visible = changes.visible;
        stored.appearance = changes.appearance == null ? null : changes.appearance.copy();
        save();
        return stored.copy();
    }

    public static synchronized boolean removeGroup(String id, boolean removeMembers) {
        Group group = findGroup(id);
        if (group == null) return false;
        Map<String, List<Waypoint>> dimensions = data.servers.get(currentServer());
        if (dimensions != null) {
            for (List<Waypoint> points : dimensions.values()) {
                if (removeMembers) points.removeIf(point -> id.equals(point.groupId));
                else for (Waypoint point : points) if (id.equals(point.groupId)) point.groupId = null;
            }
        }
        groupsForCurrentServer(false).remove(id);
        save();
        return true;
    }

    public static synchronized List<WaypointState.Waypoint> currentMarkers() {
        // a replay shows the ones that were recorded
        if (data.servers.isEmpty() || ReplayState.active) return Collections.emptyList();
        String server = currentServer();
        List<Waypoint> source = waypoints(server, currentDimension(), false);
        if (source.isEmpty()) return Collections.emptyList();
        String world = currentWorld();
        boolean deaths = EnvoySettings.deathWaypoints, textShadow = EnvoySettings.waypointTextShadow;
        if (markers != null && markers.source == source && same(markers.world, world)
                && markers.deaths == deaths && markers.textShadow == textShadow) return markers.visible;

        Map<String, Group> groups = groupsForServer(server, false);
        List<WaypointState.Waypoint> snapshot = new ArrayList<WaypointState.Waypoint>();
        for (Waypoint waypoint : source) {
            if (!waypoint.visible || !inWorld(waypoint.world, world)) continue;
            if (waypoint.kind() == Kind.DEATH && !deaths) continue;
            Group group = waypoint.groupId == null ? null : groups.get(waypoint.groupId);
            if (group != null && (!group.visible || !inWorld(group.world, world))) continue;
            WaypointAppearance appearance = group != null && group.appearance != null ? group.appearance : waypoint.appearance;
            int color = appearance != null && appearance.colorArgb != null && group != null && appearance == group.appearance
                ? appearance.colorArgb : waypoint.colorArgb;
            snapshot.add(new WaypointState.Waypoint(waypoint.name, waypoint.x, waypoint.y, waypoint.z, color,
                appearance == null || appearance.beam,
                appearance == null ? null : appearance.labelStyle(textShadow), false, false, null));
        }
        markers = new MarkerSnapshot(source, world, deaths, textShadow, snapshot);
        return markers.visible;
    }

    public static synchronized void trimDeaths(int keep) {
        List<Waypoint> current = listForCurrentContext(false);
        List<Waypoint> deaths = new ArrayList<Waypoint>();
        for (Waypoint waypoint : current) {
            if (waypoint.kind() == Kind.DEATH && inCurrentWorld(waypoint)) deaths.add(waypoint);
        }
        Collections.sort(deaths, new Comparator<Waypoint>() {
            @Override public int compare(Waypoint left, Waypoint right) {
                return Long.compare(left.createdTime, right.createdTime);
            }
        });
        int excess = deaths.size() - Math.max(0, keep);
        if (excess > 0) {
            current.removeAll(deaths.subList(0, excess));
            save();
        }
    }

    private static Waypoint findById(String id) {
        for (Waypoint waypoint : listForCurrentContext(false)) {
            if (same(waypoint.id, id) && inCurrentWorld(waypoint)) return waypoint;
        }
        return null;
    }

    private static Waypoint findByName(String name) {
        for (Waypoint waypoint : listForCurrentContext(false)) {
            if (inCurrentWorld(waypoint) && name.equalsIgnoreCase(waypoint.name)) return waypoint;
        }
        return null;
    }

    private static boolean same(String left, String right) {
        return left == null ? right == null : left.equals(right);
    }

    private static Group requireGroup(String id) {
        if (id == null) return null;
        Group group = findGroup(id);
        if (group == null) throw new IllegalArgumentException("The group is no longer available");
        return group;
    }

    private static Group findGroup(String id) {
        Group group = findServerGroup(id);
        return group != null && inCurrentWorld(group.world) ? group : null;
    }

    private static Group findServerGroup(String id) {
        if (id == null) return null;
        return groupsForCurrentServer(false).get(id);
    }

    private static Map<String, Group> groupsForCurrentServer(boolean create) {
        return groupsForServer(currentServer(), create);
    }

    private static Map<String, Group> groupsForServer(String server, boolean create) {
        Map<String, Group> groups = data.groups.get(server);
        if (groups != null) return groups;
        if (!create) return Collections.emptyMap();
        groups = new LinkedHashMap<String, Group>();
        data.groups.put(server, groups);
        return groups;
    }

    private static boolean inCurrentWorld(String world) {
        return inWorld(world, currentWorld());
    }

    private static boolean inWorld(String required, String actual) {
        return required == null || required.isEmpty() || required.equals(actual);
    }

    private static boolean inCurrentWorld(Waypoint waypoint) {
        if (!inCurrentWorld(waypoint.world)) return false;
        Group group = findServerGroup(waypoint.groupId);
        return group == null || inCurrentWorld(group.world);
    }

    private static String currentWorld() {
        return WaypointState.currentWorld;
    }

    private static List<Waypoint> listForCurrentContext(boolean create) {
        return waypoints(currentServer(), currentDimension(), create);
    }

    private static List<Waypoint> waypoints(String server, int dimensionId, boolean create) {
        Map<String, List<Waypoint>> dimensions = data.servers.get(server);
        if (dimensions == null) {
            if (!create) return Collections.emptyList();
            dimensions = new HashMap<String, List<Waypoint>>();
            data.servers.put(server, dimensions);
        }
        String dimension = Integer.toString(dimensionId);
        List<Waypoint> waypoints = dimensions.get(dimension);
        if (waypoints == null) {
            if (!create) return Collections.emptyList();
            waypoints = new ArrayList<Waypoint>();
            dimensions.put(dimension, waypoints);
        }
        return waypoints;
    }

    public static String currentServer() {
        Minecraft minecraft = Minecraft.getMinecraft();
        try {
            if (minecraft.isSingleplayer() && minecraft.getIntegratedServer() != null) {
                return "singleplayer:" + minecraft.getIntegratedServer().getFolderName();
            }
            if (minecraft.getCurrentServerData() != null) {
                return "server:" + minecraft.getCurrentServerData().serverIP.toLowerCase();
            }
        } catch (Throwable failure) {
            Envoy.problem("waypoint context", failure);
        }
        return "unknown";
    }

    public static int currentDimension() {
        return WaypointPlatform.dimension(Minecraft.getMinecraft());
    }

    /**
     * Returns the name as it is shown.
     *
     * <p>A death is saved under a name we created, such as "Death (18:30)", whose word follows the language.
     */
    public static String shown(String name) {
        return name != null && name.startsWith("Death (") ? T.t("Death") + name.substring(5) : name;
    }
}
