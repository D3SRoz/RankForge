package dev.rankforge.gui;

import dev.rankforge.RankForgePlugin;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;

/** Stops items being taken out of menus, and passes clicks to the menu. */
public final class MenuListener implements Listener {
    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof Menu menu)) {
            return;
        }
        event.setCancelled(true);
        Player player = (Player) event.getWhoClicked();
        // They may have lost the permission since opening the menu.
        if (!player.hasPermission(RankForgePlugin.ADMIN)) {
            player.closeInventory();
            return;
        }
        if (event.getClickedInventory() != null && event.getClick() != ClickType.DOUBLE_CLICK) {
            menu.click(event);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof Menu) {
            event.setCancelled(true);
        }
    }
}
