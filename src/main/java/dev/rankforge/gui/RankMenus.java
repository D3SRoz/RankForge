package dev.rankforge.gui;

import static dev.rankforge.gui.Icons.hint;
import static net.kyori.adventure.text.Component.text;

import dev.rankforge.rank.Rank;
import dev.rankforge.rank.RankStore;
import dev.rankforge.util.Text;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;

/**
 * The screens for listing and editing ranks. A rank may be changed or deleted while a screen
 * is open, so each click looks it up again by ID.
 */
final class RankMenus {
    private static final int BACK = 45;
    private static final int ADD = 53;

    private final RankStore store;
    private final ChatPrompt prompt;
    private final Consumer<Player> mainMenu;

    RankMenus(RankStore store, ChatPrompt prompt, Consumer<Player> mainMenu) {
        this.store = store;
        this.prompt = prompt;
        this.mainMenu = mainMenu;
    }

    // All ranks

    void list(Player viewer, int page) {
        Menu menu = new Menu(6, text("Ranks"));
        menu.page(store.ranks(), page,
                (slot, rank) -> menu.button(slot,
                        Icons.rank(rank, Text.info("Permissions: " + rank.permissions().size()), hint("Click to edit")),
                        c -> edit(viewer, rank.id())),
                p -> list(viewer, p));
        menu.button(BACK, Icons.back(), c -> mainMenu.accept(viewer));
        menu.button(ADD, Icons.item(Material.LIME_DYE, text("New rank", NamedTextColor.GREEN)),
                c -> prompt.ask(viewer, "What should the rank's ID be? For example: vip",
                        input -> create(viewer, input, page), () -> list(viewer, page)));
        menu.open(viewer);
    }

    private void create(Player viewer, String input, int page) {
        String id = input.toLowerCase(Locale.ROOT);
        if (store.rank(id) != null) {
            viewer.sendMessage(Text.bad("That rank already exists."));
            list(viewer, page);
        } else if (!Rank.validId(id)) {
            viewer.sendMessage(Text.bad("Use up to 32 letters, numbers, - or _."));
            list(viewer, page);
        } else {
            Rank rank = new Rank(id);
            rank.setDisplayName(input);
            store.add(rank);
            store.commit();
            edit(viewer, id);
        }
    }

    // One rank

    private void edit(Player viewer, String id) {
        Rank rank = store.rank(id);
        if (rank == null) {
            list(viewer, 0);
            return;
        }
        boolean isDefault = rank == store.defaultRank();
        Menu menu = new Menu(4, text("Rank: " + id));
        menu.label(4, Icons.rank(rank, Text.info("Click an item in your"), Text.info("inventory to change the icon")));
        menu.onOwnItem(item -> change(viewer, id, r -> r.setIcon(item.getType())));

        menu.button(10, Icons.item(Material.OAK_SIGN, text("Name", NamedTextColor.GOLD),
                Text.parse(rank.displayName()), hint("Click to change")),
                c -> askName(viewer, id));
        menu.button(11, Icons.item(Material.PAPER, text("Prefix", NamedTextColor.GOLD),
                rank.prefix().isEmpty() ? Text.info("None") : Text.parse(rank.prefix()).append(text(viewer.getName())),
                hint("Click to change"), hint("Right-click to remove")),
                c -> {
                    if (c.isRightClick()) {
                        change(viewer, id, r -> r.setPrefix(""));
                    } else {
                        askPrefix(viewer, id);
                    }
                });
        menu.button(12, Icons.item(Material.ANVIL, text("Weight: " + rank.weight(), NamedTextColor.GOLD),
                Text.info("Heavier ranks are listed first"), hint("Click to type a number")),
                c -> askWeight(viewer, id));
        menu.button(14, Icons.item(Material.TRIPWIRE_HOOK, text("Permissions", NamedTextColor.GOLD),
                Text.info(rank.permissions().size() + " set"), hint("Click to edit")),
                c -> permissions(viewer, id, 0));
        menu.button(15, Icons.item(Material.CHAIN_COMMAND_BLOCK, text("Inherits from", NamedTextColor.GOLD),
                Text.info(rank.parents().isEmpty() ? "Nothing" : String.join(", ", rank.parents())),
                hint("Click to edit")),
                c -> parents(viewer, id, 0));
        menu.button(16, Icons.item(isDefault ? Material.LIME_DYE : Material.GRAY_DYE,
                text(isDefault ? "This is the default rank" : "Make default", NamedTextColor.GOLD),
                Text.info("Players without a rank get this one")),
                c -> {
                    if (!isDefault) {
                        change(viewer, id, r -> store.setDefaultRank(r.id()));
                    }
                });
        menu.button(27, Icons.back(), c -> list(viewer, 0));
        if (!isDefault) {
            menu.button(35, Icons.item(Material.TNT, text("Delete rank", NamedTextColor.RED)),
                    c -> confirmDelete(viewer, id));
        }
        menu.open(viewer);
    }

    /** Changes a rank, saves, and goes back to its screen. */
    private void change(Player viewer, String id, Consumer<Rank> change) {
        Rank rank = store.rank(id);
        if (rank != null) {
            change.accept(rank);
            store.commit();
        }
        edit(viewer, id);
    }

    private void askName(Player viewer, String id) {
        askText(viewer, id, "What should this rank be called?", Rank.MAX_NAME, Rank::setDisplayName);
    }

    private void askPrefix(Player viewer, String id) {
        askText(viewer, id, "Type the new prefix. Use &a[VIP] or <green>[VIP] for colours."
                        + " A space is added at the end.",
                Rank.MAX_PREFIX - 1, (rank, prefix) -> rank.setPrefix(prefix + " "));
    }

    private void askText(Player viewer, String id, String question, int maxLength, BiConsumer<Rank, String> change) {
        prompt.ask(viewer, question, input -> {
            if (input.isEmpty() || input.length() > maxLength) {
                viewer.sendMessage(Text.bad("Use between 1 and " + maxLength + " characters."));
                edit(viewer, id);
                return;
            }
            change(viewer, id, rank -> change.accept(rank, input));
        }, () -> edit(viewer, id));
    }

    private void askWeight(Player viewer, String id) {
        prompt.ask(viewer, "What should the weight be? Type a number from 0 to " + Rank.MAX_WEIGHT + ".", input -> {
            // Five digits at most, so this can't overflow.
            if (!input.matches("\\d{1,5}") || Integer.parseInt(input) > Rank.MAX_WEIGHT) {
                viewer.sendMessage(Text.bad("That isn't a whole number from 0 to " + Rank.MAX_WEIGHT + "."));
                edit(viewer, id);
                return;
            }
            change(viewer, id, rank -> rank.setWeight(Integer.parseInt(input)));
        }, () -> edit(viewer, id));
    }

    private void confirmDelete(Player viewer, String id) {
        long holders = store.players().values().stream().filter(p -> id.equals(p.rank())).count();
        new Menu(3, text("Delete " + id + "?"))
                .button(11, Icons.item(Material.RED_CONCRETE, text("Delete " + id, NamedTextColor.RED),
                        Text.info(holders + " players will move to " + store.defaultRank().id())),
                        c -> {
                            if (store.rank(id) != null && store.rank(id) != store.defaultRank()) {
                                store.remove(id);
                                store.commit();
                            }
                            list(viewer, 0);
                        })
                .button(15, Icons.item(Material.LIME_CONCRETE, text("Keep it", NamedTextColor.GREEN)),
                        c -> edit(viewer, id))
                .open(viewer);
    }

    // A rank's permissions

    private void permissions(Player viewer, String id, int page) {
        Rank rank = store.rank(id);
        if (rank == null) {
            list(viewer, 0);
            return;
        }
        Menu menu = new Menu(6, text("Permissions: " + id));
        List<Map.Entry<String, Boolean>> entries = rank.permissions().entrySet().stream()
                .map(Map.Entry::copyOf).sorted(Map.Entry.comparingByKey()).toList();
        menu.page(entries, page,
                (slot, entry) -> menu.button(slot, permissionIcon(entry.getKey(), entry.getValue()),
                        c -> clickPermission(viewer, id, entry, c, page)),
                p -> permissions(viewer, id, p));
        menu.button(BACK, Icons.back(), c -> edit(viewer, id));
        menu.button(ADD, Icons.item(Material.LIME_DYE, text("Add permission", NamedTextColor.GREEN),
                Text.info("Adding a lot? Use /rank web")),
                c -> prompt.ask(viewer, "Which permission? Put - in front to deny it.",
                        input -> addPermission(viewer, id, input, page), () -> permissions(viewer, id, page)));
        menu.open(viewer);
    }

    private static ItemStack permissionIcon(String node, boolean allowed) {
        return Icons.item(allowed ? Material.LIME_CONCRETE : Material.RED_CONCRETE,
                text(node, allowed ? NamedTextColor.GREEN : NamedTextColor.RED),
                Text.info(allowed ? "Allowed" : "Denied"),
                hint("Left-click to " + (allowed ? "deny" : "allow")), hint("Right-click to remove"));
    }

    private void clickPermission(Player viewer, String id, Map.Entry<String, Boolean> entry, ClickType click, int page) {
        Rank rank = store.rank(id);
        int lastPage = 0;
        if (rank != null) {
            if (click.isRightClick()) {
                rank.permissions().remove(entry.getKey());
            } else {
                rank.permissions().put(entry.getKey(), !entry.getValue());
            }
            store.commit();
            lastPage = Math.max(0, (rank.permissions().size() - 1) / Menu.PAGE_SIZE);
        }
        permissions(viewer, id, Math.min(page, lastPage));
    }

    private void addPermission(Player viewer, String id, String input, int page) {
        boolean allowed = !input.startsWith("-");
        String node = (allowed ? input : input.substring(1)).toLowerCase(Locale.ROOT);
        Rank rank = store.rank(id);
        if (!Rank.validNode(node)) {
            viewer.sendMessage(Text.bad("That isn't a valid permission."));
        } else if (rank != null) {
            rank.permissions().put(node, allowed);
            store.commit();
        }
        permissions(viewer, id, page);
    }

    // Which ranks a rank inherits from

    private void parents(Player viewer, String id, int page) {
        Rank rank = store.rank(id);
        if (rank == null) {
            list(viewer, 0);
            return;
        }
        Menu menu = new Menu(6, text("Inherits from: " + id));
        List<Rank> others = store.ranks().stream().filter(r -> r != rank).toList();
        menu.page(others, page,
                (slot, other) -> menu.button(slot, parentIcon(rank, other), c -> {
                    toggleParent(id, other.id());
                    parents(viewer, id, page);
                }),
                p -> parents(viewer, id, p));
        menu.button(BACK, Icons.back(), c -> edit(viewer, id));
        menu.open(viewer);
    }

    private ItemStack parentIcon(Rank rank, Rank other) {
        if (rank.parents().contains(other.id())) {
            return Icons.rank(other, Text.good("Inherited"), hint("Click to remove"));
        }
        if (store.wouldLoop(rank.id(), other.id())) {
            return Icons.rank(other, Text.info("Already inherits from " + rank.id()), Component.empty());
        }
        return Icons.rank(other, Text.info("Not inherited"), hint("Click to add"));
    }

    private void toggleParent(String id, String parent) {
        Rank rank = store.rank(id);
        if (rank == null || store.rank(parent) == null) {
            return;
        }
        if (rank.parents().remove(parent) || (!store.wouldLoop(id, parent) && rank.parents().add(parent))) {
            store.commit();
        }
    }
}
