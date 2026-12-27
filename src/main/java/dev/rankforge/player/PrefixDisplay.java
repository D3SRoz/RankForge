package dev.rankforge.player;

import dev.rankforge.rank.Rank;
import dev.rankforge.util.Text;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

/** Shows rank prefixes in the tab list and above heads, and remembers them for chat. */
final class PrefixDisplay {
    private static final String TEAM = "rf_";

    private final Plugin plugin;
    /** Read from the chat thread. */
    private final Map<UUID, Component> prefixes = new ConcurrentHashMap<>();

    PrefixDisplay(Plugin plugin) {
        this.plugin = plugin;
    }

    /** Safe from any thread. */
    Component prefixOf(Player player) {
        return prefixes.getOrDefault(player.getUniqueId(), Component.empty());
    }

    void show(Player player, Rank rank) {
        Component prefix = Text.parse(rank.prefix());
        prefixes.put(player.getUniqueId(), prefix);
        if (usesTabList()) {
            player.playerListName(Component.textOfChildren(prefix, Component.text(player.getName())));
        }
        if (usesNameTags()) {
            Team team = team(rank);
            team.prefix(prefix);
            team.addEntry(player.getName());
        }
    }

    void forget(Player player) {
        prefixes.remove(player.getUniqueId());
    }

    void resetTabName(Player player) {
        if (usesTabList()) {
            player.playerListName(null);
        }
    }

    void removeNameTags() {
        if (!usesNameTags()) {
            return;
        }
        for (Team team : List.copyOf(scoreboard().getTeams())) {
            if (team.getName().startsWith(TEAM)) {
                team.unregister();
            }
        }
    }

    private static Team team(Rank rank) {
        // The tab list sorts by team name, so heavier ranks need smaller numbers.
        String name = TEAM + String.format("%04d", Rank.MAX_WEIGHT - rank.weight()) + "_" + rank.id();
        Team team = scoreboard().getTeam(name);
        return team != null ? team : scoreboard().registerNewTeam(name);
    }

    private static Scoreboard scoreboard() {
        return Bukkit.getScoreboardManager().getMainScoreboard();
    }

    private boolean usesTabList() {
        return plugin.getConfig().getBoolean("tab-list");
    }

    private boolean usesNameTags() {
        return plugin.getConfig().getBoolean("name-tags");
    }
}
