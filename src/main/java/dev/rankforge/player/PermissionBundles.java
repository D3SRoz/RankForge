package dev.rankforge.player;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionAttachment;
import org.bukkit.permissions.PermissionDefault;
import org.bukkit.plugin.Plugin;

/**
 * Attaches permissions to online players. Each player gets one permission holding all of
 * theirs as children, so Bukkit recalculates once, not once per permission.
 */
final class PermissionBundles {
    private final Plugin plugin;
    private final Map<UUID, PermissionAttachment> attachments = new HashMap<>();

    PermissionBundles(Plugin plugin) {
        this.plugin = plugin;
    }

    /** Replaces whatever the player had from us before. */
    void attach(Player player, Map<String, Boolean> permissions) {
        detach(player);
        Permission bundle = new Permission(name(player), null, PermissionDefault.FALSE, permissions);
        Bukkit.getPluginManager().addPermission(bundle);
        attachments.put(player.getUniqueId(), player.addAttachment(plugin, bundle.getName(), true));
        player.updateCommands();
    }

    void detach(Player player) {
        PermissionAttachment old = attachments.remove(player.getUniqueId());
        if (old != null) {
            player.removeAttachment(old);
        }
        Bukkit.getPluginManager().removePermission(name(player));
    }

    private static String name(Player player) {
        return RegisteredPermissions.INTERNAL + player.getUniqueId();
    }
}
