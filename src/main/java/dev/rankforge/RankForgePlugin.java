package dev.rankforge;

import dev.rankforge.gui.ChatPrompt;
import dev.rankforge.gui.Menu;
import dev.rankforge.gui.Menus;
import dev.rankforge.web.WebEditor;
import java.io.IOException;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.plugin.java.JavaPlugin;

public class RankForgePlugin extends JavaPlugin {
    public static final String ADMIN = "rankforge.admin";

    private RankStore store;
    private PlayerService players;
    private WebEditor web;
    /** Null when chat formatting is off. Read from the chat thread. */
    private volatile String chatFormat;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        readConfig();
        store = new RankStore(getDataFolder().toPath(), getLogger());
        try {
            store.load();
        } catch (IOException | InvalidConfigurationException e) {
            getLogger().log(Level.SEVERE, "Could not read the rank files. Fix the problem below and restart;"
                    + " nothing has been overwritten.", e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        players = new PlayerService(this, store);
        store.onChange(players::refreshAll);
        ChatPrompt prompt = new ChatPrompt(this);
        web = new WebEditor(this, store, players);
        Menus menus = new Menus(store, players, prompt, web);

        Bukkit.getPluginManager().registerEvents(players, this);
        Bukkit.getPluginManager().registerEvents(prompt, this);
        Bukkit.getPluginManager().registerEvents(new Menu.Clicks(), this);
        RankCommand command = new RankCommand(this, store, players, menus, web);
        getCommand("rank").setExecutor(command);
        getCommand("rank").setTabCompleter(command);

        web.start();
        Bukkit.getOnlinePlayers().forEach(p -> store.seen(p.getUniqueId(), p.getName()));
        players.refreshAll();
        Bukkit.getScheduler().runTaskTimer(this, players::expire, 20, 20);
        // VaultHook uses Vault classes, so it must not be touched when Vault is missing.
        if (Bukkit.getPluginManager().getPlugin("Vault") != null) {
            VaultHook.register(this, store, players);
        }
    }

    @Override
    public void onDisable() {
        if (web != null) {
            web.stop();
        }
        if (players != null) {
            Menu.closeAll();
            players.shutdown();
        }
        if (store != null) {
            store.close();
        }
    }

    /** Re-reads every file. Throws, changing nothing about ranks, if one is broken. */
    public void reload() throws IOException, InvalidConfigurationException {
        store.load();
        // Tidy up under the old settings first, in case tab-list or name-tags was just turned off.
        players.shutdown();
        reloadConfig();
        readConfig();
        web.stop();
        web.start();
        players.refreshAll();
    }

    private void readConfig() {
        chatFormat = getConfig().getBoolean("chat.enabled") ? getConfig().getString("chat.format") : null;
    }

    public String chatFormat() {
        return chatFormat;
    }

    public RankStore store() {
        return store;
    }

    public WebEditor web() {
        return web;
    }
}
