package dev.rankforge;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

/** Holds ranks and player assignments, backed by ranks.yml and players.yml. Main thread only. */
public final class RankStore {
    /** What we know about a player. A null rank means the default rank. */
    public record PlayerEntry(String name, String rank) {}

    private final Path ranksFile;
    private final Path playersFile;
    private final Logger logger;
    private final ExecutorService writer = Executors.newSingleThreadExecutor(r -> new Thread(r, "RankForge-save"));

    private Map<String, Rank> ranks = new LinkedHashMap<>();
    private Map<UUID, PlayerEntry> players = new HashMap<>();
    private String defaultRank;
    private long revision;
    private Runnable onChange = () -> {};

    public RankStore(Path folder, Logger logger) {
        this.ranksFile = folder.resolve("ranks.yml");
        this.playersFile = folder.resolve("players.yml");
        this.logger = logger;
    }

    public void onChange(Runnable listener) {
        onChange = listener;
    }

    /** Reads both files. If either is broken this throws and the current data stays as it was. */
    public void load() throws IOException, InvalidConfigurationException {
        flush();
        Map<String, Rank> newRanks = new LinkedHashMap<>();
        Map<UUID, PlayerEntry> newPlayers = new HashMap<>();
        String newDefault;

        boolean firstRun = !Files.exists(ranksFile);
        if (firstRun) {
            starterRanks().forEach(r -> newRanks.put(r.id, r));
            newDefault = "default";
        } else {
            YamlConfiguration yaml = read(ranksFile);
            newDefault = yaml.getString("default-rank", "default");
            ConfigurationSection section = yaml.getConfigurationSection("ranks");
            if (section != null) {
                for (String id : section.getKeys(false)) {
                    ConfigurationSection entry = section.getConfigurationSection(id);
                    if (!Rank.validId(id) || entry == null) {
                        throw new InvalidConfigurationException("ranks.yml: '" + id + "' is not a valid rank");
                    }
                    newRanks.put(id, readRank(id, entry));
                }
            }
            if (!newRanks.containsKey(newDefault)) {
                throw new InvalidConfigurationException("ranks.yml: default-rank '" + newDefault + "' does not exist");
            }
        }

        if (Files.exists(playersFile)) {
            YamlConfiguration yaml = read(playersFile);
            for (String key : yaml.getKeys(false)) {
                try {
                    newPlayers.put(UUID.fromString(key),
                            new PlayerEntry(yaml.getString(key + ".name", key), yaml.getString(key + ".rank")));
                } catch (IllegalArgumentException e) {
                    throw new InvalidConfigurationException("players.yml: '" + key + "' is not a player UUID");
                }
            }
        }

        ranks = newRanks;
        players = newPlayers;
        defaultRank = newDefault;
        if (firstRun) {
            commit();
        } else {
            tidy();
            revision++;
            onChange.run();
        }
    }

    private static YamlConfiguration read(Path file) throws IOException, InvalidConfigurationException {
        // loadConfiguration() would hide errors and hand back an empty file, which we would then save over the real one.
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.load(file.toFile());
        return yaml;
    }

    private static Rank readRank(String id, ConfigurationSection entry) {
        Rank rank = new Rank(id);
        rank.displayName = entry.getString("name", id);
        rank.prefix = entry.getString("prefix", "");
        rank.weight(entry.getInt("weight"));
        Material icon = Material.matchMaterial(entry.getString("icon", ""));
        if (icon != null && icon.isItem() && !icon.isAir()) {
            rank.icon = icon;
        }
        rank.parents.addAll(entry.getStringList("inherits"));
        for (String line : entry.getStringList("permissions")) {
            boolean allowed = !line.startsWith("-");
            rank.permissions.put((allowed ? line : line.substring(1)).toLowerCase(Locale.ROOT), allowed);
        }
        return rank;
    }

    private static List<Rank> starterRanks() {
        Rank member = starter("default", "Member", "<gray>[Member] ", 0, Material.LEATHER_HELMET, null);
        Rank vip = starter("vip", "VIP", "<green>[VIP] ", 100, Material.EMERALD, "default");
        Rank mod = starter("mod", "Moderator", "<blue>[Mod] ", 500, Material.IRON_SWORD, "vip");
        mod.permissions.put("minecraft.command.kick", true);
        Rank admin = starter("admin", "Admin", "<red>[Admin] ", 1000, Material.NETHERITE_SWORD, "mod");
        admin.permissions.put("*", true);
        return List.of(member, vip, mod, admin);
    }

    private static Rank starter(String id, String name, String prefix, int weight, Material icon, String parent) {
        Rank rank = new Rank(id);
        rank.displayName = name;
        rank.prefix = prefix;
        rank.weight(weight);
        rank.icon = icon;
        if (parent != null) {
            rank.parents.add(parent);
        }
        return rank;
    }

    /** Call after any change to ranks or assignments: saves, and updates everyone online. */
    public void commit() {
        tidy();
        revision++;
        saveRanks();
        savePlayers();
        onChange.run();
    }

    /** Drops references to ranks that no longer exist. */
    private void tidy() {
        ranks.values().forEach(r -> r.parents.removeIf(p -> !ranks.containsKey(p)));
        players.replaceAll((id, p) -> p.rank() != null && !ranks.containsKey(p.rank())
                ? new PlayerEntry(p.name(), null) : p);
    }

    private void saveRanks() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("default-rank", defaultRank);
        for (Rank rank : ranks.values()) {
            ConfigurationSection entry = yaml.createSection("ranks." + rank.id);
            entry.set("name", rank.displayName);
            entry.set("prefix", rank.prefix);
            entry.set("weight", rank.weight());
            entry.set("icon", rank.icon.name());
            entry.set("inherits", List.copyOf(rank.parents));
            entry.set("permissions", rank.permissions.entrySet().stream()
                    .map(e -> e.getValue() ? e.getKey() : "-" + e.getKey()).toList());
        }
        write(ranksFile, yaml.saveToString());
    }

    private void savePlayers() {
        YamlConfiguration yaml = new YamlConfiguration();
        players.forEach((id, player) -> {
            yaml.set(id + ".name", player.name());
            yaml.set(id + ".rank", player.rank());
        });
        write(playersFile, yaml.saveToString());
    }

    private void write(Path file, String content) {
        writer.execute(() -> {
            try {
                Files.createDirectories(file.getParent());
                Path temp = file.resolveSibling(file.getFileName() + ".tmp");
                Files.writeString(temp, content);
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                logger.log(Level.SEVERE, "Could not save " + file, e);
            }
        });
    }

    private void flush() {
        try {
            writer.submit(() -> {}).get(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            logger.log(Level.WARNING, "Gave up waiting for a save to finish", e);
        }
    }

    public void close() {
        flush();
        writer.shutdown();
    }

    public Rank rank(String id) {
        return id == null ? null : ranks.get(id);
    }

    /** Every rank, heaviest first. */
    public List<Rank> ranks() {
        return ranks.values().stream()
                .sorted(Comparator.<Rank>comparingInt(r -> -r.weight()).thenComparing(r -> r.id)).toList();
    }

    public Rank defaultRank() {
        return ranks.get(defaultRank);
    }

    public void defaultRank(String id) {
        if (!ranks.containsKey(id)) {
            throw new IllegalArgumentException("No rank " + id);
        }
        defaultRank = id;
    }

    /** Goes up with every change, so the web editor can tell when it is out of date. */
    public long revision() {
        return revision;
    }

    public void add(Rank rank) {
        ranks.put(rank.id, rank);
    }

    public void remove(String id) {
        if (id.equals(defaultRank)) {
            throw new IllegalArgumentException("The default rank cannot be deleted");
        }
        ranks.remove(id);
    }

    public void replaceAll(Collection<Rank> newRanks, String newDefault) {
        Map<String, Rank> replacement = new LinkedHashMap<>();
        newRanks.forEach(r -> replacement.put(r.id, r));
        if (!replacement.containsKey(newDefault)) {
            throw new IllegalArgumentException("No rank " + newDefault);
        }
        ranks = replacement;
        defaultRank = newDefault;
    }

    public Rank rankOf(UUID player) {
        PlayerEntry entry = players.get(player);
        Rank rank = entry == null ? null : rank(entry.rank());
        return rank == null ? defaultRank() : rank;
    }

    public void assign(UUID player, String name, String rank) {
        players.put(player, new PlayerEntry(name, rank));
    }

    public Map<UUID, PlayerEntry> players() {
        return Map.copyOf(players);
    }

    public PlayerEntry player(UUID id) {
        return players.get(id);
    }

    /** Remembers a player's current name so they can be managed while offline. */
    public void seen(UUID id, String name) {
        PlayerEntry old = players.get(id);
        if (old == null || !old.name().equals(name)) {
            players.put(id, new PlayerEntry(name, old == null ? null : old.rank()));
            savePlayers();
        }
    }

    /** True if making {@code parent} a parent of {@code rank} would create a loop. */
    public boolean wouldLoop(String rank, String parent) {
        return reaches(parent, rank, ranks, new HashSet<>());
    }

    /** Whether {@code from} is, or inherits from, {@code target}. */
    public static boolean reaches(String from, String target, Map<String, Rank> ranks, Set<String> seen) {
        if (from.equals(target)) {
            return true;
        }
        Rank rank = ranks.get(from);
        return rank != null && seen.add(from)
                && rank.parents.stream().anyMatch(p -> reaches(p, target, ranks, seen));
    }
}
