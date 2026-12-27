package dev.rankforge.rank;

import java.util.List;
import org.bukkit.Material;

/** The example ranks a new server starts with. */
final class StarterRanks {
    static final String DEFAULT = "default";

    private StarterRanks() {}

    static List<Rank> create() {
        Rank member = rank(DEFAULT, "Member", "<gray>[Member] ", 0, Material.LEATHER_HELMET);
        Rank vip = rank("vip", "VIP", "<green>[VIP] ", 100, Material.EMERALD);
        vip.parents().add(member.id());
        Rank mod = rank("mod", "Moderator", "<blue>[Mod] ", 500, Material.IRON_SWORD);
        mod.parents().add(vip.id());
        mod.permissions().put("minecraft.command.kick", true);
        Rank admin = rank("admin", "Admin", "<red>[Admin] ", 1000, Material.NETHERITE_SWORD);
        admin.parents().add(mod.id());
        admin.permissions().put("*", true);
        return List.of(member, vip, mod, admin);
    }

    private static Rank rank(String id, String name, String prefix, int weight, Material icon) {
        Rank rank = new Rank(id);
        rank.setDisplayName(name);
        rank.setPrefix(prefix);
        rank.setWeight(weight);
        rank.setIcon(icon);
        return rank;
    }
}
