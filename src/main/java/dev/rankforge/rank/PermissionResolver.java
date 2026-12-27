package dev.rankforge.rank;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

/** Turns a rank into the flat list of permissions a player ends up with. */
public final class PermissionResolver {
    private PermissionResolver() {}

    /**
     * Merges a rank with everything it inherits. A rank beats its parents, and
     * between two parents the heavier one wins.
     */
    public static Map<String, Boolean> inherited(Rank rank, Function<String, Rank> lookup) {
        Map<String, Boolean> out = new LinkedHashMap<>();
        collect(rank, lookup, new HashSet<>(), out);
        return out;
    }

    private static void collect(Rank rank, Function<String, Rank> lookup, Set<String> path, Map<String, Boolean> out) {
        if (!path.add(rank.id())) {
            return;
        }
        rank.parents().stream()
                .map(lookup)
                .filter(Objects::nonNull)
                .sorted(Comparator.comparingInt(Rank::weight))
                .forEach(p -> collect(p, lookup, path, out));
        path.remove(rank.id());
        out.putAll(rank.permissions());
    }

    /**
     * Expands wildcards against the permissions plugins have registered. The more
     * specific entry always wins, so "essentials.*" plus a denied "essentials.fly"
     * gives everything except fly.
     *
     * @param registered every registered permission and its children
     */
    public static Map<String, Boolean> expand(Map<String, Boolean> rules, Map<String, Map<String, Boolean>> registered) {
        List<String> wildcards = new ArrayList<>();
        List<String> exact = new ArrayList<>();
        rules.keySet().forEach(node -> (isWildcard(node) ? wildcards : exact).add(node));
        wildcards.sort(Comparator.comparingInt(String::length));
        // Groups of permissions go first so that a rule about one member beats a rule about its group.
        exact.sort(Comparator.comparing(node -> !hasChildren(node, registered)));

        Map<String, Boolean> out = new LinkedHashMap<>();
        for (String wildcard : wildcards) {
            boolean value = rules.get(wildcard);
            String start = wildcard.substring(0, wildcard.length() - 1);
            for (String node : registered.keySet()) {
                if (node.startsWith(start)) {
                    out.put(node, value);
                }
            }
            put(wildcard, value, registered, out, new HashSet<>());
        }
        for (String node : exact) {
            put(node, rules.get(node), registered, out, new HashSet<>());
        }
        for (String node : exact) {
            out.put(node, rules.get(node));
        }

        // Bukkit applies children again as it reads this map in order, so single permissions go last.
        Map<String, Boolean> ordered = new LinkedHashMap<>();
        out.forEach((node, value) -> {
            if (hasChildren(node, registered)) {
                ordered.put(node, value);
            }
        });
        out.forEach(ordered::putIfAbsent);
        return ordered;
    }

    private static boolean isWildcard(String node) {
        return node.equals("*") || node.endsWith(".*");
    }

    private static boolean hasChildren(String node, Map<String, Map<String, Boolean>> registered) {
        return !registered.getOrDefault(node, Map.of()).isEmpty();
    }

    private static void put(String node, boolean value, Map<String, Map<String, Boolean>> registered,
                            Map<String, Boolean> out, Set<String> seen) {
        if (!seen.add(node)) {
            return;
        }
        out.remove(node);
        out.put(node, value);
        registered.getOrDefault(node, Map.of())
                .forEach((child, childValue) -> put(child, childValue == value, registered, out, seen));
    }
}
