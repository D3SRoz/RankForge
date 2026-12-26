package dev.rankforge;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.bukkit.Material;

/** A rank. Only read or change it on the main thread. */
public final class Rank {
    public static final int MAX_WEIGHT = 9999;
    private static final Pattern ID = Pattern.compile("[a-z0-9_-]{1,32}");
    private static final Pattern NODE = Pattern.compile("[a-z0-9_.:*-]{1,128}");

    public final String id;
    public String displayName;
    public String prefix = "";
    public Material icon = Material.NAME_TAG;
    /** Ranks this one inherits from. */
    public final Set<String> parents = new LinkedHashSet<>();
    /** Permission to allowed (true) or denied (false). */
    public final Map<String, Boolean> permissions = new LinkedHashMap<>();
    private int weight;

    public Rank(String id) {
        this.id = id;
        this.displayName = id;
    }

    public int weight() {
        return weight;
    }

    public void weight(int value) {
        weight = Math.clamp(value, 0, MAX_WEIGHT);
    }

    public static boolean validId(String id) {
        return id != null && ID.matcher(id).matches();
    }

    /** Expects a lower-case permission; Bukkit ignores case in permissions. */
    public static boolean validNode(String node) {
        return node != null && NODE.matcher(node).matches();
    }
}
