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
                for (UUID uuid : currentMana.keySet()) {
                    int max = maxManaCache.getOrDefault(uuid, BASE_MANA);
                    final boolean[] changed = {false};
                    Integer updated = currentMana.computeIfPresent(uuid, (k, cur) -> {
                        if (cur >= max) return cur;
                        int next = Math.min(cur + REGEN_AMOUNT, max);
                        changed[0] = (next != cur);
                        return next;
                    });
                    if (changed[0] && updated != null) {
                        persistSnapshot(uuid, updated);
                    }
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
            long lastUpdated = profile.getManaUpdatedAt();
            long elapsedMs;
            if (lastUpdated <= 0L || lastUpdated > now) {
                // Unset or clock skew — assume full regen already (reset to stored mana as-is).
                elapsedMs = 0L;
            } else {
                // Cap to 24h worth of offline regen to prevent abuse and overflow.
                elapsedMs = Math.min(now - lastUpdated, 24L * 60L * 60L * 1000L);
            }
            long regenSteps = elapsedMs / REGEN_INTERVAL_MS;
            long stored = Math.max(0, profile.getCurrentMana());
            long restored = stored + regenSteps * REGEN_AMOUNT;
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
        if (amount <= 0) return true;
        final int[] after = {-1};
        currentMana.compute(uuid, (k, cur) -> {
            int current = cur == null ? 0 : cur;
            if (current < amount) {
                after[0] = -1;
                return current;
            }
            int next = current - amount;
            after[0] = next;
            return next;
        });
        if (after[0] < 0) return false;
        persistSnapshot(uuid, after[0]);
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
            int safeValue = Math.max(0, manaValue);
            // Direct call path (fast).
            profile.setCurrentMana(safeValue);
            profile.setManaUpdatedAt(System.currentTimeMillis());
        } catch (NoSuchMethodError err) {
            // PlayerProfile version mismatch — fall back silently and log once.
            if (!profileMethodWarned) {
                profileMethodWarned = true;
                org.bukkit.Bukkit.getLogger().warning(
                    "[WalhallaSpells] PlayerProfile does not expose mana persistence methods — mana will not survive logout.");
            }
        } catch (Exception ignored) {
            // Profile may be unavailable during startup/shutdown.
        }
    }

    private volatile boolean profileMethodWarned = false;
}