package walhalla.mmo.skills;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** In-memory cooldown tracking. Never persisted. */
public class CooldownManager {

    /** uuid → (skillId → expireMs) */
    private final Map<UUID, Map<String, Long>> data = new ConcurrentHashMap<>();

    public boolean isOnCooldown(UUID uuid, String skillId) {
        Map<String, Long> map = data.get(uuid);
        if (map == null) return false;
        Long expire = map.get(skillId);
        return expire != null && expire > System.currentTimeMillis();
    }

    /** Returns remaining cooldown in ticks (0 if not on CD). */
    public long remainingTicks(UUID uuid, String skillId) {
        Map<String, Long> map = data.get(uuid);
        if (map == null) return 0;
        Long expire = map.get(skillId);
        if (expire == null) return 0;
        long ms = expire - System.currentTimeMillis();
        return ms <= 0 ? 0 : ms / 50;
    }

    public void setCooldown(UUID uuid, String skillId, int ticks) {
        data.computeIfAbsent(uuid, k -> new ConcurrentHashMap<>())
            .put(skillId, System.currentTimeMillis() + (long) ticks * 50);
    }

    public void clearCooldown(UUID uuid, String skillId) {
        Map<String, Long> map = data.get(uuid);
        if (map != null) map.remove(skillId);
    }

    public void clearAll(UUID uuid) { data.remove(uuid); }
}