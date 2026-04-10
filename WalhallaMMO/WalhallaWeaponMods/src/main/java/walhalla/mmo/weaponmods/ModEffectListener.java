package walhalla.mmo.weaponmods;

import org.bukkit.plugin.Plugin;
import walhalla.mmo.combat.WalhallaCombatPlugin;
import walhalla.mmo.combat.service.CombatService;
import walhalla.mmo.weaponmods.model.WeaponMod;

import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.List;
import java.util.Random;

/**
 * Applies weapon mod effects on attack and kill.
 */
public class ModEffectListener implements Listener {

    private final ModManager modManager;
    private final CombatService combatService;
    private final walhalla.mmo.spells.WalhallaSpellsPlugin spellsPlugin;
    private final Random rng = new Random();

    public ModEffectListener(ModManager modManager, Plugin plugin) {
        this.modManager = modManager;
        var combatPlugin = plugin.getServer().getPluginManager().getPlugin("WalhallaCombat");
        this.combatService = combatPlugin instanceof WalhallaCombatPlugin cp ? cp.getCombatService() : null;
        var foundSpellsPlugin = plugin.getServer().getPluginManager().getPlugin("WalhallaSpells");
        this.spellsPlugin = foundSpellsPlugin instanceof walhalla.mmo.spells.WalhallaSpellsPlugin spells
            ? spells
            : null;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onAttack(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player attacker)) return;
        if (!(e.getEntity() instanceof LivingEntity target)) return;

        var held = attacker.getInventory().getItemInMainHand();
        List<WeaponMod> mods = modManager.getAppliedMods(held);
        if (mods.isEmpty()) return;

        double baseDamage = e.getDamage();

        for (WeaponMod mod : mods) {
            switch (mod.effectKey) {

                // Passive damage boosts — applied directly
                case "FLAT_DAMAGE" -> e.setDamage(e.getDamage() + mod.effectValue);
                case "PCT_DAMAGE" -> {
                    if (!(e.getEntity() instanceof Player))
                        e.setDamage(e.getDamage() * (1 + mod.effectValue));
                }
                case "PVP_DAMAGE" -> {
                    if (e.getEntity() instanceof Player)
                        e.setDamage(e.getDamage() * (1 + mod.effectValue));
                }
                case "EXECUTE" -> {
                    double maxHp = target.getMaxHealth();
                    if (target.getHealth() / maxHp < 0.20)
                        e.setDamage(e.getDamage() * (1 + mod.effectValue));
                }
                case "ARMOR_PIERCE" -> {
                    // Simulate armor piercing by adding flat bonus based on victim's armor
                    double bonus = e.getDamage() * mod.effectValue;
                    e.setDamage(e.getDamage() + bonus);
                }

                // Proc effects — roll for chance
                case "LIFESTEAL" -> {
                    if (mod.shouldProc(rng.nextDouble()))
                        attacker.heal(Math.min(mod.effectValue, attacker.getMaxHealth() - attacker.getHealth()));
                }
                case "LIFESTEAL_PCT" -> {
                    double heal = e.getDamage() * mod.effectValue;
                    double healable = Math.max(0, attacker.getMaxHealth() - attacker.getHealth());
                    attacker.heal(Math.min(heal, healable));
                }
                case "IGNITE" -> {
                    if (mod.shouldProc(rng.nextDouble()))
                        target.setFireTicks((int)(mod.effectValue * 20));
                }
                case "FREEZE" -> {
                    if (mod.shouldProc(rng.nextDouble()))
                        target.setFreezeTicks((int)mod.effectValue);
                }
                case "STUN" -> {
                    if (mod.shouldProc(rng.nextDouble()))
                        target.addPotionEffect(new PotionEffect(
                            PotionEffectType.SLOWNESS, (int)mod.effectValue, 10, true, false));
                }
                case "WEAKEN" -> {
                    if (mod.shouldProc(rng.nextDouble()))
                        target.addPotionEffect(new PotionEffect(
                            PotionEffectType.WEAKNESS, (int)mod.effectValue, 0));
                }
                case "MANA_DRAIN" -> {
                    if (mod.shouldProc(rng.nextDouble()) && spellsPlugin != null) {
                        spellsPlugin.getManaManager().restore(attacker.getUniqueId(), (int) mod.effectValue);
                    }
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onKill(EntityDeathEvent e) {
        Player killer = e.getEntity().getKiller();
        if (killer == null) return;

        var held = killer.getInventory().getItemInMainHand();
        List<WeaponMod> mods = modManager.getAppliedMods(held);

        for (WeaponMod mod : mods) {
            if ("KILL_LIGHTNING".equals(mod.effectKey)) {
                killer.getWorld().strikeLightningEffect(e.getEntity().getLocation());
                killer.getNearbyEntities(5, 3, 5).stream()
                    .filter(en -> en instanceof LivingEntity && en != killer)
                    .limit(3)
                    .forEach(en -> applyModDamage(killer, (LivingEntity) en, 4.0));
            }
        }
    }

    private void applyModDamage(Player attacker, LivingEntity target, double damage) {
        if (damage <= 0) return;
        if (combatService != null) {
            combatService.applySkillDamage(attacker, target, damage);
            return;
        }
        target.damage(damage, attacker);
    }
}
