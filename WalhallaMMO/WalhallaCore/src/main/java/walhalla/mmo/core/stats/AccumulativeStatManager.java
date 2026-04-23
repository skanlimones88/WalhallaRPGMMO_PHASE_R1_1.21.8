package walhalla.mmo.core.stats;

import org.bukkit.entity.LivingEntity;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Central registry of {@link StatSource} contributors, keyed by {@link Stat}.
 *
 * <p>This is the WalhallaMMO port of Athlaeos's {@code AccumulativeStatManager}
 * (see {@code analysis/deep-dive/valhalla-athlaeos.md} §2 and §4). Design decisions:</p>
 * <ul>
 *   <li>Additive-only combine: {@code base + sum(sources)}, clamped by the stat's min/max.</li>
 *   <li>Per-stat list of sources — append-only in steady state, iteration is lock-free.</li>
 *   <li>Two-layer TTL cache (global {@link #cache}) — a per-(stat,uuid) cell with
 *       {@code lastComputedAt} timestamp, recomputed when older than {@link #TTL_MILLIS}.</li>
 *   <li>No external dependencies (no Caffeine, no Guava).</li>
 * </ul>
 *
 * <p><strong>Threading contract:</strong></p>
 * <ul>
 *   <li>{@link #get(Stat, LivingEntity)} may be called from any thread as long as the
 *       registered {@link StatSource}s are safe there. In v1, sources read Bukkit/Paper API
 *       (mainhand, PDC, potion effects), so callers MUST invoke {@code get} from the main
 *       thread. We enforce this by only calling from main-thread listeners and the damage
 *       pipeline.</li>
 *   <li>{@link #invalidate(LivingEntity)} and {@link #invalidateAll()} are safe from any thread.</li>
 *   <li>{@link #register(Stat, StatSource)} is safe from any thread (CoW list).</li>
 * </ul>
 */
public final class AccumulativeStatManager {

    /** Default cache lifetime — a value older than this is recomputed. */
    public static final long TTL_MILLIS = 5_000L;

    private final Map<Stat, List<StatSource>> sources = new EnumMap<>(Stat.class);

    /**
     * Global two-layer cache: stat → (entity UUID → cell).
     * Outer map is an {@link EnumMap} created once in the constructor — never mutated after
     * that, so iteration is safe lock-free. Inner maps are concurrent.
     */
    private final Map<Stat, Map<UUID, CacheCell>> cache = new EnumMap<>(Stat.class);

    /** Optional base override per (stat, entity) — used by tests/admin tooling. */
    private final Map<Stat, Map<UUID, Double>> baseOverrides = new EnumMap<>(Stat.class);

    public AccumulativeStatManager() {
        for (Stat stat : Stat.values()) {
            sources.put(stat, new CopyOnWriteArrayList<>());
            cache.put(stat, new ConcurrentHashMap<>());
            baseOverrides.put(stat, new ConcurrentHashMap<>());
        }
    }

    /** Append a source for the given stat. Safe from any thread. */
    public void register(Stat stat, StatSource source) {
        Objects.requireNonNull(stat, "stat");
        Objects.requireNonNull(source, "source");
        sources.get(stat).add(source);
        // New source: bust cached values for that stat.
        cache.get(stat).clear();
    }

    /** Bulk-register sources under one stat. */
    public void register(Stat stat, StatSource... sources) {
        for (StatSource s : sources) register(stat, s);
    }

    /**
     * Set a per-entity base override (instead of the stat's {@link Stat#defaultBase()}).
     * Bust the cached cell for this (stat, entity).
     */
    public void setBase(Stat stat, LivingEntity entity, double value) {
        if (stat == null || entity == null) return;
        baseOverrides.get(stat).put(entity.getUniqueId(), value);
        cache.get(stat).remove(entity.getUniqueId());
    }

    public void clearBase(Stat stat, LivingEntity entity) {
        if (stat == null || entity == null) return;
        baseOverrides.get(stat).remove(entity.getUniqueId());
        cache.get(stat).remove(entity.getUniqueId());
    }

    /**
     * Return the effective value of {@code stat} for {@code entity}.
     * Uses the cache when fresh, otherwise recomputes and stores.
     *
     * <p>Bukkit/Paper API is read inside registered sources — call from main thread only
     * unless you're certain all registered sources are async-safe.</p>
     */
    public double get(Stat stat, LivingEntity entity) {
        if (stat == null || entity == null) return stat == null ? 0.0D : stat.defaultBase();

        UUID id = entity.getUniqueId();
        long now = System.currentTimeMillis();

        Map<UUID, CacheCell> perEntity = cache.get(stat);
        CacheCell cell = perEntity.get(id);
        if (cell != null && (now - cell.computedAt) < TTL_MILLIS) {
            return cell.value;
        }

        double base = baseOverrides.get(stat).getOrDefault(id, stat.defaultBase());
        double acc = base;
        List<StatSource> list = sources.get(stat);
        // CoW list — iteration is snapshot-safe.
        for (StatSource s : list) {
            try {
                acc += s.contribute(entity);
            } catch (Throwable t) {
                // Defensive: a buggy source must not poison the whole pipeline.
                // Swallow and continue — the logger lives in the plugin, not here.
            }
        }
        double clamped = stat.clamp(acc);
        perEntity.put(id, new CacheCell(clamped, now));
        return clamped;
    }

    /**
     * Drop all cached values for {@code entity} — next {@link #get} recomputes.
     * Safe from any thread.
     *
     * @return the set of stats that actually had a cached value (i.e. were dirtied).
     */
    public Set<Stat> invalidate(LivingEntity entity) {
        if (entity == null) return Collections.emptySet();
        return invalidate(entity.getUniqueId());
    }

    public Set<Stat> invalidate(UUID entityId) {
        if (entityId == null) return Collections.emptySet();
        Set<Stat> dirty = java.util.EnumSet.noneOf(Stat.class);
        for (Map.Entry<Stat, Map<UUID, CacheCell>> e : cache.entrySet()) {
            if (e.getValue().remove(entityId) != null) dirty.add(e.getKey());
        }
        return dirty;
    }

    /** Drop every cached value for every entity, every stat. */
    public void invalidateAll() {
        for (Map<UUID, CacheCell> m : cache.values()) m.clear();
    }

    /** Total number of sources registered across every stat — exposed for diagnostics. */
    public int totalSourcesRegistered() {
        int n = 0;
        for (List<StatSource> list : sources.values()) n += list.size();
        return n;
    }

    /** Immutable snapshot of sources for a given stat — for diagnostics only. */
    public List<StatSource> sourcesOf(Stat stat) {
        if (stat == null) return List.of();
        return List.copyOf(sources.get(stat));
    }

    /** Cache cell — value plus wall-clock timestamp. */
    private static final class CacheCell {
        final double value;
        final long computedAt;
        CacheCell(double value, long computedAt) {
            this.value = value;
            this.computedAt = computedAt;
        }
    }
}
