package walhalla.mmo.spells;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Shared spell cooldown store for all spell entry points (scrolls, grimoires, etc.).
 */
public final class SpellCooldownManager {

    private final Map<UUID, Map<String, Long>> cooldowns = new ConcurrentHashMap<>();

    public boolean isOnCooldown(UUID uuid, String spellId) {
        Map<String, Long> bySpell = cooldowns.get(uuid);
        if (bySpell == null) return false;
        Long expiresAt = bySpell.get(spellId);
        return expiresAt != null && expiresAt > System.currentTimeMillis();
    }

    public long remainingMs(UUID uuid, String spellId) {
        Map<String, Long> bySpell = cooldowns.get(uuid);
        if (bySpell == null) return 0L;
        Long expiresAt = bySpell.get(spellId);
        return expiresAt == null ? 0L : Math.max(0L, expiresAt - System.currentTimeMillis());
    }

    public void setCooldown(UUID uuid, String spellId, int ticks) {
        cooldowns.computeIfAbsent(uuid, ignored -> new ConcurrentHashMap<>())
            .put(spellId, System.currentTimeMillis() + ticks * 50L);
    }

    public void clear(UUID uuid) {
        cooldowns.remove(uuid);
    }

    /**
     * Snapshot of every active cooldown for a player, keyed by spell ID
     * and mapped to the absolute {@link System#currentTimeMillis()} expiry.
     *
     * <p>Expired entries are pruned lazily — the returned map contains only
     * cooldowns whose expiry is still in the future at the moment of the call.
     * Safe to call every tick; the returned map is a cheap defensive copy so
     * callers may diff it freely without worrying about concurrent writes.</p>
     *
     * @param uuid the player's UUID
     * @return unmodifiable snapshot (possibly empty, never {@code null})
     */
    public Map<String, Long> getActiveCooldowns(UUID uuid) {
        Map<String, Long> bySpell = cooldowns.get(uuid);
        if (bySpell == null || bySpell.isEmpty()) return Map.of();
        long now = System.currentTimeMillis();
        Map<String, Long> snapshot = new java.util.HashMap<>();
        for (Map.Entry<String, Long> e : bySpell.entrySet()) {
            Long expiresAt = e.getValue();
            if (expiresAt != null && expiresAt > now) {
                snapshot.put(e.getKey(), expiresAt);
            }
        }
        return snapshot.isEmpty() ? Map.of() : Map.copyOf(snapshot);
    }
}