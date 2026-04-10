package walhalla.mmo.spells;

import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.PlayerProfile;
import walhalla.mmo.spells.model.SpellDefinition;

import net.kyori.adventure.text.Component;

import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.UUID;

/**
 * Handles:
 * - Player login/logout lifecycle (mana init, passive registration)
 * - ActionBar mana display (every 40 ticks)
 * - Passive aura tick
 * - Spell scroll right-click cast
 * - Scroll cooldown tracking (separate from WalhallaSkills cooldowns)
 */
public class SpellListener implements Listener {

    private final ManaManager       manaManager;
    private final SpellRegistry     registry;
    private final SpellScrollItem   scrollItem;
    private final PassiveAuraManager passives;
    private final Plugin            plugin;
    private final SpellCooldownManager cooldownManager;
    private final walhalla.mmo.combat.service.CombatService combatService;


    public SpellListener(ManaManager mana, SpellRegistry registry,
                         SpellScrollItem scrollItem, PassiveAuraManager passives,
                         SpellCooldownManager cooldownManager, Plugin plugin) {
        this.manaManager = mana;
        this.registry    = registry;
        this.scrollItem  = scrollItem;
        this.passives    = passives;
        this.cooldownManager = cooldownManager;
        this.plugin      = plugin;
        var combatPlugin = plugin.getServer().getPluginManager().getPlugin("WalhallaCombat");
        this.combatService = combatPlugin instanceof walhalla.mmo.combat.WalhallaCombatPlugin cp
            ? cp.getCombatService()
            : null;

        // Passive aura tick every 40 ticks (2s)
        // Mana display is now handled by WalhallaCore's WalhallaHud (BossBar)
        new BukkitRunnable() {
            @Override public void run() {
                for (Player p : plugin.getServer().getOnlinePlayers()) {
                    passives.tick(p);
                }
            }
        }.runTaskTimer(plugin, 40L, 40L);
    }

    // ── Login / Logout ────────────────────────────────────────────────────────

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        UUID uuid = p.getUniqueId();

        // Step 1: init immediately at tier 0 — initPlayer handles null profile internally.
        // Adapted from MagicSpells (nisovin/MagicSpells ManaSystem.createManaBar):
        // always init on join, then schedule a delayed re-init once async data is ready.
        manaManager.initPlayer(uuid, 0);

        // Step 2: 40-tick delayed re-init — by then PlayerDataManager async load is done.
        new BukkitRunnable() {
            @Override public void run() {
                if (!p.isOnline()) return;
                PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(p);
                if (profile == null) return;
                int tier = WalhallaAPI.get().getWeaponPath().getAffinityTier(profile, "STAFF");
                manaManager.initPlayer(uuid, tier);
                registerPassiveFromProfile(p, profile);
            }
        }.runTaskLater(plugin, 40L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        manaManager.remove(p);
        passives.remove(p.getUniqueId());
        cooldownManager.clear(p.getUniqueId());
    }

    // ── Scroll usage ──────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;

        Player p = e.getPlayer();
        ItemStack held = p.getInventory().getItemInMainHand();
        if (!scrollItem.isScroll(held)) return;

        e.setCancelled(true);

        String spellId = scrollItem.getSpellId(held).orElse(null);
        if (spellId == null) return;

        SpellDefinition spell = registry.get(spellId).orElse(null);
        if (spell == null) { p.sendMessage("§cEste pergamino contiene un hechizo desconocido."); return; }

        // Check affinity tier
        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(p);
        if (profile != null && spell.minAffinityTier > 0) {
            String staffKey = "STAFF";
            int tier = WalhallaAPI.get().getWeaponPath().getAffinityTier(profile, staffKey);
            if (tier < spell.minAffinityTier) {
                p.sendMessage("§cNecesitas afinidad tier §e" + spell.minAffinityTier + " §ccon STAFF para usar este pergamino.");
                return;
            }
        }

        // Check scroll cooldown
        if (isScrollOnCooldown(p.getUniqueId(), spellId)) {
            long remaining = scrollCooldownRemaining(p.getUniqueId(), spellId);
            p.sendMessage("§c" + spell.displayName + " §7— §e" + (remaining / 1000) + "s§7 restantes.");
            return;
        }

        UUID uuid = p.getUniqueId();

        // Consume mana upfront, but refund if cast cannot execute (e.g. no valid target block/entity).
        boolean spentMana = false;
        if (spell.manaCost > 0) {
            if (!manaManager.consume(uuid, spell.manaCost)) {
                p.sendMessage("§cManá insuficiente. §8(" + manaManager.getMana(uuid) + "/" + spell.manaCost + " MP)");
                return;
            }
            spentMana = true;
        }

        boolean casted;
        try {
            casted = castSpell(p, spell);
        } catch (RuntimeException ex) {
            if (spentMana) manaManager.restore(uuid, spell.manaCost);
            plugin.getLogger().warning("Spell cast failed for " + p.getName() + " (" + spell.id + "): " + ex.getMessage());
            p.sendMessage("§cEl hechizo falló y no consumió recursos.");
            return;
        }
        if (!casted) {
            if (spentMana) manaManager.restore(uuid, spell.manaCost);
            return;
        }

        // Consume one scroll + cooldown only after successful cast.
        held.setAmount(held.getAmount() - 1);
        setScrollCooldown(uuid, spellId, spell.cooldownTicks);
        p.sendActionBar(Component.text(spell.school.color + spell.displayName + " §7(pergamino)"));
    }

    // ── Spell casting (basic implementations) ─────────────────────────────────

    /** Package-private: shared by GrimoireListener. */
    boolean castSpell(Player caster, SpellDefinition spell) {
        double ampMult = getSpellAmpMultiplier(caster);
        return switch (spell.school) {
            case FUEGO  -> castFuego(caster, spell, ampMult);
            case HIELO  -> castHielo(caster, spell, ampMult);
            case RAYO   -> castRayo(caster, spell, ampMult);
            case ARCANO -> castArcano(caster, spell, ampMult);
        };
    }

    private static final org.bukkit.NamespacedKey KEY_SPELL_AMP =
        new org.bukkit.NamespacedKey("walhalla", "spell_amp");

    /** Tag set on mobs spawned by spells (fuego_muro, etc.) to exclude them from XP rewards. */
    static final org.bukkit.NamespacedKey KEY_SPELL_SPAWN =
        new org.bukkit.NamespacedKey("walhalla", "spell_spawn");

    /**
     * Returns the SPELL_AMP multiplier (1.0 + bonus) from the weapon's PDC.
     * Written by WalhallaWeaponMods when arcane_amp mod is applied — no cross-dep needed.
     */
    private double getSpellAmpMultiplier(Player caster) {
        var held = caster.getInventory().getItemInMainHand();
        if (held.getType().isAir() || !held.hasItemMeta()) return 1.0;
        var meta = held.getItemMeta();
        double bonus = meta.getPersistentDataContainer()
            .getOrDefault(KEY_SPELL_AMP, org.bukkit.persistence.PersistentDataType.DOUBLE, 0.0);
        return 1.0 + bonus;
    }

    // ampMult: 1.0 normally, 1.2 with arcane_amp mod — scales fire ticks, freeze, AoE radius, etc.

    private boolean castFuego(Player p, SpellDefinition spell, double amp) {
        int fireTicks = (int)(60 * amp);
        switch (spell.id) {
            case "fuego_bola" -> {
                p.launchProjectile(org.bukkit.entity.Fireball.class);
                return true;
            }
            case "fuego_muro" -> {
                var loc = p.getTargetBlockExact(4);
                if (loc == null) return false;
                for (int i = -2; i <= 2; i++) {
                    var blaze = p.getWorld().spawnEntity(loc.getLocation().add(i, 0, 0),
                        org.bukkit.entity.EntityType.BLAZE);
                    blaze.getPersistentDataContainer().set(
                        KEY_SPELL_SPAWN,
                        org.bukkit.persistence.PersistentDataType.BYTE,
                        (byte) 1
                    );
                }
                return true;
            }
            case "fuego_meteoro" -> {
                var fb = p.launchProjectile(org.bukkit.entity.LargeFireball.class);
                fb.setYield((float)(3.0 * amp));
                return true;
            }
            case "fuego_inferno" -> {
                double radius = 8 * amp;
                for (var e : p.getNearbyEntities(radius, 4, radius)) {
                    if (e instanceof org.bukkit.entity.LivingEntity le && le != p && !isAlly(p, le)) {
                        le.setFireTicks(fireTicks);
                        dealSpellDamage(p, le, 6.0 * amp);
                    }
                }
                p.getWorld().createExplosion(p.getLocation(), 0, true, false, p);
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    private boolean castHielo(Player p, SpellDefinition spell, double amp) {
        int slowDur = (int)(60 * amp);
        int freezeTicks = (int)(80 * amp);
        switch (spell.id) {
            case "hielo_lanza" -> {
                var arrow = p.launchProjectile(org.bukkit.entity.Arrow.class);
                arrow.setCustomName("§b[IceLance]");
                arrow.setDamage(6 * amp);
            }
            case "hielo_ventisca" -> p.getNearbyEntities(6 * amp, 3, 6 * amp).forEach(e -> {
                if (e instanceof org.bukkit.entity.LivingEntity le && le != p && !isAlly(p, le)) {
                    dealSpellDamage(p, le, 4.0 * amp);
                    le.addPotionEffect(new org.bukkit.potion.PotionEffect(
                        org.bukkit.potion.PotionEffectType.SLOWNESS, slowDur, 1));
                }
            });
            case "hielo_tormenta" -> p.getNearbyEntities(5 * amp, 3, 5 * amp).forEach(e -> {
                if (e instanceof org.bukkit.entity.LivingEntity le && le != p && !isAlly(p, le)) {
                    dealSpellDamage(p, le, 5.0 * amp);
                    le.addPotionEffect(new org.bukkit.potion.PotionEffect(
                        org.bukkit.potion.PotionEffectType.SLOWNESS, freezeTicks, 3));
                    le.setFreezeTicks(freezeTicks);
                }
            });
            case "hielo_glaciar" -> p.getNearbyEntities(6 * amp, 4, 6 * amp).forEach(e -> {
                if (e instanceof org.bukkit.entity.LivingEntity le && le != p && !isAlly(p, le)) {
                    dealSpellDamage(p, le, 7.0 * amp);
                    le.setFreezeTicks((int)(100 * amp));
                    le.addPotionEffect(new org.bukkit.potion.PotionEffect(
                        org.bukkit.potion.PotionEffectType.SLOWNESS, freezeTicks, 4));
                }
            });
            default -> {
                return false;
            }
        }
        return true;
    }

    private boolean castRayo(Player p, SpellDefinition spell, double amp) {
        switch (spell.id) {
            case "rayo_descarga" -> {
                LivingEntity target = getPrimaryTarget(p, 16.0);
                if (target == null) return false;
                p.getWorld().strikeLightningEffect(target.getLocation());
                dealSpellDamage(p, target, 8.0 * amp);
                return true;
            }
            case "rayo_sobrecarga" -> p.getNearbyEntities(6 * amp, 4, 6 * amp).stream()
                .filter(e -> e instanceof org.bukkit.entity.LivingEntity && e != p && !isAlly(p, e))
                .limit(3)
                .forEach(e -> {
                    p.getWorld().strikeLightningEffect(e.getLocation());
                    dealSpellDamage(p, (LivingEntity) e, 6.0 * amp);
                });
            case "rayo_tormenta" -> p.getNearbyEntities(6 * amp, 4, 6 * amp).stream()
                .filter(e -> e instanceof org.bukkit.entity.LivingEntity && e != p && !isAlly(p, e))
                .limit((int)(5 * amp))
                .forEach(e -> {
                    p.getWorld().strikeLightningEffect(e.getLocation());
                    dealSpellDamage(p, (LivingEntity) e, 7.0 * amp);
                });
            case "rayo_supernova" -> {
                p.getNearbyEntities(8 * amp, 5, 8 * amp).stream()
                    .filter(e -> e instanceof org.bukkit.entity.LivingEntity && e != p && !isAlly(p, e))
                    .forEach(e -> {
                        p.getWorld().strikeLightningEffect(e.getLocation());
                        dealSpellDamage(p, (LivingEntity) e, 10.0 * amp);
                        ((org.bukkit.entity.LivingEntity) e).addPotionEffect(
                            new org.bukkit.potion.PotionEffect(
                                org.bukkit.potion.PotionEffectType.SLOWNESS, (int)(40 * amp), 2));
                    });
                return true;
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    private boolean castArcano(Player p, SpellDefinition spell, double amp) {
        switch (spell.id) {
            case "arcano_escudo" -> {
                p.addPotionEffect(new org.bukkit.potion.PotionEffect(
                    org.bukkit.potion.PotionEffectType.ABSORPTION, (int)(160 * amp), amp >= 1.1 ? 2 : 1));
                return true;
            }
            case "arcano_proyectil" -> {
                LivingEntity target = getPrimaryTarget(p, 20.0);
                if (target == null) return false;
                dealSpellDamage(p, target, 9.0 * amp);
                p.getWorld().spawnParticle(org.bukkit.Particle.ENCHANT, target.getLocation().add(0, 1, 0),
                    25, 0.35, 0.45, 0.35, 0.25);
                p.getWorld().playSound(target.getLocation(),
                    org.bukkit.Sound.ENTITY_ILLUSIONER_CAST_SPELL, 0.8f, 1.5f);
                return true;
            }
            case "arcano_vision" -> {
                p.addPotionEffect(new org.bukkit.potion.PotionEffect(
                    org.bukkit.potion.PotionEffectType.NIGHT_VISION, (int)(200 * amp), 0));
                return true;
            }
            case "arcano_teletransporte" -> {
                var target = p.getTargetBlockExact((int)(15 * amp));
                if (target == null) return false;
                p.teleport(target.getLocation().add(0.5, 1, 0.5));
                return true;
            }
            case "arcano_tiempo" -> {
                p.addPotionEffect(new org.bukkit.potion.PotionEffect(
                    org.bukkit.potion.PotionEffectType.HASTE, (int)(100 * amp), amp >= 1.1 ? 2 : 1));
                p.getNearbyEntities(5 * amp, 3, 5 * amp).forEach(e -> {
                    if (e instanceof org.bukkit.entity.LivingEntity le && le != p && !isAlly(p, le)) {
                        dealSpellDamage(p, le, 4.0 * amp);
                        le.addPotionEffect(new org.bukkit.potion.PotionEffect(
                            org.bukkit.potion.PotionEffectType.SLOWNESS, (int)(100 * amp), 1));
                    }
                });
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    /**
     * Returns true if target is a player on the same scoreboard team as the caster.
     * Used to prevent AoE spells from hitting party/guild allies.
     */
    private boolean isAlly(Player caster, org.bukkit.entity.Entity target) {
        if (!(target instanceof Player targetPlayer)) return false;
        if (isSameParty(caster, targetPlayer)) return true;

        var manager = org.bukkit.Bukkit.getScoreboardManager();
        if (manager == null) return false;
        org.bukkit.scoreboard.Team casterTeam = manager.getMainScoreboard().getEntryTeam(caster.getName());
        if (casterTeam == null) return false;
        return casterTeam.equals(manager.getMainScoreboard().getEntryTeam(targetPlayer.getName()));
    }

    private boolean isSameParty(Player a, Player b) {
        Plugin partyPlugin = plugin.getServer().getPluginManager().getPlugin("WalhallaParty");
        if (partyPlugin == null || !partyPlugin.isEnabled()) return false;
        try {
            Object partyManager = partyPlugin.getClass().getMethod("getPartyManager").invoke(partyPlugin);
            if (partyManager == null) return false;
            Object partyA = partyManager.getClass().getMethod("getParty", UUID.class).invoke(partyManager, a.getUniqueId());
            Object partyB = partyManager.getClass().getMethod("getParty", UUID.class).invoke(partyManager, b.getUniqueId());
            return partyA != null && partyA == partyB;
        } catch (ReflectiveOperationException ignored) {
            return false;
        }
    }

    private LivingEntity getPrimaryTarget(Player caster, double maxDistance) {
        int range = Math.max(1, (int) Math.ceil(maxDistance));
        var target = caster.getTargetEntity(range);
        if (target instanceof LivingEntity living && living != caster) return living;
        return null;
    }

    private void dealSpellDamage(Player caster, LivingEntity target, double baseDamage) {
        if (baseDamage <= 0) return;
        if (combatService != null) {
            combatService.applySkillDamage(caster, target, baseDamage);
            return;
        }
        target.damage(baseDamage, caster);
    }

    private void updateActionBar(Player p) {
        // Only show mana bar if player has mana tracked (MAGO path)
        if (manaManager.getMaxMana(p.getUniqueId()) > 0) {
            p.sendActionBar(Component.text(manaManager.buildManaBar(p.getUniqueId())));
        }
    }

    private void registerPassiveFromProfile(Player p, PlayerProfile profile) {
        UUID uuid = p.getUniqueId();
        int staffTier = WalhallaAPI.get().getWeaponPath().getAffinityTier(profile, "STAFF");
        if (staffTier <= 0) {
            passives.remove(uuid);
            return;
        }

        String subrama = resolveStaffSubrama(uuid);
        var school = subramaToSchool(subrama);
        if (school == null) {
            passives.remove(uuid);
            return;
        }

        passives.setSchool(uuid, school);
        // Apply on login immediately; next periodic tick will keep it refreshed.
        passives.tick(p);
    }

    /** Called externally by WalhallaSpellsPlugin when a STAFF subrama is chosen. */
    public void onStaffSubramaChosen(UUID uuid, String subrama) {
        var school = subramaToSchool(subrama);
        if (school == null) return;
        passives.setSchool(uuid, school);
    }

    private String resolveStaffSubrama(UUID uuid) {
        var skillsPlugin = plugin.getServer().getPluginManager().getPlugin("WalhallaSkills");
        if (skillsPlugin == null || !skillsPlugin.isEnabled()) return null;
        try {
            Object skillEngine = skillsPlugin.getClass().getMethod("getSkillEngine").invoke(skillsPlugin);
            if (skillEngine == null) return null;

            Object subramaManager = skillEngine.getClass()
                .getMethod("getSubramaManager")
                .invoke(skillEngine);
            if (subramaManager == null) return null;

            Object raw = subramaManager.getClass()
                .getMethod("getSubrama", UUID.class, String.class)
                .invoke(subramaManager, uuid, "STAFF");
            return raw instanceof String s ? s : null;
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
    }

    private walhalla.mmo.spells.model.SpellSchool subramaToSchool(String subrama) {
        if (subrama == null) return null;
        return switch (subrama.toUpperCase()) {
            case "FUEGO" -> walhalla.mmo.spells.model.SpellSchool.FUEGO;
            case "HIELO" -> walhalla.mmo.spells.model.SpellSchool.HIELO;
            case "RAYO"  -> walhalla.mmo.spells.model.SpellSchool.RAYO;
            case "ARCANO" -> walhalla.mmo.spells.model.SpellSchool.ARCANO;
            default -> null;
        };
    }

    // ── Scroll cooldown helpers ───────────────────────────────────────────────

    private boolean isScrollOnCooldown(UUID uuid, String spellId) {
        return cooldownManager.isOnCooldown(uuid, spellId);
    }

    private long scrollCooldownRemaining(UUID uuid, String spellId) {
        return cooldownManager.remainingMs(uuid, spellId);
    }

    private void setScrollCooldown(UUID uuid, String spellId, int ticks) {
        cooldownManager.setCooldown(uuid, spellId, ticks);
    }
}
