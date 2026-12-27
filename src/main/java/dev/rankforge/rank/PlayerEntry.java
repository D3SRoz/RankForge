package dev.rankforge.rank;

import java.util.List;
import java.util.function.Predicate;

/**
 * What we know about a player. The first grant is their rank now, and the rest are what
 * they go back to as temporary ones end. No grants means the default rank.
 */
public record PlayerEntry(String name, List<Grant> grants) {
    /** The current grant, or null if they have the default rank. */
    public Grant grant() {
        return grants.isEmpty() ? null : grants.getFirst();
    }

    /** The current rank's ID, or null if they have the default rank. */
    public String rank() {
        return grants.isEmpty() ? null : grants.getFirst().rank();
    }

    /** Returns this same object if every grant passes the test. */
    PlayerEntry keep(Predicate<Grant> test) {
        return grants.stream().allMatch(test) ? this : new PlayerEntry(name, grants.stream().filter(test).toList());
    }

    PlayerEntry withoutCurrent() {
        return grants.isEmpty() ? this : new PlayerEntry(name, List.copyOf(grants.subList(1, grants.size())));
    }
}
