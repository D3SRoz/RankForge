package dev.rankforge;

import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.milkbowl.vault.chat.Chat;
import net.milkbowl.vault.permission.Permission;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.ServicePriority;

/**
 * Lets other plugins use ranks through Vault. Ranks are the same in every world, so
 * world names are ignored. Reading works from any thread; changes need the main thread.
 */
@SuppressWarnings("deprecation") // Vault still requires its old name-based methods.
final class VaultHook {
    private VaultHook() {}

    static void register(RankForgePlugin plugin, RankStore store, PlayerService players) {
        Permissions permissions = new Permissions(plugin, store, players);
        var services = Bukkit.getServicesManager();
        services.register(Permission.class, permissions, plugin, ServicePriority.High);
        services.register(Chat.class, new Prefixes(permissions), plugin, ServicePriority.High);
        plugin.getLogger().info("Connected to Vault");
    }

    private static final class Permissions extends Permission {
        private final RankForgePlugin owner;
        private final RankStore store;
        private final PlayerService players;

        Permissions(RankForgePlugin owner, RankStore store, PlayerService players) {
            this.plugin = owner;
            this.owner = owner;
            this.store = store;
            this.players = players;
        }

        RankView view() {
            return players.view();
        }

        RankView.Entry rankOf(String name) {
            Player online = Bukkit.getPlayerExact(name);
            return view().rankOf(online != null ? online.getUniqueId() : view().names().get(name.toLowerCase(Locale.ROOT)));
        }

        boolean canChange() {
            if (Bukkit.isPrimaryThread()) {
                return true;
            }
            owner.getLogger().warning("Ignored a rank change through Vault because it did not come from the main thread");
            return false;
        }

        private boolean assign(String name, String rank) {
            UUID id;
            Player online = Bukkit.getPlayerExact(name);
            if (online != null) {
                id = online.getUniqueId();
            } else {
                id = view().names().get(name.toLowerCase(Locale.ROOT));
                if (id == null) {
                    OfflinePlayer cached = Bukkit.getOfflinePlayerIfCached(name);
                    if (cached == null) {
                        return false;
                    }
                    id = cached.getUniqueId();
                }
            }
            players.grant(id, store.player(id) != null ? store.player(id).name() : name, rank, Duration.ZERO, "",
                    "another plugin");
            return true;
        }

        @Override
        public String getName() {
            return "RankForge";
        }

        @Override
        public boolean isEnabled() {
            return owner.isEnabled();
        }

        @Override
        public boolean hasSuperPermsCompat() {
            return true;
        }

        @Override
        public boolean hasGroupSupport() {
            return true;
        }

        @Override
        public boolean playerHas(String world, String player, String permission) {
            Player online = Bukkit.getPlayerExact(player);
            if (online != null) {
                return online.hasPermission(permission);
            }
            Boolean fromRank = rankOf(player).permissions().get(permission.toLowerCase(Locale.ROOT));
            if (fromRank != null) {
                return fromRank;
            }
            UUID id = view().names().get(player.toLowerCase(Locale.ROOT));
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
            return rank != null && rank.permissions().getOrDefault(permission.toLowerCase(Locale.ROOT), false);
        }

        @Override
        public boolean groupAdd(String world, String group, String permission) {
            String node = permission.toLowerCase(Locale.ROOT);
            if (view().rank(group) == null || !Rank.validNode(node) || !canChange()) {
                return false;
            }
            store.rank(group.toLowerCase(Locale.ROOT)).permissions.put(node, true);
            store.commit();
            return true;
        }

        @Override
        public boolean groupRemove(String world, String group, String permission) {
            if (view().rank(group) == null || !canChange()) {
                return false;
            }
            Map<String, Boolean> permissions = store.rank(group.toLowerCase(Locale.ROOT)).permissions;
            if (permissions.remove(permission.toLowerCase(Locale.ROOT)) == null) {
                return false;
            }
            store.commit();
            return true;
        }

        @Override
        public boolean playerInGroup(String world, String player, String group) {
            return rankOf(player).groups().contains(group.toLowerCase(Locale.ROOT));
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

        /** Takes the rank away if it is the one they have now, leaving any rank under a temporary one. */
        @Override
        public boolean playerRemoveGroup(String world, String player, String group) {
            RankView.Entry current = rankOf(player);
            if (!current.id().equals(group.toLowerCase(Locale.ROOT)) || current.id().equals(view().defaultRank())
                    || !canChange()) {
                return false;
            }
            Player online = Bukkit.getPlayerExact(player);
            UUID id = online != null ? online.getUniqueId() : view().names().get(player.toLowerCase(Locale.ROOT));
            store.takeCurrent(id);
            store.commit();
            players.announce(id);
            return true;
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
        public String[] getGroups() {
            return view().order().toArray(String[]::new);
        }
    }

    /** Ranks have prefixes only, so suffixes and custom values are always empty. */
    private static final class Prefixes extends Chat {
        private final Permissions permissions;

        Prefixes(Permissions permissions) {
            super(permissions);
            this.permissions = permissions;
        }

        @Override
        public String getName() {
            return "RankForge";
        }

        @Override
        public boolean isEnabled() {
            return permissions.isEnabled();
        }

        @Override
        public String getPlayerPrefix(String world, String player) {
            return permissions.rankOf(player).prefix();
        }

        @Override
        public void setPlayerPrefix(String world, String player, String prefix) {}

        @Override
        public String getPlayerSuffix(String world, String player) {
            return "";
        }

        @Override
        public void setPlayerSuffix(String world, String player, String suffix) {}

        @Override
        public String getGroupPrefix(String world, String group) {
            RankView.Entry rank = permissions.view().rank(group);
            return rank == null ? "" : rank.prefix();
        }

        @Override
        public void setGroupPrefix(String world, String group, String prefix) {
            if (permissions.view().rank(group) != null && prefix != null && prefix.length() <= 128 && permissions.canChange()) {
                permissions.store.rank(group.toLowerCase(Locale.ROOT)).prefix = prefix;
                permissions.store.commit();
            }
        }

        @Override
        public String getGroupSuffix(String world, String group) {
            return "";
        }

        @Override
        public void setGroupSuffix(String world, String group, String suffix) {}

        @Override
        public int getPlayerInfoInteger(String world, String player, String node, int defaultValue) {
            return defaultValue;
        }

        @Override
        public void setPlayerInfoInteger(String world, String player, String node, int value) {}

        @Override
        public int getGroupInfoInteger(String world, String group, String node, int defaultValue) {
            return defaultValue;
        }

        @Override
        public void setGroupInfoInteger(String world, String group, String node, int value) {}

        @Override
        public double getPlayerInfoDouble(String world, String player, String node, double defaultValue) {
            return defaultValue;
        }

        @Override
        public void setPlayerInfoDouble(String world, String player, String node, double value) {}

        @Override
        public double getGroupInfoDouble(String world, String group, String node, double defaultValue) {
            return defaultValue;
        }

        @Override
        public void setGroupInfoDouble(String world, String group, String node, double value) {}

        @Override
        public boolean getPlayerInfoBoolean(String world, String player, String node, boolean defaultValue) {
            return defaultValue;
        }

        @Override
        public void setPlayerInfoBoolean(String world, String player, String node, boolean value) {}

        @Override
        public boolean getGroupInfoBoolean(String world, String group, String node, boolean defaultValue) {
            return defaultValue;
        }

        @Override
        public void setGroupInfoBoolean(String world, String group, String node, boolean value) {}

        @Override
        public String getPlayerInfoString(String world, String player, String node, String defaultValue) {
            return defaultValue;
        }

        @Override
        public void setPlayerInfoString(String world, String player, String node, String value) {}

        @Override
        public String getGroupInfoString(String world, String group, String node, String defaultValue) {
            return defaultValue;
        }

        @Override
        public void setGroupInfoString(String world, String group, String node, String value) {}
    }
}
