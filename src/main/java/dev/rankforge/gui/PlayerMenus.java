package dev.rankforge.gui;

import static dev.rankforge.gui.Icons.hint;
import static net.kyori.adventure.text.Component.text;

import dev.rankforge.player.PlayerService;
import dev.rankforge.rank.Grant;
import dev.rankforge.rank.PlayerEntry;
import dev.rankforge.rank.Rank;
import dev.rankforge.rank.RankStore;
import dev.rankforge.util.Durations;
import dev.rankforge.util.Text;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

/** The screens for giving a player a rank: pick a player, pick a rank, then how long and why. */
final class PlayerMenus {
    private static final int BACK = 45;
    private static final int OFFLINE_HELP = 53;

    private static final int LENGTH_ROW = Menu.ROW;
    private static final int REASON_ROW = 2 * Menu.ROW;
    private static final int GIVE_BACK = 36;
    private static final int GIVE_CONFIRM = 40;

    /** The choices made so far on the screen for giving a rank. */
    private record Choice(UUID player, String name, String rank, Duration length, String reason) {
        Choice withLength(Duration value) {
            return new Choice(player, name, rank, value, reason);
        }

        Choice withReason(String value) {
            return new Choice(player, name, rank, length, value);
        }

        String lengthText() {
            return PlayerMenus.lengthText(length);
        }
    }

    private final RankStore store;
    private final PlayerService service;
    private final ChatPrompt prompt;
    private final Consumer<Player> mainMenu;

    PlayerMenus(RankStore store, PlayerService service, ChatPrompt prompt, Consumer<Player> mainMenu) {
        this.store = store;
        this.service = service;
        this.prompt = prompt;
        this.mainMenu = mainMenu;
    }

    // Pick a player

    void list(Player viewer, int page) {
        Menu menu = new Menu(6, text("Online players"));
        List<Player> online = Bukkit.getOnlinePlayers().stream().map(p -> (Player) p)
                .sorted(Comparator.comparing(Player::getName, String.CASE_INSENSITIVE_ORDER)).toList();
        menu.page(online, page,
                (slot, player) -> menu.button(slot, head(player),
                        c -> pickRank(viewer, player.getUniqueId(), player.getName(), 0)),
                p -> list(viewer, p));
        menu.button(BACK, Icons.back(), c -> mainMenu.accept(viewer));
        menu.label(OFFLINE_HELP, Icons.item(Material.BOOK, text("Someone offline?", NamedTextColor.YELLOW),
                Text.info("Use /rank set <player> <rank> [time] [reason]"), Text.info("or the web editor")));
        menu.open(viewer);
    }

    private ItemStack head(Player player) {
        ItemStack head = Icons.item(Material.PLAYER_HEAD, text(player.getName(), NamedTextColor.WHITE),
                describe(player.getUniqueId()));
        head.editMeta(SkullMeta.class, meta -> meta.setOwningPlayer(player));
        return head;
    }

    /** Item lore showing a player's rank, how long is left and why they have it. */
    private Component[] describe(UUID player) {
        List<Component> lines = new ArrayList<>();
        lines.add(Icons.rankName(store.rankOf(player)));
        PlayerEntry entry = store.player(player);
        Grant grant = entry == null ? null : entry.grant();
        if (grant != null && grant.temporary()) {
            lines.add(Text.info("Ends in " + Durations.format(grant.left())));
        }
        if (grant != null && !grant.reason().isEmpty()) {
            lines.add(Text.info("Reason: " + grant.reason()));
        }
        lines.add(hint("Click to change rank"));
        return lines.toArray(Component[]::new);
    }

    // Pick a rank

    private void pickRank(Player viewer, UUID player, String name, int page) {
        Menu menu = new Menu(6, text("Rank for " + name));
        Rank current = store.rankOf(player);
        menu.page(store.ranks(), page,
                (slot, rank) -> menu.button(slot,
                        Icons.rank(rank, rank == current ? Text.good("Current rank") : hint("Click to choose")),
                        c -> giveRank(viewer, new Choice(player, name, rank.id(), Duration.ZERO,
                                service.usualReason(player, rank)))),
                p -> pickRank(viewer, player, name, p));
        menu.button(BACK, Icons.back(), c -> list(viewer, 0));
        menu.open(viewer);
    }

    // How long and why

    private void giveRank(Player viewer, Choice choice) {
        if (store.rank(choice.rank()) == null) {
            pickRank(viewer, choice.player(), choice.name(), 0);
            return;
        }
        Menu menu = new Menu(5, text("Give " + choice.rank() + " to " + choice.name()));
        addLengths(menu, viewer, choice);
        addReasons(menu, viewer, choice);
        menu.button(GIVE_BACK, Icons.back(), c -> pickRank(viewer, choice.player(), choice.name(), 0));
        menu.button(GIVE_CONFIRM, Icons.item(Material.EMERALD_BLOCK, text("Give rank", NamedTextColor.GREEN),
                Text.info(choice.name() + ": " + choice.rank()), Text.info(choice.lengthText()),
                Text.info("Reason: " + choice.reason())),
                c -> confirm(viewer, choice));
        menu.open(viewer);
    }

    private void addLengths(Menu menu, Player viewer, Choice choice) {
        menu.label(LENGTH_ROW, Icons.item(Material.CLOCK, text("How long?", NamedTextColor.GOLD),
                Text.info(choice.lengthText())));
        int slot = LENGTH_ROW + 1;
        boolean custom = true;
        for (String suggestion : Grant.SUGGESTED_LENGTHS) {
            Duration length = Durations.parse(suggestion);
            boolean chosen = length.equals(choice.length());
            custom &= !chosen;
            menu.button(slot++, Icons.option(lengthText(length), chosen),
                    c -> giveRank(viewer, choice.withLength(length)));
        }
        menu.button(slot, Icons.option(custom ? "Other: " + choice.lengthText() : "Other time...", custom),
                c -> askLength(viewer, choice));
    }

    private void addReasons(Menu menu, Player viewer, Choice choice) {
        menu.label(REASON_ROW, Icons.item(Material.WRITABLE_BOOK, text("Why?", NamedTextColor.GOLD),
                Text.info(choice.reason())));
        int slot = REASON_ROW + 1;
        for (String reason : Grant.SUGGESTED_REASONS) {
            menu.button(slot++, Icons.option(reason, reason.equals(choice.reason())),
                    c -> giveRank(viewer, choice.withReason(reason)));
        }
        boolean custom = !Grant.SUGGESTED_REASONS.contains(choice.reason());
        menu.button(slot, Icons.option(custom ? "Other: " + choice.reason() : "Other reason...", custom),
                c -> askReason(viewer, choice));
    }

    private void askLength(Player viewer, Choice choice) {
        prompt.ask(viewer, "How long should it last? " + Durations.HELP, input -> {
            Duration length = Durations.parse(input);
            if (length == null) {
                viewer.sendMessage(Text.bad("That isn't a length of time. " + Durations.HELP));
            }
            giveRank(viewer, length == null ? choice : choice.withLength(length));
        }, () -> giveRank(viewer, choice));
    }

    private void askReason(Player viewer, Choice choice) {
        prompt.ask(viewer, "What's the reason?", input -> {
            boolean valid = !input.isEmpty() && input.length() <= Grant.MAX_REASON;
            if (!valid) {
                viewer.sendMessage(Text.bad("Use between 1 and " + Grant.MAX_REASON + " characters."));
            }
            giveRank(viewer, valid ? choice.withReason(input) : choice);
        }, () -> giveRank(viewer, choice));
    }

    private void confirm(Player viewer, Choice choice) {
        // Someone may have deleted the rank while this screen was open.
        if (store.rank(choice.rank()) != null) {
            service.grant(choice.player(), choice.name(), choice.rank(), choice.length(), choice.reason(),
                    viewer.getName());
            viewer.sendMessage(Text.good(choice.name() + " is now " + choice.rank() + "."));
        }
        list(viewer, 0);
    }

    private static String lengthText(Duration length) {
        return length.isZero() ? "Permanent" : Durations.format(length);
    }
}
