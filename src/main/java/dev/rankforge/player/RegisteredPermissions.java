package dev.rankforge.player;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.bukkit.Bukkit;
import org.bukkit.permissions.Permission;

/** The permissions that plugins have told the server about, leaving out the ones RankForge makes for itself. */
public final class RegisteredPermissions {
    static final String INTERNAL = "rankforge.internal.";

    private RegisteredPermissions() {}

    public static List<Permission> all() {
        return Bukkit.getPluginManager().getPermissions().stream()
                .filter(p -> !p.getName().startsWith(INTERNAL)).toList();
    }

    /** Every permission in lower case, with its children. */
    static Map<String, Map<String, Boolean>> withChildren() {
        Map<String, Map<String, Boolean>> out = new HashMap<>();
        all().forEach(p -> out.put(p.getName().toLowerCase(Locale.ROOT), p.getChildren()));
        return out;
    }
}
