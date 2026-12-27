package dev.rankforge.command;

import dev.rankforge.RankForgePlugin;
import dev.rankforge.gui.MainMenu;
import dev.rankforge.player.PlayerService;
import dev.rankforge.rank.Grant;
import dev.rankforge.rank.PlayerEntry;
import dev.rankforge.rank.Rank;
import dev.rankforge.rank.RankStore;
import dev.rankforge.util.Durations;
import dev.rankforge.util.Text;
import dev.rankforge.web.WebEditor;
import java.time.Duration;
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
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** The /rank command. */
public final class RankCommand implements CommandExecutor {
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

    private final RankForgePlugin plugin;
    private final RankStore store;
    private final PlayerService players;
    private final MainMenu menu;
    private final WebEditor web;

    public RankCommand(RankForgePlugin plugin, RankStore store, PlayerService players, MainMenu menu, WebEditor web) {
        this.plugin = plugin;
        this.store = store;
        this.players = players;
        this.menu = menu;
        this.web = web;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(RankForgePlugin.ADMIN)) {
            showOwnRank(sender);
        } else if (args.length == 0 && sender instanceof Player player) {
            menu.open(player);
        } else if (args.length == 0 || !run(sender, args[0].toLowerCase(Locale.ROOT), args)) {
            HELP.forEach(line -> sender.sendMessage(Text.info(line)));
        }
        return true;
    }

    /** Returns false if the command was typed wrongly, to show the help. */
    private boolean run(CommandSender sender, String action, String[] args) {
        switch (action) {
            case "web" -> web(sender, args);
            case "list" -> list(sender);
            case "reload" -> reload(sender);
            case "create" -> {
                if (args.length != 2) {
                    return false;
                }
                create(sender, args[1].toLowerCase(Locale.ROOT));
            }
            case "delete" -> {
                if (args.length != 2) {
                    return false;
                }
                delete(sender, args[1]);
            }
            case "set" -> {
                if (args.length < 3) {
                    return false;
                }
                set(sender, args);
            }
            case "info" -> {
                if (args.length != 2) {
                    return false;
                }
                info(sender, args[1]);
            }
            case "allow", "deny", "unset" -> {
                if (args.length != 3) {
                    return false;
                }
                changePermission(sender, action, args[1], args[2].toLowerCase(Locale.ROOT));
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    private void showOwnRank(CommandSender sender) {
        if (sender instanceof Player player) {
            sender.sendMessage(Text.info("Your rank: ").append(name(store.rankOf(player.getUniqueId()))));
        } else {
            sender.sendMessage(Text.bad("You can't do that."));
        }
    }

    private void web(CommandSender sender, String[] args) {
        if (args.length > 1 && args[1].equalsIgnoreCase("close")) {
            web.closeLinks();
            sender.sendMessage(Text.good("All web links are now closed."));
        } else {
            web.sendLink(sender);
        }
    }

    private void list(CommandSender sender) {
        for (Rank rank : store.ranks()) {
            String details = " (" + rank.id() + ", weight " + rank.weight() + ")"
                    + (rank == store.defaultRank() ? " default" : "");
            sender.sendMessage(name(rank).append(Text.info(details)));
        }
    }

    private void reload(CommandSender sender) {
        try {
            plugin.reload();
            sender.sendMessage(Text.good("Reloaded."));
        } catch (Exception e) {
            plugin.getLogger().log(Level.SEVERE, "Reload failed", e);
            sender.sendMessage(Text.bad("Reload failed, so your ranks are unchanged: " + e.getMessage()));
        }
    }

    private void create(CommandSender sender, String id) {
        if (!Rank.validId(id)) {
            sender.sendMessage(Text.bad("Use up to 32 letters, numbers, - or _."));
        } else if (store.rank(id) != null) {
            sender.sendMessage(Text.bad("There is already a rank called " + id + "."));
        } else {
            store.add(new Rank(id));
            store.commit();
            sender.sendMessage(Text.good("Created " + id + "."));
        }
    }

    private void delete(CommandSender sender, String id) {
        Rank rank = findRank(sender, id);
        if (rank == null) {
            return;
        }
        if (rank == store.defaultRank()) {
            sender.sendMessage(Text.bad("That's the default rank. Make another rank the default first."));
            return;
        }
        store.remove(rank.id());
        store.commit();
        sender.sendMessage(Text.good("Deleted " + rank.id() + "."));
    }

    /** /rank set player rank [time] [reason] */
    private void set(CommandSender sender, String[] args) {
        UUID id = findPlayer(sender, args[1]);
        Rank rank = id == null ? null : findRank(sender, args[2]);
        if (rank == null) {
            return;
        }

        // The time can be left out, so the fourth word may already be part of the reason.
        Duration length = args.length > 3 ? Durations.parse(args[3]) : null;
        if (length == null && args.length > 3 && Character.isDigit(args[3].charAt(0))) {
            sender.sendMessage(Text.bad(args[3] + " isn't a length of time. " + Durations.HELP));
            return;
        }
        String reason = String.join(" ", Arrays.copyOfRange(args, length == null ? 3 : 4, args.length));
        if (reason.length() > Grant.MAX_REASON) {
            sender.sendMessage(Text.bad("Keep the reason under " + Grant.MAX_REASON + " characters."));
            return;
        }

        String playerName = store.player(id) != null ? store.player(id).name() : args[1];
        players.grant(id, playerName, rank.id(), length == null ? Duration.ZERO : length, reason, sender.getName());
        sender.sendMessage(Text.good(playerName + " is now ").append(name(rank)));
        describeGrant(sender, store.player(id));
    }

    private void info(CommandSender sender, String playerName) {
        UUID id = findPlayer(sender, playerName);
        if (id != null) {
            sender.sendMessage(Text.info(playerName + ": ").append(name(store.rankOf(id))));
            describeGrant(sender, store.player(id));
        }
    }

    private void changePermission(CommandSender sender, String action, String rankId, String node) {
        Rank rank = findRank(sender, rankId);
        if (rank == null) {
            return;
        }
        if (!Rank.validNode(node)) {
            sender.sendMessage(Text.bad("That isn't a valid permission."));
            return;
        }
        String result = switch (action) {
            case "allow" -> {
                rank.permissions().put(node, true);
                yield "allowed.";
            }
            case "deny" -> {
                rank.permissions().put(node, false);
                yield "denied.";
            }
            default -> {
                rank.permissions().remove(node);
                yield "not set.";
            }
        };
        store.commit();
        sender.sendMessage(Text.good(rank.id() + ": " + node + " is now " + result));
    }

    /** Says when a player's rank ends and why they have it. */
    private void describeGrant(CommandSender sender, PlayerEntry player) {
        Grant grant = player == null ? null : player.grant();
        if (grant == null) {
            return;
        }
        if (grant.temporary()) {
            Rank next = player.grants().size() > 1 ? store.rank(player.grants().get(1).rank()) : store.defaultRank();
            sender.sendMessage(Text.info("Ends in " + Durations.format(grant.left()) + ", then back to ")
                    .append(name(next)));
        }
        if (!grant.reason().isEmpty()) {
            sender.sendMessage(Text.info("Reason: " + grant.reason() + " (by " + grant.by() + ")"));
        }
    }

    /** Null, after telling the sender, if there is no such rank. */
    private Rank findRank(CommandSender sender, String id) {
        Rank rank = store.rank(id.toLowerCase(Locale.ROOT));
        if (rank == null) {
            sender.sendMessage(Text.bad("There is no rank called " + id + "."));
        }
        return rank;
    }

    /** Null, after telling the sender, if the player has never been here. */
    private UUID findPlayer(CommandSender sender, String name) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) {
            return online.getUniqueId();
        }
        for (Map.Entry<UUID, PlayerEntry> entry : store.players().entrySet()) {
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

    private static Component name(Rank rank) {
        return Component.empty().color(NamedTextColor.WHITE).append(Text.parse(rank.displayName()));
    }
}
