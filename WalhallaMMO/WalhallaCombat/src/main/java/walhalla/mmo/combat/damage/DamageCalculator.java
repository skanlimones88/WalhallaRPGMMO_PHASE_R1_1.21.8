package walhalla.mmo.combat.damage;

import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import walhalla.mmo.combat.api.DamageType;
import walhalla.mmo.combat.api.Element;
import walhalla.mmo.combat.api.StatusEffect;
import walhalla.mmo.combat.status.StatusEffectManager;
import walhalla.mmo.core.api.CombatStats;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.PlayerProfile;
import walhalla.mmo.core.managers.WeaponPathManager;

import java.util.Set;

/**
 * Hypixel-inspired damage formula:
 *
 *   raw   = baseDmg * (1 + affinityBonus)
 *   typed = raw  * (1 + strBonus   [physical]) or (1 + intBonus [magic/element])
 *   elem  = typed * elementMultiplier
 *   final = elem  * statusMultipliers * victimDefenseMultiplier
 *
 * All stat bonuses are derived from branch XP via CombatStatsProvider:
 *   STR (+1% phys/pt, GUERRERO) · INT (+1% magic/pt, MAGO) · END (defense, TANQUE)
 *
 * MAGIC damage type and element hits scale with INT; physical types scale with STR.
 */
public class DamageCalculator {

    // Affinity tier damage bonuses (additive %)
    private static final double[] AFFINITY_BONUS = {0.0, 0.05, 0.12, 0.22, 0.35, 0.50};

    // Element damage bonus (on top of affinity + stat bonus)
    private static final double ELEMENT_DMG_BONUS  = 0.15;
    private static final double COMBINED_DMG_BONUS = 0.30;

    private final WeaponPathManager   weaponPathManager;
    private final StatusEffectManager statusManager;

    public DamageCalculator(WeaponPathManager weaponPathManager, StatusEffectManager statusManager) {
        this.weaponPathManager = weaponPathManager;
        this.statusManager     = statusManager;
    }

    /**
     * @param attacker   the attacking player
     * @param victim     the target entity
     * @param baseDamage vanilla event damage
     * @param damageType IPS weapon damage type
     * @param weaponKey  affinity key (e.g. "SWORD", "STAFF")
     * @param elements   elemental enchants on the weapon
     * @param combined   combined element status (or null)
     * @return final damage to apply
     */
    public double calculate(Player attacker, Entity victim, double baseDamage,
                            DamageType damageType, String weaponKey,
                            Set<Element> elements, StatusEffect combined) {

        PlayerProfile attackerProfile = WalhallaAPI.get().getPlayerData().get(attacker);
        CombatStats   attackerStats   = attackerProfile != null
            ? WalhallaAPI.get().getCombatStats().compute(attackerProfile)
            : CombatStats.ZERO;

        // 1. Affinity tier bonus
        double damage = baseDamage;
        if (attackerProfile != null && weaponKey != null) {
            int tier = weaponPathManager.getAffinityTier(attackerProfile, weaponKey);
            damage *= (1.0 + AFFINITY_BONUS[Math.min(tier, AFFINITY_BONUS.length - 1)]);
        }

        // 2. Stat bonus — physical or magic depending on weapon type / elements
        boolean isMagicHit = damageType == DamageType.MAGIC || !elements.isEmpty();
        if (isMagicHit) {
            damage *= (1.0 + attackerStats.magicBonus());
        } else {
            damage *= (1.0 + attackerStats.physicalBonus());
        }

        // 3. Element bonuses
        if (!elements.isEmpty()) {
            damage *= (1.0 + ELEMENT_DMG_BONUS * elements.size());
        }
        if (combined != null) {
            damage *= (1.0 + COMBINED_DMG_BONUS);
        }

        // 4. Status multipliers on attacker and victim
        damage *= statusManager.getOutgoingDamageMultiplier(attacker);
        damage *= statusManager.getIncomingDamageMultiplier(victim);

        // 5. Victim's defense reduction (only if victim is a player)
        if (victim instanceof Player defPlayer) {
            PlayerProfile defProfile = WalhallaAPI.get().getPlayerData().get(defPlayer);
            if (defProfile != null) {
                CombatStats defStats = WalhallaAPI.get().getCombatStats().compute(defProfile);
                damage *= defStats.defenseMultiplier();
            }
        }

        return damage;
    }
}
