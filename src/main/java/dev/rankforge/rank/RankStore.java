package dev.rankforge.rank;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.configuration.InvalidConfigurationException;

/**
 * Holds every rank and which players have them. Main thread only; other threads use {@link RankView}.
 * Changes take effect, and are saved, when {@link #commit()} is called.
 */
public final class RankStore {
    private final RankFiles files;
    private Map<String, Rank> ranks = new LinkedHashMap<>();
    private Map<UUID, PlayerEntry> players = new HashMap<>();
    private String defaultRank;
    private long revision;
    private Runnable onChange = () -> {};

    public RankStore(Path folder, Logger logger) {
        this.files = new RankFiles(folder, logger);
    }

    public void onChange(Runnable listener) {
        onChange = listener;
    }

    /** Reads both files. If either is broken this throws and the current data stays as it was. */
    public void load() throws IOException, InvalidConfigurationException {
        RankFiles.Contents contents = files.load();
        long now = System.currentTimeMillis();
        ranks = contents.ranks();
        players = contents.players();
        players.replaceAll((id, p) -> p.keep(g -> !g.expired(now)));
        defaultRank = contents.defaultRank();
        if (contents.firstRun()) {
            commit();
        } else {
            tidy();
            revision++;
            onChange.run();
        }
    }

    /** Call after any change to ranks or assignments: saves, and updates everyone online. */
    public void commit() {
        tidy();
        revision++;
        files.saveRanks(ranks.values(), defaultRank);
        files.savePlayers(players);
        onChange.run();
    }

    /** Drops references to ranks that no longer exist. */
    private void tidy() {
        ranks.values().forEach(r -> r.parents().removeIf(p -> !ranks.containsKey(p)));
        players.replaceAll((id, p) -> p.keep(g -> ranks.containsKey(g.rank())));
    }

    public void close() {
        files.close();
    }

    /** Goes up with every change, so the web editor can tell when it is out of date. */
    public long revision() {
        return revision;
    }

    // Ranks

    /** Null if there is no such rank. */
    public Rank rank(String id) {
        return id == null ? null : ranks.get(id);
    }

    /** Every rank, heaviest first. */
    public List<Rank> ranks() {
        return ranks.values().stream()
                .sorted(Comparator.comparingInt(Rank::weight).reversed().thenComparing(Rank::id)).toList();
    }

    public Rank defaultRank() {
        return ranks.get(defaultRank);
    }

    public void setDefaultRank(String id) {
        if (!ranks.containsKey(id)) {
            throw new IllegalArgumentException("No rank " + id);
        }
        defaultRank = id;
    }

    public void add(Rank rank) {
        ranks.put(rank.id(), rank);
    }

    public void remove(String id) {
        if (id.equals(defaultRank)) {
            throw new IllegalArgumentException("The default rank cannot be deleted");
        }
        ranks.remove(id);
    }

    public void replaceAll(Collection<Rank> newRanks, String newDefault) {
        Map<String, Rank> replacement = new LinkedHashMap<>();
        newRanks.forEach(r -> replacement.put(r.id(), r));
        if (!replacement.containsKey(newDefault)) {
            throw new IllegalArgumentException("No rank " + newDefault);
        }
        ranks = replacement;
        defaultRank = newDefault;
    }

    /** True if making {@code parent} a parent of {@code rank} would create a loop. */
    public boolean wouldLoop(String rank, String parent) {
        return reaches(parent, rank, ranks);
    }

    /** Whether {@code from} is, or inherits from, {@code target}. */
    public static boolean reaches(String from, String target, Map<String, Rank> ranks) {
        return reaches(from, target, ranks, new HashSet<>());
    }

    private static boolean reaches(String from, String target, Map<String, Rank> ranks, Set<String> seen) {
        if (from.equals(target)) {
            return true;
        }
        Rank rank = ranks.get(from);
        return rank != null && seen.add(from)
                && rank.parents().stream().anyMatch(p -> reaches(p, target, ranks, seen));
    }

    // Players

    public Map<UUID, PlayerEntry> players() {
        return Map.copyOf(players);
    }

    /** Null if they have never joined or been given a rank. */
    public PlayerEntry player(UUID id) {
        return players.get(id);
    }

    public Rank rankOf(UUID player) {
        PlayerEntry entry = players.get(player);
        Rank rank = entry == null ? null : rank(entry.rank());
        return rank == null ? defaultRank() : rank;
    }

    /** Remembers a player's current name so they can be managed while offline. Saves by itself. */
    public void seen(UUID id, String name) {
        PlayerEntry old = players.get(id);
        if (old == null || !old.name().equals(name)) {
            players.put(id, new PlayerEntry(name, old == null ? List.of() : old.grants()));
            files.savePlayers(players);
        }
    }

    /**
     * Gives a player a rank. A temporary rank sits on top of the one they have, which comes
     * back when it ends; a permanent one replaces everything.
     *
     * @param length zero for a permanent rank
     */
    public void grant(UUID player, String name, String rank, Duration length, String reason, String by) {
        long now = System.currentTimeMillis();
        List<Grant> grants = new ArrayList<>();
        grants.add(new Grant(rank, length.isZero() ? 0 : now + length.toMillis(), reason, by, now));
        PlayerEntry old = players.get(player);
        if (!length.isZero() && old != null && old.grant() != null) {
            // Giving the same rank again changes its length instead of stacking up.
            grants.addAll(old.rank().equals(rank) ? old.withoutCurrent().grants() : old.grants());
        }
        players.put(player, new PlayerEntry(name, List.copyOf(grants)));
    }

    /** Puts a player on the default rank. */
    public void clear(UUID player) {
        players.computeIfPresent(player, (id, p) -> new PlayerEntry(p.name(), List.of()));
    }

    /** Takes away a player's current rank, leaving them with the one they had before, if it was temporary. */
    public void takeCurrent(UUID player) {
        players.computeIfPresent(player, (id, p) -> p.withoutCurrent());
    }

    /**
     * Ends temporary ranks that have run out, and saves if there were any.
     *
     * @return the players whose rank changed, with the rank they lost
     */
    public Map<UUID, String> expire(long now) {
        Map<UUID, String> ended = new HashMap<>();
        boolean changed = false;
        for (Map.Entry<UUID, PlayerEntry> entry : players.entrySet()) {
            PlayerEntry before = entry.getValue();
            PlayerEntry after = before.keep(g -> !g.expired(now));
            if (after != before) {
                changed = true;
                entry.setValue(after);
                if (before.grant().expired(now)) {
                    ended.put(entry.getKey(), before.rank());
                }
            }
        }
        if (changed) {
            commit();
        }
        return ended;
    }
}
