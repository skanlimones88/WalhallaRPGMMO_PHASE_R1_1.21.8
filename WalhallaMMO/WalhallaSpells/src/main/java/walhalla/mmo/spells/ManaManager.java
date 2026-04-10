package walhalla.mmo.spells;

import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks mana for MAGO-branch players.
 * Max mana = 100 + (affinityTier * 25) + (INT * 5).
 * Regen 5 MP every 5 seconds.
 */
public class ManaManager implements walhalla.mmo.core.api.ManaProvider {

    private static final int BASE_MANA = 100;
    private static final int MANA_PER_TIER = 25;
    private static final int MANA_PER_INT = 5;
    private static final int REGEN_AMOUNT = 5;
    private static final long REGEN_INTERVAL_TICKS = 100L; // 5 seconds
    private static final long REGEN_INTERVAL_MS = REGEN_INTERVAL_TICKS * 50L;

    private final Map<UUID, Integer> currentMana = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> maxManaCache = new ConcurrentHashMap<>();

    public ManaManager(Plugin plugin) {
        new BukkitRunnable() {
            @Override
            public void run() {
                for (Map.Entry<UUID, Integer> entry : currentMana.entrySet()) {
                    int max = maxManaCache.getOrDefault(entry.getKey(), BASE_MANA);
                    int cur = entry.getValue();
                    int next = cur < max ? Math.min(cur + REGEN_AMOUNT, max) : cur;
                    if (next != cur) {
                        currentMana.put(entry.getKey(), next);
                    }
                    persistSnapshot(entry.getKey(), next);
                }
            }
        }.runTaskTimer(plugin, REGEN_INTERVAL_TICKS, REGEN_INTERVAL_TICKS);
    }

    /**
     * Called on login / affinity tier change to set max mana.
     * Restores persisted mana and applies offline regen by elapsed time.
     */
    public void initPlayer(UUID uuid, int affinityTier) {
        walhalla.mmo.core.api.player.PlayerProfile profile = null;
        int intStat = 0;
        try {
            profile = walhalla.mmo.core.api.WalhallaAPI.get().getPlayerData().get(uuid);
            if (profile != null) {
                intStat = walhalla.mmo.core.api.WalhallaAPI.get()
                    .getCombatStats()
                    .compute(profile)
                    .intelligence();
            }
        } catch (Exception ignored) {
            // Core/profile may be temporarily unavailable.
        }

        int max = BASE_MANA + affinityTier * MANA_PER_TIER + intStat * MANA_PER_INT;
        maxManaCache.put(uuid, max);

        Integer persistedMana = null;
        if (profile != null && profile.hasStoredMana()) {
            long now = System.currentTimeMillis();
            long elapsedMs = Math.max(0L, now - profile.getManaUpdatedAt());
            long regenSteps = elapsedMs / REGEN_INTERVAL_MS;
            long restored = profile.getCurrentMana() + regenSteps * REGEN_AMOUNT;
            persistedMana = (int) Math.max(0L, Math.min((long) max, restored));
        }

        Integer finalPersistedMana = persistedMana;
        currentMana.compute(uuid, (_k, cur) -> {
            if (finalPersistedMana != null) return finalPersistedMana;
            return cur == null ? max : Math.min(cur, max);
        });
        persistSnapshot(uuid, currentMana.getOrDefault(uuid, max));
    }

    public int getMana(UUID uuid) {
        return currentMana.getOrDefault(uuid, 0);
    }

    public int getMaxMana(UUID uuid) {
        return maxManaCache.getOrDefault(uuid, BASE_MANA);
    }

    public boolean consume(UUID uuid, int amount) {
        int cur = getMana(uuid);
        if (cur < amount) return false;
        int next = cur - amount;
        currentMana.put(uuid, next);
        persistSnapshot(uuid, next);
        return true;
    }

    public void restore(UUID uuid, int amount) {
        int max = getMaxMana(uuid);
        currentMana.merge(uuid, amount, (old, add) -> Math.min(old + add, max));
        persistSnapshot(uuid, currentMana.getOrDefault(uuid, max));
    }

    public void setMana(UUID uuid, int value) {
        int max = getMaxMana(uuid);
        int next = Math.max(0, Math.min(value, max));
        currentMana.put(uuid, next);
        persistSnapshot(uuid, next);
    }

    @Override
    public void onPrestige(java.util.UUID uuid) {
        // Prestige resets weapon affinity to 0, so recalculate max mana at tier 0.
        initPlayer(uuid, 0);
    }

    public void updateMaxMana(UUID uuid, int newAffinityTier) {
        initPlayer(uuid, newAffinityTier);
    }

    public void remove(Player player) {
        UUID uuid = player.getUniqueId();
        persistSnapshot(uuid, currentMana.getOrDefault(uuid, 0));
        currentMana.remove(uuid);
        maxManaCache.remove(uuid);
    }

    public String buildManaBar(UUID uuid) {
        int cur = getMana(uuid);
        int max = getMaxMana(uuid);
        int filled = max == 0 ? 0 : (int) Math.round((double) cur / max * 10);
        String bar = "\u00A7b" + "\u2588".repeat(filled) + "\u00A78" + "\u2588".repeat(10 - filled);
        return bar + " \u00A7b" + cur + "\u00A78/" + max + " MP";
    }

    private void persistSnapshot(UUID uuid, int manaValue) {
        try {
            var profile = walhalla.mmo.core.api.WalhallaAPI.get().getPlayerData().get(uuid);
            if (profile == null) return;
            profile.setCurrentMana(Math.max(0, manaValue));
            profile.setManaUpdatedAt(System.currentTimeMillis());
        } catch (Exception ignored) {
            // Profile may be unavailable during startup/shutdown.
        }
    }
}
