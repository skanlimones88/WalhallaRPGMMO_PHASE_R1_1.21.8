package walhalla.mmo.menu;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.Arrays;
import java.util.List;

/** Lightweight item-builder helper. */
public final class MenuUtil {

    public static final int UI_BANNER  = 9100;
    public static final int UI_PROFILE = 9101;
    public static final int UI_SKILLS  = 9102;
    public static final int UI_SPELLS  = 9103;
    public static final int UI_GUILD   = 9104;
    public static final int UI_PARTY   = 9105;
    public static final int UI_GLORIA  = 9106;
    public static final int UI_DAILY   = 9107;
    public static final int UI_ECON    = 9108;
    public static final int UI_BRANCH  = 9109;
    public static final int UI_GUIDE   = 9110;
    public static final int UI_CLOSE   = 9111;
    public static final int UI_BACK    = 9112;
    public static final int UI_MARKET  = 9113;
    public static final int UI_CLAIM   = 9114;

    private MenuUtil() {}

    public static ItemStack item(Material mat, String name, String... lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        if (lore.length > 0) {
            meta.setLore(Arrays.asList(lore));
        }
        item.setItemMeta(meta);
        return item;
    }

    public static ItemStack item(Material mat, int modelData, String name, String... lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        if (lore.length > 0) {
            meta.setLore(Arrays.asList(lore));
        }
        meta.setCustomModelData(modelData);
        item.setItemMeta(meta);
        return item;
    }

    public static ItemStack item(Material mat, String name, List<String> lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    public static ItemStack item(Material mat, int modelData, String name, List<String> lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        meta.setLore(lore);
        meta.setCustomModelData(modelData);
        item.setItemMeta(meta);
        return item;
    }

    public static ItemStack glass(org.bukkit.DyeColor color) {
        return glass(color, " ");
    }

    public static ItemStack glass(org.bukkit.DyeColor color, String name) {
        Material mat = switch (color) {
            case GRAY  -> Material.GRAY_STAINED_GLASS_PANE;
            case BLACK -> Material.BLACK_STAINED_GLASS_PANE;
            case CYAN  -> Material.CYAN_STAINED_GLASS_PANE;
            case BLUE  -> Material.BLUE_STAINED_GLASS_PANE;
            case LIGHT_BLUE -> Material.LIGHT_BLUE_STAINED_GLASS_PANE;
            default    -> Material.GRAY_STAINED_GLASS_PANE;
        };
        return item(mat, name);
    }

    public static String divider() {
        return "§8§m────────────────────";
    }

    public static String progressBar(long current, long max, int length, String fillColor, String emptyColor) {
        if (max <= 0) {
            return emptyColor + "▪".repeat(length);
        }
        int filled = (int) Math.min(length, (current * length) / Math.max(1L, max));
        return fillColor + "█".repeat(filled) + emptyColor + "▒".repeat(Math.max(0, length - filled));
    }
}
