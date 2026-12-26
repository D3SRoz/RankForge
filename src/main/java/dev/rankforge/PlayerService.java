package dev.rankforge;

import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AsyncChatEvent;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.server.ServerLoadEvent;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionAttachment;
import org.bukkit.permissions.PermissionDefault;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

/** Gives online players the permissions and prefix of their rank. */
public final class PlayerService implements Listener {
    /** Each player gets one permission holding all of theirs as children, so Bukkit recalculates once, not per node. */
    static final String INTERNAL = "rankforge.internal.";
    private static final String TEAM = "rf_";

    private final RankForgePlugin plugin;
    private final RankStore store;
    private final Map<UUID, PermissionAttachment> attachments = new HashMap<>();
    /** Read from the chat thread. */
    private final Map<UUID, Component> prefixes = new ConcurrentHashMap<>();
    private volatile RankView view;

    public PlayerService(RankForgePlugin plugin, RankStore store) {
        this.plugin = plugin;
        this.store = store;
    }

    public void refreshAll() {
        Map<String, Map<String, Boolean>> registered = registered();
        view = RankView.of(store, registered);
        if (plugin.getConfig().getBoolean("name-tags")) {
            removeTeams();
        }
        Bukkit.getOnlinePlayers().forEach(p -> refresh(p, registered));
    }

    /** Gives a player a rank, saves it, and tells them. A blank reason is filled in for you. */
    public void grant(UUID id, String name, String rank, Duration length, String reason, String by) {
        store.grant(id, name, rank, length, reason.isBlank() ? usualReason(id, store.rank(rank)) : reason.trim(), by);
        store.commit();
        announce(id);
    }

    /** Promotion or Demotion, going by weight. */
    public String usualReason(UUID id, Rank rank) {
        int change = Integer.compare(rank.weight(), store.rankOf(id).weight());
        return change > 0 ? "Promotion" : change < 0 ? "Demotion" : "Rank change";
    }

    /** Logs a player's new rank and tells them about it if they are online. */
    public void announce(UUID id) {
        RankStore.PlayerEntry entry = store.player(id);
        RankStore.Grant grant = entry.grant();
        String details = grant == null ? "." : (grant.temporary() ? " for " + Durations.format(grant.left().plusMillis(999)) : "")
                + ". Reason: " + grant.reason();
        plugin.getLogger().info(entry.name() + " is now " + store.rankOf(id).id + details
                + (grant == null ? "" : " (by " + grant.by() + ")"));
        Player online = Bukkit.getPlayer(id);
        if (online != null) {
            online.sendMessage(Text.info("You are now ").append(Text.parse(store.rankOf(id).displayName))
                    .append(Text.info(details)));
        }
    }

    /** Runs every second. */
    public void expire() {
        store.expire(System.currentTimeMillis()).forEach((id, lost) -> {
            Rank now = store.rankOf(id);
            plugin.getLogger().info(store.player(id).name() + "'s " + lost + " rank ended; they are now " + now.id);
            Player online = Bukkit.getPlayer(id);
            if (online != null) {
                online.sendMessage(Text.info("Your ").append(Text.parse(store.rank(lost).displayName))
                        .append(Text.info(" rank has ended. You are now "))
                        .append(Text.parse(now.displayName)).append(Text.info(".")));
            }
        });
    }

    /** The latest rank data. Safe from any thread. */
    public RankView view() {
        return view;
    }

    private void refresh(Player player, Map<String, Map<String, Boolean>> registered) {
        Rank rank = store.rankOf(player.getUniqueId());

        detach(player);
        Permission bundle = new Permission(INTERNAL + player.getUniqueId(), null, PermissionDefault.FALSE,
                permissions(rank, registered));
        Bukkit.getPluginManager().addPermission(bundle);
        attachments.put(player.getUniqueId(), player.addAttachment(plugin, bundle.getName(), true));
        player.updateCommands();

        Component prefix = Text.parse(rank.prefix);
        prefixes.put(player.getUniqueId(), prefix);
        if (plugin.getConfig().getBoolean("tab-list")) {
            player.playerListName(Component.textOfChildren(prefix, Component.text(player.getName())));
        }
        if (plugin.getConfig().getBoolean("name-tags")) {
            Scoreboard board = Bukkit.getScoreboardManager().getMainScoreboard();
            // The tab list sorts by team name, so heavier ranks need smaller numbers.
            String name = TEAM + String.format("%04d", Rank.MAX_WEIGHT - rank.weight()) + "_" + rank.id;
            Team team = board.getTeam(name);
            if (team == null) {
                team = board.registerNewTeam(name);
            }
            team.prefix(prefix);
            team.addEntry(player.getName());
        }
    }

    private Map<String, Boolean> permissions(Rank rank, Map<String, Map<String, Boolean>> registered) {
        return PermissionResolver.expand(PermissionResolver.inherited(rank, store::rank), registered);
    }

    /** Whether a player may manage ranks, even if they are offline. */
    public boolean isAdmin(UUID id) {
        Player online = Bukkit.getPlayer(id);
        if (online != null) {
            return online.hasPermission(RankForgePlugin.ADMIN);
        }
        Boolean fromRank = permissions(store.rankOf(id), registered()).get(RankForgePlugin.ADMIN);
        return fromRank != null ? fromRank : Bukkit.getOfflinePlayer(id).isOp();
    }

    /** Every permission plugins have registered, with children. */
    private static Map<String, Map<String, Boolean>> registered() {
        Map<String, Map<String, Boolean>> out = new HashMap<>();
        for (Permission permission : Bukkit.getPluginManager().getPermissions()) {
            if (!permission.getName().startsWith(INTERNAL)) {
                out.put(permission.getName().toLowerCase(java.util.Locale.ROOT), permission.getChildren());
            }
        }
        return out;
    }

    private void detach(Player player) {
        PermissionAttachment old = attachments.remove(player.getUniqueId());
        if (old != null) {
            player.removeAttachment(old);
        }
        Bukkit.getPluginManager().removePermission(INTERNAL + player.getUniqueId());
    }

    private static void removeTeams() {
        Scoreboard board = Bukkit.getScoreboardManager().getMainScoreboard();
        for (Team team : java.util.List.copyOf(board.getTeams())) {
            if (team.getName().startsWith(TEAM)) {
                team.unregister();
            }
        }
    }

    public void shutdown() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            detach(player);
            if (plugin.getConfig().getBoolean("tab-list")) {
                player.playerListName(null);
            }
        }
        if (plugin.getConfig().getBoolean("name-tags")) {
            removeTeams();
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        store.seen(player.getUniqueId(), player.getName());
        refresh(player, registered());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        detach(event.getPlayer());
        prefixes.remove(event.getPlayer().getUniqueId());
    }

    /** Other plugins may have registered permissions after us, which changes what wildcards cover. */
    @EventHandler
    public void onLoad(ServerLoadEvent event) {
        refreshAll();
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        String format = plugin.chatFormat();
        if (format == null) {
            return;
        }
        Component prefix = prefixes.getOrDefault(event.getPlayer().getUniqueId(), Component.empty());
        event.renderer(ChatRenderer.viewerUnaware((source, name, message) ->
                MiniMessage.miniMessage().deserialize(format,
                        Placeholder.component("prefix", prefix),
                        Placeholder.component("name", name),
                        Placeholder.component("message", message))));
    }
}
