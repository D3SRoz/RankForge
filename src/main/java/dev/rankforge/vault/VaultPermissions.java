package dev.rankforge.vault;

import dev.rankforge.player.PlayerService;
import dev.rankforge.rank.PlayerEntry;
import dev.rankforge.rank.Rank;
import dev.rankforge.rank.RankStore;
import dev.rankforge.rank.RankView;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.milkbowl.vault.permission.Permission;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/**
 * Ranks as Vault permission groups. Ranks are the same in every world, so world names are
 * ignored. Reading works from any thread; changes need the main thread.
 */
@SuppressWarnings("deprecation") // Vault still requires its old name-based methods.
final class VaultPermissions extends Permission {
    private final RankStore store;
    private final PlayerService players;

    VaultPermissions(Plugin plugin, RankStore store, PlayerService players) {
        this.plugin = plugin;
        this.store = store;
        this.players = players;
    }

    // Shared with VaultChat

    RankView view() {
        return players.view();
    }

    RankView.Entry rankOf(String player) {
        return view().rankOf(knownId(player));
    }

    boolean canChange() {
        if (Bukkit.isPrimaryThread()) {
            return true;
        }
        plugin.getLogger().warning("Ignored a rank change through Vault because it did not come from the main thread");
        return false;
    }

    /** Null if they aren't online and we have never seen them. */
    private UUID knownId(String player) {
        Player online = Bukkit.getPlayerExact(player);
        return online != null ? online.getUniqueId() : view().names().get(lower(player));
    }

    private static String lower(String text) {
        return text.toLowerCase(Locale.ROOT);
    }

    // About RankForge

    @Override
    public String getName() {
        return "RankForge";
    }

    @Override
    public boolean isEnabled() {
        return plugin.isEnabled();
    }

    @Override
    public boolean hasSuperPermsCompat() {
        return true;
    }

    @Override
    public boolean hasGroupSupport() {
        return true;
    }

    // Permissions

    @Override
    public boolean playerHas(String world, String player, String permission) {
        Player online = Bukkit.getPlayerExact(player);
        if (online != null) {
            return online.hasPermission(permission);
        }
        Boolean fromRank = rankOf(player).permissions().get(lower(permission));
        if (fromRank != null) {
            return fromRank;
        }
        UUID id = knownId(player);
        boolean op = id != null && Bukkit.getOfflinePlayer(id).isOp();
        var registered = Bukkit.getPluginManager().getPermission(permission);
        return registered == null ? op : registered.getDefault().getValue(op);
    }

    /** Permissions belong to ranks here, not to single players. */
    @Override
    public boolean playerAdd(String world, String player, String permission) {
        return false;
    }

    @Override
    public boolean playerRemove(String world, String player, String permission) {
        return false;
    }

    @Override
    public boolean groupHas(String world, String group, String permission) {
        RankView.Entry rank = view().rank(group);
        return rank != null && rank.permissions().getOrDefault(lower(permission), false);
    }

    @Override
    public boolean groupAdd(String world, String group, String permission) {
        String node = lower(permission);
        if (view().rank(group) == null || !Rank.validNode(node) || !canChange()) {
            return false;
        }
        store.rank(lower(group)).permissions().put(node, true);
        store.commit();
        return true;
    }

    @Override
    public boolean groupRemove(String world, String group, String permission) {
        if (view().rank(group) == null || !canChange()) {
            return false;
        }
        Map<String, Boolean> permissions = store.rank(lower(group)).permissions();
        if (permissions.remove(lower(permission)) == null) {
            return false;
        }
        store.commit();
        return true;
    }

    // Groups

    @Override
    public String[] getGroups() {
        return view().order().toArray(String[]::new);
    }

    @Override
    public String[] getPlayerGroups(String world, String player) {
        return rankOf(player).groups().toArray(String[]::new);
    }

    @Override
    public String getPrimaryGroup(String world, String player) {
        return rankOf(player).id();
    }

    @Override
    public boolean playerInGroup(String world, String player, String group) {
        return rankOf(player).groups().contains(lower(group));
    }

    /**
     * Players have one rank, so this replaces it. It never lowers someone: an admin
     * who buys VIP stays an admin.
     */
    @Override
    public boolean playerAddGroup(String world, String player, String group) {
        RankView.Entry wanted = view().rank(group);
        if (wanted == null || !canChange()) {
            return false;
        }
        RankView.Entry current = rankOf(player);
        if (current.groups().contains(wanted.id())) {
            return true;
        }
        if (store.rank(wanted.id()).weight() < store.rank(current.id()).weight()) {
            return false;
        }
        return assign(player, wanted.id());
    }

    private boolean assign(String player, String rank) {
        UUID id = knownId(player);
        if (id == null) {
            OfflinePlayer cached = Bukkit.getOfflinePlayerIfCached(player);
            if (cached == null) {
                return false;
            }
            id = cached.getUniqueId();
        }
        PlayerEntry entry = store.player(id);
        players.grant(id, entry != null ? entry.name() : player, rank, Duration.ZERO, "", "another plugin");
        return true;
    }

    /** Takes the rank away if it is the one they have now, leaving any rank under a temporary one. */
    @Override
    public boolean playerRemoveGroup(String world, String player, String group) {
        RankView.Entry current = rankOf(player);
        if (!current.id().equals(lower(group)) || current.id().equals(view().defaultRank()) || !canChange()) {
            return false;
        }
        UUID id = knownId(player);
        store.takeCurrent(id);
        store.commit();
        players.announce(id);
        return true;
    }
}
