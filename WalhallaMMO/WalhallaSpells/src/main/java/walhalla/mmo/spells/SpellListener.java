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

    private final java.util.Set<UUID> loadingProfiles = java.util.concurrent.ConcurrentHashMap.newKeySet();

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

    private boolean isProfileLoading(UUID uuid) { return loadingProfiles.contains(uuid); }

    // ── Login / Logout ────────────────────────────────────────────────────────

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        UUID uuid = p.getUniqueId();
        loadingProfiles.add(uuid);

        // Poll every 10 ticks until profile loads, max 200 ticks (10s).
        new BukkitRunnable() {
            int attempts = 0;
            @Override public void run() {
                attempts++;
                if (!p.isOnline()) { loadingProfiles.remove(uuid); cancel(); return; }
                PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(p);
                if (profile != null) {
                    int tier = WalhallaAPI.get().getWeaponPath().getAffinityTier(profile, "STAFF");
                    manaManager.initPlayer(uuid, tier);
                    registerPassiveFromProfile(p, profile);
                    loadingProfiles.remove(uuid);
                    cancel();
                    return;
                }
                if (attempts >= 20) {
                    // Fallback: init at tier 0, log warning.
                    manaManager.initPlayer(uuid, 0);
                    loadingProfiles.remove(uuid);
                    plugin.getLogger().warning("Profile load timeout for " + p.getName() + " — mana init at tier 0.");
                    cancel();
                }
            }
        }.runTaskTimer(plugin, 10L, 10L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        manaManager.remove(p);
        passives.remove(p.getUniqueId());
        cooldownManager.clear(p.getUniqueId());
        loadingProfiles.remove(p.getUniqueId());
    }

    // ── Scroll usage ──────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;

        Player p = e.getPlayer();
        if (isProfileLoading(p.getUniqueId())) {
            p.sendMessage("§7Cargando datos...");
            return;
        }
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

        // Re-fetch current main hand to prevent dupe via hotswap during cast.
        ItemStack currentMain = p.getInventory().getItemInMainHand();
        if (!scrollItem.isScroll(currentMain)) {
            // Scroll was moved — refund mana and do NOT apply cooldown to avoid griefing.
            if (spentMana) manaManager.restore(uuid, spell.manaCost);
            return;
        }
        String currentId = scrollItem.getSpellId(currentMain).orElse(null);
        if (!spellId.equals(currentId)) {
            if (spentMana) manaManager.restore(uuid, spell.manaCost);
            return;
        }
        currentMain.setAmount(currentMain.getAmount() - 1);
        setScrollCooldown(uuid, spellId, spell.cooldownTicks);
        p.sendActionBar(Component.text(spell.school.color + spell.displayName + " §7(pergamino)"));
    }

    // ── Spell casting (basic implementations) ─────────────────────────────────

    /** Package-private: shared by GrimoireListener. */
    boolean castSpell(Player caster, SpellDefinition spell) {
        double weaponAmp = getSpellAmpMultiplier(caster);
        double schoolAmp = passives.getDamageMultiplier(caster.getUniqueId());
        double totalAmp = weaponAmp * schoolAmp;
        return switch (spell.school) {
            case FUEGO  -> castFuego(caster, spell, totalAmp);
            case HIELO  -> castHielo(caster, spell, totalAmp);
            case RAYO   -> castRayoWithBonus(caster, spell, totalAmp);
            case ARCANO -> castArcano(caster, spell, totalAmp);
        };
    }

    /** Rayo cast wrapper that adds passive chain-target bonus for RAYO school. */
    private boolean castRayoWithBonus(Player caster, SpellDefinition spell, double amp) {
        int bonusChain = passives.bonusChainTargets(caster.getUniqueId());
        return switch (spell.id) {
            case "rayo_descarga" -> {
                LivingEntity target = getPrimaryTarget(caster, 16.0);
                if (target == null) yield false;
                caster.getWorld().strikeLightningEffect(target.getLocation());
                dealSpellDamage(caster, target, 8.0 * amp);
                yield true;
            }
            case "rayo_sobrecarga" -> lightningChain(caster, 6 * amp, 4, 3 + bonusChain, 6.0 * amp, 0, 0);
            case "rayo_tormenta"   -> lightningChain(caster, 6 * amp, 4, (int)(5 * amp) + bonusChain, 7.0 * amp, 0, 0);
            case "rayo_supernova"  -> lightningChain(caster, 8 * amp, 5, Integer.MAX_VALUE, 10.0 * amp, (int)(40 * amp), 2);
            default -> false;
        };
    }

    private static final org.bukkit.NamespacedKey KEY_SPELL_AMP =
        new org.bukkit.NamespacedKey("walhalla", "spell_amp");

    /** Tag set on mobs spawned by spells (fuego_muro, etc.) to exclude them from XP rewards. */
    static final org.bukkit.NamespacedKey KEY_SPELL_SPAWN =
        new org.bukkit.NamespacedKey("walhalla", "spell_spawn");

    static final org.bukkit.NamespacedKey KEY_ICE_LANCE =
        new org.bukkit.NamespacedKey("walhalla", "spell_ice_lance");

    /**
     * Returns the SPELL_AMP multiplier (1.0 + bonus) from the weapon's PDC.
     * Written by WalhallaWeaponMods when arcane_amp mod is applied — no cross-dep needed.
     */
    private double getSpellAmpMultiplier(Player caster) {
        var held = caster.getInventory().getItemInMainHand();
        if (held == null || held.getType().isAir() || !held.hasItemMeta()) return 1.0;
        var meta = held.getItemMeta();
        if (meta == null) return 1.0;
        var pdc = meta.getPersistentDataContainer();
        if (!pdc.has(KEY_SPELL_AMP, org.bukkit.persistence.PersistentDataType.DOUBLE)) return 1.0;
        try {
            double bonus = pdc.getOrDefault(KEY_SPELL_AMP, org.bukkit.persistence.PersistentDataType.DOUBLE, 0.0);
            // Clamp to sane bounds to prevent external plugins from injecting absurd multipliers.
            return Math.max(1.0, Math.min(2.0, 1.0 + bonus));
        } catch (IllegalArgumentException ex) {
            return 1.0;
        }
    }

    // ampMult: 1.0 normally, 1.2 with arcane_amp mod — scales fire ticks, freeze, AoE radius, etc.

    private boolean castFuego(Player p, SpellDefinition spell, double amp) {
        int fireTicks = (int)(60 * amp);
        switch (spell.id) {
            case "fuego_bola" -> {
                try {
                    org.bukkit.entity.Fireball fb = p.launchProjectile(org.bukkit.entity.Fireball.class);
                    fb.setShooter(p);
                    fb.setYield(1.0f);      // small explosion radius
                    fb.setIsIncendiary(false); // don't ignite terrain
                    fb.getPersistentDataContainer().set(
                        KEY_SPELL_SPAWN,
                        org.bukkit.persistence.PersistentDataType.BYTE,
                        (byte) 1);
                } catch (IllegalArgumentException ex) {
                    return false;
                }
                return true;
            }
            case "fuego_muro" -> {
                var targetBlock = p.getTargetBlockExact(4);
                if (targetBlock == null) return false;
                org.bukkit.Location center = targetBlock.getLocation().add(0.5, 1.0, 0.5);
                // Instead of spawning hostile Blazes (griefing + ally damage risk),
                // create a timed fire-damage zone via particles + periodic damage.
                final int durationTicks = (int)(60 * amp);
                final double radius = 2.5;
                new org.bukkit.scheduler.BukkitRunnable() {
                    int elapsed = 0;
                    @Override public void run() {
                        if (elapsed >= durationTicks || !p.isOnline()) { cancel(); return; }
                        p.getWorld().spawnParticle(org.bukkit.Particle.FLAME, center, 20, radius, 0.5, radius, 0.02);
                        p.getWorld().spawnParticle(org.bukkit.Particle.LAVA, center, 3, radius, 0.3, radius, 0);
                        for (var entity : p.getWorld().getNearbyEntities(center, radius, 2, radius)) {
                            if (entity instanceof org.bukkit.entity.LivingEntity le
                                    && le != p && !isAlly(p, le)) {
                                le.setFireTicks(Math.max(le.getFireTicks(), 40));
                                dealSpellDamage(p, le, 1.5 * amp);
                            }
                        }
                        elapsed += 10;
                    }
                }.runTaskTimer(plugin, 0L, 10L);
                return true;
            }
            case "fuego_meteoro" -> {
                var fb = p.launchProjectile(org.bukkit.entity.LargeFireball.class);
                fb.setShooter(p);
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
        int bonusCc = passives.bonusCcTicks(p.getUniqueId());
        int slowDur = (int)(60 * amp) + bonusCc;
        int freezeTicks = (int)(80 * amp) + bonusCc;
        return switch (spell.id) {
            case "hielo_lanza" -> {
                org.bukkit.entity.Arrow arrow;
                try {
                    arrow = p.launchProjectile(org.bukkit.entity.Arrow.class);
                } catch (IllegalStateException ex) {
                    yield false;
                }
                if (arrow == null) yield false;
                arrow.setShooter(p);
                arrow.customName(Component.text("§b[IceLance]"));
                arrow.setDamage(6 * amp);
                // Tag arrow via PDC for the dedicated listener to apply FROZEN status.
                arrow.getPersistentDataContainer().set(
                    KEY_ICE_LANCE,
                    org.bukkit.persistence.PersistentDataType.BYTE,
                    (byte) 1);
                yield true;
            }
            case "hielo_ventisca" -> {
                boolean hit = aoeDamageSlow(p, 6 * amp, 3, 4.0 * amp, slowDur, 1, 0);
                yield hit;
            }
            case "hielo_tormenta" -> {
                boolean hit = aoeDamageSlow(p, 5 * amp, 3, 5.0 * amp, freezeTicks, 3, freezeTicks);
                yield hit;
            }
            case "hielo_glaciar" -> {
                boolean hit = aoeDamageSlow(p, 6 * amp, 4, 7.0 * amp, freezeTicks, 4, (int)(100 * amp) + bonusCc);
                yield hit;
            }
            default -> false;
        };
    }

    /** AoE helper: damages all non-ally living entities in radius, applies slowness and optional freeze. Returns true if any entity was affected. */
    private boolean aoeDamageSlow(Player p, double rX, double rY, double damage,
                                  int slowDurTicks, int slowAmp, int freezeTicks) {
        boolean any = false;
        for (var e : p.getNearbyEntities(rX, rY, rX)) {
            if (e instanceof org.bukkit.entity.LivingEntity le && le != p && !isAlly(p, le) && !le.isDead()) {
                dealSpellDamage(p, le, damage);
                le.addPotionEffect(new org.bukkit.potion.PotionEffect(
                    org.bukkit.potion.PotionEffectType.SLOWNESS, slowDurTicks, slowAmp));
                if (freezeTicks > 0) le.setFreezeTicks(freezeTicks);
                any = true;
            }
        }
        return any;
    }

    private boolean castRayo(Player p, SpellDefinition spell, double amp) {
        return switch (spell.id) {
            case "rayo_descarga" -> {
                LivingEntity target = getPrimaryTarget(p, 16.0);
                if (target == null) yield false;
                p.getWorld().strikeLightningEffect(target.getLocation());
                dealSpellDamage(p, target, 8.0 * amp);
                yield true;
            }
            case "rayo_sobrecarga" -> lightningChain(p, 6 * amp, 4, 3, 6.0 * amp, 0, 0);
            case "rayo_tormenta"   -> lightningChain(p, 6 * amp, 4, (int)(5 * amp), 7.0 * amp, 0, 0);
            case "rayo_supernova"  -> lightningChain(p, 8 * amp, 5, Integer.MAX_VALUE, 10.0 * amp, (int)(40 * amp), 2);
            default -> false;
        };
    }

    /** Strikes lightning on up to `maxTargets` living enemies; applies optional slowness. Returns true if any target hit. */
    private boolean lightningChain(Player p, double radius, double height, int maxTargets,
                                   double damage, int slowDurTicks, int slowAmp) {
        int hit = 0;
        for (var e : p.getNearbyEntities(radius, height, radius)) {
            if (hit >= maxTargets) break;
            if (!(e instanceof LivingEntity le) || le == p || isAlly(p, le) || le.isDead()) continue;
            p.getWorld().strikeLightningEffect(le.getLocation());
            dealSpellDamage(p, le, damage);
            if (slowDurTicks > 0) {
                le.addPotionEffect(new org.bukkit.potion.PotionEffect(
                    org.bukkit.potion.PotionEffectType.SLOWNESS, slowDurTicks, slowAmp));
            }
            hit++;
        }
        return hit > 0;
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
                org.bukkit.Location dest = target.getLocation().add(0.5, 1.0, 0.5);
                // Safety checks: not inside a solid block, not in lava/void, inside world bounds, chunk loaded.
                org.bukkit.World world = dest.getWorld();
                if (world == null) return false;
                if (dest.getY() < world.getMinHeight() + 1 || dest.getY() > world.getMaxHeight() - 2) return false;
                if (!dest.getChunk().isLoaded()) dest.getChunk().load(true);
                org.bukkit.block.Block feet = dest.getBlock();
                org.bukkit.block.Block head = dest.clone().add(0, 1, 0).getBlock();
                if (feet.getType().isSolid() || head.getType().isSolid()) return false;
                if (feet.isLiquid() && feet.getType() == org.bukkit.Material.LAVA) return false;
                // Prevent teleporting into protected zones / dungeons by respecting PvP/movement plugins via event.
                dest.setYaw(p.getLocation().getYaw());
                dest.setPitch(p.getLocation().getPitch());
                return p.teleport(dest, org.bukkit.event.player.PlayerTeleportEvent.TeleportCause.PLUGIN);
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

    // ── Ice Lance hit handler ─────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onIceLanceHit(org.bukkit.event.entity.EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof org.bukkit.entity.Arrow arrow)) return;
        if (!arrow.getPersistentDataContainer().has(
                KEY_ICE_LANCE, org.bukkit.persistence.PersistentDataType.BYTE)) return;
        if (!(e.getEntity() instanceof LivingEntity target)) return;
        target.setFreezeTicks(100);
        target.addPotionEffect(new org.bukkit.potion.PotionEffect(
            org.bukkit.potion.PotionEffectType.SLOWNESS, 60, 3));
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    /**
     * Returns true if target is an ally of caster (same party, guild, PvP-forbidden zone,
     * or same scoreboard team).
     */
    private boolean isAlly(Player caster, org.bukkit.entity.Entity target) {
        if (!(target instanceof Player targetPlayer)) return false;
        if (caster.getUniqueId().equals(targetPlayer.getUniqueId())) return true;

        // 1) PvPManager check — if PvP is not allowed between these two, treat as ally.
        try {
            var zonesPlugin = org.bukkit.Bukkit.getPluginManager().getPlugin("WalhallaZones");
            if (zonesPlugin != null && zonesPlugin.isEnabled()) {
                Object pvp = zonesPlugin.getClass().getMethod("getPvPManager").invoke(zonesPlugin);
                if (pvp != null) {
                    Object canAttack = pvp.getClass()
                        .getMethod("canAttack", Player.class, Player.class)
                        .invoke(pvp, caster, targetPlayer);
                    if (canAttack instanceof Boolean b && !b) return true;
                }
            }
        } catch (ReflectiveOperationException ignored) { }

        // 2) PartyManager check — same party = ally always.
        try {
            var partyPlugin = org.bukkit.Bukkit.getPluginManager().getPlugin("WalhallaParty");
            if (partyPlugin != null && partyPlugin.isEnabled()) {
                Object pm = partyPlugin.getClass().getMethod("getPartyManager").invoke(partyPlugin);
                if (pm != null) {
                    Object same = pm.getClass()
                        .getMethod("areInSameParty", UUID.class, UUID.class)
                        .invoke(pm, caster.getUniqueId(), targetPlayer.getUniqueId());
                    if (same instanceof Boolean b && b) return true;
                }
            }
        } catch (ReflectiveOperationException ignored) { }

        // 3) GuildManager check — same guild = ally unless in war zone (guilds module handles nuance).
        try {
            var guildsPlugin = org.bukkit.Bukkit.getPluginManager().getPlugin("WalhallaGuilds");
            if (guildsPlugin != null && guildsPlugin.isEnabled()) {
                Object gm = guildsPlugin.getClass().getMethod("getGuildManager").invoke(guildsPlugin);
                if (gm != null) {
                    Object casterGuild = gm.getClass()
                        .getMethod("getGuildOf", UUID.class)
                        .invoke(gm, caster.getUniqueId());
                    Object targetGuild = gm.getClass()
                        .getMethod("getGuildOf", UUID.class)
                        .invoke(gm, targetPlayer.getUniqueId());
                    if (casterGuild != null && casterGuild == targetGuild) return true;
                }
            }
        } catch (ReflectiveOperationException ignored) { }

        // 4) Scoreboard team fallback.
        var manager = org.bukkit.Bukkit.getScoreboardManager();
        if (manager != null) {
            org.bukkit.scoreboard.Team casterTeam = manager.getMainScoreboard().getEntryTeam(caster.getName());
            if (casterTeam != null
                && casterTeam.equals(manager.getMainScoreboard().getEntryTeam(targetPlayer.getName()))) {
                return true;
            }
        }
        return false;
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

    // Removed — mana display is handled by WalhallaCore's WalhallaHud (BossBar).
    // If a fallback is ever needed, call manaManager.buildManaBar(uuid) and push via ActionBarCoordinator
    // with priority ActionBarCoordinator.PROGRESS to respect combat/spell messages.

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

    private volatile java.lang.reflect.Method cachedGetSkillEngine;
    private volatile java.lang.reflect.Method cachedGetSubramaManager;
    private volatile java.lang.reflect.Method cachedGetSubrama;

    private String resolveStaffSubrama(UUID uuid) {
        var skillsPlugin = plugin.getServer().getPluginManager().getPlugin("WalhallaSkills");
        if (skillsPlugin == null || !skillsPlugin.isEnabled()) return null;
        try {
            if (cachedGetSkillEngine == null) {
                cachedGetSkillEngine = skillsPlugin.getClass().getMethod("getSkillEngine");
            }
            Object skillEngine = cachedGetSkillEngine.invoke(skillsPlugin);
            if (skillEngine == null) return null;

            if (cachedGetSubramaManager == null) {
                cachedGetSubramaManager = skillEngine.getClass().getMethod("getSubramaManager");
            }
            Object subramaManager = cachedGetSubramaManager.invoke(skillEngine);
            if (subramaManager == null) return null;

            if (cachedGetSubrama == null) {
                cachedGetSubrama = subramaManager.getClass().getMethod("getSubrama", UUID.class, String.class);
            }
            Object raw = cachedGetSubrama.invoke(subramaManager, uuid, "STAFF");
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
            // VENENO has no dedicated spell school yet; keep passive routing valid via ARCANO fallback.
            case "VENENO" -> walhalla.mmo.spells.model.SpellSchool.ARCANO;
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