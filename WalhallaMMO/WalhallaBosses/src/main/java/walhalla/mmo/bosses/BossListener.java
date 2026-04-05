package walhalla.mmo.bosses;

import walhalla.mmo.bosses.model.ActiveBoss;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;

public class BossListener implements Listener {

    private final BossManager bossManager;
    private final java.util.Random random = new java.util.Random();

    public BossListener(BossManager bossManager) {
        this.bossManager = bossManager;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        // Track player → boss damage
        if (!(e.getDamager() instanceof Player p)) return;
        ActiveBoss boss = bossManager.getActiveBoss(e.getEntity().getUniqueId());
        if (boss == null) return;

        bossManager.recordDamage(boss.entity.getUniqueId(), p.getUniqueId(), e.getFinalDamage());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(EntityDeathEvent e) {
        ActiveBoss boss = bossManager.getActiveBoss(e.getEntity().getUniqueId());
        if (boss == null) return;

        // Clear vanilla drops — boss loot handled by BossManager
        e.getDrops().clear();
        e.setDroppedExp(0);

        bossManager.onBossDeath(boss);

        // Custom weapon drop via WalhallaWeapons soft-dep
        var weaponsPlugin = e.getEntity().getServer().getPluginManager().getPlugin("WalhallaWeapons");
        if (weaponsPlugin instanceof walhalla.mmo.weapons.WalhallaWeaponsPlugin wp) {
            var lootId = boss.definition.lootTableKey;
            // Drop 1-2 random weapons from this weapon category
            var candidates = wp.getRegistry().getByWeaponKey(boss.definition.affinityKey);
            if (!candidates.isEmpty()) {
                var def = candidates.get(random.nextInt(candidates.size()));
                e.getDrops().add(wp.getWeaponItem().create(def));
            }
        }
    }
}
