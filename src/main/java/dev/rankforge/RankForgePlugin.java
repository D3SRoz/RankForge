package dev.rankforge;

import dev.rankforge.command.RankCommand;
import dev.rankforge.command.RankTabCompleter;
import dev.rankforge.gui.ChatPrompt;
import dev.rankforge.gui.MainMenu;
import dev.rankforge.gui.Menu;
import dev.rankforge.gui.MenuListener;
import dev.rankforge.player.PlayerListener;
import dev.rankforge.player.PlayerService;
import dev.rankforge.rank.RankStore;
import dev.rankforge.vault.VaultHook;
import dev.rankforge.web.WebEditor;
import java.io.IOException;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;

/** Creates the parts of the plugin and connects them to each other and to the server. */
public class RankForgePlugin extends JavaPlugin {
    /** The permission needed to manage ranks. */
    public static final String ADMIN = "rankforge.admin";

    private static final long TICKS_PER_SECOND = 20;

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
        web = new WebEditor(this, store, players);

        ChatPrompt prompt = new ChatPrompt(this);
        registerListeners(prompt);
        registerCommand(new MainMenu(store, players, prompt, web));

        web.start();
        Bukkit.getOnlinePlayers().forEach(p -> store.seen(p.getUniqueId(), p.getName()));
        players.refreshAll();
        Bukkit.getScheduler().runTaskTimer(this, players::expire, TICKS_PER_SECOND, TICKS_PER_SECOND);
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

    /** The MiniMessage chat format, or null if another plugin formats chat. Safe from any thread. */
    public String chatFormat() {
        return chatFormat;
    }

    public RankStore store() {
        return store;
    }

    public WebEditor web() {
        return web;
    }

    private void readConfig() {
        chatFormat = getConfig().getBoolean("chat.enabled") ? getConfig().getString("chat.format") : null;
    }

    private void registerListeners(ChatPrompt prompt) {
        PluginManager manager = Bukkit.getPluginManager();
        manager.registerEvents(new PlayerListener(this, store, players), this);
        manager.registerEvents(prompt, this);
        manager.registerEvents(new MenuListener(), this);
    }

    private void registerCommand(MainMenu menu) {
        PluginCommand command = getCommand("rank");
        command.setExecutor(new RankCommand(this, store, players, menu, web));
        command.setTabCompleter(new RankTabCompleter(store));
    }
}
