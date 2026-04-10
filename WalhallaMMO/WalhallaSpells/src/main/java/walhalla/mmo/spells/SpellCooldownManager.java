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
}
