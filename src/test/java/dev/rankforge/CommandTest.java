package dev.rankforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

class CommandTest extends PluginTestBase {
    @Test
    void commandsChangeWhatPlayersCanDo() {
        console("allow", "default", "ess.*");
        assertTrue(steve.hasPermission("ess.fly"));
        console("deny", "default", "ess.fly");
        assertFalse(steve.hasPermission("ess.fly"));
        assertTrue(steve.hasPermission("ess.home"));
        console("unset", "default", "ess.*");
        assertFalse(steve.hasPermission("ess.home"));
    }

    @Test
    void rankSetsPermissionsAndTabName() {
        assertFalse(steve.hasPermission(RankForgePlugin.ADMIN));
        console("set", "Steve", "admin");
        assertTrue(steve.hasPermission(RankForgePlugin.ADMIN));
        assertEquals("[Admin] Steve", PlainTextComponentSerializer.plainText().serialize(steve.playerListName()));
        console("delete", "admin");
        assertEquals("default", steveRank());
        assertFalse(steve.hasPermission(RankForgePlugin.ADMIN));
    }

    @Test
    void ordinaryPlayersCannotManageRanks() {
        steve.performCommand("rank set Steve admin");
        assertEquals("default", steveRank());
    }
}
