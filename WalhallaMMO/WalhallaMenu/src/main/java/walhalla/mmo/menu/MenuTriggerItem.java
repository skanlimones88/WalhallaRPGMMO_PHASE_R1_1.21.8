package walhalla.mmo.menu;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.List;

/**
 * The permanent hotbar item (slot 8) that opens the main menu on right-click.
 * Tagged with PDC key "menu_trigger" so it's always identifiable.
 */
public class MenuTriggerItem {

    public static final int HOTBAR_SLOT = 8; // last hotbar slot

    private final NamespacedKey key;

    public MenuTriggerItem(Plugin plugin) {
        this.key = new NamespacedKey(plugin, "menu_trigger");
    }

    public ItemStack create() {
        ItemStack item = new ItemStack(Material.NETHER_STAR);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName("§6§lMenú Walhalla");
        meta.setLore(List.of(
            "§7Click derecho para abrir el menú.",
            "§8Este ítem no puede ser eliminado."
        ));
        meta.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    public boolean isTrigger(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(key, PersistentDataType.BYTE);
    }
}
