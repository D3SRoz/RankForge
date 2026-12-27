package dev.rankforge.rank;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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

/** Reads and writes ranks.yml and players.yml. Writing happens on its own thread, in order. */
final class RankFiles {
    /** @param firstRun true if there was no ranks.yml, so these are the starter ranks and still need saving */
    record Contents(Map<String, Rank> ranks, String defaultRank, Map<UUID, PlayerEntry> players, boolean firstRun) {}

    private final Path ranksFile;
    private final Path playersFile;
    private final Logger logger;
    private final ExecutorService writer = Executors.newSingleThreadExecutor(r -> new Thread(r, "RankForge-save"));

    RankFiles(Path folder, Logger logger) {
        this.ranksFile = folder.resolve("ranks.yml");
        this.playersFile = folder.resolve("players.yml");
        this.logger = logger;
    }

    // Reading

    Contents load() throws IOException, InvalidConfigurationException {
        flush();
        boolean firstRun = !Files.exists(ranksFile);
        Map<String, Rank> ranks = new LinkedHashMap<>();
        String defaultRank;
        if (firstRun) {
            StarterRanks.create().forEach(r -> ranks.put(r.id(), r));
            defaultRank = StarterRanks.DEFAULT;
        } else {
            YamlConfiguration yaml = read(ranksFile);
            ranks.putAll(readRanks(yaml));
            defaultRank = yaml.getString("default-rank", "default");
            if (!ranks.containsKey(defaultRank)) {
                throw new InvalidConfigurationException("ranks.yml: default-rank '" + defaultRank + "' does not exist");
            }
        }
        return new Contents(ranks, defaultRank, readPlayers(), firstRun);
    }

    private static YamlConfiguration read(Path file) throws IOException, InvalidConfigurationException {
        // loadConfiguration() would hide errors and hand back an empty file, which we would then save over the real one.
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.load(file.toFile());
        return yaml;
    }

    private static Map<String, Rank> readRanks(YamlConfiguration yaml) throws InvalidConfigurationException {
        Map<String, Rank> ranks = new LinkedHashMap<>();
        ConfigurationSection section = yaml.getConfigurationSection("ranks");
        if (section == null) {
            return ranks;
        }
        for (String id : section.getKeys(false)) {
            ConfigurationSection entry = section.getConfigurationSection(id);
            if (!Rank.validId(id) || entry == null) {
                throw new InvalidConfigurationException("ranks.yml: '" + id + "' is not a valid rank");
            }
            ranks.put(id, readRank(id, entry));
        }
        return ranks;
    }

    private static Rank readRank(String id, ConfigurationSection entry) {
        Rank rank = new Rank(id);
        rank.setDisplayName(entry.getString("name", id));
        rank.setPrefix(entry.getString("prefix", ""));
        rank.setWeight(entry.getInt("weight"));
        Material icon = Rank.parseIcon(entry.getString("icon", ""));
        if (icon != null) {
            rank.setIcon(icon);
        }
        rank.parents().addAll(entry.getStringList("inherits"));
        for (String line : entry.getStringList("permissions")) {
            boolean allowed = !line.startsWith("-");
            rank.permissions().put((allowed ? line : line.substring(1)).toLowerCase(Locale.ROOT), allowed);
        }
        return rank;
    }

    private Map<UUID, PlayerEntry> readPlayers() throws IOException, InvalidConfigurationException {
        Map<UUID, PlayerEntry> players = new HashMap<>();
        if (!Files.exists(playersFile)) {
            return players;
        }
        YamlConfiguration yaml = read(playersFile);
        for (String key : yaml.getKeys(false)) {
            try {
                players.put(UUID.fromString(key),
                        new PlayerEntry(yaml.getString(key + ".name", key), readGrants(yaml, key)));
            } catch (IllegalArgumentException e) {
                throw new InvalidConfigurationException("players.yml: '" + key + "' is not a player UUID");
            }
        }
        return players;
    }

    private static List<Grant> readGrants(YamlConfiguration yaml, String player) {
        List<Grant> grants = new ArrayList<>();
        for (Map<?, ?> entry : yaml.getMapList(player + ".grants")) {
            if (entry.get("rank") != null) {
                grants.add(new Grant(entry.get("rank").toString(), number(entry.get("until")), text(entry.get("reason")),
                        text(entry.get("by")), number(entry.get("at"))));
            }
        }
        // Versions before 1.2 saved only the rank.
        String old = yaml.getString(player + ".rank");
        return grants.isEmpty() && old != null ? List.of(new Grant(old, 0, "", "", 0)) : List.copyOf(grants);
    }

    private static long number(Object value) {
        return value instanceof Number number ? number.longValue() : 0;
    }

    private static String text(Object value) {
        return value == null ? "" : value.toString();
    }

    // Writing

    void saveRanks(Collection<Rank> ranks, String defaultRank) {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("default-rank", defaultRank);
        for (Rank rank : ranks) {
            ConfigurationSection entry = yaml.createSection("ranks." + rank.id());
            entry.set("name", rank.displayName());
            entry.set("prefix", rank.prefix());
            entry.set("weight", rank.weight());
            entry.set("icon", rank.icon().name());
            entry.set("inherits", List.copyOf(rank.parents()));
            entry.set("permissions", rank.permissions().entrySet().stream()
                    .map(e -> e.getValue() ? e.getKey() : "-" + e.getKey()).toList());
        }
        write(ranksFile, yaml.saveToString());
    }

    void savePlayers(Map<UUID, PlayerEntry> players) {
        YamlConfiguration yaml = new YamlConfiguration();
        players.forEach((id, player) -> {
            yaml.set(id + ".name", player.name());
            yaml.set(id + ".grants", player.grants().stream().map(RankFiles::toMap).toList());
        });
        write(playersFile, yaml.saveToString());
    }

    private static Map<String, Object> toMap(Grant grant) {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("rank", grant.rank());
        entry.put("until", grant.until());
        entry.put("reason", grant.reason());
        entry.put("by", grant.by());
        entry.put("at", grant.at());
        return entry;
    }

    /** Writes to a temporary file first, so a crash can't leave half a file behind. */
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

    /** Finishes any saves still waiting. */
    void close() {
        flush();
        writer.shutdown();
    }
}
