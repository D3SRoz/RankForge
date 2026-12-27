package dev.rankforge.web;

import dev.rankforge.player.PlayerService;
import dev.rankforge.player.RegisteredPermissions;
import dev.rankforge.rank.Grant;
import dev.rankforge.rank.PlayerEntry;
import dev.rankforge.rank.Rank;
import dev.rankforge.rank.RankStore;
import dev.rankforge.util.Durations;
import dev.rankforge.web.EditorData.KnownPermission;
import dev.rankforge.web.EditorData.PlayerChange;
import dev.rankforge.web.EditorData.PlayerData;
import dev.rankforge.web.EditorData.RankData;
import dev.rankforge.web.EditorData.Save;
import dev.rankforge.web.EditorData.State;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.bukkit.Material;
import org.bukkit.permissions.Permission;

/** What the web page reads and writes. Main thread only. */
final class EditorApi {
    private static final int MAX_RANKS = 500;
    private static final int MAX_PERMISSIONS = 5000;
    private static final String INCOMPLETE = "The request is incomplete.";

    private final RankStore store;
    private final PlayerService players;

    EditorApi(RankStore store, PlayerService players) {
        this.store = store;
        this.players = players;
    }

    // Reading

    State state(WebSessions.Session session) {
        List<RankData> ranks = store.ranks().stream().map(EditorApi::describe).toList();
        List<PlayerData> known = store.players().entrySet().stream()
                .map(e -> describe(e.getKey(), e.getValue()))
                .sorted(Comparator.comparing(PlayerData::name, String.CASE_INSENSITIVE_ORDER)).toList();
        List<KnownPermission> permissions = RegisteredPermissions.all().stream()
                .map(EditorApi::describe).sorted(Comparator.comparing(KnownPermission::name)).toList();
        List<String> icons = Arrays.stream(Material.values())
                .filter(m -> !m.isLegacy() && m.isItem() && !m.isAir()).map(Material::name).sorted().toList();
        return new State(store.revision(), session.userName(), session.expiresAt(), store.defaultRank().id(), ranks,
                known, permissions, icons);
    }

    private static RankData describe(Rank rank) {
        return new RankData(rank.id(), rank.displayName(), rank.prefix(), rank.weight(), rank.icon().name(),
                List.copyOf(rank.parents()), new LinkedHashMap<>(rank.permissions()));
    }

    private static PlayerData describe(UUID id, PlayerEntry entry) {
        Grant grant = entry.grant();
        return grant == null ? new PlayerData(id.toString(), entry.name(), "", 0, "", "")
                : new PlayerData(id.toString(), entry.name(), grant.rank(), grant.until(), grant.reason(), grant.by());
    }

    private static KnownPermission describe(Permission permission) {
        return new KnownPermission(permission.getName().toLowerCase(Locale.ROOT),
                Objects.requireNonNullElse(permission.getDescription(), ""));
    }

    // Saving

    /** Checks everything first, so a bad request changes nothing. */
    void save(Save save, String user) throws RequestException {
        require(save != null && save.ranks() != null && save.players() != null, INCOMPLETE);
        if (save.revision() != store.revision()) {
            throw new RequestException(409, "Ranks were changed somewhere else while you were editing.");
        }
        Map<String, Rank> ranks = readRanks(save);
        Map<UUID, PlayerChange> changes = readChanges(save.players(), ranks);

        store.replaceAll(ranks.values(), save.defaultRank());
        changes.forEach((id, change) -> apply(id, change, user));
        store.commit();
        changes.keySet().forEach(players::announce);
    }

    private void apply(UUID id, PlayerChange change, String user) {
        if (change.rank().isEmpty()) {
            store.clear(id);
            return;
        }
        String reason = players.reasonOrUsual(change.reason(), id, store.rank(change.rank()));
        store.grant(id, store.player(id).name(), change.rank(), Durations.parse(change.length()), reason, user);
    }

    private static Map<String, Rank> readRanks(Save save) throws RequestException {
        require(save.ranks().size() <= MAX_RANKS, "That's more than " + MAX_RANKS + " ranks.");
        Map<String, Rank> ranks = new LinkedHashMap<>();
        for (RankData data : save.ranks()) {
            Rank rank = readRank(data);
            require(ranks.put(rank.id(), rank) == null, "There are two ranks called " + rank.id() + ".");
        }
        require(save.defaultRank() != null && ranks.containsKey(save.defaultRank()), "Choose a default rank.");
        for (Rank rank : ranks.values()) {
            for (String parent : rank.parents()) {
                require(ranks.containsKey(parent), rank.id() + " inherits from a rank that doesn't exist.");
                require(!RankStore.reaches(parent, rank.id(), ranks),
                        rank.id() + " can't inherit from " + parent + " because that makes a loop.");
            }
        }
        return ranks;
    }

    private static Rank readRank(RankData data) throws RequestException {
        require(data != null && Rank.validId(data.id()), "A rank has an invalid ID.");
        String id = data.id();
        require(data.name() != null && !data.name().isBlank() && data.name().length() <= Rank.MAX_NAME,
                id + " needs a name of up to " + Rank.MAX_NAME + " characters.");
        require(data.prefix() != null && data.prefix().length() <= Rank.MAX_PREFIX,
                id + " has a prefix over " + Rank.MAX_PREFIX + " characters.");
        require(data.weight() >= 0 && data.weight() <= Rank.MAX_WEIGHT,
                id + " needs a weight from 0 to " + Rank.MAX_WEIGHT + ".");
        Material icon = Rank.parseIcon(data.icon());
        require(icon != null, id + " has an unknown icon.");
        require(data.parents() != null && data.permissions() != null, INCOMPLETE);
        require(data.permissions().size() <= MAX_PERMISSIONS, id + " has too many permissions.");

        Rank rank = new Rank(id);
        rank.setDisplayName(data.name());
        rank.setPrefix(data.prefix());
        rank.setWeight(data.weight());
        rank.setIcon(icon);
        for (String parent : data.parents()) {
            require(parent != null, INCOMPLETE);
            rank.parents().add(parent);
        }
        for (Map.Entry<String, Boolean> entry : data.permissions().entrySet()) {
            String node = entry.getKey().toLowerCase(Locale.ROOT);
            require(Rank.validNode(node) && entry.getValue() != null, id + " has an invalid permission: " + node);
            rank.permissions().put(node, entry.getValue());
        }
        return rank;
    }

    private Map<UUID, PlayerChange> readChanges(Map<String, PlayerChange> data, Map<String, Rank> ranks)
            throws RequestException {
        Map<UUID, PlayerChange> changes = new LinkedHashMap<>();
        for (Map.Entry<String, PlayerChange> entry : data.entrySet()) {
            UUID id = readId(entry.getKey());
            PlayerChange change = entry.getValue();
            require(store.player(id) != null, "Unknown player.");
            String name = store.player(id).name();
            require(change != null && change.rank() != null && change.length() != null && change.reason() != null,
                    INCOMPLETE);
            require(change.rank().isEmpty() || ranks.containsKey(change.rank()), name + "'s rank doesn't exist.");
            require(Durations.parse(change.length()) != null, name + ": " + Durations.HELP);
            require(change.reason().length() <= Grant.MAX_REASON,
                    name + ": keep the reason under " + Grant.MAX_REASON + " characters.");
            changes.put(id, change);
        }
        return changes;
    }

    private static UUID readId(String text) throws RequestException {
        try {
            return UUID.fromString(text);
        } catch (IllegalArgumentException e) {
            throw new RequestException(400, "Unknown player.");
        }
    }

    private static void require(boolean ok, String message) throws RequestException {
        if (!ok) {
            throw new RequestException(400, message);
        }
    }
}
