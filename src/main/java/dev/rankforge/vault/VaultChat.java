package dev.rankforge.vault;

import dev.rankforge.rank.Rank;
import dev.rankforge.rank.RankStore;
import dev.rankforge.rank.RankView;
import java.util.Locale;
import net.milkbowl.vault.chat.Chat;

/** Rank prefixes for Vault. Ranks have prefixes only, so suffixes and custom values are always empty. */
@SuppressWarnings("deprecation") // Vault still requires its old name-based methods.
final class VaultChat extends Chat {
    private final VaultPermissions permissions;
    private final RankStore store;

    VaultChat(VaultPermissions permissions, RankStore store) {
        super(permissions);
        this.permissions = permissions;
        this.store = store;
    }

    @Override
    public String getName() {
        return permissions.getName();
    }

    @Override
    public boolean isEnabled() {
        return permissions.isEnabled();
    }

    // Prefixes

    @Override
    public String getPlayerPrefix(String world, String player) {
        return permissions.rankOf(player).prefix();
    }

    @Override
    public String getGroupPrefix(String world, String group) {
        RankView.Entry rank = permissions.view().rank(group);
        return rank == null ? "" : rank.prefix();
    }

    @Override
    public void setGroupPrefix(String world, String group, String prefix) {
        if (permissions.view().rank(group) != null && prefix != null && prefix.length() <= Rank.MAX_PREFIX
                && permissions.canChange()) {
            store.rank(group.toLowerCase(Locale.ROOT)).setPrefix(prefix);
            store.commit();
        }
    }

    // Not supported, but Vault requires them all

    @Override
    public void setPlayerPrefix(String world, String player, String prefix) {}

    @Override
    public String getPlayerSuffix(String world, String player) {
        return "";
    }

    @Override
    public void setPlayerSuffix(String world, String player, String suffix) {}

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
