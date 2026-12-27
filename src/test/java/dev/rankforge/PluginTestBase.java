package dev.rankforge;

import dev.rankforge.rank.PlayerEntry;
import dev.rankforge.rank.Rank;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionDefault;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

/** Runs the whole plugin, web server included, on a simulated server with one player. */
abstract class PluginTestBase {
    ServerMock server;
    RankForgePlugin plugin;
    PlayerMock steve;

    @BeforeEach
    void start() {
        server = MockBukkit.mock();
        beforePluginLoads();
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

    /** For adding other plugins. */
    void beforePluginLoads() {}

    void console(String... args) {
        server.executeConsole("rank", args);
    }

    Rank rank(String id) {
        return plugin.store().rank(id);
    }

    PlayerEntry entry() {
        return plugin.store().player(steve.getUniqueId());
    }

    String steveRank() {
        return plugin.store().rankOf(steve.getUniqueId()).id();
    }
}
