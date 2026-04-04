package walhalla.mmo.weaponmods;

import walhalla.mmo.weaponmods.model.WeaponMod;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.List;
import java.util.Optional;

/**
 * Factory for Mod Chip items.
 * Material: NETHER_BRICK (visually distinct, not used elsewhere).
 * PDC key "mod_id" stores the WeaponMod id.
 */
public class ModItem {

    private final NamespacedKey KEY_MOD_ID;

    public ModItem(Plugin plugin) {
        this.KEY_MOD_ID = new NamespacedKey(plugin, "mod_id");
    }

    public ItemStack create(WeaponMod mod) {
        ItemStack item = new ItemStack(Material.NETHER_BRICK);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(mod.modType.color + "§lMod Chip: §r" + mod.modType.color + mod.displayName);
        meta.setLore(List.of(
            "§7" + mod.description,
            "§8──────────────────",
            "§7Tipo: " + mod.modType.color + mod.modType.displayName,
            mod.procChance > 0 ? "§7Proc: §f" + (int)(mod.procChance * 100) + "%" : "",
            mod.weaponFilter != null ? "§8Solo para: §e" + mod.weaponFilter : "§8Cualquier arma",
            "§8──────────────────",
            "§eSostén el arma en mano + este chip en offhand",
            "§eClick derecho sobre un yunque para aplicar"
        ));
        meta.getPersistentDataContainer().set(KEY_MOD_ID, PersistentDataType.STRING, mod.id);
        item.setItemMeta(meta);
        return item;
    }

    public boolean isModChip(ItemStack item) {
        if (item == null || item.getType() != Material.NETHER_BRICK) return false;
        ItemMeta meta = item.getItemMeta();
        return meta != null && meta.getPersistentDataContainer().has(KEY_MOD_ID, PersistentDataType.STRING);
    }

    public Optional<String> getModId(ItemStack item) {
        if (!isModChip(item)) return Optional.empty();
        return Optional.ofNullable(
            item.getItemMeta().getPersistentDataContainer().get(KEY_MOD_ID, PersistentDataType.STRING));
    }
}
