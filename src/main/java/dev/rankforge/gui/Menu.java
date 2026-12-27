package dev.rankforge.gui;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

/** A chest menu whose items run code when clicked. {@link MenuListener} passes the clicks on. */
public final class Menu implements InventoryHolder {
    static final int ROW = 9;
    static final int PAGE_SIZE = 5 * ROW;
    private static final int PREVIOUS = PAGE_SIZE + 3;
    private static final int NEXT = PAGE_SIZE + 5;

    private final Inventory inventory;
    private final Map<Integer, Consumer<ClickType>> buttons = new HashMap<>();
    private Consumer<ItemStack> ownItemClick = item -> {};

    Menu(int rows, Component title) {
        inventory = Bukkit.createInventory(this, rows * ROW, title);
    }

    /** Closes any of our menus that players have open. */
    public static void closeAll() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            Inventory open = player.getOpenInventory().getTopInventory();
            if (open != null && open.getHolder() instanceof Menu) {
                player.closeInventory();
            }
        }
    }

    Menu button(int slot, ItemStack item, Consumer<ClickType> action) {
        inventory.setItem(slot, item);
        buttons.put(slot, action);
        return this;
    }

    /** Adds an item that does nothing when clicked. */
    Menu label(int slot, ItemStack item) {
        inventory.setItem(slot, item);
        return this;
    }

    /** Runs when the player clicks an item in their own inventory. */
    Menu onOwnItem(Consumer<ItemStack> action) {
        ownItemClick = action;
        return this;
    }

    /** Fills the top five rows with one page of entries and adds page arrows to the sixth. */
    <T> Menu page(List<T> entries, int page, BiConsumer<Integer, T> place, Consumer<Integer> turnTo) {
        int start = page * PAGE_SIZE;
        for (int i = start; i < Math.min(entries.size(), start + PAGE_SIZE); i++) {
            place.accept(i - start, entries.get(i));
        }
        if (page > 0) {
            button(PREVIOUS, Icons.item(Material.ARROW, Component.text("Previous page")), c -> turnTo.accept(page - 1));
        }
        if (start + PAGE_SIZE < entries.size()) {
            button(NEXT, Icons.item(Material.ARROW, Component.text("Next page")), c -> turnTo.accept(page + 1));
        }
        return this;
    }

    void open(Player player) {
        player.openInventory(inventory);
    }

    void click(InventoryClickEvent event) {
        if (event.getClickedInventory().equals(inventory)) {
            Consumer<ClickType> action = buttons.get(event.getSlot());
            if (action != null) {
                action.accept(event.getClick());
            }
        } else if (event.getCurrentItem() != null && !event.getCurrentItem().getType().isAir()) {
            ownItemClick.accept(event.getCurrentItem());
        }
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}
