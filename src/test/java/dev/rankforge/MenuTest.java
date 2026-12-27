package dev.rankforge;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

@SuppressWarnings({"deprecation", "removal"}) // MockBukkit has no replacement for its click method yet.
class MenuTest extends PluginTestBase {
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
        assertEquals(false, rank("vip").permissions().get("ess.fly"));
        steve.simulateInventoryClick(0);
        assertEquals(true, rank("vip").permissions().get("ess.fly"));
        assertEquals(Material.LIME_CONCRETE, steve.getOpenInventory().getTopInventory().getItem(0).getType());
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

    private void type(String message) {
        steve.chat(message);
        server.getScheduler().waitAsyncEventsFinished();
        server.getScheduler().performTicks(2);
    }
}
