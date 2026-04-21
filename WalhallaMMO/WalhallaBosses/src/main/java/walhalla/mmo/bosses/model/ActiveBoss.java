package walhalla.mmo.bosses.model;

import org.bukkit.entity.LivingEntity;
import org.bukkit.scheduler.BukkitTask;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Runtime state of a spawned boss.
 */
public class ActiveBoss {

    public final BossDefinition definition;
    public final LivingEntity   entity;
    public final long           spawnedAt;

    /** Damage dealt per player UUID. */
    private final Map<UUID, Double> damageMap = new ConcurrentHashMap<>();

    private BossPhase currentPhase;
    private int       currentPhaseIndex = -1; // -1 = no phase triggered yet
    private BukkitTask abilityTask;
    private volatile boolean enraged;
    private volatile boolean enrageApplied;

    public ActiveBoss(BossDefinition definition, LivingEntity entity) {
        this.definition = definition;
        this.entity     = entity;
        this.spawnedAt  = System.currentTimeMillis();
    }

    public void recordDamage(UUID uuid, double amount) {
        damageMap.merge(uuid, amount, Double::sum);
    }

    public Map<UUID, Double> getDamageMap() {
        return Map.copyOf(damageMap);
    }

    /** Returns top N contributors by damage (UUID → damage). */
    public java.util.List<Map.Entry<UUID, Double>> getTopDamage(int limit) {
        return damageMap.entrySet().stream()
            .sorted(Map.Entry.<UUID, Double>comparingByValue().reversed())
            .limit(limit)
            .toList();
    }

    public double getTotalDamage() {
        return damageMap.values().stream().mapToDouble(Double::doubleValue).sum();
    }

    public double getHpFraction() {
        return entity.getHealth() / entity.getMaxHealth();
    }

    public BossPhase getCurrentPhase() { return currentPhase; }
    public int getCurrentPhaseIndex()  { return currentPhaseIndex; }

    public void setCurrentPhase(BossPhase phase, int index) {
        this.currentPhase      = phase;
        this.currentPhaseIndex = index;
    }

    public BukkitTask getAbilityTask() {
        return abilityTask;
    }

    public void setAbilityTask(BukkitTask abilityTask) {
        this.abilityTask = abilityTask;
    }

    public boolean isAlive() {
        return entity.isValid() && !entity.isDead();
    }

    public boolean isEnraged() {
        return enraged;
    }

    public void setEnraged(boolean enraged) {
        this.enraged = enraged;
    }

    public boolean isEnrageApplied() {
        return enrageApplied;
    }

    public void setEnrageApplied(boolean enrageApplied) {
        this.enrageApplied = enrageApplied;
    }
}
