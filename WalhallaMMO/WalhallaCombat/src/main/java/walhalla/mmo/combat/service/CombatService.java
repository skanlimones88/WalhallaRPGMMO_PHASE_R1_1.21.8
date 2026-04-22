package walhalla.mmo.combat.service;

import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import walhalla.mmo.combat.damage.DamageCalculator;
import walhalla.mmo.combat.damage.WeaponDamageProfile;
import walhalla.mmo.combat.util.FloatingDamageNumber;
import walhalla.mmo.combat.util.HitstopManager;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.PlayerProfile;

/**
 * Shared combat pipeline entry points for non-vanilla damage sources.
 */
public class CombatService {

    // Reentrancy guard: when victim.damage() fires EntityDamageByEntityEvent
    // the DamageListener re-enters the pipeline (combo, crit, elements, procs).
    // Chain/AoE skills that call applySkillDamage() from inside DamageListener
    // would therefore double-count. Listeners short-circuit when this depth > 0.
    private static final ThreadLocal<Integer> REENTRANCY_DEPTH = ThreadLocal.withInitial(() -> 0);
    private static final int MAX_REENTRANCY = 2;

    public static boolean isReentrantDamage() {
        return REENTRANCY_DEPTH.get() > 0;
    }

    private final DamageCalculator calculator;
    private final WeaponDamageProfile weaponProfile;
    private final FloatingDamageNumber floatingNumbers;
    private final HitstopManager hitstop;

    public CombatService(DamageCalculator calculator,
                         WeaponDamageProfile weaponProfile,
                         FloatingDamageNumber floatingNumbers,
                         HitstopManager hitstop) {
        this.calculator = calculator;
        this.weaponProfile = weaponProfile;
        this.floatingNumbers = floatingNumbers;
        this.hitstop = hitstop;
    }

    /**
     * Applies skill damage by delegating to victim.damage() so DamageListener runs the
     * full pipeline (armor, crit, combo, elements, floating numbers, hitstop) exactly once.
     *
     * @return baseDamage passed in (DamageListener may adjust further; use WalhallaDamageEvent to observe).
     */
    public double applySkillDamage(Player attacker, LivingEntity victim, double baseDamage) {
        if (attacker == null || victim == null || baseDamage <= 0.0) return 0.0;
        if (victim.isDead() || !victim.isValid()) return 0.0;

        int depth = REENTRANCY_DEPTH.get();
        if (depth >= MAX_REENTRANCY) {
            // Bail out of nested skill chains before the stack explodes. Raw
            // damage still lands but the enrich pipeline is skipped.
            victim.damage(baseDamage, attacker);
            return baseDamage;
        }
        REENTRANCY_DEPTH.set(depth + 1);
        try {
            victim.damage(baseDamage, attacker);
            return baseDamage;
        } finally {
            REENTRANCY_DEPTH.set(depth);
            if (depth == 0) REENTRANCY_DEPTH.remove();
        }
    }

    /**
     * Applies non-player ability damage (e.g., bosses) through the shared defense/hitstop rules.
     *
     * @return final damage actually applied, or 0 if invalid.
     */
    public double applyAbilityDamage(LivingEntity source, Player victim, double baseDamage) {
        if (source == null || victim == null || baseDamage <= 0.0) return 0.0;

        double finalDamage = baseDamage;
        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(victim);
        if (profile != null) {
            finalDamage *= WalhallaAPI.get().getCombatStats().compute(profile).defenseMultiplier();
        }

        victim.damage(finalDamage, source);
        hitstop.apply(victim, finalDamage);
        return finalDamage;
    }

    /**
     * Applies status/DoT damage while still respecting player defense scaling.
     *
     * <p>No hitstop/floating numbers are emitted to keep DoT readable.
     */
    public double applyStatusDamage(LivingEntity victim, double baseDamage) {
        if (victim == null || baseDamage <= 0.0) return 0.0;

        double finalDamage = baseDamage;
        if (victim instanceof Player player) {
            PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(player);
            if (profile != null) {
                finalDamage *= WalhallaAPI.get().getCombatStats().compute(profile).defenseMultiplier();
            }
        }

        victim.damage(finalDamage);
        return finalDamage;
    }
}
