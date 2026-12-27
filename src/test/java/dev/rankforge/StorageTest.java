package dev.rankforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class StorageTest extends PluginTestBase {
    @Test
    void changesSurviveReload() throws Exception {
        console("deny", "vip", "ess.fly");
        console("set", "Steve", "vip");
        plugin.reload();
        assertEquals(false, rank("vip").permissions().get("ess.fly"));
        assertEquals("vip", steveRank());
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
    void readsPlayersSavedByOlderVersions() throws Exception {
        plugin.reload();
        Files.writeString(plugin.getDataFolder().toPath().resolve("players.yml"),
                steve.getUniqueId() + ":\n  name: Steve\n  rank: vip\n");
        plugin.reload();
        assertEquals("vip", entry().rank());
        assertFalse(entry().grant().temporary());
    }
}
