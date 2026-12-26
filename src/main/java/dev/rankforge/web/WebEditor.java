package dev.rankforge.web;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.rankforge.PlayerService;
import dev.rankforge.RankForgePlugin;
import dev.rankforge.RankStore;
import dev.rankforge.Text;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * Serves the permission editor. The secret part of a link sits after the #, which
 * browsers never send, so it stays out of proxy logs; the page passes it in a header.
 */
public final class WebEditor {
    private record Page(String file, String type) {}

    private record Reply(int status, Object body) {}

    private static final Map<String, Page> PAGES = Map.of(
            "/", new Page("index.html", "text/html"),
            "/app.js", new Page("app.js", "text/javascript"),
            "/style.css", new Page("style.css", "text/css"));
    private static final int MAX_BODY = 4 * 1024 * 1024;

    private final RankForgePlugin plugin;
    private final PlayerService players;
    private final EditorApi api;
    private final WebSessions sessions = new WebSessions();
    private final Gson gson = new Gson();
    private HttpServer server;
    private ExecutorService threads;

    public WebEditor(RankForgePlugin plugin, RankStore store, PlayerService players) {
        this.plugin = plugin;
        this.players = players;
        this.api = new EditorApi(store, players);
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
        threads = Executors.newFixedThreadPool(4, r -> {
            Thread thread = new Thread(r, "RankForge-web");
            thread.setDaemon(true);
            return thread;
        });
        server.setExecutor(threads);
        server.createContext("/", this::handle);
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

    public void closeAll() {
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
        sender.sendMessage(Text.info("It works for " + minutes + " minutes. Don't share it: anyone with it can edit ranks."));
        if (sender instanceof Player player && server.getAddress().getAddress().isLoopbackAddress()
                && publicUrl().isEmpty() && player.getAddress() != null
                && !player.getAddress().getAddress().isLoopbackAddress()) {
            sender.sendMessage(Text.bad("This link only opens on the server's own machine. To use it from here, set"
                    + " web.bind-address and web.public-url in config.yml."));
        }
    }

    String createLink(CommandSender sender, Duration length) {
        UUID user = sender instanceof Player player ? player.getUniqueId() : null;
        String base = publicUrl().isEmpty() ? "http://localhost:" + port() : publicUrl();
        return base + "/#" + sessions.create(user, sender.getName(), length);
    }

    private String publicUrl() {
        return plugin.getConfig().getString("web.public-url", "").trim().replaceAll("/+$", "");
    }

    private void handle(HttpExchange exchange) {
        try (exchange) {
            Headers headers = exchange.getResponseHeaders();
            headers.set("Content-Security-Policy", "default-src 'none'; script-src 'self'; style-src 'self';"
                    + " connect-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'");
            headers.set("X-Content-Type-Options", "nosniff");
            headers.set("Referrer-Policy", "no-referrer");
            headers.set("Cache-Control", "no-store");

            String path = exchange.getRequestURI().getPath();
            Page page = PAGES.get(path);
            if (page != null && exchange.getRequestMethod().equals("GET")) {
                try (InputStream in = plugin.getResource("web/" + page.file())) {
                    send(exchange, 200, page.type(), in.readAllBytes());
                }
                return;
            }
            Reply reply;
            try {
                reply = api(exchange, path);
            } catch (Exception e) {
                plugin.getLogger().log(Level.WARNING, "A web editor request failed", e);
                reply = error(500, "Something went wrong. Check the server log.");
            }
            send(exchange, reply.status(), "application/json", gson.toJson(reply.body()).getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            // The browser went away before we finished.
            plugin.getLogger().log(Level.FINE, "Web editor connection dropped", e);
        }
    }

    private Reply api(HttpExchange exchange, String path) throws Exception {
        String route = exchange.getRequestMethod() + " " + path;
        if (!route.equals("GET /api/state") && !route.equals("POST /api/save")) {
            return error(404, "Not found.");
        }
        String header = exchange.getRequestHeaders().getFirst("Authorization");
        String token = header != null && header.startsWith("Bearer ") ? header.substring(7) : "";
        if (sessions.find(token) == null) {
            return expired();
        }
        if (route.equals("GET /api/state")) {
            return onServer(token, api::state);
        }

        byte[] body = exchange.getRequestBody().readNBytes(MAX_BODY + 1);
        if (body.length > MAX_BODY) {
            return error(413, "That's too much data to save at once.");
        }
        EditorApi.Save save;
        try {
            save = gson.fromJson(new String(body, StandardCharsets.UTF_8), EditorApi.Save.class);
        } catch (JsonParseException e) {
            return error(400, "The request could not be read.");
        }
        return onServer(token, session -> {
            api.save(save, session.userName());
            plugin.getLogger().info(session.userName() + " saved rank changes from the web editor");
            return api.state(session);
        });
    }

    private interface Action {
        Object run(WebSessions.Session session) throws EditorApi.Rejected;
    }

    /** Runs on the main thread, after checking that the person who made the link may still use it. */
    private Reply onServer(String token, Action action) throws InterruptedException, ExecutionException,
            java.util.concurrent.TimeoutException {
        FutureTask<Reply> task = new FutureTask<>(() -> {
            WebSessions.Session session = sessions.find(token);
            if (session == null) {
                return expired();
            }
            if (session.user() != null && !players.isAdmin(session.user())) {
                sessions.end(token);
                return expired();
            }
            try {
                return new Reply(200, action.run(session));
            } catch (EditorApi.Rejected e) {
                return error(e.status, e.getMessage());
            }
        });
        Bukkit.getScheduler().runTask(plugin, task);
        return task.get(15, TimeUnit.SECONDS);
    }

    private static Reply expired() {
        return error(401, "This link has expired.");
    }

    private static Reply error(int status, String message) {
        return new Reply(status, Map.of("error", message));
    }

    private static void send(HttpExchange exchange, int status, String type, byte[] body) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", type + "; charset=utf-8");
        exchange.sendResponseHeaders(status, body.length);
        exchange.getResponseBody().write(body);
    }
}
