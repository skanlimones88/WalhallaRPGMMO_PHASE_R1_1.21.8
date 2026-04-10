package walhalla.mmo.events.listeners;

import walhalla.mmo.events.boss.WorldBossManager;

import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.projectiles.ProjectileSource;

import java.util.UUID;

public class WorldBossListener implements Listener {

    private final WorldBossManager bossManager;

    public WorldBossListener(WorldBossManager bossManager) {
        this.bossManager = bossManager;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEnragedBossDamage(EntityDamageByEntityEvent event) {
        UUID bossDamagerId = resolveBossDamager(event.getDamager());
        if (bossDamagerId == null) return;

        var session = bossManager.getSession(bossDamagerId);
        if (session == null || !session.isEnraged()) return;

        double multiplier = session.getType().enrageDmgMult;
        if (multiplier <= 1.0D) return;

        event.setDamage(event.getDamage() * multiplier);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerDamageBoss(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof LivingEntity boss)) return;
        if (!(event.getDamager() instanceof Player attacker)) return;
        if (!bossManager.isWorldBoss(boss.getUniqueId())) return;
        bossManager.recordDamage(boss.getUniqueId(), attacker, event.getFinalDamage());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(EntityDeathEvent event) {
        if (!bossManager.isWorldBoss(event.getEntity().getUniqueId())) return;
        event.getDrops().clear(); // Boss loot is handled by WorldBossManager
        bossManager.concludeBoss(event.getEntity().getUniqueId());
    }

    private UUID resolveBossDamager(Entity damager) {
        if (bossManager.isWorldBoss(damager.getUniqueId())) {
            return damager.getUniqueId();
        }
        if (damager instanceof Projectile projectile) {
            ProjectileSource shooter = projectile.getShooter();
            if (shooter instanceof Entity sourceEntity
                && bossManager.isWorldBoss(sourceEntity.getUniqueId())) {
                return sourceEntity.getUniqueId();
            }
        }
        return null;
    }
}
