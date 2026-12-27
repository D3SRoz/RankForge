package dev.rankforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CompletableFuture;
import net.milkbowl.vault.chat.Chat;
import net.milkbowl.vault.permission.Permission;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

/** With Vault installed; the other tests cover running without it. */
@SuppressWarnings("deprecation")
class VaultTest extends PluginTestBase {
    private Permission ranks;
    private Chat chat;

    @Override
    void beforePluginLoads() {
        MockBukkit.createMockPlugin("Vault");
    }

    @BeforeEach
    void loadServices() {
        ranks = server.getServicesManager().load(Permission.class);
        chat = server.getServicesManager().load(Chat.class);
    }

    @Test
    void pluginsCanReadAndSetRanks() {
        assertEquals("default", ranks.getPrimaryGroup(steve));
        assertEquals("&7[Member] ", chat.getPlayerPrefix(steve));
        assertTrue(ranks.playerAddGroup(steve, "VIP"));
        assertEquals("vip", steveRank());
        assertEquals("&a[VIP] ", chat.getPlayerPrefix(steve));
        assertTrue(ranks.playerInGroup(steve, "default"));
        assertTrue(ranks.groupAdd((String) null, "vip", "ess.fly"));
        assertTrue(steve.hasPermission("ess.fly"));
        assertTrue(ranks.groupHas((String) null, "mod", "ess.fly"));
    }

    @Test
    void otherThreadsCanReadButNotChange() throws Exception {
        console("set", "Steve", "vip");
        assertEquals("&a[VIP] ", CompletableFuture.supplyAsync(() -> chat.getPlayerPrefix(steve)).get());
        assertFalse(CompletableFuture.supplyAsync(() -> ranks.playerAddGroup((String) null, "Steve", "admin")).get());
        assertEquals("vip", steveRank());
    }

    @Test
    void buyingALowerRankDemotesNobody() {
        console("set", "Steve", "admin");
        assertTrue(ranks.playerAddGroup(steve, "vip"));
        assertEquals("admin", ranks.getPrimaryGroup(steve));
        assertTrue(ranks.playerRemoveGroup(steve, "admin"));
        assertEquals("default", ranks.getPrimaryGroup(steve));
    }

    @Test
    void offlinePlayersKeepTheirRank() {
        console("allow", "vip", "ess.fly");
        console("set", "Steve", "vip");
        steve.disconnect();
        assertEquals("vip", ranks.getPrimaryGroup((String) null, "Steve"));
        assertTrue(ranks.playerHas((String) null, "Steve", "ess.fly"));
        assertFalse(ranks.playerAddGroup((String) null, "Nobody", "vip"));
    }
}
