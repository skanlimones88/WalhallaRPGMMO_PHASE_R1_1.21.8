package walhalla.mmo.combat.damage;

import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.Statistic;
import walhalla.mmo.combat.api.DamageType;
import walhalla.mmo.combat.api.Element;
import walhalla.mmo.combat.api.StatusEffect;
import walhalla.mmo.combat.status.StatusEffectManager;
import walhalla.mmo.core.api.CombatStats;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.Branch;
import walhalla.mmo.core.api.player.PlayerProfile;
import walhalla.mmo.core.managers.XPManager;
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
    private final double warriorOutgoingMultiplier;
    private final double tankOutgoingMultiplier;
    private final double hunterOutgoingMultiplier;
    private final double mageOutgoingMultiplier;
    private final double tankIncomingMultiplier;
    private final double mageMagicDamageBonus;
    private final int pvpGapThresholdLevels;
    private final double pvpGapMaxReduction;
    private final boolean newbieProtectionEnabled;
    private final long newbieProtectionHours;
    private final double newbieIncomingDamageMultiplier;

    public DamageCalculator(WeaponPathManager weaponPathManager,
                            StatusEffectManager statusManager,
                            org.bukkit.configuration.file.FileConfiguration config) {
        this.weaponPathManager = weaponPathManager;
        this.statusManager     = statusManager;
        this.warriorOutgoingMultiplier = config.getDouble("multiplier.GUERRERO", 1.0D);
        this.tankOutgoingMultiplier = config.getDouble("multiplier.TANQUE", 0.95D);
        this.hunterOutgoingMultiplier = config.getDouble("multiplier.CAZADOR", 0.95D);
        this.mageOutgoingMultiplier = config.getDouble("multiplier.MAGO", 0.85D);

        this.tankIncomingMultiplier = clamp(config.getDouble("role-balance.tank.incoming-damage-multiplier", 0.80D), 0.20D, 1.0D);
        this.mageMagicDamageBonus = clamp(config.getDouble("role-balance.mage.magic-damage-bonus", 0.15D), 0.0D, 2.0D);

        this.pvpGapThresholdLevels = Math.max(0, config.getInt("pvp-balance.level-gap-protection.threshold-levels", 15));
        this.pvpGapMaxReduction = clamp(config.getDouble("pvp-balance.level-gap-protection.max-reduction", 0.50D), 0.0D, 0.95D);
        this.newbieProtectionEnabled = config.getBoolean("pvp-balance.newbie-protection.enabled", true);
        this.newbieProtectionHours = Math.max(0L, config.getLong("pvp-balance.newbie-protection.playtime-hours", 10L));
        this.newbieIncomingDamageMultiplier = clamp(
            config.getDouble("pvp-balance.newbie-protection.incoming-damage-multiplier", 0.50D),
            0.05D,
            1.0D
        );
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

        // 2.5 Role baseline multipliers by weapon role (keeps roles differentiated).
        Branch role = roleForWeapon(weaponKey);
        damage *= outgoingMultiplier(role);
        if (role == Branch.MAGO && isMagicHit) {
            damage *= (1.0 + mageMagicDamageBonus);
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
                if (defProfile.hasBranch(Branch.TANQUE)) {
                    damage *= tankIncomingMultiplier;
                }
            }
            if (attackerProfile != null) {
                damage *= pvpGapProtection(attackerProfile, defProfile);
            }
            if (newbieProtectionEnabled) {
                damage *= newbieProtectionMultiplier(defPlayer);
            }
        }

        return damage;
    }

    private Branch roleForWeapon(String weaponKey) {
        if (weaponKey == null) return Branch.GUERRERO;
        return switch (weaponKey) {
            case "HAMMER" -> Branch.TANQUE;
            case "BOW" -> Branch.CAZADOR;
            case "STAFF" -> Branch.MAGO;
            default -> Branch.GUERRERO;
        };
    }

    private double outgoingMultiplier(Branch role) {
        return switch (role) {
            case TANQUE -> tankOutgoingMultiplier;
            case CAZADOR -> hunterOutgoingMultiplier;
            case MAGO -> mageOutgoingMultiplier;
            default -> warriorOutgoingMultiplier;
        };
    }

    private double pvpGapProtection(PlayerProfile attackerProfile, PlayerProfile victimProfile) {
        if (attackerProfile == null || victimProfile == null) return 1.0D;
        if (pvpGapThresholdLevels <= 0 || pvpGapMaxReduction <= 0.0D) return 1.0D;

        int attackerLevel = combatPowerLevel(attackerProfile);
        int victimLevel = combatPowerLevel(victimProfile);
        int delta = attackerLevel - victimLevel;
        if (delta <= pvpGapThresholdLevels) return 1.0D;

        int extra = delta - pvpGapThresholdLevels;
        int range = Math.max(1, XPManager.MAX_BRANCH_LEVEL - pvpGapThresholdLevels);
        double ratio = Math.min(1.0D, (double) extra / range);
        double reduction = ratio * pvpGapMaxReduction;
        return Math.max(0.05D, 1.0D - reduction);
    }

    private int combatPowerLevel(PlayerProfile profile) {
        XPManager xpManager = WalhallaAPI.get().getXP();
        int max = 0;
        for (Branch branch : Branch.values()) {
            if (!branch.isCombat()) continue;
            if (!profile.hasBranch(branch)) continue;
            max = Math.max(max, xpManager.getBranchLevel(profile, branch));
        }
        return max;
    }

    private double newbieProtectionMultiplier(Player defender) {
        long ticksPlayed = defender.getStatistic(Statistic.PLAY_ONE_MINUTE);
        long hoursPlayed = ticksPlayed / 20L / 3600L;
        return hoursPlayed < newbieProtectionHours ? newbieIncomingDamageMultiplier : 1.0D;
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
}
