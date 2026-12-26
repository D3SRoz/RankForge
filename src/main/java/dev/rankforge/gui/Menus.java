package dev.rankforge.gui;

import static net.kyori.adventure.text.Component.text;

import dev.rankforge.Durations;
import dev.rankforge.PlayerService;
import dev.rankforge.Rank;
import dev.rankforge.RankStore;
import dev.rankforge.Text;
import dev.rankforge.web.WebEditor;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

/** Every in-game screen. */
public final class Menus {
    private static final int BACK = 45;
    private static final int ADD = 53;

    /** Suggested reasons for giving a rank. */
    public static final List<String> REASONS = List.of("Promotion", "Demotion", "Purchase", "Event reward");
    private static final List<String> LENGTHS = List.of("permanent", "1h", "1d", "7d", "30d", "90d");

    private final RankStore store;
    private final PlayerService service;
    private final ChatPrompt prompt;
    private final WebEditor web;

    public Menus(RankStore store, PlayerService service, ChatPrompt prompt, WebEditor web) {
        this.store = store;
        this.service = service;
        this.prompt = prompt;
        this.web = web;
    }

    public void main(Player viewer) {
        new Menu(3, text("Rank manager"))
                .button(11, Menu.item(Material.NAME_TAG, text("Ranks", NamedTextColor.GOLD),
                        Text.info(store.ranks().size() + " ranks"), Text.info("Edit prefixes and permissions")),
                        c -> ranks(viewer, 0))
                .button(13, Menu.item(Material.PLAYER_HEAD, text("Players", NamedTextColor.AQUA),
                        Text.info("Choose a player's rank")), c -> players(viewer, 0))
                .button(15, Menu.item(Material.WRITABLE_BOOK, text("Web editor", NamedTextColor.GREEN),
                        Text.info("Get a private link in chat")), c -> {
                            viewer.closeInventory();
                            web.sendLink(viewer);
                        })
                .open(viewer);
    }

    private void ranks(Player viewer, int page) {
        Menu menu = new Menu(6, text("Ranks"));
        menu.page(store.ranks(), page, (slot, rank) -> menu.button(slot, icon(rank,
                Text.info("Permissions: " + rank.permissions.size()),
                text("Click to edit", NamedTextColor.YELLOW)), c -> rank(viewer, rank.id)), p -> ranks(viewer, p));
        menu.button(BACK, back(), c -> main(viewer));
        menu.button(ADD, Menu.item(Material.LIME_DYE, text("New rank", NamedTextColor.GREEN)), c ->
                prompt.ask(viewer, "What should the rank's ID be? For example: vip", input -> {
                    String id = input.toLowerCase(Locale.ROOT);
                    if (!Rank.validId(id) || store.rank(id) != null) {
                        viewer.sendMessage(Text.bad(store.rank(id) != null ? "That rank already exists."
                                : "Use up to 32 letters, numbers, - or _."));
                        ranks(viewer, page);
                        return;
                    }
                    Rank rank = new Rank(id);
                    rank.displayName = input;
                    store.add(rank);
                    store.commit();
                    rank(viewer, id);
                }, () -> ranks(viewer, page)));
        menu.open(viewer);
    }

    private void rank(Player viewer, String id) {
        Rank rank = store.rank(id);
        if (rank == null) {
            ranks(viewer, 0);
            return;
        }
        boolean isDefault = rank == store.defaultRank();
        Menu menu = new Menu(4, text("Rank: " + id));
        menu.button(4, icon(rank, Text.info("Click an item in your"), Text.info("inventory to change the icon")), c -> {});
        menu.onOwnItem(item -> edit(viewer, id, r -> r.icon = item.getType()));

        menu.button(10, Menu.item(Material.OAK_SIGN, text("Name", NamedTextColor.GOLD),
                Text.parse(rank.displayName), hint("Click to change")), c ->
                askText(viewer, id, "What should this rank be called?", 64, (r, v) -> r.displayName = v));
        menu.button(11, Menu.item(Material.PAPER, text("Prefix", NamedTextColor.GOLD),
                rank.prefix.isEmpty() ? Text.info("None") : Text.parse(rank.prefix).append(text(viewer.getName())),
                hint("Click to change"), hint("Right-click to remove")), c -> {
                    if (c.isRightClick()) {
                        edit(viewer, id, r -> r.prefix = "");
                    } else {
                        askText(viewer, id, "Type the new prefix. Use &a[VIP] or <green>[VIP] for colours."
                                + " A space is added at the end.", 128, (r, v) -> r.prefix = v + " ");
                    }
                });
        menu.button(12, Menu.item(Material.ANVIL, text("Weight: " + rank.weight(), NamedTextColor.GOLD),
                Text.info("Heavier ranks are listed first"),
                hint("Click to type a number")), c -> askWeight(viewer, id));
        menu.button(14, Menu.item(Material.TRIPWIRE_HOOK, text("Permissions", NamedTextColor.GOLD),
                Text.info(rank.permissions.size() + " set"), hint("Click to edit")), c -> permissions(viewer, id, 0));
        menu.button(15, Menu.item(Material.CHAIN_COMMAND_BLOCK, text("Inherits from", NamedTextColor.GOLD),
                Text.info(rank.parents.isEmpty() ? "Nothing" : String.join(", ", rank.parents)),
                hint("Click to edit")), c -> parents(viewer, id, 0));
        menu.button(16, Menu.item(isDefault ? Material.LIME_DYE : Material.GRAY_DYE,
                text(isDefault ? "This is the default rank" : "Make default", NamedTextColor.GOLD),
                Text.info("Players without a rank get this one")), c -> {
                    if (!isDefault) {
                        edit(viewer, id, r -> store.defaultRank(r.id));
                    }
                });
        menu.button(27, back(), c -> ranks(viewer, 0));
        if (!isDefault) {
            menu.button(35, Menu.item(Material.TNT, text("Delete rank", NamedTextColor.RED)), c -> confirmDelete(viewer, id));
        }
        menu.open(viewer);
    }

    private void askWeight(Player viewer, String id) {
        prompt.ask(viewer, "What should the weight be? Type a number from 0 to " + Rank.MAX_WEIGHT + ".", input -> {
            // Five digits at most, so this can't overflow.
            if (!input.matches("\\d{1,5}") || Integer.parseInt(input) > Rank.MAX_WEIGHT) {
                viewer.sendMessage(Text.bad("That isn't a whole number from 0 to " + Rank.MAX_WEIGHT + "."));
                rank(viewer, id);
                return;
            }
            edit(viewer, id, r -> r.weight(Integer.parseInt(input)));
        }, () -> rank(viewer, id));
    }

    private void confirmDelete(Player viewer, String id) {
        long holders = store.players().values().stream().filter(p -> id.equals(p.rank())).count();
        new Menu(3, text("Delete " + id + "?"))
                .button(11, Menu.item(Material.RED_CONCRETE, text("Delete " + id, NamedTextColor.RED),
                        Text.info(holders + " players will move to " + store.defaultRank().id)), c -> {
                            if (store.rank(id) != null && store.rank(id) != store.defaultRank()) {
                                store.remove(id);
                                store.commit();
                            }
                            ranks(viewer, 0);
                        })
                .button(15, Menu.item(Material.LIME_CONCRETE, text("Keep it", NamedTextColor.GREEN)), c -> rank(viewer, id))
                .open(viewer);
    }

    private void permissions(Player viewer, String id, int page) {
        Rank rank = store.rank(id);
        if (rank == null) {
            ranks(viewer, 0);
            return;
        }
        Menu menu = new Menu(6, text("Permissions: " + id));
        List<Map.Entry<String, Boolean>> entries = rank.permissions.entrySet().stream()
                .map(Map.Entry::copyOf).sorted(Map.Entry.comparingByKey()).toList();
        menu.page(entries, page, (slot, entry) -> {
            boolean allowed = entry.getValue();
            menu.button(slot, Menu.item(allowed ? Material.LIME_CONCRETE : Material.RED_CONCRETE,
                    text(entry.getKey(), allowed ? NamedTextColor.GREEN : NamedTextColor.RED),
                    Text.info(allowed ? "Allowed" : "Denied"),
                    hint("Left-click to " + (allowed ? "deny" : "allow")), hint("Right-click to remove")), c -> {
                        Rank current = store.rank(id);
                        if (current != null) {
                            if (c.isRightClick()) {
                                current.permissions.remove(entry.getKey());
                            } else {
                                current.permissions.put(entry.getKey(), !allowed);
                            }
                            store.commit();
                        }
                        int last = current == null ? 0 : Math.max(0, (current.permissions.size() - 1) / Menu.PAGE_SIZE);
                        permissions(viewer, id, Math.min(page, last));
                    });
        }, p -> permissions(viewer, id, p));
        menu.button(BACK, back(), c -> rank(viewer, id));
        menu.button(ADD, Menu.item(Material.LIME_DYE, text("Add permission", NamedTextColor.GREEN),
                Text.info("Adding a lot? Use /rank web")), c ->
                prompt.ask(viewer, "Which permission? Put - in front to deny it.", input -> {
                    boolean allowed = !input.startsWith("-");
                    String node = (allowed ? input : input.substring(1)).toLowerCase(Locale.ROOT);
                    Rank current = store.rank(id);
                    if (!Rank.validNode(node)) {
                        viewer.sendMessage(Text.bad("That isn't a valid permission."));
                    } else if (current != null) {
                        current.permissions.put(node, allowed);
                        store.commit();
                    }
                    permissions(viewer, id, page);
                }, () -> permissions(viewer, id, page)));
        menu.open(viewer);
    }

    private void parents(Player viewer, String id, int page) {
        Rank rank = store.rank(id);
        if (rank == null) {
            ranks(viewer, 0);
            return;
        }
        Menu menu = new Menu(6, text("Inherits from: " + id));
        List<Rank> others = store.ranks().stream().filter(r -> r != rank).toList();
        menu.page(others, page, (slot, other) -> {
            boolean on = rank.parents.contains(other.id);
            boolean loop = !on && store.wouldLoop(id, other.id);
            menu.button(slot, icon(other, on ? text("Inherited", NamedTextColor.GREEN)
                            : Text.info(loop ? "Already inherits from " + id : "Not inherited"),
                    loop ? Component.empty() : hint("Click to " + (on ? "remove" : "add"))), c -> {
                        Rank current = store.rank(id);
                        if (current != null && store.rank(other.id) != null) {
                            if (current.parents.remove(other.id)
                                    || (!store.wouldLoop(id, other.id) && current.parents.add(other.id))) {
                                store.commit();
                            }
                        }
                        parents(viewer, id, page);
                    });
        }, p -> parents(viewer, id, p));
        menu.button(BACK, back(), c -> rank(viewer, id));
        menu.open(viewer);
    }

    private void players(Player viewer, int page) {
        Menu menu = new Menu(6, text("Online players"));
        List<Player> online = Bukkit.getOnlinePlayers().stream().map(p -> (Player) p)
                .sorted(Comparator.comparing(Player::getName, String.CASE_INSENSITIVE_ORDER)).toList();
        menu.page(online, page, (slot, player) -> {
            ItemStack head = Menu.item(Material.PLAYER_HEAD, text(player.getName(), NamedTextColor.WHITE),
                    describe(player.getUniqueId()));
            head.editMeta(SkullMeta.class, meta -> meta.setOwningPlayer(player));
            menu.button(slot, head, c -> pickRank(viewer, player.getUniqueId(), player.getName(), 0));
        }, p -> players(viewer, p));
        menu.button(BACK, back(), c -> main(viewer));
        menu.button(ADD, Menu.item(Material.BOOK, text("Someone offline?", NamedTextColor.YELLOW),
                Text.info("Use /rank set <player> <rank> [time] [reason]"), Text.info("or the web editor")), c -> {});
        menu.open(viewer);
    }

    /** Item lore showing a player's rank, how long is left and why they have it. */
    private Component[] describe(UUID player) {
        List<Component> lines = new ArrayList<>();
        lines.add(Text.parse(store.rankOf(player).displayName).colorIfAbsent(NamedTextColor.WHITE));
        RankStore.PlayerEntry entry = store.player(player);
        RankStore.Grant grant = entry == null ? null : entry.grant();
        if (grant != null && grant.temporary()) {
            lines.add(Text.info("Ends in " + Durations.format(grant.left())));
        }
        if (grant != null && !grant.reason().isEmpty()) {
            lines.add(Text.info("Reason: " + grant.reason()));
        }
        lines.add(hint("Click to change rank"));
        return lines.toArray(Component[]::new);
    }

    /** The choices made so far on the screen for giving a rank. */
    private record Choice(UUID player, String name, String rank, Duration length, String reason) {
        Choice length(Duration value) {
            return new Choice(player, name, rank, value, reason);
        }

        Choice reason(String value) {
            return new Choice(player, name, rank, length, value);
        }
    }

    private void giveRank(Player viewer, Choice choice) {
        Rank rank = store.rank(choice.rank());
        if (rank == null) {
            pickRank(viewer, choice.player(), choice.name(), 0);
            return;
        }
        Menu menu = new Menu(5, text("Give " + rank.id + " to " + choice.name()));
        String length = choice.length().isZero() ? "Permanent" : Durations.format(choice.length());

        menu.button(9, Menu.item(Material.CLOCK, text("How long?", NamedTextColor.GOLD), Text.info(length)), c -> {});
        boolean listed = false;
        for (int i = 0; i < LENGTHS.size(); i++) {
            Duration option = Durations.parse(LENGTHS.get(i));
            boolean on = option.equals(choice.length());
            listed |= on;
            menu.button(10 + i, option(option.isZero() ? "Permanent" : Durations.format(option), on),
                    c -> giveRank(viewer, choice.length(option)));
        }
        menu.button(16, option(listed ? "Other time..." : "Other: " + length, !listed), c ->
                prompt.ask(viewer, "How long should it last? " + Durations.HELP, input -> {
                    Duration typed = Durations.parse(input);
                    if (typed == null) {
                        viewer.sendMessage(Text.bad("That isn't a length of time. " + Durations.HELP));
                    }
                    giveRank(viewer, typed == null ? choice : choice.length(typed));
                }, () -> giveRank(viewer, choice)));

        menu.button(18, Menu.item(Material.WRITABLE_BOOK, text("Why?", NamedTextColor.GOLD), Text.info(choice.reason())), c -> {});
        for (int i = 0; i < REASONS.size(); i++) {
            String option = REASONS.get(i);
            menu.button(19 + i, option(option, option.equals(choice.reason())), c -> giveRank(viewer, choice.reason(option)));
        }
        boolean custom = !REASONS.contains(choice.reason());
        menu.button(19 + REASONS.size(), option(custom ? "Other: " + choice.reason() : "Other reason...", custom), c ->
                prompt.ask(viewer, "What's the reason?", input -> {
                    boolean ok = !input.isEmpty() && input.length() <= RankStore.MAX_REASON;
                    if (!ok) {
                        viewer.sendMessage(Text.bad("Use between 1 and " + RankStore.MAX_REASON + " characters."));
                    }
                    giveRank(viewer, ok ? choice.reason(input) : choice);
                }, () -> giveRank(viewer, choice)));

        menu.button(36, back(), c -> pickRank(viewer, choice.player(), choice.name(), 0));
        menu.button(40, Menu.item(Material.EMERALD_BLOCK, text("Give rank", NamedTextColor.GREEN),
                Text.info(choice.name() + ": " + rank.id), Text.info(length), Text.info("Reason: " + choice.reason())), c -> {
                    if (store.rank(rank.id) != null) {
                        service.grant(choice.player(), choice.name(), rank.id, choice.length(), choice.reason(), viewer.getName());
                        viewer.sendMessage(Text.good(choice.name() + " is now " + rank.id + "."));
                    }
                    players(viewer, 0);
                });
        menu.open(viewer);
    }

    private static ItemStack option(String label, boolean on) {
        return Menu.item(on ? Material.LIME_DYE : Material.GRAY_DYE,
                text(label, on ? NamedTextColor.GREEN : NamedTextColor.WHITE), on ? Text.good("Selected") : hint("Click to choose"));
    }

    private void pickRank(Player viewer, UUID player, String name, int page) {
        Menu menu = new Menu(6, text("Rank for " + name));
        Rank current = store.rankOf(player);
        menu.page(store.ranks(), page, (slot, rank) -> menu.button(slot, icon(rank,
                rank == current ? text("Current rank", NamedTextColor.GREEN) : hint("Click to choose")), c ->
                giveRank(viewer, new Choice(player, name, rank.id, Duration.ZERO, service.usualReason(player, rank)))), p -> pickRank(viewer, player, name, p));
        menu.button(BACK, back(), c -> players(viewer, 0));
        menu.open(viewer);
    }

    private void edit(Player viewer, String id, Consumer<Rank> change) {
        Rank rank = store.rank(id);
        if (rank != null) {
            change.accept(rank);
            store.commit();
        }
        rank(viewer, id);
    }

    private interface TextChange {
        void apply(Rank rank, String value);
    }

    private void askText(Player viewer, String id, String question, int max, TextChange change) {
        prompt.ask(viewer, question, input -> {
            if (input.isEmpty() || input.length() >= max) {
                viewer.sendMessage(Text.bad("Use between 1 and " + (max - 1) + " characters."));
                rank(viewer, id);
                return;
            }
            edit(viewer, id, r -> change.apply(r, input));
        }, () -> rank(viewer, id));
    }

    private static ItemStack icon(Rank rank, Component... lore) {
        Component[] lines = new Component[lore.length + 1];
        lines[0] = Text.info("Weight: " + rank.weight());
        System.arraycopy(lore, 0, lines, 1, lore.length);
        return Menu.item(rank.icon, Text.parse(rank.displayName).colorIfAbsent(NamedTextColor.WHITE), lines);
    }

    private static ItemStack back() {
        return Menu.item(Material.ARROW, text("Back"));
    }

    private static Component hint(String text) {
        return text(text, NamedTextColor.YELLOW);
    }
}
