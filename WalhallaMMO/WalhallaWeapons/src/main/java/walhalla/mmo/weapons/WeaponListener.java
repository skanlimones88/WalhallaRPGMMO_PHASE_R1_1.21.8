package walhalla.mmo.weapons;

import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.weapons.model.WeaponDefinition;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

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

    @SuppressFBWarnings(value = "EI_EXPOSE_REP2",
        justification = "Listeners share plugin-owned services for the plugin lifetime.")
    public WeaponListener(WeaponRegistry registry, WeaponItem weaponItem, WeaponDropTable dropTable) {
        this.registry  = registry;
        this.weaponItem = weaponItem;
        this.dropTable  = dropTable;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onEntityDeath(EntityDeathEvent e) {
        LivingEntity entity = e.getEntity();
        Player killer = entity.getKiller();

        // ── Affinity XP for custom weapon kill ───────────────────────────────
        if (killer != null
                && killer.getGameMode() != org.bukkit.GameMode.CREATIVE
                && killer.getGameMode() != org.bukkit.GameMode.SPECTATOR) {
            ItemStack held = killer.getInventory().getItemInMainHand();
            Optional<String> weaponId = weaponItem.getWeaponId(held);
            if (weaponId.isPresent()) {
                try {
                    var api = WalhallaAPI.get();
                    if (api != null && api.getWeaponPath() != null) {
                        registry.get(weaponId.get()).ifPresent(def ->
                            api.getWeaponPath()
                                .grantAffinity(killer, def.weaponKey, def.affinityXpPerKill));
                    }
                } catch (RuntimeException ignored) {
                    // Core not ready or shutting down — skip silently.
                }
            }
        }

        // ── Custom weapon drop ────────────────────────────────────────────────
        if (!shouldRollDrop(entity, killer)) return;

        String dropId = dropTable.roll(entity.getType());
        if (dropId == null) return;

        registry.get(dropId).ifPresent(def -> {
            ItemStack drop = weaponItem.create(def);
            e.getDrops().add(drop);
            if (def.quality.ordinal() >= walhalla.mmo.weapons.model.WeaponQuality.EPIC.ordinal()) {
                entity.getWorld().getNearbyPlayers(entity.getLocation(), 40)
                    .forEach(p -> p.sendMessage(
                        def.quality.color + "§l[DROP RARO] §r" + def.quality.color
                        + def.displayName + " §7cayó de §e" + entity.getName() + "§7!"));
            }
        });
    }

    private boolean shouldRollDrop(LivingEntity entity, Player killer) {
        if (killer == null) return false;
        org.bukkit.GameMode mode = killer.getGameMode();
        if (mode == org.bukkit.GameMode.CREATIVE || mode == org.bukkit.GameMode.SPECTATOR) return false;
        if (entity.fromMobSpawner()) return false;
        String worldName = entity.getWorld().getName().toLowerCase();
        if (worldName.startsWith("dungeon_") || worldName.startsWith("walhalla_dungeon")
                || worldName.contains("tower_instance")) return false;
        return true;
    }
}
