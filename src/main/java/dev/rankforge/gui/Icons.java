package dev.rankforge.gui;

import dev.rankforge.rank.Rank;
import dev.rankforge.util.Text;
import java.util.Arrays;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;

/** Makes the items shown in menus. */
final class Icons {
    private Icons() {}

    static ItemStack item(Material material, Component name, Component... lore) {
        ItemStack item = new ItemStack(material);
        item.editMeta(meta -> {
            meta.displayName(Text.item(name));
            meta.lore(Arrays.stream(lore).map(Text::item).toList());
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        });
        return item;
    }

    static ItemStack rank(Rank rank, Component... lore) {
        Component[] lines = Stream.concat(Stream.of(Text.info("Weight: " + rank.weight())), Arrays.stream(lore))
                .toArray(Component[]::new);
        return item(rank.icon(), rankName(rank), lines);
    }

    /** One of several choices, lit up if it is the chosen one. */
    static ItemStack option(String label, boolean chosen) {
        return item(chosen ? Material.LIME_DYE : Material.GRAY_DYE,
                Component.text(label, chosen ? NamedTextColor.GREEN : NamedTextColor.WHITE),
                chosen ? Text.good("Selected") : hint("Click to choose"));
    }

    static ItemStack back() {
        return item(Material.ARROW, Component.text("Back"));
    }

    static Component rankName(Rank rank) {
        return Text.parse(rank.displayName()).colorIfAbsent(NamedTextColor.WHITE);
    }

    static Component hint(String text) {
        return Component.text(text, NamedTextColor.YELLOW);
    }
}
