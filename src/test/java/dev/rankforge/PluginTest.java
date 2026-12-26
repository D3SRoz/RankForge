package dev.rankforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionDefault;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

/** Runs the whole plugin, web server included, on a simulated server. */
@SuppressWarnings({"deprecation", "removal"})
class PluginTest {
    private ServerMock server;
    private RankForgePlugin plugin;
    private PlayerMock steve;

    @BeforeEach
    void start() {
        server = MockBukkit.mock();
        server.getPluginManager().addPermission(new Permission("ess.fly", PermissionDefault.FALSE));
        server.getPluginManager().addPermission(new Permission("ess.home", PermissionDefault.FALSE));
        plugin = MockBukkit.load(RankForgePlugin.class);
        steve = server.addPlayer("Steve");
        // Any free port, so a real server on this computer doesn't get in the way.
        plugin.web().stop();
        plugin.getConfig().set("web.port", 0);
        plugin.web().start();
    }

    @AfterEach
    void stop() {
        MockBukkit.unmock();
    }

    private Rank rank(String id) {
        return plugin.store().rank(id);
    }

    @Test
    void commandsChangeWhatPlayersCanDo() {
        server.executeConsole("rank", "allow", "default", "ess.*");
        assertTrue(steve.hasPermission("ess.fly"));
        server.executeConsole("rank", "deny", "default", "ess.fly");
        assertFalse(steve.hasPermission("ess.fly"));
        assertTrue(steve.hasPermission("ess.home"));
        server.executeConsole("rank", "unset", "default", "ess.*");
        assertFalse(steve.hasPermission("ess.home"));
    }

    @Test
    void rankSetsPermissionsAndTabName() {
        assertFalse(steve.hasPermission(RankForgePlugin.ADMIN));
        server.executeConsole("rank", "set", "Steve", "admin");
        assertTrue(steve.hasPermission(RankForgePlugin.ADMIN));
        assertEquals("[Admin] Steve", PlainTextComponentSerializer.plainText().serialize(steve.playerListName()));
        server.executeConsole("rank", "delete", "admin");
        assertEquals("default", plugin.store().rankOf(steve.getUniqueId()).id);
        assertFalse(steve.hasPermission(RankForgePlugin.ADMIN));
    }

    @Test
    void ordinaryPlayersCannotManageRanks() {
        steve.performCommand("rank set Steve admin");
        assertEquals("default", plugin.store().rankOf(steve.getUniqueId()).id);
    }

    @Test
    void menusEditRanks() {
        steve.setOp(true);
        steve.performCommand("rank");
        steve.simulateInventoryClick(11);
        // Heaviest first, so the third entry is vip.
        steve.simulateInventoryClick(2);
        steve.simulateInventoryClick(12);
        type("lots");
        assertEquals(100, rank("vip").weight());
        steve.simulateInventoryClick(12);
        type("750");
        assertEquals(750, rank("vip").weight());

        steve.simulateInventoryClick(14);
        steve.simulateInventoryClick(53);
        type("-ess.fly");
        assertEquals(false, rank("vip").permissions.get("ess.fly"));
        steve.simulateInventoryClick(0);
        assertEquals(true, rank("vip").permissions.get("ess.fly"));
        assertEquals(Material.LIME_CONCRETE, steve.getOpenInventory().getTopInventory().getItem(0).getType());
    }

    private void type(String message) {
        steve.chat(message);
        server.getScheduler().waitAsyncEventsFinished();
        server.getScheduler().performTicks(2);
    }

    private RankStore.PlayerEntry entry() {
        return plugin.store().player(steve.getUniqueId());
    }

    @Test
    void menuGivesTimedRankWithReason() {
        steve.setOp(true);
        steve.performCommand("rank");
        steve.simulateInventoryClick(13);
        steve.simulateInventoryClick(0);
        steve.simulateInventoryClick(2);
        // Custom time, then a suggested reason, then confirm.
        steve.simulateInventoryClick(16);
        type("2w");
        steve.simulateInventoryClick(21);
        steve.simulateInventoryClick(40);
        assertEquals("vip", entry().rank());
        assertEquals("Purchase", entry().grant().reason());
        assertEquals("Steve", entry().grant().by());
        assertEquals(13, entry().grant().left().toDays());
    }

    @Test
    void timedRanksEndAndGiveBackTheOldOne() throws Exception {
        server.executeConsole("rank", "set", "Steve", "vip");
        assertEquals("Promotion", entry().grant().reason());
        server.executeConsole("rank", "set", "Steve", "default", "7d", "Broke", "the", "rules");
        assertEquals("Broke the rules", entry().grant().reason());
        server.executeConsole("rank", "set", "Steve", "admin", "1h");
        assertTrue(steve.hasPermission(RankForgePlugin.ADMIN));
        server.executeConsole("rank", "set", "Steve", "mod", "5x");
        assertEquals("admin", entry().rank());

        plugin.reload();
        long now = System.currentTimeMillis();
        plugin.store().expire(now);
        assertEquals("admin", entry().rank());
        plugin.store().expire(now + Durations.parse("2h").toMillis());
        assertEquals("default", entry().rank());
        assertFalse(steve.hasPermission(RankForgePlugin.ADMIN));
        plugin.store().expire(now + Durations.parse("8d").toMillis());
        assertEquals("vip", entry().rank());
    }

    @Test
    void timedRankEndsByItself() throws Exception {
        server.executeConsole("rank", "set", "Steve", "vip", "1s");
        assertEquals("vip", entry().rank());
        Thread.sleep(1100);
        server.getScheduler().performTicks(25);
        assertEquals(null, entry().rank());
    }

    @Test
    void readsPlayersSavedByOlderVersions() throws Exception {
        plugin.reload();
        Files.writeString(plugin.getDataFolder().toPath().resolve("players.yml"),
                steve.getUniqueId() + ":\n  name: Steve\n  rank: vip\n");
        plugin.reload();
        assertEquals("vip", entry().rank());
        assertFalse(entry().grant().temporary());
    }

    @Test
    void durationsReadAndWrite() {
        assertEquals(java.time.Duration.ofHours(180), Durations.parse("1w 12h"));
        assertEquals(java.time.Duration.ZERO, Durations.parse("Permanent"));
        for (String bad : new String[] {"5", "d", "0d", "-1d", "7dd", "99999y", "soon"}) {
            assertEquals(null, Durations.parse(bad), bad);
        }
        assertEquals("7 days 12 hours", Durations.format(Durations.parse("180h")));
        assertEquals("1 day", Durations.format(Durations.parse("1d")));
    }

    @Test
    void changesSurviveReload() throws Exception {
        server.executeConsole("rank", "deny", "vip", "ess.fly");
        server.executeConsole("rank", "set", "Steve", "vip");
        plugin.reload();
        assertEquals(false, rank("vip").permissions.get("ess.fly"));
        assertEquals("vip", plugin.store().rankOf(steve.getUniqueId()).id);
    }

    @Test
    void brokenFileIsNeverOverwritten() throws Exception {
        plugin.reload();
        Path file = plugin.getDataFolder().toPath().resolve("ranks.yml");
        Files.writeString(file, "ranks: [oops");
        assertThrows(Exception.class, plugin::reload);
        assertNotNull(rank("vip"));
        assertEquals("ranks: [oops", Files.readString(file));
    }

    @Test
    void vaultPluginsCanReadAndSetRanks() throws Exception {
        // Start again with Vault installed; the other tests cover running without it.
        MockBukkit.unmock();
        server = MockBukkit.mock();
        MockBukkit.createMockPlugin("Vault");
        server.getPluginManager().addPermission(new Permission("ess.fly", PermissionDefault.FALSE));
        plugin = MockBukkit.load(RankForgePlugin.class);
        steve = server.addPlayer("Steve");
        var ranks = server.getServicesManager().load(net.milkbowl.vault.permission.Permission.class);
        var chat = server.getServicesManager().load(net.milkbowl.vault.chat.Chat.class);

        assertEquals("default", ranks.getPrimaryGroup(steve));
        assertEquals("&7[Member] ", chat.getPlayerPrefix(steve));
        assertTrue(ranks.playerAddGroup(steve, "VIP"));
        assertEquals("vip", plugin.store().rankOf(steve.getUniqueId()).id);
        assertEquals("&a[VIP] ", chat.getPlayerPrefix(steve));
        assertTrue(ranks.playerInGroup(steve, "default"));
        assertTrue(ranks.groupAdd((String) null, "vip", "ess.fly"));
        assertTrue(steve.hasPermission("ess.fly"));
        assertTrue(ranks.groupHas((String) null, "mod", "ess.fly"));

        // Chat plugins ask from another thread; changes from there are refused.
        var fromChat = ranks;
        assertEquals("&a[VIP] ", CompletableFuture.supplyAsync(() -> chat.getPlayerPrefix(steve)).get());
        assertFalse(CompletableFuture.supplyAsync(() -> fromChat.playerAddGroup((String) null, "Steve", "admin")).get());

        // Buying a lower rank must not demote anyone.
        server.executeConsole("rank", "set", "Steve", "admin");
        assertTrue(ranks.playerAddGroup(steve, "vip"));
        assertEquals("admin", ranks.getPrimaryGroup(steve));
        assertTrue(ranks.playerRemoveGroup(steve, "admin"));
        assertEquals("default", ranks.getPrimaryGroup(steve));

        server.executeConsole("rank", "set", "Steve", "vip");
        steve.disconnect();
        assertEquals("vip", ranks.getPrimaryGroup((String) null, "Steve"));
        assertTrue(ranks.playerHas((String) null, "Steve", "ess.fly"));
        assertFalse(ranks.playerAddGroup((String) null, "Nobody", "vip"));
    }

    private String token(PlayerMock player) {
        while (player.nextComponentMessage() != null) { }
        plugin.web().sendLink(player);
        String link = player.nextComponentMessage().children().getFirst().clickEvent().value();
        return link.substring(link.indexOf('#') + 1);
    }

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

    @Test
    void webEditorSavesPermissions() throws Exception {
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
        assertTrue(rank("default").parents.isEmpty());
    }

    @Test
    void webLinksStopWorkingWhenTheyShould() throws Exception {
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
}
