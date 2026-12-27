package dev.rankforge.vault;

import dev.rankforge.player.PlayerService;
import dev.rankforge.rank.RankStore;
import net.milkbowl.vault.chat.Chat;
import net.milkbowl.vault.permission.Permission;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.ServicesManager;

/** Lets other plugins use ranks through Vault. Only touch this class if Vault is installed. */
public final class VaultHook {
    private VaultHook() {}

    public static void register(Plugin plugin, RankStore store, PlayerService players) {
        VaultPermissions permissions = new VaultPermissions(plugin, store, players);
        ServicesManager services = Bukkit.getServicesManager();
        services.register(Permission.class, permissions, plugin, ServicePriority.High);
        services.register(Chat.class, new VaultChat(permissions, store), plugin, ServicePriority.High);
        plugin.getLogger().info("Connected to Vault");
    }
}
