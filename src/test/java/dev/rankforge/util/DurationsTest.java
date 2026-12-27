package dev.rankforge.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class DurationsTest {
    @Test
    void durationsReadAndWrite() {
        assertEquals(Duration.ofHours(180), Durations.parse("1w 12h"));
        assertEquals(Duration.ZERO, Durations.parse("Permanent"));
        for (String bad : new String[] {"5", "d", "0d", "-1d", "7dd", "99999y", "soon"}) {
            assertNull(Durations.parse(bad), bad);
        }
        assertEquals("7 days 12 hours", Durations.format(Durations.parse("180h")));
        assertEquals("1 day", Durations.format(Durations.parse("1d")));
    }
}
