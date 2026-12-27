package dev.rankforge.web;

import com.sun.net.httpserver.HttpServer;
import dev.rankforge.player.PlayerService;
import dev.rankforge.rank.RankStore;
import dev.rankforge.util.Text;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/**
 * Runs the web editor and hands out links to it. The secret part of a link sits after the #,
 * which browsers never send, so it stays out of proxy logs; the page passes it in a header.
 */
public final class WebEditor {
    private static final int THREADS = 4;

    private final Plugin plugin;
    private final WebSessions sessions = new WebSessions();
    private final RequestHandler handler;
    private HttpServer server;
    private ExecutorService threads;

    public WebEditor(Plugin plugin, RankStore store, PlayerService players) {
        this.plugin = plugin;
        this.handler = new RequestHandler(plugin, players, new EditorApi(store, players), sessions);
    }

    public void start() {
        if (!plugin.getConfig().getBoolean("web.enabled")) {
            return;
        }
        String host = plugin.getConfig().getString("web.bind-address", "127.0.0.1");
        int port = plugin.getConfig().getInt("web.port");
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getByName(host), port), 0);
        } catch (IOException | IllegalArgumentException e) {
            plugin.getLogger().log(Level.WARNING, "The web editor could not start on " + host + ":" + port
                    + ". Everything else still works. Is the port already in use?", e);
            return;
        }
        threads = Executors.newFixedThreadPool(THREADS, r -> {
            Thread thread = new Thread(r, "RankForge-web");
            thread.setDaemon(true);
            return thread;
        });
        server.setExecutor(threads);
        server.createContext("/", handler);
        server.start();
        plugin.getLogger().info("Web editor listening on " + host + ":" + port());
    }

    public void stop() {
        sessions.clear();
        if (server != null) {
            server.stop(0);
            threads.shutdownNow();
            server = null;
        }
    }

    /** Stops every link working, but keeps the editor running. */
    public void closeLinks() {
        sessions.clear();
    }

    public int port() {
        return server.getAddress().getPort();
    }

    public void sendLink(CommandSender sender) {
        if (server == null) {
            sender.sendMessage(Text.bad("The web editor isn't running. Check web.enabled and the server log."));
            return;
        }
        int minutes = Math.max(1, plugin.getConfig().getInt("web.link-minutes"));
        String link = createLink(sender, Duration.ofMinutes(minutes));
        sender.sendMessage(Text.good("Your web editor link: ")
                .append(Component.text(sender instanceof Player ? "[Click to open]" : link, NamedTextColor.AQUA,
                        TextDecoration.UNDERLINED).clickEvent(ClickEvent.openUrl(link))));
        sender.sendMessage(Text.info("It works for " + minutes
                + " minutes. Don't share it: anyone with it can edit ranks."));
        if (sender instanceof Player player && !canReach(player)) {
            sender.sendMessage(Text.bad("This link only opens on the server's own machine. To use it from here, set"
                    + " web.bind-address and web.public-url in config.yml."));
        }
    }

    private String createLink(CommandSender sender, Duration length) {
        UUID user = sender instanceof Player player ? player.getUniqueId() : null;
        String base = publicUrl().isEmpty() ? "http://localhost:" + port() : publicUrl();
        return base + "/#" + sessions.create(user, sender.getName(), length);
    }

    /** False if the editor only listens on this machine and the player is on another one. */
    private boolean canReach(Player player) {
        return !server.getAddress().getAddress().isLoopbackAddress()
                || !publicUrl().isEmpty()
                || player.getAddress() == null
                || player.getAddress().getAddress().isLoopbackAddress();
    }

    private String publicUrl() {
        return plugin.getConfig().getString("web.public-url", "").trim().replaceAll("/+$", "");
    }
}
