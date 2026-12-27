package dev.rankforge.rank;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PermissionResolverTest {
    private static final Map<String, Map<String, Boolean>> REGISTERED = Map.of(
            "ess.fly", Map.of(), "ess.home", Map.of(), "other.use", Map.of(),
            "ess.kit", Map.of("ess.kit.a", true, "ess.kit.hidden", false),
            "ess.kit.a", Map.of(), "ess.kit.hidden", Map.of());

    @Test
    void wildcardCoversOnlyItsGroup() {
        var out = PermissionResolver.expand(Map.of("ess.*", true), REGISTERED);
        assertEquals(true, out.get("ess.fly"));
        assertNull(out.get("other.use"));
    }

    @Test
    void specificRuleBeatsWildcardWhateverTheOrder() {
        Map<String, Boolean> rules = new LinkedHashMap<>();
        rules.put("ess.fly", false);
        rules.put("ess.*", true);
        rules.put("*", true);
        assertEquals(false, PermissionResolver.expand(rules, REGISTERED).get("ess.fly"));
    }

    @Test
    void groupGrantBeatsWiderDenial() {
        var out = PermissionResolver.expand(Map.of("ess.*", false, "ess.kit", true), REGISTERED);
        assertEquals(true, out.get("ess.kit.a"));
        assertEquals(false, out.get("ess.kit.hidden"));
        assertEquals(false, out.get("ess.fly"));
    }

    @Test
    void memberRuleBeatsItsGroup() {
        var out = PermissionResolver.expand(Map.of("ess.kit", true, "ess.kit.a", false), REGISTERED);
        assertEquals(false, out.get("ess.kit.a"));
    }

    @Test
    void ownRulesBeatParentsAndHeavierParentsWin() {
        Rank light = new Rank("light");
        light.setWeight(1);
        light.permissions().putAll(Map.of("a", true, "b", true));
        Rank heavy = new Rank("heavy");
        heavy.setWeight(2);
        heavy.permissions().putAll(Map.of("a", false, "b", false));
        Rank child = new Rank("child");
        child.parents().add("heavy");
        child.parents().add("light");
        child.permissions().put("b", true);
        // A loop, which only a hand-edited file can contain, must not hang.
        light.parents().add("child");

        var out = PermissionResolver.inherited(child, Map.of("light", light, "heavy", heavy, "child", child)::get);
        assertEquals(false, out.get("a"));
        assertEquals(true, out.get("b"));
    }
}
