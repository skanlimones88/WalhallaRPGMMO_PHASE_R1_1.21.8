package walhalla.mmo.dungeons.model;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.List;

/**
 * Factory and validator for dungeon key items.
 * Keys are Tripwire Hooks with PDC data identifying dungeon type.
 */
public class DungeonKey {

    private static NamespacedKey KEY_TYPE_KEY;
    private static NamespacedKey KEY_DUNGEON_ID_KEY;

    public static void init(Plugin plugin) {
        KEY_TYPE_KEY     = new NamespacedKey(plugin, "dungeon_key_type");
        KEY_DUNGEON_ID_KEY = new NamespacedKey(plugin, "dungeon_key_id");
    }

    /** Create a key item for the given dungeon type and dungeon definition id. */
    public static ItemStack create(DungeonType type, String dungeonId) {
        ItemStack item = new ItemStack(Material.TRIPWIRE_HOOK);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(net.kyori.adventure.text.Component.text(
            "§6[Key] §e" + type.name() + " §7— " + dungeonId
        ));
        meta.lore(List.of(
            net.kyori.adventure.text.Component.text("§7Dungeon: §f" + dungeonId),
            net.kyori.adventure.text.Component.text("§7Tier: §f" + type.name()),
            net.kyori.adventure.text.Component.text("§8Right-click to open this instant dungeon.")
        ));
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        pdc.set(KEY_TYPE_KEY, PersistentDataType.STRING, type.name());
        pdc.set(KEY_DUNGEON_ID_KEY, PersistentDataType.STRING, dungeonId);
        item.setItemMeta(meta);
        return item;
    }

    /** Returns true if item is a dungeon key. */
    public static boolean isKey(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(KEY_TYPE_KEY);
    }

    public static DungeonType getType(ItemStack item) {
        if (!isKey(item)) return null;
        String val = item.getItemMeta().getPersistentDataContainer().get(KEY_TYPE_KEY, PersistentDataType.STRING);
        try { return DungeonType.valueOf(val); } catch (Exception e) { return null; }
    }

    public static String getDungeonId(ItemStack item) {
        if (!isKey(item)) return null;
        return item.getItemMeta().getPersistentDataContainer().get(KEY_DUNGEON_ID_KEY, PersistentDataType.STRING);
    }
}
