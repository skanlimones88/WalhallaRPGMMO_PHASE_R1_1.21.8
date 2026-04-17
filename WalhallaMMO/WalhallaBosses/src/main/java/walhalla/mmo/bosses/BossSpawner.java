package walhalla.mmo.bosses;

import walhalla.mmo.bosses.model.ActiveBoss;
import walhalla.mmo.bosses.model.BossDefinition;

import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;

/**
 * Spawns boss entities with custom stats.
 */
public class BossSpawner {

    /**
     * Spawns a boss at the given location.
     * @return ActiveBoss, or null if spawn failed.
     */
    public ActiveBoss spawn(BossDefinition def, Location location) {
        if (def == null || location == null || location.getWorld() == null || def.entityType == null) {
            return null;
        }
        Class<?> entityClass = def.entityType.getEntityClass();
        if (entityClass == null || !LivingEntity.class.isAssignableFrom(entityClass)) {
            return null;
        }

        LivingEntity entity;
        try {
            entity = (LivingEntity) location.getWorld().spawnEntity(location, def.entityType);
        } catch (Throwable ignored) {
            return null;
        }

        // Custom max HP
        var hpAttr = entity.getAttribute(Attribute.MAX_HEALTH);
        if (hpAttr != null) {
            hpAttr.setBaseValue(def.maxHp);
            entity.setHealth(def.maxHp);
        }

        // Speed: keep default but mark for later phase multipliers
        entity.setCustomName(def.displayName + " §8[" + Math.round(def.maxHp) + " HP]");
        entity.setCustomNameVisible(true);
        entity.setRemoveWhenFarAway(false);

        // Disable natural despawn for mobs
        if (entity instanceof Mob mob) {
            mob.setAware(true);
        }

        // Prevent drops of vanilla loot (handled by BossListener)
        entity.setCanPickupItems(false);

        return new ActiveBoss(def, entity);
    }

    /** Update the boss name bar to show current HP and phase. */
    public void updateNameBar(ActiveBoss boss) {
        if (!boss.isAlive()) return;
        double hp   = boss.entity.getHealth();
        double max  = boss.entity.getMaxHealth();
        int phaseNum = boss.getCurrentPhaseIndex() + 2; // phase 1 = no trigger yet
        String phaseStr = boss.getCurrentPhase() != null ? " §8P" + phaseNum : "";
        String bar = buildHpBar(hp, max);
        boss.entity.setCustomName(boss.definition.displayName + phaseStr + " " + bar);
    }

    private String buildHpBar(double hp, double max) {
        int filled = max == 0 ? 0 : (int) Math.round((hp / max) * 10);
        String color = filled > 6 ? "§a" : filled > 3 ? "§e" : "§c";
        return color + "█".repeat(filled) + "§8" + "█".repeat(10 - filled)
            + " §f" + Math.round(hp) + "§8/§f" + Math.round(max);
    }
}
