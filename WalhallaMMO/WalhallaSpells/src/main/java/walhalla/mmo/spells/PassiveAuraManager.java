package walhalla.mmo.spells;

import walhalla.mmo.spells.model.SpellSchool;

import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Applies permanent passive buffs based on the player's active spell school (MAGO subrama).
 * The active school is set when the player selects a subrama in WalhallaSkills
 * and retrieved here via a simple cache that WalhallaSpellsPlugin populates on login.
 *
 * Passives (applied as persistent potions with a very long duration):
 *   FUEGO  — Fire Resistance I (burns hurt less)
 *   HIELO  — Slow Falling I    (reduced fall speed, thematic for ice mages)
 *   RAYO   — Speed I           (burst mobility)
 *   ARCANO — Night Vision I    (arcane sight)
 */
public class PassiveAuraManager {

    /** Duration: 6000 ticks = 5 minutes, refreshed periodically. */
    private static final int AURA_TICKS = 6000;
    private static final int REFRESH_EVERY = 5000; // re-apply before it expires

    private final Map<UUID, SpellSchool> activeSchool = new ConcurrentHashMap<>();
    private final Map<UUID, Long>        lastRefresh   = new ConcurrentHashMap<>();

    // ── Registration ─────────────────────────────────────────────────────────

    public void setSchool(UUID uuid, SpellSchool school) {
        SpellSchool previous = activeSchool.put(uuid, school);
        lastRefresh.remove(uuid); // force immediate apply next tick
        // Remove old school's potion effect if schools differ.
        if (previous != null && previous != school) {
            removeSchoolPotion(uuid, previous);
        }
    }

    public void remove(UUID uuid) {
        SpellSchool previous = activeSchool.remove(uuid);
        lastRefresh.remove(uuid);
        if (previous != null) removeSchoolPotion(uuid, previous);
    }

    private void removeSchoolPotion(UUID uuid, SpellSchool school) {
        Player p = org.bukkit.Bukkit.getPlayer(uuid);
        if (p == null || !p.isOnline()) return;
        PotionEffectType type = switch (school) {
            case FUEGO  -> PotionEffectType.FIRE_RESISTANCE;
            case HIELO  -> PotionEffectType.SLOW_FALLING;
            case RAYO   -> PotionEffectType.SPEED;
            case ARCANO -> PotionEffectType.NIGHT_VISION;
        };
        // Only remove if the ambient/infinite flag matches our application (avoid removing potion brewed by player).
        PotionEffect existing = p.getPotionEffect(type);
        if (existing != null && existing.getDuration() >= 100 && !existing.hasParticles()) {
            p.removePotionEffect(type);
        }
    }

    public SpellSchool getSchool(UUID uuid) {
        return activeSchool.get(uuid);
    }

    // ── Tick (call every 100 ticks from SpellListener) ────────────────────────

    public void tick(Player player) {
        UUID uuid = player.getUniqueId();
        SpellSchool school = activeSchool.get(uuid);
        if (school == null) return;

        long now = System.currentTimeMillis();
        long last = lastRefresh.getOrDefault(uuid, 0L);
        if (now - last < REFRESH_EVERY * 50L) return; // 50 ms per tick

        lastRefresh.put(uuid, now);
        applyPassive(player, school);
    }

    private void applyPassive(Player player, SpellSchool school) {
        PotionEffectType type = switch (school) {
            case FUEGO  -> PotionEffectType.FIRE_RESISTANCE;
            case HIELO  -> PotionEffectType.SLOW_FALLING;
            case RAYO   -> PotionEffectType.SPEED;
            case ARCANO -> PotionEffectType.NIGHT_VISION;
        };
        player.addPotionEffect(new PotionEffect(type, AURA_TICKS, 0, true, false, false));
    }

    // ── Bonus: combat modifiers queried by SpellListener ─────────────────────

    /** Multiplier applied to spell damage for active school (e.g. FUEGO: +10% DoT). */
    public double getDamageMultiplier(UUID uuid) {
        SpellSchool s = activeSchool.get(uuid);
        if (s == null) return 1.0;
        return switch (s) {
            case FUEGO  -> 1.10;
            case RAYO   -> 1.08;
            case HIELO  -> 1.05;
            case ARCANO -> 1.06;
        };
    }

    /** Additional CC duration ticks for HIELO school. */
    public int bonusCcTicks(UUID uuid) {
        return SpellSchool.HIELO == activeSchool.get(uuid) ? 20 : 0; // +1s
    }

    /** Extra chain targets for RAYO school. */
    public int bonusChainTargets(UUID uuid) {
        return SpellSchool.RAYO == activeSchool.get(uuid) ? 1 : 0;
    }
}