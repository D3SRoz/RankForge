package dev.rankforge.gui;

import static net.kyori.adventure.text.Component.text;

import dev.rankforge.player.PlayerService;
import dev.rankforge.rank.RankStore;
import dev.rankforge.util.Text;
import dev.rankforge.web.WebEditor;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** The first screen, leading to all the others. */
public final class MainMenu {
    private final RankStore store;
    private final WebEditor web;
    private final RankMenus ranks;
    private final PlayerMenus players;

    public MainMenu(RankStore store, PlayerService service, ChatPrompt prompt, WebEditor web) {
        this.store = store;
        this.web = web;
        this.ranks = new RankMenus(store, prompt, this::open);
        this.players = new PlayerMenus(store, service, prompt, this::open);
    }

    public void open(Player viewer) {
        new Menu(3, text("Rank manager"))
                .button(11, Icons.item(Material.NAME_TAG, text("Ranks", NamedTextColor.GOLD),
                        Text.info(store.ranks().size() + " ranks"), Text.info("Edit prefixes and permissions")),
                        c -> ranks.list(viewer, 0))
                .button(13, Icons.item(Material.PLAYER_HEAD, text("Players", NamedTextColor.AQUA),
                        Text.info("Choose a player's rank")),
                        c -> players.list(viewer, 0))
                .button(15, Icons.item(Material.WRITABLE_BOOK, text("Web editor", NamedTextColor.GREEN),
                        Text.info("Get a private link in chat")),
                        c -> {
                            viewer.closeInventory();
                            web.sendLink(viewer);
                        })
                .open(viewer);
    }
}
