package walhalla.mmo.weaponmods;

import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.weaponmods.db.ModDatabase;
import walhalla.mmo.weaponmods.model.WeaponMod;

import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/**
 * Player right-clicks an Anvil with:
 *   - Main hand: a custom weapon (has weapon_id PDC)
 *   - Off hand:  a Mod Chip (has mod_id PDC)
 * → attempts to apply the mod.
 */
public class ModApplicationListener implements Listener {

    private final ModManager  modManager;
    private final ModRegistry registry;
    private final ModItem     modItem;

    public ModApplicationListener(ModManager modManager, ModRegistry registry, ModItem modItem) {
        this.modManager = modManager;
        this.registry   = registry;
        this.modItem    = modItem;
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (e.getClickedBlock() == null) return;

        Material blockType = e.getClickedBlock().getType();
        boolean isAnvil = blockType == Material.ANVIL
            || blockType == Material.CHIPPED_ANVIL
            || blockType == Material.DAMAGED_ANVIL;
        if (!isAnvil) return;

        Player p = e.getPlayer();
        ItemStack mainHand = p.getInventory().getItemInMainHand();
        ItemStack offHand  = p.getInventory().getItemInOffHand();

        if (!modItem.isModChip(offHand)) return;
        e.setCancelled(true);

        // Check main hand is a custom weapon with a registered weapon key
        String weaponKey = WalhallaAPI.get().getWeaponPath().getWeaponKey(mainHand);
        if (weaponKey == null) {
            p.sendMessage("§cSostén un arma Walhalla en la mano principal.");
            return;
        }
        // Require a Walhalla-forged weapon (has weapon_id PDC stamped by WalhallaWeapons).
        // Vanilla items can match weaponKey via material fallback, so we need this stricter gate.
        // The instance_id is created on the FIRST successful apply() — do NOT require it here.
        if (!isWalhallaForged(mainHand)) {
            p.sendMessage("§cEsta arma no puede ser modificada (no forjada por Walhalla).");
            return;
        }

        String modId = modItem.getModId(offHand).orElse(null);
        if (modId == null) return;
        WeaponMod mod = registry.get(modId).orElse(null);
        if (mod == null) { p.sendMessage("§cMod inválido."); return; }

        ModManager.ApplyResult result = modManager.apply(mainHand, mod, weaponKey);
        switch (result) {
            case SUCCESS -> {
                // Consume mod chip
                offHand.setAmount(offHand.getAmount() - 1);
                p.sendMessage("§a[Mod] §r" + mod.formatLoreLine() + " §aañadido!");
                p.getWorld().playSound(p.getLocation(),
                    org.bukkit.Sound.BLOCK_ANVIL_USE, 1f, 1.2f);
            }
            case SLOTS_FULL      -> p.sendMessage("§c¡Esta arma ya tiene " + ModDatabase.MAX_MODS + " mods!");
            case ALREADY_APPLIED -> p.sendMessage("§cEste mod ya está aplicado en esta arma.");
            case MOD_INCOMPATIBLE -> p.sendMessage("§cEste mod no es compatible con §e" + weaponKey + "§c.");
            case WEAPON_NOT_CUSTOM -> p.sendMessage("§cSolo armas Walhalla pueden ser modificadas.");
        }
    }

    /** True if the item has a Walhalla-stamped weapon id in its PDC (set by WalhallaWeapons on creation). */
    private boolean isWalhallaForged(ItemStack item) {
        if (item == null) return false;
        var meta = item.getItemMeta();
        if (meta == null) return false;
        var pdc  = meta.getPersistentDataContainer();
        // Check both known marker keys; either one proves custom-forged origin.
        org.bukkit.NamespacedKey keyId   = org.bukkit.NamespacedKey.fromString("walhalla_weapons:weapon_id");
        org.bukkit.NamespacedKey keyKey  = org.bukkit.NamespacedKey.fromString("walhalla_weapons:weapon_key");
        if (keyId  != null && pdc.has(keyId,  org.bukkit.persistence.PersistentDataType.STRING)) return true;
        if (keyKey != null && pdc.has(keyKey, org.bukkit.persistence.PersistentDataType.STRING)) return true;
        // Fallback: if an instance_id is already stamped from a prior mod, accept it.
        return modManager.getInstanceId(item).isPresent();
    }
}