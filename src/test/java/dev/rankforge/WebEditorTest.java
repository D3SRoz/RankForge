package dev.rankforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

class WebEditorTest extends PluginTestBase {
    @Test
    void savesPermissionsAndPlayers() throws Exception {
        steve.setOp(true);
        String token = token(steve);
        JsonObject state = JsonParser.parseString(call(token, "/api/state", null).body()).getAsJsonObject();
        JsonObject save = new JsonObject();
        save.add("revision", state.get("revision"));
        save.add("defaultRank", state.get("defaultRank"));
        save.add("ranks", state.get("ranks"));
        JsonObject change = new JsonObject();
        change.addProperty("rank", "vip");
        change.addProperty("length", "soon");
        change.addProperty("reason", "Won a contest");
        JsonObject changes = new JsonObject();
        changes.add(steve.getUniqueId().toString(), change);
        save.add("players", changes);
        save.getAsJsonArray("ranks").forEach(r -> r.getAsJsonObject().getAsJsonObject("permissions")
                .addProperty("ess.fly", true));

        assertEquals(400, call(token, "/api/save", save.toString()).statusCode());
        change.addProperty("length", "30d");
        assertEquals(200, call(token, "/api/save", save.toString()).statusCode());
        assertEquals("Won a contest", entry().grant().reason());
        assertEquals(29, entry().grant().left().toDays());
        assertTrue(steve.hasPermission("ess.fly"));
        // Sending the same page again is now out of date.
        assertEquals(409, call(token, "/api/save", save.toString()).statusCode());

        // A loop is refused and changes nothing.
        save.addProperty("revision", plugin.store().revision());
        save.getAsJsonArray("ranks").forEach(r -> {
            if (r.getAsJsonObject().get("id").getAsString().equals("default")) {
                r.getAsJsonObject().getAsJsonArray("parents").add("admin");
            }
        });
        assertEquals(400, call(token, "/api/save", save.toString()).statusCode());
        assertTrue(rank("default").parents().isEmpty());
    }

    @Test
    void linksStopWorkingWhenTheyShould() throws Exception {
        assertEquals(401, call("", "/api/state", null).statusCode());
        assertEquals(401, call("wrong", "/api/save", "{}").statusCode());

        steve.setOp(true);
        String first = token(steve);
        String second = token(steve);
        assertEquals(401, call(first, "/api/state", null).statusCode());
        assertEquals(200, call(second, "/api/state", null).statusCode());

        steve.setOp(false);
        assertEquals(401, call(second, "/api/state", null).statusCode());
        steve.setOp(true);
        assertEquals(401, call(second, "/api/state", null).statusCode());
    }

    @Test
    void servesEveryFileThePageUses() throws Exception {
        for (String path : new String[] {"/", "/style.css", "/app.js", "/api.js", "/dom.js", "/text-preview.js"}) {
            assertEquals(200, call("", path, null).statusCode(), path);
        }
        assertEquals(404, call("", "/config.yml", null).statusCode());
    }

    @SuppressWarnings("deprecation")
    private String token(PlayerMock player) {
        while (player.nextComponentMessage() != null) { }
        plugin.web().sendLink(player);
        String link = player.nextComponentMessage().children().getFirst().clickEvent().value();
        return link.substring(link.indexOf('#') + 1);
    }

    /** Keeps the simulated server ticking while it waits, because answers come from the main thread. */
    private HttpResponse<String> call(String token, String path, String body) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(
                URI.create("http://127.0.0.1:" + plugin.web().port() + path)).header("Authorization", "Bearer " + token);
        if (body != null) {
            request.POST(HttpRequest.BodyPublishers.ofString(body));
        }
        CompletableFuture<HttpResponse<String>> reply = HttpClient.newHttpClient()
                .sendAsync(request.build(), HttpResponse.BodyHandlers.ofString());
        for (int i = 0; i < 500 && !reply.isDone(); i++) {
            server.getScheduler().performOneTick();
            Thread.sleep(10);
        }
        return reply.getNow(null);
    }
}
