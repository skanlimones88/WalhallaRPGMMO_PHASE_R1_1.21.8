package walhalla.mmo.events.listeners;

import walhalla.mmo.events.boss.WorldBossManager;

import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;

public class WorldBossListener implements Listener {

    private final WorldBossManager bossManager;

    public WorldBossListener(WorldBossManager bossManager) {
        this.bossManager = bossManager;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof LivingEntity le)) return;
        if (!(event.getDamager() instanceof Player attacker)) return;
        if (!bossManager.isWorldBoss(le.getUniqueId())) return;

        double damage = event.getFinalDamage();

        // Apply enrage multiplier if active
        var session = bossManager.getSession(le.getUniqueId());
        if (session != null && session.isEnraged()) {
            // Enrage damages the players, not handled here (would need separate logic).
            // For now, just track damage contribution normally.
        }

        bossManager.recordDamage(le.getUniqueId(), attacker, damage);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(EntityDeathEvent event) {
        if (!bossManager.isWorldBoss(event.getEntity().getUniqueId())) return;
        event.getDrops().clear(); // Boss loot is handled by WorldBossManager
        bossManager.concludeBoss(event.getEntity().getUniqueId());
    }
}
