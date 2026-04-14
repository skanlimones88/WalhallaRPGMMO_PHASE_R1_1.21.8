package walhalla.mmo.zones.managers;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import walhalla.mmo.zones.api.ZoneType;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.logging.Logger;

/**
 * Applies death penalties based on zone type:
 * - Gear durability loss (on equipped armor + weapon)
 * - Inventory drop (partial for CONTESTED, full for DANGEROUS/BLACK)
 *
 * Gear (equipped slots) NEVER drops — only durability damage.
 */
public class DeathPenaltyManager {

    private final ZoneManager zoneManager;
    private final Logger log;
    private final Random random = new Random();

    // Partial drop for CONTESTED: drop ~50% of inventory slots
    private static final double CONTESTED_DROP_CHANCE = 0.50;

    public DeathPenaltyManager(ZoneManager zoneManager, Logger log) {
        this.zoneManager = zoneManager;
        this.log = log;
    }

    /**
     * Apply all death penalties. Call this in PlayerDeathEvent (before inventory clear).
     * @param player The player who died.
     * @param deathLocation Where they died.
     */
    public void applyPenalties(Player player, Location deathLocation) {
        ZoneType zone = zoneManager.getZoneType(player);
        // Intramuros is the only city-core protected area.
        // SAFE still has no-loss behavior via zone tuning (0 durability loss, no inventory drop).
        if (zone == ZoneType.INTRAMUROS) return;

        // 1. Durability loss on equipped gear
        applyDurabilityLoss(player, zone.getDurabilityLossOnDeath());

        // 2. Inventory drop
        if (zone.isInventoryDropOnDeath()) {
            dropInventory(player, deathLocation, zone);
        }
    }

    // ── Durability ────────────────────────────────────────────────────────────

    private void applyDurabilityLoss(Player player, double lossFraction) {
        if (lossFraction <= 0) return;

        // Armor slots
        for (ItemStack armor : player.getInventory().getArmorContents()) {
            applyDurabilityToItem(armor, lossFraction);
        }
        // Main hand weapon
        applyDurabilityToItem(player.getInventory().getItemInMainHand(), lossFraction);
        // Off-hand (shield, torch, etc.)
        applyDurabilityToItem(player.getInventory().getItemInOffHand(), lossFraction);
    }

    private void applyDurabilityToItem(ItemStack item, double lossFraction) {
        if (item == null || item.getType().isAir()) return;
        ItemMeta meta = item.getItemMeta();
        if (!(meta instanceof Damageable dmg)) return;

        int maxDurability = item.getType().getMaxDurability();
        if (maxDurability <= 0) return;

        int lossAmount = (int) Math.ceil(maxDurability * lossFraction);
        int newDamage = Math.min(dmg.getDamage() + lossAmount, maxDurability);
        dmg.setDamage(newDamage);
        item.setItemMeta(dmg);

        if (newDamage >= maxDurability) {
            item.setItemMeta(dmg); // item is now broken (shows as 0% durability)
        }
    }

    // ── Inventory Drop ────────────────────────────────────────────────────────

    private void dropInventory(Player player, Location dropLocation, ZoneType zone) {
        ItemStack[] contents = player.getInventory().getStorageContents();
        List<ItemStack> toDrop = new ArrayList<>();

        for (int i = 0; i < contents.length; i++) {
            ItemStack item = contents[i];
            if (item == null || item.getType().isAir()) continue;

            boolean shouldDrop = switch (zone) {
                case CONTESTED  -> random.nextDouble() < CONTESTED_DROP_CHANCE;
                case DANGEROUS,
                     BLACK      -> true;
                default         -> false;
            };

            if (shouldDrop) {
                toDrop.add(item);
                contents[i] = null;
            }
        }

        player.getInventory().setStorageContents(contents);
        for (ItemStack item : toDrop) {
            dropLocation.getWorld().dropItemNaturally(dropLocation, item);
        }

        if (!toDrop.isEmpty()) {
            player.sendMessage("§c[Walhalla] You lost " + toDrop.size() + " item(s) on death.");
        }
    }
}
