package dev.rankforge.web;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import dev.rankforge.player.PlayerService;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

/** Answers the browser: serves the page's files, and passes signed-in requests to {@link EditorApi}. */
final class RequestHandler implements HttpHandler {
    private record Page(String file, String type) {}

    private record Reply(int status, Object body) {}

    private interface Action {
        Object run(WebSessions.Session session) throws RequestException;
    }

    private static final String SCRIPT = "text/javascript";
    private static final Map<String, Page> PAGES = Map.of(
            "/", new Page("index.html", "text/html"),
            "/style.css", new Page("style.css", "text/css"),
            "/app.js", new Page("app.js", SCRIPT),
            "/api.js", new Page("api.js", SCRIPT),
            "/dom.js", new Page("dom.js", SCRIPT),
            "/text-preview.js", new Page("text-preview.js", SCRIPT));

    private static final String GET_STATE = "GET /api/state";
    private static final String POST_SAVE = "POST /api/save";
    private static final String BEARER = "Bearer ";
    private static final int MAX_BODY = 4 * 1024 * 1024;
    private static final int TIMEOUT_SECONDS = 15;

    private final Plugin plugin;
    private final PlayerService players;
    private final EditorApi api;
    private final WebSessions sessions;
    private final Gson gson = new Gson();

    RequestHandler(Plugin plugin, PlayerService players, EditorApi api, WebSessions sessions) {
        this.plugin = plugin;
        this.players = players;
        this.api = api;
        this.sessions = sessions;
    }

    @Override
    public void handle(HttpExchange exchange) {
        try (exchange) {
            addSecurityHeaders(exchange.getResponseHeaders());
            Page page = PAGES.get(exchange.getRequestURI().getPath());
            if (page != null && exchange.getRequestMethod().equals("GET")) {
                sendPage(exchange, page);
            } else {
                sendJson(exchange, answer(exchange));
            }
        } catch (IOException e) {
            // The browser went away before we finished.
            plugin.getLogger().log(Level.FINE, "Web editor connection dropped", e);
        }
    }

    private Reply answer(HttpExchange exchange) {
        try {
            return callApi(exchange);
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "A web editor request failed", e);
            return error(500, "Something went wrong. Check the server log.");
        }
    }

    private Reply callApi(HttpExchange exchange) throws Exception {
        String route = exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath();
        if (!route.equals(GET_STATE) && !route.equals(POST_SAVE)) {
            return error(404, "Not found.");
        }
        String token = token(exchange);
        if (sessions.find(token) == null) {
            return expired();
        }
        return route.equals(GET_STATE) ? onMainThread(token, api::state) : save(exchange, token);
    }

    private Reply save(HttpExchange exchange, String token) throws Exception {
        byte[] body = exchange.getRequestBody().readNBytes(MAX_BODY + 1);
        if (body.length > MAX_BODY) {
            return error(413, "That's too much data to save at once.");
        }
        EditorData.Save save;
        try {
            save = gson.fromJson(new String(body, StandardCharsets.UTF_8), EditorData.Save.class);
        } catch (JsonParseException e) {
            return error(400, "The request could not be read.");
        }
        return onMainThread(token, session -> {
            api.save(save, session.userName());
            plugin.getLogger().info(session.userName() + " saved rank changes from the web editor");
            return api.state(session);
        });
    }

    private static String token(HttpExchange exchange) {
        String header = exchange.getRequestHeaders().getFirst("Authorization");
        return header != null && header.startsWith(BEARER) ? header.substring(BEARER.length()) : "";
    }

    /** Runs on the main thread, after checking that the person who made the link may still use it. */
    private Reply onMainThread(String token, Action action)
            throws InterruptedException, ExecutionException, TimeoutException {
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
            } catch (RequestException e) {
                return error(e.status(), e.getMessage());
            }
        });
        Bukkit.getScheduler().runTask(plugin, task);
        return task.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
    }

    private static Reply expired() {
        return error(401, "This link has expired.");
    }

    private static Reply error(int status, String message) {
        return new Reply(status, Map.of("error", message));
    }

    private static void addSecurityHeaders(Headers headers) {
        headers.set("Content-Security-Policy", "default-src 'none'; script-src 'self'; style-src 'self';"
                + " connect-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'");
        headers.set("X-Content-Type-Options", "nosniff");
        headers.set("Referrer-Policy", "no-referrer");
        headers.set("Cache-Control", "no-store");
    }

    private void sendPage(HttpExchange exchange, Page page) throws IOException {
        try (InputStream in = plugin.getResource("web/" + page.file())) {
            send(exchange, 200, page.type(), in.readAllBytes());
        }
    }

    private void sendJson(HttpExchange exchange, Reply reply) throws IOException {
        send(exchange, reply.status(), "application/json", gson.toJson(reply.body()).getBytes(StandardCharsets.UTF_8));
    }

    private static void send(HttpExchange exchange, int status, String type, byte[] body) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", type + "; charset=utf-8");
        exchange.sendResponseHeaders(status, body.length);
        exchange.getResponseBody().write(body);
    }
}
