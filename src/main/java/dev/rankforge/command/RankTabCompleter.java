package dev.rankforge.command;

import dev.rankforge.RankForgePlugin;
import dev.rankforge.player.RegisteredPermissions;
import dev.rankforge.rank.Grant;
import dev.rankforge.rank.PlayerEntry;
import dev.rankforge.rank.Rank;
import dev.rankforge.rank.RankStore;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.permissions.Permission;

/** Suggests what to type next in /rank. */
public final class RankTabCompleter implements TabCompleter {
    private static final List<String> ACTIONS = List.of("allow", "create", "delete", "deny", "help", "info", "list",
            "reload", "set", "unset", "web");

    private final RankStore store;

    public RankTabCompleter(RankStore store) {
        this.store = store;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(RankForgePlugin.ADMIN)) {
            return List.of();
        }
        String action = args[0].toLowerCase(Locale.ROOT);
        Collection<String> options = switch (args.length) {
            case 1 -> ACTIONS;
            case 2 -> second(action);
            case 3 -> third(action, args[1]);
            case 4 -> action.equals("set") ? Grant.SUGGESTED_LENGTHS : List.of();
            case 5 -> action.equals("set") ? Grant.SUGGESTED_REASONS : List.of();
            default -> List.of();
        };
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        return options.stream().filter(o -> o.toLowerCase(Locale.ROOT).startsWith(typed)).sorted().toList();
    }

    private Collection<String> second(String action) {
        return switch (action) {
            case "set", "info" -> store.players().values().stream().map(PlayerEntry::name).toList();
            case "delete", "allow", "deny", "unset" -> rankIds();
            case "web" -> List.of("close");
            default -> List.of();
        };
    }

    private Collection<String> third(String action, String second) {
        return switch (action) {
            case "set" -> rankIds();
            case "allow", "deny" -> RegisteredPermissions.all().stream().map(Permission::getName).toList();
            case "unset" -> {
                Rank rank = store.rank(second.toLowerCase(Locale.ROOT));
                yield rank == null ? List.of() : rank.permissions().keySet();
            }
            default -> List.of();
        };
    }

    private List<String> rankIds() {
        return store.ranks().stream().map(Rank::id).toList();
    }
}
