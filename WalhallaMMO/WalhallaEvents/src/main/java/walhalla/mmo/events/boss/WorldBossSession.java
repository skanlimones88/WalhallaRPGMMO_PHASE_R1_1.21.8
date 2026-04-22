package walhalla.mmo.events.boss;

import org.bukkit.entity.LivingEntity;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * An active world boss encounter.
 * Tracks damage contribution per player and per "guild" (string key).
 */
public class WorldBossSession {

    private final WorldBossType type;
    private final LivingEntity entity;
    private final long startedAt = System.currentTimeMillis();

    /** playerUUID → total damage dealt */
    private final Map<UUID, Double> playerDamage = new ConcurrentHashMap<>();
    /** guildId (int as string, or player name for unguilded) → total damage */
    private final Map<String, Double> guildDamage = new ConcurrentHashMap<>();

    private final AtomicBoolean enraged = new AtomicBoolean(false);
    private final AtomicBoolean concluded = new AtomicBoolean(false);

    public WorldBossSession(WorldBossType type, LivingEntity entity) {
        this.type   = type;
        this.entity = entity;
    }

    /** Atomic single-winner gate — only the first caller gets true, closing
     *  the dupe-reward race between EntityDeathEvent and enrage/despawn paths. */
    public boolean tryConclude() {
        return concluded.compareAndSet(false, true);
    }

    // ── Damage tracking ───────────────────────────────────────────────────────

    public void recordDamage(UUID playerUuid, String guildKey, double amount) {
        playerDamage.merge(playerUuid, amount, Double::sum);
        guildDamage.merge(guildKey, amount, Double::sum);
    }

    public double getTotalDamage() {
        return playerDamage.values().stream().mapToDouble(Double::doubleValue).sum();
    }

    /** Returns guild key with highest contribution, or null if no participants. */
    public String getTopGuildKey() {
        return guildDamage.entrySet().stream()
            .max(Map.Entry.comparingByValue())
            .map(Map.Entry::getKey).orElse(null);
    }

    /** Returns player UUID with highest individual damage, or null. */
    public UUID getTopPlayer() {
        return playerDamage.entrySet().stream()
            .max(Map.Entry.comparingByValue())
            .map(Map.Entry::getKey).orElse(null);
    }

    /** Returns map of guildKey → contribution fraction (0.0–1.0). */
    public Map<String, Double> getGuildContributions() {
        double total = getTotalDamage();
        if (total == 0) return Collections.emptyMap();
        Map<String, Double> result = new LinkedHashMap<>();
        guildDamage.forEach((k, v) -> result.put(k, v / total));
        return result;
    }

    public Map<UUID, Double> getPlayerDamage() { return Collections.unmodifiableMap(playerDamage); }

    // ── State ─────────────────────────────────────────────────────────────────

    public WorldBossType getType()      { return type; }
    public LivingEntity getEntity()     { return entity; }
    public long getStartedAt()          { return startedAt; }
    public boolean isEnraged()          { return enraged.get(); }
    public void setEnraged(boolean v)   { enraged.set(v); }
    public boolean isConcluded()        { return concluded.get(); }
    /** @deprecated use {@link #tryConclude()} for atomic single-winner semantics. */
    @Deprecated
    public void conclude()              { concluded.set(true); }
}
