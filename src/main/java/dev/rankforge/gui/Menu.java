package dev.rankforge.gui;

import dev.rankforge.RankForgePlugin;
import dev.rankforge.Text;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;

/** A chest menu whose items run code when clicked. */
public final class Menu implements InventoryHolder {
    public static final int PAGE_SIZE = 45;

    private final Inventory inventory;
    private final Map<Integer, Consumer<ClickType>> buttons = new HashMap<>();
    private Consumer<ItemStack> ownItemClick = item -> {};

    public Menu(int rows, Component title) {
        inventory = Bukkit.createInventory(this, rows * 9, title);
    }

    public Menu button(int slot, ItemStack item, Consumer<ClickType> action) {
        inventory.setItem(slot, item);
        buttons.put(slot, action);
        return this;
    }

    /** Runs when the player clicks an item in their own inventory. */
    public Menu onOwnItem(Consumer<ItemStack> action) {
        ownItemClick = action;
        return this;
    }

    /** Fills the top five rows with one page of entries and adds page arrows to the sixth. */
    public <T> Menu page(List<T> entries, int page, BiConsumer<Integer, T> place, Consumer<Integer> turnTo) {
        int start = page * PAGE_SIZE;
        for (int i = start; i < Math.min(entries.size(), start + PAGE_SIZE); i++) {
            place.accept(i - start, entries.get(i));
        }
        if (page > 0) {
            button(48, item(Material.ARROW, Component.text("Previous page")), c -> turnTo.accept(page - 1));
        }
        if (start + PAGE_SIZE < entries.size()) {
            button(50, item(Material.ARROW, Component.text("Next page")), c -> turnTo.accept(page + 1));
        }
        return this;
    }

    public void open(Player player) {
        player.openInventory(inventory);
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    public static ItemStack item(Material material, Component name, Component... lore) {
        ItemStack item = new ItemStack(material);
        item.editMeta(meta -> {
            meta.displayName(Text.item(name));
            meta.lore(java.util.Arrays.stream(lore).map(Text::item).toList());
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        });
        return item;
    }

    public static void closeAll() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            Inventory open = player.getOpenInventory().getTopInventory();
            if (open != null && open.getHolder() instanceof Menu) {
                player.closeInventory();
            }
        }
    }

    public static final class Clicks implements Listener {
        @EventHandler(priority = EventPriority.HIGH)
        public void onClick(InventoryClickEvent event) {
            if (!(event.getInventory().getHolder() instanceof Menu menu)) {
                return;
            }
            event.setCancelled(true);
            Player player = (Player) event.getWhoClicked();
            if (!player.hasPermission(RankForgePlugin.ADMIN)) {
                player.closeInventory();
                return;
            }
            if (event.getClickedInventory() == null || event.getClick() == ClickType.DOUBLE_CLICK) {
                return;
            }
            if (event.getClickedInventory().equals(menu.inventory)) {
                Consumer<ClickType> action = menu.buttons.get(event.getSlot());
                if (action != null) {
                    action.accept(event.getClick());
                }
            } else if (event.getCurrentItem() != null && !event.getCurrentItem().getType().isAir()) {
                menu.ownItemClick.accept(event.getCurrentItem());
            }
        }

        @EventHandler(priority = EventPriority.HIGH)
        public void onDrag(InventoryDragEvent event) {
            if (event.getInventory().getHolder() instanceof Menu) {
                event.setCancelled(true);
            }
        }
    }
}
