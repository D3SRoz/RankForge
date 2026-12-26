package dev.rankforge.web;

import dev.rankforge.Rank;
import dev.rankforge.RankStore;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.permissions.Permission;

/** What the web page reads and writes. Main thread only. */
final class EditorApi {
    record RankData(String id, String name, String prefix, int weight, String icon, List<String> parents,
                    Map<String, Boolean> permissions) {}

    record PlayerData(String id, String name, String rank) {}

    record KnownPermission(String name, String description) {}

    record State(long revision, String user, long expiresAt, String defaultRank, List<RankData> ranks,
                 List<PlayerData> players, List<KnownPermission> known, List<String> icons) {}

    /** {@code players} holds only changed players; an empty rank means the default rank. */
    record Save(long revision, String defaultRank, List<RankData> ranks, Map<String, String> players) {}

    /** The request was understood but can't be applied. */
    static final class Rejected extends Exception {
        final int status;

        Rejected(int status, String message) {
            super(message);
            this.status = status;
        }
    }

    private static final int MAX_RANKS = 500;
    private static final int MAX_PERMISSIONS = 5000;

    private final RankStore store;

    EditorApi(RankStore store) {
        this.store = store;
    }

    State state(WebSessions.Session session) {
        List<RankData> ranks = store.ranks().stream().map(r -> new RankData(r.id, r.displayName, r.prefix, r.weight(),
                r.icon.name(), List.copyOf(r.parents), new LinkedHashMap<>(r.permissions))).toList();
        List<PlayerData> players = store.players().entrySet().stream()
                .map(e -> new PlayerData(e.getKey().toString(), e.getValue().name(),
                        Objects.requireNonNullElse(e.getValue().rank(), "")))
                .sorted((a, b) -> a.name().compareToIgnoreCase(b.name())).toList();
        List<KnownPermission> known = Bukkit.getPluginManager().getPermissions().stream()
                .filter(p -> !p.getName().startsWith("rankforge.internal."))
                .map(EditorApi::known).sorted((a, b) -> a.name().compareTo(b.name())).toList();
        List<String> icons = java.util.Arrays.stream(Material.values())
                .filter(m -> !m.isLegacy() && m.isItem() && !m.isAir()).map(Material::name).sorted().toList();
        return new State(store.revision(), session.userName(), session.expiresAt(), store.defaultRank().id, ranks,
                players, known, icons);
    }

    private static KnownPermission known(Permission permission) {
        return new KnownPermission(permission.getName().toLowerCase(Locale.ROOT),
                Objects.requireNonNullElse(permission.getDescription(), ""));
    }

    /** Checks everything first, so a bad request changes nothing. */
    void save(Save save) throws Rejected {
        require(save != null && save.ranks() != null && save.players() != null, "The request is incomplete.");
        if (save.revision() != store.revision()) {
            throw new Rejected(409, "Ranks were changed somewhere else while you were editing.");
        }
        require(save.ranks().size() <= MAX_RANKS, "That's more than " + MAX_RANKS + " ranks.");

        Map<String, Rank> ranks = new LinkedHashMap<>();
        for (RankData data : save.ranks()) {
            Rank rank = read(data);
            require(ranks.put(rank.id, rank) == null, "There are two ranks called " + rank.id + ".");
        }
        require(save.defaultRank() != null && ranks.containsKey(save.defaultRank()), "Choose a default rank.");
        for (Rank rank : ranks.values()) {
            for (String parent : rank.parents) {
                require(ranks.containsKey(parent), rank.id + " inherits from a rank that doesn't exist.");
                require(!RankStore.reaches(parent, rank.id, ranks, new java.util.HashSet<>()),
                        rank.id + " can't inherit from " + parent + " because that makes a loop.");
            }
        }

        Map<UUID, String> assignments = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : save.players().entrySet()) {
            UUID id;
            try {
                id = UUID.fromString(entry.getKey());
            } catch (IllegalArgumentException e) {
                throw new Rejected(400, "Unknown player.");
            }
            String rank = entry.getValue();
            require(store.player(id) != null, "Unknown player.");
            require(rank != null && (rank.isEmpty() || ranks.containsKey(rank)), "A player's rank doesn't exist.");
            assignments.put(id, rank.isEmpty() ? null : rank);
        }

        store.replaceAll(ranks.values(), save.defaultRank());
        assignments.forEach((id, rank) -> store.assign(id, store.player(id).name(), rank));
        store.commit();
    }

    private static Rank read(RankData data) throws Rejected {
        require(data != null && Rank.validId(data.id()), "A rank has an invalid ID.");
        String id = data.id();
        require(data.name() != null && !data.name().isBlank() && data.name().length() <= 64,
                id + " needs a name of up to 64 characters.");
        require(data.prefix() != null && data.prefix().length() <= 128, id + " has a prefix over 128 characters.");
        require(data.weight() >= 0 && data.weight() <= Rank.MAX_WEIGHT,
                id + " needs a weight from 0 to " + Rank.MAX_WEIGHT + ".");
        Material icon = data.icon() == null ? null : Material.matchMaterial(data.icon());
        require(icon != null && icon.isItem() && !icon.isAir(), id + " has an unknown icon.");
        require(data.parents() != null && data.permissions() != null, "The request is incomplete.");
        require(data.permissions().size() <= MAX_PERMISSIONS, id + " has too many permissions.");

        Rank rank = new Rank(id);
        rank.displayName = data.name();
        rank.prefix = data.prefix();
        rank.weight(data.weight());
        rank.icon = icon;
        for (String parent : data.parents()) {
            require(parent != null, "The request is incomplete.");
            rank.parents.add(parent);
        }
        for (Map.Entry<String, Boolean> entry : data.permissions().entrySet()) {
            String node = entry.getKey().toLowerCase(Locale.ROOT);
            require(Rank.validNode(node) && entry.getValue() != null, id + " has an invalid permission: " + node);
            rank.permissions.put(node, entry.getValue());
        }
        return rank;
    }

    private static void require(boolean ok, String message) throws Rejected {
        if (!ok) {
            throw new Rejected(400, message);
        }
    }
}
