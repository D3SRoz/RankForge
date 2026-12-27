package dev.rankforge.player;

import dev.rankforge.RankForgePlugin;
import dev.rankforge.rank.RankStore;
import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.server.ServerLoadEvent;

/** Applies ranks as players come and go, and adds prefixes to chat. */
public final class PlayerListener implements Listener {
    private final RankForgePlugin plugin;
    private final RankStore store;
    private final PlayerService players;

    public PlayerListener(RankForgePlugin plugin, RankStore store, PlayerService players) {
        this.plugin = plugin;
        this.store = store;
        this.players = players;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        store.seen(player.getUniqueId(), player.getName());
        players.refresh(player);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        players.forget(event.getPlayer());
    }

    /** Other plugins may have registered permissions after us, which changes what wildcards cover. */
    @EventHandler
    public void onLoad(ServerLoadEvent event) {
        players.refreshAll();
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        String format = plugin.chatFormat();
        if (format == null) {
            return;
        }
        Component prefix = players.prefixOf(event.getPlayer());
        event.renderer(ChatRenderer.viewerUnaware((source, name, message) ->
                MiniMessage.miniMessage().deserialize(format,
                        Placeholder.component("prefix", prefix),
                        Placeholder.component("name", name),
                        Placeholder.component("message", message))));
    }
}
