package dev.rankforge.rank;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.bukkit.Material;

/** A rank. Only read or change it on the main thread, and call {@link RankStore#commit()} after a change. */
public final class Rank {
    public static final int MAX_WEIGHT = 9999;
    public static final int MAX_NAME = 64;
    public static final int MAX_PREFIX = 128;

    private static final Pattern ID = Pattern.compile("[a-z0-9_-]{1,32}");
    private static final Pattern NODE = Pattern.compile("[a-z0-9_.:*-]{1,128}");

    private final String id;
    private final Set<String> parents = new LinkedHashSet<>();
    private final Map<String, Boolean> permissions = new LinkedHashMap<>();
    private String displayName;
    private String prefix = "";
    private Material icon = Material.NAME_TAG;
    private int weight;

    public Rank(String id) {
        this.id = id;
        this.displayName = id;
    }

    public static boolean validId(String id) {
        return id != null && ID.matcher(id).matches();
    }

    /** Expects a lower-case permission; Bukkit ignores case in permissions. */
    public static boolean validNode(String node) {
        return node != null && NODE.matcher(node).matches();
    }

    /** Finds an item to show in menus, or null if there is no such item. */
    public static Material parseIcon(String name) {
        Material icon = name == null ? null : Material.matchMaterial(name);
        return icon != null && icon.isItem() && !icon.isAir() ? icon : null;
    }

    public String id() {
        return id;
    }

    /** The IDs of the ranks this one inherits from. Can be changed. */
    public Set<String> parents() {
        return parents;
    }

    /** Permission to allowed (true) or denied (false), without inherited ones. Can be changed. */
    public Map<String, Boolean> permissions() {
        return permissions;
    }

    public String displayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public String prefix() {
        return prefix;
    }

    public void setPrefix(String prefix) {
        this.prefix = prefix;
    }

    public Material icon() {
        return icon;
    }

    public void setIcon(Material icon) {
        this.icon = icon;
    }

    /** Heavier ranks are listed first and win over lighter ones. */
    public int weight() {
        return weight;
    }

    /** Values outside 0 to {@link #MAX_WEIGHT} are moved to the nearest end. */
    public void setWeight(int weight) {
        this.weight = Math.clamp(weight, 0, MAX_WEIGHT);
    }
}
