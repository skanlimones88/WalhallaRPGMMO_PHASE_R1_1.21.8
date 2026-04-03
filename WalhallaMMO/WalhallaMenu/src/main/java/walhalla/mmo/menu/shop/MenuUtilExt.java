package walhalla.mmo.menu.shop;

import org.bukkit.DyeColor;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.Arrays;
import java.util.List;

final class MenuUtilExt {
    private MenuUtilExt() {}

    static ItemStack button(Material mat, String name, String... lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        meta.setLore(Arrays.asList(lore));
        item.setItemMeta(meta);
        return item;
    }

    static ItemStack glass(DyeColor color, String name) {
        Material mat = switch (color) {
            case GRAY -> Material.GRAY_STAINED_GLASS_PANE;
            case BLACK -> Material.BLACK_STAINED_GLASS_PANE;
            case ORANGE -> Material.ORANGE_STAINED_GLASS_PANE;
            case YELLOW -> Material.YELLOW_STAINED_GLASS_PANE;
            case GREEN -> Material.LIME_STAINED_GLASS_PANE;
            case RED -> Material.RED_STAINED_GLASS_PANE;
            case LIGHT_BLUE -> Material.LIGHT_BLUE_STAINED_GLASS_PANE;
            default -> Material.GRAY_STAINED_GLASS_PANE;
        };
        return button(mat, name);
    }
}
