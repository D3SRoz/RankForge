package dev.rankforge.rank;

import java.time.Duration;
import java.util.List;

/**
 * One time a rank was given to a player.
 *
 * @param until when it ends, in milliseconds since 1970, or 0 for a permanent rank
 * @param by    the name of whoever gave it
 * @param at    when it was given, in milliseconds since 1970
 */
public record Grant(String rank, long until, String reason, String by, long at) {
    public static final int MAX_REASON = 100;
    public static final List<String> SUGGESTED_REASONS = List.of("Promotion", "Demotion", "Purchase", "Event reward");
    public static final List<String> SUGGESTED_LENGTHS = List.of("permanent", "1h", "1d", "7d", "30d", "90d");

    public boolean temporary() {
        return until != 0;
    }

    public Duration left() {
        return Duration.ofMillis(Math.max(0, until - System.currentTimeMillis()));
    }

    boolean expired(long now) {
        return temporary() && until <= now;
    }
}
