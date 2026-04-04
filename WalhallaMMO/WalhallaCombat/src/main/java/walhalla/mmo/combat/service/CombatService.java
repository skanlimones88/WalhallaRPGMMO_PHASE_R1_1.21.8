package walhalla.mmo.combat.service;

import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import walhalla.mmo.combat.UntrackedWeaponPolicy;
import walhalla.mmo.combat.api.DamageType;
import walhalla.mmo.combat.api.Element;
import walhalla.mmo.combat.api.StatusEffect;
import walhalla.mmo.combat.api.events.WalhallaDamageEvent;
import walhalla.mmo.combat.damage.DamageCalculator;
import walhalla.mmo.combat.damage.WeaponDamageProfile;
import walhalla.mmo.combat.util.FloatingDamageNumber;
import walhalla.mmo.combat.util.HitstopManager;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.PlayerProfile;

import java.util.Set;

/**
 * Shared combat pipeline entry points for non-vanilla damage sources.
 */
public class CombatService {

    private final DamageCalculator calculator;
    private final WeaponDamageProfile weaponProfile;
    private final FloatingDamageNumber floatingNumbers;
    private final HitstopManager hitstop;
    private final UntrackedWeaponPolicy untrackedWeaponPolicy;
    private final boolean notifyBlockedUntracked;

    public CombatService(DamageCalculator calculator,
                         WeaponDamageProfile weaponProfile,
                         FloatingDamageNumber floatingNumbers,
                         HitstopManager hitstop,
                         UntrackedWeaponPolicy untrackedWeaponPolicy,
                         boolean notifyBlockedUntracked) {
        this.calculator = calculator;
        this.weaponProfile = weaponProfile;
        this.floatingNumbers = floatingNumbers;
        this.hitstop = hitstop;
        this.untrackedWeaponPolicy = untrackedWeaponPolicy;
        this.notifyBlockedUntracked = notifyBlockedUntracked;
    }

    /**
     * Applies skill damage through the same formula/event pipeline as melee combat.
     *
     * @return final damage actually applied, or 0 if cancelled.
     */
    public double applySkillDamage(Player attacker, LivingEntity victim, double baseDamage) {
        if (attacker == null || victim == null || baseDamage <= 0.0) return 0.0;

        ItemStack weapon = attacker.getInventory().getItemInMainHand();
        DamageType damageType = DamageType.fromMaterial(weapon.getType());
        String rawWeaponKey = WalhallaAPI.get().getWeaponPath().getWeaponKey(weapon);
        if (untrackedWeaponPolicy.shouldBlockDamage(rawWeaponKey)) {
            if (notifyBlockedUntracked) {
                attacker.sendActionBar(Component.text("§cEse item no pertenece a una ruta de combate valida."));
            }
            return 0.0;
        }
        String weaponKey = untrackedWeaponPolicy.resolveDamageWeaponKey(rawWeaponKey);

        Set<Element> elements = weaponProfile.getElements(weapon);
        StatusEffect combined = weaponProfile.getCombinedStatus(elements);

        double computed = calculator.calculate(
            attacker,
            victim,
            baseDamage,
            damageType,
            weaponKey,
            elements,
            combined
        );

        WalhallaDamageEvent event = new WalhallaDamageEvent(
            attacker, victim, damageType, elements, combined, computed
        );
        attacker.getServer().getPluginManager().callEvent(event);
        if (event.isCancelled()) return 0.0;

        double finalDamage = Math.max(0.0, event.getFinalDamage());
        victim.damage(finalDamage, attacker);

        Location numberLoc = victim.getLocation().add(0, victim.getHeight() * 0.75, 0);
        floatingNumbers.spawn(attacker, numberLoc, finalDamage, false);
        hitstop.apply(victim, finalDamage);

        return finalDamage;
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
