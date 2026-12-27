package dev.rankforge.web;

import java.util.List;
import java.util.Map;

/** The JSON passed between the web page and the server. Field names must match the page's scripts. */
final class EditorData {
    private EditorData() {}

    /** Everything the page shows. */
    record State(long revision, String user, long expiresAt, String defaultRank, List<RankData> ranks,
                 List<PlayerData> players, List<KnownPermission> known, List<String> icons) {}

    /** {@code players} holds only changed players, by ID. */
    record Save(long revision, String defaultRank, List<RankData> ranks, Map<String, PlayerChange> players) {}

    record RankData(String id, String name, String prefix, int weight, String icon, List<String> parents,
                    Map<String, Boolean> permissions) {}

    /** {@code until} is 0 for a permanent rank. */
    record PlayerData(String id, String name, String rank, long until, String reason, String by) {}

    /** An empty {@code rank} means the default rank. {@code length} is text such as 30d; empty means permanent. */
    record PlayerChange(String rank, String length, String reason) {}

    record KnownPermission(String name, String description) {}
}
