package dev.rankforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.rankforge.util.Durations;
import org.junit.jupiter.api.Test;

class TimedRankTest extends PluginTestBase {
    @Test
    void timedRanksEndAndGiveBackTheOldOne() throws Exception {
        console("set", "Steve", "vip");
        assertEquals("Promotion", entry().grant().reason());
        console("set", "Steve", "default", "7d", "Broke", "the", "rules");
        assertEquals("Broke the rules", entry().grant().reason());
        console("set", "Steve", "admin", "1h");
        assertTrue(steve.hasPermission(RankForgePlugin.ADMIN));
        console("set", "Steve", "mod", "5x");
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
        console("set", "Steve", "vip", "1s");
        assertEquals("vip", entry().rank());
        Thread.sleep(1100);
        server.getScheduler().performTicks(25);
        assertEquals(null, entry().rank());
    }
}
