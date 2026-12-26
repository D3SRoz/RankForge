package dev.rankforge;

import dev.rankforge.gui.Menus;
import dev.rankforge.web.WebEditor;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.permissions.Permission;

public final class RankCommand implements TabExecutor {
    private static final List<String> HELP = List.of(
            "/rank - open the menu",
            "/rank web - get a link to the web editor",
            "/rank web close - stop every web link working",
            "/rank set <player> <rank> [time] [reason] - for example: /rank set Steve vip 30d Promotion",
            "/rank info <player>",
            "/rank list",
            "/rank create <id>",
            "/rank delete <rank>",
            "/rank allow|deny|unset <rank> <permission>",
            "/rank reload");
    private static final List<String> ACTIONS = List.of("allow", "create", "delete", "deny", "help", "info", "list",
            "reload", "set", "unset", "web");

    private final RankForgePlugin plugin;
    private final RankStore store;
    private final PlayerService players;
    private final Menus menus;
    private final WebEditor web;

    public RankCommand(RankForgePlugin plugin, RankStore store, PlayerService players, Menus menus,
                       WebEditor web) {
        this.plugin = plugin;
        this.store = store;
        this.players = players;
        this.menus = menus;
        this.web = web;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(RankForgePlugin.ADMIN)) {
            if (sender instanceof Player player) {
                sender.sendMessage(Text.info("Your rank: ").append(name(store.rankOf(player.getUniqueId()))));
            } else {
                sender.sendMessage(Text.bad("You can't do that."));
            }
            return true;
        }
        if (args.length == 0) {
            if (sender instanceof Player player) {
                menus.main(player);
            } else {
                help(sender);
            }
            return true;
        }

        String action = args[0].toLowerCase(Locale.ROOT);
        switch (action) {
            case "web" -> {
                if (args.length > 1 && args[1].equalsIgnoreCase("close")) {
                    web.closeAll();
                    sender.sendMessage(Text.good("All web links are now closed."));
                } else {
                    web.sendLink(sender);
                }
            }
            case "list" -> store.ranks().forEach(r -> sender.sendMessage(name(r)
                    .append(Text.info(" (" + r.id + ", weight " + r.weight() + ")"
                            + (r == store.defaultRank() ? " default" : "")))));
            case "reload" -> {
                try {
                    plugin.reload();
                    sender.sendMessage(Text.good("Reloaded."));
                } catch (Exception e) {
                    plugin.getLogger().log(Level.SEVERE, "Reload failed", e);
                    sender.sendMessage(Text.bad("Reload failed, so your ranks are unchanged: " + e.getMessage()));
                }
            }
            case "create" -> {
                if (args.length != 2) {
                    help(sender);
                    return true;
                }
                String error = create(args[1]);
                sender.sendMessage(error == null ? Text.good("Created " + args[1].toLowerCase(Locale.ROOT) + ".")
                        : Text.bad(error));
            }
            case "delete" -> {
                Rank rank = args.length == 2 ? find(sender, args[1]) : null;
                if (args.length != 2) {
                    help(sender);
                } else if (rank != null && rank == store.defaultRank()) {
                    sender.sendMessage(Text.bad("That's the default rank. Make another rank the default first."));
                } else if (rank != null) {
                    store.remove(rank.id);
                    store.commit();
                    sender.sendMessage(Text.good("Deleted " + rank.id + "."));
                }
            }
            case "set" -> {
                if (args.length < 3) {
                    help(sender);
                    return true;
                }
                UUID id = findPlayer(sender, args[1]);
                Rank rank = id == null ? null : find(sender, args[2]);
                if (rank != null) {
                    int reasonStart = 3;
                    Duration length = Duration.ZERO;
                    if (args.length > 3 && Durations.parse(args[3]) != null) {
                        length = Durations.parse(args[3]);
                        reasonStart = 4;
                    } else if (args.length > 3 && Character.isDigit(args[3].charAt(0))) {
                        sender.sendMessage(Text.bad(args[3] + " isn't a length of time. " + Durations.HELP));
                        return true;
                    }
                    String reason = String.join(" ", Arrays.copyOfRange(args, reasonStart, args.length));
                    if (reason.length() > RankStore.MAX_REASON) {
                        sender.sendMessage(Text.bad("Keep the reason under " + RankStore.MAX_REASON + " characters."));
                        return true;
                    }
                    String playerName = store.player(id) != null ? store.player(id).name() : args[1];
                    players.grant(id, playerName, rank.id, length, reason, sender.getName());
                    sender.sendMessage(Text.good(playerName + " is now ").append(name(rank)));
                    describe(sender, store.player(id));
                }
            }
            case "info" -> {
                if (args.length != 2) {
                    help(sender);
                    return true;
                }
                UUID id = findPlayer(sender, args[1]);
                if (id != null) {
                    sender.sendMessage(Text.info(args[1] + ": ").append(name(store.rankOf(id))));
                    describe(sender, store.player(id));
                }
            }
            case "allow", "deny", "unset" -> {
                if (args.length != 3) {
                    help(sender);
                    return true;
                }
                Rank rank = find(sender, args[1]);
                if (rank == null) {
                    return true;
                }
                String node = args[2].toLowerCase(Locale.ROOT);
                if (!Rank.validNode(node)) {
                    sender.sendMessage(Text.bad("That isn't a valid permission."));
                    return true;
                }
                if (action.equals("unset")) {
                    rank.permissions.remove(node);
                } else {
                    rank.permissions.put(node, action.equals("allow"));
                }
                store.commit();
                sender.sendMessage(Text.good(rank.id + ": " + node + " is now "
                        + (action.equals("allow") ? "allowed." : action.equals("deny") ? "denied." : "not set.")));
            }
            default -> help(sender);
        }
        return true;
    }

    private void describe(CommandSender sender, RankStore.PlayerEntry player) {
        RankStore.Grant grant = player == null ? null : player.grant();
        if (grant == null) {
            return;
        }
        if (grant.temporary()) {
            Rank next = player.grants().size() > 1 ? store.rank(player.grants().get(1).rank()) : store.defaultRank();
            sender.sendMessage(Text.info("Ends in " + Durations.format(grant.left()) + ", then back to ").append(name(next)));
        }
        if (!grant.reason().isEmpty()) {
            sender.sendMessage(Text.info("Reason: " + grant.reason() + " (by " + grant.by() + ")"));
        }
    }

    /** Creates a rank, or returns why it can't. */
    private String create(String input) {
        String id = input.toLowerCase(Locale.ROOT);
        if (!Rank.validId(id)) {
            return "Use up to 32 letters, numbers, - or _.";
        }
        if (store.rank(id) != null) {
            return "There is already a rank called " + id + ".";
        }
        store.add(new Rank(id));
        store.commit();
        return null;
    }

    private static Component name(Rank rank) {
        return Component.empty().color(NamedTextColor.WHITE).append(Text.parse(rank.displayName));
    }

    private static void help(CommandSender sender) {
        HELP.forEach(line -> sender.sendMessage(Text.info(line)));
    }

    private Rank find(CommandSender sender, String id) {
        Rank rank = store.rank(id.toLowerCase(Locale.ROOT));
        if (rank == null) {
            sender.sendMessage(Text.bad("There is no rank called " + id + "."));
        }
        return rank;
    }

    private UUID findPlayer(CommandSender sender, String name) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) {
            return online.getUniqueId();
        }
        for (Map.Entry<UUID, RankStore.PlayerEntry> entry : store.players().entrySet()) {
            if (entry.getValue().name().equalsIgnoreCase(name)) {
                return entry.getKey();
            }
        }
        OfflinePlayer cached = Bukkit.getOfflinePlayerIfCached(name);
        if (cached == null) {
            sender.sendMessage(Text.bad(name + " hasn't played on this server."));
            return null;
        }
        return cached.getUniqueId();
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(RankForgePlugin.ADMIN)) {
            return List.of();
        }
        List<String> options = new ArrayList<>();
        String action = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 1) {
            options.addAll(ACTIONS);
        } else if (args.length == 2) {
            switch (action) {
                case "set", "info" -> store.players().values().forEach(p -> options.add(p.name()));
                case "delete", "allow", "deny", "unset" -> store.ranks().forEach(r -> options.add(r.id));
                case "web" -> options.add("close");
                default -> { }
            }
        } else if (args.length == 3) {
            switch (action) {
                case "set" -> store.ranks().forEach(r -> options.add(r.id));
                case "allow", "deny" -> Bukkit.getPluginManager().getPermissions().stream().map(Permission::getName)
                        .filter(n -> !n.startsWith(PlayerService.INTERNAL)).forEach(options::add);
                case "unset" -> {
                    Rank rank = store.rank(args[1].toLowerCase(Locale.ROOT));
                    if (rank != null) {
                        options.addAll(rank.permissions.keySet());
                    }
                }
                default -> { }
            }
        }
        if (action.equals("set") && args.length == 4) {
            options.addAll(List.of("permanent", "1h", "1d", "7d", "30d", "90d"));
        } else if (action.equals("set") && args.length == 5) {
            options.addAll(Menus.REASONS);
        }
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        return options.stream().filter(o -> o.toLowerCase(Locale.ROOT).startsWith(typed)).sorted().toList();
    }
}
