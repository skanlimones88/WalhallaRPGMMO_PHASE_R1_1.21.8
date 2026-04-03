package walhalla.mmo.spells;

import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks mana for MAGO-branch players.
 * Max mana = 100 + (affinityTier × 25).
 * Regen 5 MP every 5 seconds (100 ticks) while not in combat.
 * ActionBar display is handled by SpellListener.
 */
public class ManaManager implements walhalla.mmo.core.api.ManaProvider {

    private static final int BASE_MANA       = 100;
    private static final int MANA_PER_TIER   = 25;
    /** Each INT stat point (from MAGO branch XP) adds this much max mana. */
    private static final int MANA_PER_INT    = 5;
    private static final int REGEN_AMOUNT = 5;
    private static final long REGEN_INTERVAL_TICKS = 100L; // 5 seconds

    private final Map<UUID, Integer> currentMana  = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> maxManaCache  = new ConcurrentHashMap<>();

    public ManaManager(Plugin plugin) {
        new BukkitRunnable() {
            @Override public void run() {
                for (Map.Entry<UUID, Integer> entry : currentMana.entrySet()) {
                    int max = maxManaCache.getOrDefault(entry.getKey(), BASE_MANA);
                    int cur = entry.getValue();
                    if (cur < max) currentMana.put(entry.getKey(), Math.min(cur + REGEN_AMOUNT, max));
                }
            }
        }.runTaskTimer(plugin, REGEN_INTERVAL_TICKS, REGEN_INTERVAL_TICKS);
    }

    // ── API ───────────────────────────────────────────────────────────────────

    /**
     * Called on login / affinity tier change to set max mana.
     * Also incorporates INT stat (MAGO branch XP → +5 MP per INT point).
     */
    public void initPlayer(UUID uuid, int affinityTier) {
        int intStat = 0;
        try {
            var profile = walhalla.mmo.core.api.WalhallaAPI.get().getPlayerData().get(uuid);
            if (profile != null) {
                intStat = walhalla.mmo.core.api.WalhallaAPI.get().getCombatStats().compute(profile).intelligence();
            }
        } catch (Exception ignored) {}

        int max = BASE_MANA + affinityTier * MANA_PER_TIER + intStat * MANA_PER_INT;
        maxManaCache.put(uuid, max);
        currentMana.putIfAbsent(uuid, max); // full mana on first init
    }

    /** Returns current mana (0 if not initialised). */
    public int getMana(UUID uuid) {
        return currentMana.getOrDefault(uuid, 0);
    }

    /** Returns max mana. */
    public int getMaxMana(UUID uuid) {
        return maxManaCache.getOrDefault(uuid, BASE_MANA);
    }

    /**
     * Attempts to consume {@code amount} mana.
     * @return true if successful, false if not enough mana.
     */
    public boolean consume(UUID uuid, int amount) {
        int cur = getMana(uuid);
        if (cur < amount) return false;
        currentMana.put(uuid, cur - amount);
        return true;
    }

    /** Restore mana (e.g. from a potion). Capped at max. */
    public void restore(UUID uuid, int amount) {
        int max = getMaxMana(uuid);
        currentMana.merge(uuid, amount, (old, add) -> Math.min(old + add, max));
    }

    /** Set mana directly (admin / reset). */
    public void setMana(UUID uuid, int value) {
        int max = getMaxMana(uuid);
        currentMana.put(uuid, Math.max(0, Math.min(value, max)));
    }

    /**
     * Called when a player's STAFF affinity tier changes (e.g. reaching 200/750/2000 weapon XP).
     * Re-computes max mana and caps current if needed.
     */
    public void updateMaxMana(UUID uuid, int newAffinityTier) {
        initPlayer(uuid, newAffinityTier);
        // Cap current mana to new max (tier can only increase, but guard anyway)
        int max = maxManaCache.getOrDefault(uuid, BASE_MANA);
        currentMana.computeIfPresent(uuid, (k, cur) -> Math.min(cur, max));
    }

    /** Remove cached data on logout. */
    public void remove(Player player) {
        UUID uuid = player.getUniqueId();
        currentMana.remove(uuid);
        maxManaCache.remove(uuid);
    }

    /** ActionBar mana bar — 10-char block display. */
    public String buildManaBar(UUID uuid) {
        int cur = getMana(uuid);
        int max = getMaxMana(uuid);
        int filled = max == 0 ? 0 : (int) Math.round((double) cur / max * 10);
        String bar = "§b" + "█".repeat(filled) + "§8" + "█".repeat(10 - filled);
        return bar + " §b" + cur + "§8/" + max + " MP";
    }
}
