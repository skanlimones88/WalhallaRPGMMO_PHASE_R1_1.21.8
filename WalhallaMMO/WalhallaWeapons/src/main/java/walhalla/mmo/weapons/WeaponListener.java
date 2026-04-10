package walhalla.mmo.weapons;

import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.weapons.model.WeaponDefinition;

import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;

import java.util.Optional;

public class WeaponListener implements Listener {

    private final WeaponRegistry  registry;
    private final WeaponItem      weaponItem;
    private final WeaponDropTable dropTable;

    public WeaponListener(WeaponRegistry registry, WeaponItem weaponItem, WeaponDropTable dropTable) {
        this.registry  = registry;
        this.weaponItem = weaponItem;
        this.dropTable  = dropTable;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityDeath(EntityDeathEvent e) {
        LivingEntity entity = e.getEntity();
        Player killer = entity.getKiller();

        // ── Affinity XP for custom weapon kill ───────────────────────────────
        if (killer != null) {
            ItemStack held = killer.getInventory().getItemInMainHand();
            Optional<String> weaponId = weaponItem.getWeaponId(held);
            if (weaponId.isPresent()) {
                registry.get(weaponId.get()).ifPresent(def ->
                    WalhallaAPI.get().getWeaponPath()
                        .grantAffinity(killer, def.weaponKey, def.affinityXpPerKill));
            }
        }

        // ── Custom weapon drop ────────────────────────────────────────────────
        String dropId = dropTable.roll(entity.getType());
        if (dropId != null) {
            registry.get(dropId).ifPresent(def -> {
                ItemStack drop = weaponItem.create(def);
                e.getDrops().add(drop);
                // Announce if EPIC or LEGENDARY quality (base quality on definition)
                if (def.quality.ordinal() >= walhalla.mmo.weapons.model.WeaponQuality.EPIC.ordinal()) {
                    entity.getWorld().getNearbyPlayers(entity.getLocation(), 40)
                        .forEach(p -> p.sendMessage(
                            def.quality.color + "§l[DROP RARO] §r" + def.quality.color
                            + def.displayName + " §7cayó de §e" + entity.getName() + "§7!"));
                }
            });
        }
    }
}
