package dev.rankforge.rank;

import dev.rankforge.util.Text;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** An unchanging copy of all rank data, safe to read from any thread. */
public record RankView(Map<String, Entry> ranks, List<String> order, String defaultRank,
                       Map<UUID, String> assigned, Map<String, UUID> names) {
    /**
     * @param prefix      written with & codes
     * @param groups      this rank, then everything it inherits from
     * @param permissions fully expanded, inherited ones included
     */
    public record Entry(String id, String prefix, Set<String> groups, Map<String, Boolean> permissions) {}

    /** @param registered every registered permission and its children */
    public static RankView of(RankStore store, Map<String, Map<String, Boolean>> registered) {
        Map<String, Entry> ranks = new HashMap<>();
        List<String> order = new ArrayList<>();
        for (Rank rank : store.ranks()) {
            Set<String> groups = new LinkedHashSet<>();
            collect(rank, store, groups);
            ranks.put(rank.id(), new Entry(rank.id(), Text.toLegacy(rank.prefix()), groups, PermissionResolver.expand(
                    PermissionResolver.inherited(rank, store::rank), registered)));
            order.add(rank.id());
        }
        Map<UUID, String> assigned = new HashMap<>();
        Map<String, UUID> names = new HashMap<>();
        store.players().forEach((id, player) -> {
            if (player.rank() != null) {
                assigned.put(id, player.rank());
            }
            names.put(player.name().toLowerCase(Locale.ROOT), id);
        });
        return new RankView(ranks, order, store.defaultRank().id(), assigned, names);
    }

    private static void collect(Rank rank, RankStore store, Set<String> groups) {
        if (rank != null && groups.add(rank.id())) {
            rank.parents().forEach(p -> collect(store.rank(p), store, groups));
        }
    }

    /** Null if there is no such rank. */
    public Entry rank(String id) {
        return id == null ? null : ranks.get(id.toLowerCase(Locale.ROOT));
    }

    /** Players we don't know have the default rank. */
    public Entry rankOf(UUID player) {
        return ranks.get(player == null ? defaultRank : assigned.getOrDefault(player, defaultRank));
    }
}
