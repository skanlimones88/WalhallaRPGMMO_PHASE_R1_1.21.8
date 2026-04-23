package walhalla.mmo.visuals.combat;

import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;
import walhalla.mmo.combat.api.DamageType;
import walhalla.mmo.combat.api.Element;
import walhalla.mmo.combat.api.events.WalhallaDamageEvent;
import walhalla.mmo.visuals.config.VisualsConfig;

import java.util.Set;
import java.util.UUID;

/**
 * Visual/audio feedback layer for the combat pipeline:
 *   1. Floating damage numbers (TextDisplay) with colour per damage flavor +
 *      viewer-filtering (attacker sees only their own numbers by default).
 *   2. Crit flash (particle ring + sound) when the hit is a crit.
 *   3. Themed death burst on EntityDeathEvent based on victim type.
 *   4. Chunk-load orphan sweep of stale damage-number displays.
 *
 * Crit detection: WalhallaDamageEvent doesn't expose an {@code isCrit} flag, so
 * we piggyback on the same heuristic WalhallaCombat uses — a fresh-from-the-air
 * swing with fall distance > 0.1 — tracked at LOW priority from the raw
 * EntityDamageByEntityEvent and passed forward through a small attacker→tick cache.
 */
public class CombatFeedbackListener implements Listener {

    /** PDC key on a damager's item that overrides the visual flavor (values: enum name of {@link DamageNumberRenderer.Flavor}). */
    private static final NamespacedKey WEAPON_DMG_TYPE = new NamespacedKey("walhalla", "dmg_type");

    private final JavaPlugin plugin;
    private final DamageNumberRenderer numbers;
    /** Optional — when present, crit-impact extras honour the YAML toggles. */
    private final VisualsConfig config;
    /** attackerUuid → server tick at which the last attack was a fall crit. */
    private final java.util.concurrent.ConcurrentHashMap<UUID, Integer> fallCritTicks =
        new java.util.concurrent.ConcurrentHashMap<>();
    /** attackerUuid → last elemental flavor stamped from the weapon PDC (consumed next WalhallaDamageEvent). */
    private final java.util.concurrent.ConcurrentHashMap<UUID, DamageNumberRenderer.Flavor> pendingWeaponFlavor =
        new java.util.concurrent.ConcurrentHashMap<>();
    /** attackerUuid → last damage cause captured pre-WalhallaDamageEvent (for environmental fallbacks). */
    private final java.util.concurrent.ConcurrentHashMap<UUID, EntityDamageEvent.DamageCause> lastCause =
        new java.util.concurrent.ConcurrentHashMap<>();

    public CombatFeedbackListener(JavaPlugin plugin, DamageNumberRenderer numbers) {
        this(plugin, numbers, null);
    }

    public CombatFeedbackListener(JavaPlugin plugin, DamageNumberRenderer numbers, VisualsConfig config) {
        this.plugin = plugin;
        this.numbers = numbers;
        this.config  = config;
    }

    // ── Crit heuristic + elemental-weapon PDC capture (LOW: runs pre-Combat HIGH) ──
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onRawAttack(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player attacker)) return;
        if (!(event.getEntity() instanceof LivingEntity)) return;

        boolean fallCrit = attacker.getFallDistance() > 0.1f && !attacker.isOnGround();
        if (fallCrit) {
            fallCritTicks.put(attacker.getUniqueId(), plugin.getServer().getCurrentTick());
        }

        lastCause.put(attacker.getUniqueId(), event.getCause());

        // Read optional weapon PDC tag — `walhalla:dmg_type` = Flavor.name().
        ItemStack inHand = attacker.getInventory().getItemInMainHand();
        if (inHand != null && inHand.hasItemMeta()) {
            String tag = inHand.getItemMeta().getPersistentDataContainer().get(WEAPON_DMG_TYPE, PersistentDataType.STRING);
            if (tag != null) {
                DamageNumberRenderer.Flavor override = parseFlavor(tag);
                if (override != null) {
                    pendingWeaponFlavor.put(attacker.getUniqueId(), override);
                }
            }
        }
    }

    // ── Main feedback hook (MONITOR: do not modify) ──────────────────────────
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onWalhallaDamage(WalhallaDamageEvent event) {
        Player attacker = event.getAttacker();
        Entity victim = event.getVictim();
        if (!(victim instanceof LivingEntity living)) return;
        if (victim instanceof Player) return; // mobs-only per spec

        double damage = event.getFinalDamage();
        if (damage <= 0.1) return;

        boolean isCrit = consumeCritFlag(attacker.getUniqueId());
        DamageNumberRenderer.Flavor weaponOverride = attacker == null
            ? null
            : pendingWeaponFlavor.remove(attacker.getUniqueId());
        EntityDamageEvent.DamageCause cause = attacker == null
            ? null
            : lastCause.remove(attacker.getUniqueId());

        DamageNumberRenderer.Flavor flavor = pickFlavor(isCrit, event.getDamageType(),
            event.getElements(), weaponOverride, cause);

        Location headLoc = living.getLocation().add(0, living.getHeight() + 0.35, 0);
        numbers.spawn(
            living.getWorld(),
            headLoc,
            damage,
            flavor,
            attacker,
            living,
            DamageNumberRenderer.ViewerMode.ATTACKER_ONLY
        );

        if (isCrit) {
            playCritFlash(living);
        }
    }

    // ── Themed death burst ───────────────────────────────────────────────────
    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(EntityDeathEvent event) {
        LivingEntity dead = event.getEntity();
        if (dead instanceof Player) return;
        Location loc = dead.getLocation().add(0, dead.getHeight() * 0.5, 0);
        var world = dead.getWorld();
        if (world == null) return;

        switch (deathCategory(dead.getType())) {
            case UNDEAD -> world.spawnParticle(Particle.SOUL, loc, 30, 0.45, 0.55, 0.45, 0.04);
            case NETHER -> world.spawnParticle(Particle.FLAME, loc, 40, 0.5, 0.6, 0.5, 0.06);
            case SPIDER -> world.spawnParticle(Particle.SQUID_INK, loc, 20, 0.35, 0.45, 0.35, 0.02);
            case DEFAULT -> world.spawnParticle(Particle.POOF, loc, 20, 0.35, 0.4, 0.35, 0.04);
        }
    }

    // ── Orphan sweep on chunk load ───────────────────────────────────────────
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onChunkLoad(ChunkLoadEvent event) {
        numbers.sweepOrphans(event.getChunk());
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private boolean consumeCritFlag(UUID attackerUuid) {
        if (attackerUuid == null) return false;
        Integer tick = fallCritTicks.remove(attackerUuid);
        if (tick == null) return false;
        int now = plugin.getServer().getCurrentTick();
        return (now - tick) <= 1;
    }

    private DamageNumberRenderer.Flavor pickFlavor(boolean isCrit,
                                                   DamageType type,
                                                   Set<Element> elements,
                                                   DamageNumberRenderer.Flavor weaponOverride,
                                                   EntityDamageEvent.DamageCause cause) {
        if (isCrit) return DamageNumberRenderer.Flavor.CRIT;
        if (weaponOverride != null) return weaponOverride;

        if (elements != null && !elements.isEmpty()) {
            // Prioritise most-visually-distinct element when multiple present.
            if (elements.contains(Element.FUEGO))  return DamageNumberRenderer.Flavor.FIRE;
            if (elements.contains(Element.HIELO))  return DamageNumberRenderer.Flavor.ICE;
            if (elements.contains(Element.RAYO))   return DamageNumberRenderer.Flavor.LIGHTNING;
            if (elements.contains(Element.VENENO)) return DamageNumberRenderer.Flavor.POISON;
        }

        if (type == DamageType.MAGIC) return DamageNumberRenderer.Flavor.ARCANE;

        if (cause != null) {
            switch (cause) {
                case FIRE, FIRE_TICK, LAVA, HOT_FLOOR -> { return DamageNumberRenderer.Flavor.FIRE; }
                case FREEZE                            -> { return DamageNumberRenderer.Flavor.ICE; }
                case LIGHTNING                         -> { return DamageNumberRenderer.Flavor.LIGHTNING; }
                case MAGIC                             -> { return DamageNumberRenderer.Flavor.ARCANE; }
                case POISON                            -> { return DamageNumberRenderer.Flavor.POISON; }
                case FALL                              -> { return DamageNumberRenderer.Flavor.FALL; }
                case VOID, WITHER, STARVATION, SUFFOCATION -> { return DamageNumberRenderer.Flavor.TRUE; }
                default -> { /* fall through */ }
            }
        }
        return DamageNumberRenderer.Flavor.PHYSICAL;
    }

    private DamageNumberRenderer.Flavor parseFlavor(String raw) {
        if (raw == null) return null;
        try {
            return DamageNumberRenderer.Flavor.valueOf(raw.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private void playCritFlash(LivingEntity target) {
        Location loc = target.getLocation().add(0, target.getHeight() * 0.6, 0);
        var world = target.getWorld();
        // Particle ring — CRIT particles fanned around the target in a circle.
        final int points = 16;
        final double radius = 0.9;
        for (int i = 0; i < points; i++) {
            double theta = (Math.PI * 2 * i) / points;
            double ox = Math.cos(theta) * radius;
            double oz = Math.sin(theta) * radius;
            world.spawnParticle(Particle.CRIT, loc.clone().add(ox, 0, oz), 2, 0.02, 0.05, 0.02, 0.05);
        }
        world.playSound(loc, Sound.ENTITY_PLAYER_ATTACK_CRIT, 0.85f, 1.2f);

        // ── Crit impact kick ──────────────────────────────────────────────────
        // Two reinforcing cues: (1) ground-hugging shockwave of EXPLOSION_EMITTER
        // puffs that read as a physical impact, (2) a tiny upward lift on the
        // victim so the hit lands with weight. Both are YAML-gated and default
        // on — servers that want plain vanilla feel can flip them off.
        boolean shockwave = config != null ? config.critImpactShockwave()
                                           : VisualsConfig.DEFAULT_CRIT_IMPACT_SHOCKWAVE;
        if (shockwave) {
            Location ground = target.getLocation().add(0, 0.1, 0);
            world.spawnParticle(Particle.EXPLOSION_EMITTER, ground, 1, 0.0, 0.0, 0.0, 0.0);
            world.spawnParticle(Particle.SWEEP_ATTACK, loc, 1, 0.0, 0.0, 0.0, 0.0);
            world.playSound(loc, Sound.ENTITY_GENERIC_EXPLODE, 0.35f, 1.9f);
        }

        boolean lift = config != null ? config.critImpactLift()
                                      : VisualsConfig.DEFAULT_CRIT_IMPACT_LIFT;
        if (lift) {
            double liftY = config != null ? config.critImpactLiftY()
                                          : VisualsConfig.DEFAULT_CRIT_IMPACT_LIFT_Y;
            Vector v = target.getVelocity();
            target.setVelocity(new Vector(v.getX(), Math.max(v.getY(), liftY), v.getZ()));
        }
    }

    private enum DeathCategory { UNDEAD, NETHER, SPIDER, DEFAULT }

    private DeathCategory deathCategory(EntityType type) {
        return switch (type) {
            case ZOMBIE, SKELETON, WITHER_SKELETON, HUSK, STRAY, DROWNED -> DeathCategory.UNDEAD;
            case BLAZE, MAGMA_CUBE, GHAST -> DeathCategory.NETHER;
            case SPIDER, CAVE_SPIDER -> DeathCategory.SPIDER;
            default -> DeathCategory.DEFAULT;
        };
    }

    /** Drop cached crit state on logout to avoid memory growth. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(org.bukkit.event.player.PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        fallCritTicks.remove(id);
        pendingWeaponFlavor.remove(id);
        lastCause.remove(id);
    }
}
