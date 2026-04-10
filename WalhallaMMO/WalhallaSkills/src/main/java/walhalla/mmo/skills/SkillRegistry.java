package walhalla.mmo.skills;

import walhalla.mmo.core.api.SkillContext;
import walhalla.mmo.skills.model.SkillDefinition;
import walhalla.mmo.skills.model.SkillSlot;

import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Fireball;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/**
 * Registry of ALL active skill definitions.
 * Skills are organized as: weaponKey → slot → (subrama or null) → SkillDefinition
 *
 * Lookup order: subrama-specific first, then base (null subrama).
 *
 * Damage scaling: base + step * (level - 1)  where step ≈ base * 0.1
 * Level is fetched via engine.getSkillLevel(player, skillId) — AuraSkills pattern.
 */
public class SkillRegistry {

    /** weaponKey → List of all registered skills for that path */
    private Map<String, List<SkillDefinition>> skills = new LinkedHashMap<>();

    /**
     * External skills registered at runtime via {@link walhalla.mmo.core.api.SkillRegistrationApi}.
     * Not frozen — accepts entries after the built-in registry is sealed.
     */
    private final Map<String, List<SkillDefinition>> externalSkills = new ConcurrentHashMap<>();

    public SkillRegistry() {
        registerAll();
        freeze();
    }

    // ── Registration ──────────────────────────────────────────────────────────

    private void register(String weaponKey, SkillDefinition def) {
        skills.computeIfAbsent(weaponKey, k -> new ArrayList<>()).add(def);
    }

    /**
     * Register an external skill from a third-party plugin.
     * The executor receives this registry's {@link SkillEngine} cast as a
     * {@link SkillContext}, so all SkillEngine utilities are available.
     *
     * @param weaponKey    path key (SWORD / AXE / HAMMER / BOW / STAFF)
     * @param slotIndex    slot index 0-3
     * @param id           unique skill id
     * @param displayName  display name
     * @param description  short description
     * @param cooldownTicks cooldown in ticks
     * @param subrama      subrama id or {@code null} for all
     * @param executor     execution logic via SkillContext
     */
    public void registerExternal(String weaponKey, int slotIndex, String id,
                                 String displayName, String description,
                                 int cooldownTicks, String subrama,
                                 BiConsumer<org.bukkit.entity.Player, SkillContext> executor) {
        if (weaponKey == null || id == null || executor == null) return;
        SkillSlot slot = SkillSlot.values()[Math.max(0, Math.min(3, slotIndex))];
        SkillDefinition def = new SkillDefinition(
            id,
            displayName != null ? displayName : id,
            description != null ? description : "",
            slot, cooldownTicks, subrama,
            (player, engine) -> executor.accept(player, engine)
        );
        externalSkills.computeIfAbsent(
            weaponKey.toUpperCase(java.util.Locale.ROOT),
            k -> Collections.synchronizedList(new ArrayList<>())
        ).add(def);
    }

    private void registerAll() {
        registerSword();
        registerAxe();
        registerHammer();
        registerBow();
        registerStaff();
    }

    private void freeze() {
        Map<String, List<SkillDefinition>> frozen = new LinkedHashMap<>();
        for (Map.Entry<String, List<SkillDefinition>> entry : skills.entrySet()) {
            frozen.put(entry.getKey(), List.copyOf(entry.getValue()));
        }
        skills = Collections.unmodifiableMap(frozen);
    }

    // ── SWORD (GUERRERO) ──────────────────────────────────────────────────────

    private void registerSword() {
        // SLOT_1 — Estocada (Q): dash forward + pierce enemy in path
        register("SWORD", new SkillDefinition("sword_estocada", "Estocada",
            "Dash forward, dealing piercing damage to the first enemy hit.",
            SkillSlot.SLOT_1, 80, null,
            (p, eng) -> {
                int lvl = eng.getSkillLevel(p, "sword_estocada");
                double dmg = 7.0 + 0.7 * (lvl - 1);
                eng.dash(p, 1.0);
                eng.getPlugin().getServer().getScheduler().runTaskLater(eng.getPlugin(), () -> {
                    eng.getTargetEntity(p, 5).ifPresent(t -> {
                        eng.dealDamage(p, t, dmg);
                        eng.applyStatus(t, "WEAKNESS", 1);
                        p.getWorld().spawnParticle(Particle.SWEEP_ATTACK, t.getLocation().add(0,1,0), 8);
                    });
                }, 4L);
            }));

        // SLOT_2 — Parada (F): absorption parry buffer
        register("SWORD", new SkillDefinition("sword_parada", "Parada",
            "Brace for 2 seconds. The next melee hit is absorbed.",
            SkillSlot.SLOT_2, 160, null,
            (p, eng) -> {
                p.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 40, 1, false, true));
                p.getWorld().playSound(p.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1f, 1f);
                p.getWorld().spawnParticle(Particle.ENCHANT, p.getLocation().add(0,1,0), 20, 0.3, 0.6, 0.3, 0.3f);
                p.sendActionBar(Component.text("§7Parando... §aPróximo golpe absorbido"));
            }));

        // SLOT_3 — Sangría (Sneak+click): apply Bleed stacks
        register("SWORD", new SkillDefinition("sword_sangria", "Sangría",
            "Open a deep wound on the target — applies 3 Bleed stacks.",
            SkillSlot.SLOT_3, 240, null,
            (p, eng) -> eng.getTargetEntity(p, 4).ifPresent(t -> {
                eng.applyStatus(t, "BLEED", 3);
                p.getWorld().spawnParticle(Particle.BLOCK, t.getLocation().add(0,1,0),
                    16, 0.3, 0.5, 0.3, Material.REDSTONE_BLOCK.createBlockData());
                p.getWorld().playSound(p.getLocation(), Sound.ENTITY_PLAYER_HURT, 1f, 0.8f);
                p.sendActionBar(Component.text("§c☠ Sangría §7— Hemorragia aplicada"));
            })));

        // SLOT_4 DUELO — Ejecución: x3 if target <30% HP
        register("SWORD", new SkillDefinition("sword_ejecucion", "Ejecución",
            "Deal triple damage to targets below 30% health.",
            SkillSlot.SLOT_4, 1200, "DUELO",
            (p, eng) -> {
                int lvl = eng.getSkillLevel(p, "sword_ejecucion");
                double baseDmg = 6.0 + 0.6 * (lvl - 1);
                double execDmg = 20.0 + 2.0 * (lvl - 1);
                eng.getTargetEntity(p, 4).ifPresent(t -> {
                    double pct = t.getHealth() / t.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH).getValue();
                    double dmg = pct < 0.30 ? execDmg : baseDmg;
                    eng.dealDamage(p, t, dmg);
                    if (pct < 0.30) {
                        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_PLAYER_ATTACK_CRIT, 1f, 0.8f);
                        p.getWorld().spawnParticle(Particle.CRIT, t.getLocation().add(0,1,0), 20, 0.3, 0.4, 0.3, 0.15f);
                        p.sendActionBar(Component.text("§6§l⚔ EJECUCIÓN §c— ¡Ejecutado!"));
                    } else {
                        p.sendActionBar(Component.text("§cEjecución §7— objetivo necesita §c<30% §7HP"));
                    }
                });
            }));

        // SLOT_4 BERSERKER — Furia: Speed + Strength burst
        register("SWORD", new SkillDefinition("sword_furia", "Furia",
            "Enter a berserker rage: Speed II + Strength I for 10 seconds.",
            SkillSlot.SLOT_4, 1200, "BERSERKER",
            (p, eng) -> {
                p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 200, 1, false, true));
                p.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 200, 0, false, true));
                p.getWorld().spawnParticle(Particle.FLAME, p.getLocation().add(0,1,0), 20, 0.3,0.5,0.3, 0.05);
                p.getWorld().playSound(p.getLocation(), Sound.ENTITY_RAVAGER_ROAR, 0.8f, 1.2f);
                p.sendActionBar(Component.text("§c§l⚡ FURIA §7— Velocidad II + Fuerza 10s"));
            }));
    }

    // ── AXE (GUERRERO) ────────────────────────────────────────────────────────

    private void registerAxe() {
        register("AXE", new SkillDefinition("axe_tala", "Tala",
            "Unleash a sweeping blow — knock back all nearby enemies.",
            SkillSlot.SLOT_1, 100, null,
            (p, eng) -> {
                int lvl = eng.getSkillLevel(p, "axe_tala");
                double dmg = 4.0 + 0.4 * (lvl - 1);
                eng.getEntitiesInRadius(p, 4).forEach(t -> {
                    eng.dealDamage(p, t, dmg);
                    Vector kb = t.getLocation().subtract(p.getLocation()).toVector().normalize().multiply(1.5);
                    kb.setY(0.4);
                    t.setVelocity(kb);
                });
                p.getWorld().playSound(p.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1f, 0.9f);
            }));

        register("AXE", new SkillDefinition("axe_remolino", "Remolino",
            "Spin and deal damage to all in 3 blocks.",
            SkillSlot.SLOT_2, 200, null,
            (p, eng) -> {
                int lvl = eng.getSkillLevel(p, "axe_remolino");
                double dmg = 6.0 + 0.6 * (lvl - 1);
                eng.getEntitiesInRadius(p, 3).forEach(t -> eng.dealDamage(p, t, dmg));
                p.getWorld().spawnParticle(Particle.SWEEP_ATTACK, p.getLocation().add(0,1,0), 12);
                p.getWorld().playSound(p.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1f, 1.3f);
            }));

        register("AXE", new SkillDefinition("axe_rompe_escudo", "Rompe Escudo",
            "Shatter the target's defenses — applies Weakness.",
            SkillSlot.SLOT_3, 300, null,
            (p, eng) -> {
                int lvl = eng.getSkillLevel(p, "axe_rompe_escudo");
                double dmg = 5.0 + 0.5 * (lvl - 1);
                eng.getTargetEntity(p, 4).ifPresent(t -> {
                    eng.applyStatus(t, "WEAKNESS", 3);
                    eng.dealDamage(p, t, dmg);
                    p.getWorld().playSound(p.getLocation(), Sound.ITEM_SHIELD_BREAK, 1f, 1f);
                    p.sendActionBar(Component.text("§e⚔ Rompe Escudo §7— Defensa destrozada"));
                });
            }));

        register("AXE", new SkillDefinition("axe_devastacion", "Devastación",
            "Massive AoE slam — STAGGER all enemies in 6 blocks.",
            SkillSlot.SLOT_4, 1400, "DEVASTADOR",
            (p, eng) -> {
                int lvl = eng.getSkillLevel(p, "axe_devastacion");
                double dmg = 10.0 + 1.0 * (lvl - 1);
                eng.getEntitiesInRadius(p, 6).forEach(t -> {
                    eng.dealDamage(p, t, dmg);
                    eng.applyStatus(t, "STAGGER", 2);
                });
                p.getWorld().playSound(p.getLocation(), Sound.ENTITY_GENERIC_EXPLODE, 0.5f, 0.7f);
            }));

        register("AXE", new SkillDefinition("axe_ira", "Ira del Iracundo",
            "Rage: each kill in 10s resets Tala's cooldown.",
            SkillSlot.SLOT_4, 1400, "IRACUNDO",
            (p, eng) -> {
                p.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 200, 1, false, true));
                p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 100, 0, false, true));
                p.getWorld().spawnParticle(Particle.FLAME, p.getLocation().add(0,1,0), 20, 0.3, 0.5, 0.3, 0.05f);
                p.getWorld().playSound(p.getLocation(), Sound.ENTITY_RAVAGER_ROAR, 0.8f, 1.0f);
                p.sendActionBar(Component.text("§c§l⚡ IRA §7— Fuerza II + Resistencia 10s"));
            }));
    }

    // ── HAMMER (GUERRERO/TANQUE) ───────────────────────────────────────────────

    private void registerHammer() {
        register("HAMMER", new SkillDefinition("hammer_aplastamiento", "Aplastamiento",
            "Crush the target with a heavy blow — STAGGER.",
            SkillSlot.SLOT_1, 80, null,
            (p, eng) -> {
                int lvl = eng.getSkillLevel(p, "hammer_aplastamiento");
                double dmg = 8.0 + 0.8 * (lvl - 1);
                eng.getTargetEntity(p, 4).ifPresent(t -> {
                    eng.dealDamage(p, t, dmg);
                    eng.applyStatus(t, "STAGGER", 2);
                    p.getWorld().spawnParticle(Particle.EXPLOSION, t.getLocation(), 3);
                    p.getWorld().playSound(t.getLocation(), Sound.ENTITY_IRON_GOLEM_HURT, 1f, 0.7f);
                });
            }));

        register("HAMMER", new SkillDefinition("hammer_temblor", "Temblor",
            "Ground slam — STAGGER all enemies in 5 blocks.",
            SkillSlot.SLOT_2, 200, null,
            (p, eng) -> {
                int lvl = eng.getSkillLevel(p, "hammer_temblor");
                double dmg = 5.0 + 0.5 * (lvl - 1);
                eng.getEntitiesInRadius(p, 5).forEach(t -> {
                    eng.dealDamage(p, t, dmg);
                    eng.applyStatus(t, "STAGGER", 1);
                    t.setVelocity(new Vector(0, 0.8, 0));
                });
                p.getWorld().playSound(p.getLocation(), Sound.ENTITY_IRON_GOLEM_ATTACK, 1f, 0.6f);
                p.getWorld().spawnParticle(Particle.EXPLOSION, p.getLocation(), 6, 2, 0, 2, 0);
            }));

        register("HAMMER", new SkillDefinition("hammer_aturdir", "Aturdir",
            "Chain stagger — STAGGER + CHAIN on target.",
            SkillSlot.SLOT_3, 320, null,
            (p, eng) -> {
                int lvl = eng.getSkillLevel(p, "hammer_aturdir");
                double dmg = 6.0 + 0.6 * (lvl - 1);
                eng.getTargetEntity(p, 5).ifPresent(t -> {
                    eng.applyStatus(t, "STAGGER", 3);
                    eng.applyStatus(t, "CHAIN", 1);
                    eng.dealDamage(p, t, dmg);
                });
            }));

        register("HAMMER", new SkillDefinition("hammer_fortaleza", "Fortaleza",
            "Become a fortress — Resistance III for 12 seconds.",
            SkillSlot.SLOT_4, 1400, "GUARDIAN",
            (p, eng) -> {
                p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 240, 2, false, true));
                p.getWorld().playSound(p.getLocation(), Sound.ITEM_ARMOR_EQUIP_IRON, 1f, 0.8f);
                p.getWorld().spawnParticle(Particle.ENCHANT, p.getLocation().add(0,1,0), 25, 0.4, 0.7, 0.4, 0.3f);
                p.sendActionBar(Component.text("§a🛡 Fortaleza §7— Resistencia III 12s"));
            }));

        register("HAMMER", new SkillDefinition("hammer_derribar", "Derribar",
            "Bring down the heavens — STAGGER AoE 8 blocks.",
            SkillSlot.SLOT_4, 1400, "ROMPEMUROS",
            (p, eng) -> {
                int lvl = eng.getSkillLevel(p, "hammer_derribar");
                double dmg = 12.0 + 1.2 * (lvl - 1);
                eng.getEntitiesInRadius(p, 8).forEach(t -> {
                    eng.dealDamage(p, t, dmg);
                    eng.applyStatus(t, "STAGGER", 4);
                    t.setVelocity(new Vector(0, 1.2, 0));
                });
                p.getWorld().playSound(p.getLocation(), Sound.ENTITY_GENERIC_EXPLODE, 1f, 0.5f);
            }));
    }

    // ── BOW (CAZADOR) ─────────────────────────────────────────────────────────

    private void registerBow() {
        register("BOW", new SkillDefinition("bow_flecha_rapida", "Flecha Rápida",
            "Instantly fire a charged arrow dealing bonus damage.",
            SkillSlot.SLOT_1, 60, null,
            (p, eng) -> {
                int lvl = eng.getSkillLevel(p, "bow_flecha_rapida");
                double dmg = 8.0 + 0.8 * (lvl - 1);
                eng.launchSkillArrow(
                    p,
                    p.getLocation().getDirection(),
                    3.5f,
                    2f,
                    dmg,
                    0,
                    "bow_flecha_rapida"
                );
                p.getWorld().playSound(p.getLocation(), Sound.ENTITY_ARROW_SHOOT, 1f, 1.4f);
            }));

        register("BOW", new SkillDefinition("bow_trampa", "Trampa",
            "Place a frost trap at your feet — slows enemies who step in it.",
            SkillSlot.SLOT_2, 300, null,
            (p, eng) -> {
                Location loc = p.getLocation();
                p.getWorld().spawnParticle(Particle.SNOWFLAKE, loc, 20, 1, 0, 1);
                p.getWorld().playSound(loc, Sound.BLOCK_POWDER_SNOW_PLACE, 1f, 1f);
                eng.getPlugin().getServer().getScheduler().runTaskLater(eng.getPlugin(), () ->
                    eng.getEntitiesInRadius(p, 3).forEach(t -> {
                        t.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 2));
                        eng.applyStatus(t, "FROZEN", 1);
                    }), 10L);
            }));

        register("BOW", new SkillDefinition("bow_lluvia", "Lluvia de Flechas",
            "Fire 5 arrows in a spread — volley attack.",
            SkillSlot.SLOT_3, 400, null,
            (p, eng) -> {
                int lvl = eng.getSkillLevel(p, "bow_lluvia");
                double dmg = 4.0 + 0.4 * (lvl - 1);
                for (int i = -2; i <= 2; i++) {
                    final int fi = i;
                    final double finalDmg = dmg;
                    eng.getPlugin().getServer().getScheduler().runTaskLater(eng.getPlugin(), () -> {
                        Vector dir = p.getLocation().getDirection().clone();
                        dir.add(new Vector(fi * 0.1, 0.15, 0)).normalize();
                        eng.launchSkillArrow(
                            p,
                            dir,
                            2.5f,
                            5f,
                            finalDmg,
                            0,
                            "bow_lluvia"
                        );
                    }, (long)(fi + 2) * 2);
                }
                p.getWorld().playSound(p.getLocation(), Sound.ENTITY_ARROW_SHOOT, 1f, 0.9f);
            }));

        register("BOW", new SkillDefinition("bow_disparo_critico", "Disparo Crítico",
            "A perfectly aimed shot — 3x damage, always pierces.",
            SkillSlot.SLOT_4, 1200, "FRANCOTIRADOR",
            (p, eng) -> {
                int lvl = eng.getSkillLevel(p, "bow_disparo_critico");
                double dmg = 20.0 + 2.0 * (lvl - 1);
                eng.launchSkillArrow(
                    p,
                    p.getLocation().getDirection(),
                    5f,
                    0f,
                    dmg,
                    3,
                    "bow_disparo_critico"
                );
                p.getWorld().playSound(p.getLocation(), Sound.ENTITY_ARROW_SHOOT, 1f, 1.8f);
                p.sendActionBar(Component.text("§e⚡ Disparo Crítico §7— ¡Impacto perfecto!"));
            }));

        register("BOW", new SkillDefinition("bow_emboscada", "Emboscada",
            "Freeze yourself briefly — next arrow deals massive damage.",
            SkillSlot.SLOT_4, 1200, "TRAMPA",
            (p, eng) -> {
                p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 40, 4));
                p.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 60, 3));
                p.getWorld().spawnParticle(Particle.CRIT, p.getLocation().add(0,1,0), 15);
                p.sendActionBar(Component.text("§e🎯 Emboscada §7— ¡Siguiente disparo letal!"));
            }));
    }

    // ── STAFF (MAGO) ──────────────────────────────────────────────────────────

    private void registerStaff() {
        // ── Base fallback skills (no subrama) — work before subrama is chosen ──
        register("STAFF", new SkillDefinition("staff_arcane_bolt", "Arcane Bolt",
            "Launch a bolt of raw magic.",
            SkillSlot.SLOT_1, 40, null,
            (p, eng) -> {
                int lvl = eng.getSkillLevel(p, "staff_arcane_bolt");
                double dmg = 5.0 + 0.5 * (lvl - 1);
                var snowball = p.getWorld().spawnEntity(
                    p.getEyeLocation(), org.bukkit.entity.EntityType.SNOWBALL);
                if (snowball instanceof org.bukkit.entity.Snowball sb) {
                    sb.setShooter(p);
                    sb.setVelocity(p.getLocation().getDirection().multiply(3.5));
                }
                eng.getPlugin().getServer().getScheduler().runTaskLater(eng.getPlugin(), () ->
                    eng.getTargetEntity(p, 8).ifPresent(t -> eng.dealDamage(p, t, dmg)), 5L);
                p.getWorld().playSound(p.getLocation(), Sound.ENTITY_SNOWBALL_THROW, 1f, 1.5f);
            }));

        register("STAFF", new SkillDefinition("staff_mana_shield", "Mana Shield",
            "Protect yourself with a brief magic barrier.",
            SkillSlot.SLOT_2, 200, null,
            (p, eng) -> {
                p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 60, 1, false, true));
                p.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 60, 0, false, true));
                p.getWorld().spawnParticle(Particle.ENCHANT, p.getLocation().add(0, 1, 0), 40, 0.5, 1, 0.5);
                p.getWorld().playSound(p.getLocation(), Sound.BLOCK_ENCHANTMENT_TABLE_USE, 0.8f, 1.5f);
                p.sendActionBar(Component.text("§b✦ Escudo de Maná §7— Activo 3s"));
            }));

        register("STAFF", new SkillDefinition("staff_arcane_burst", "Arcane Burst",
            "Unleash a burst of arcane energy around you.",
            SkillSlot.SLOT_3, 400, null,
            (p, eng) -> {
                int lvl = eng.getSkillLevel(p, "staff_arcane_burst");
                double dmg = 6.0 + 0.6 * (lvl - 1);
                eng.getEntitiesInRadius(p, 5).forEach(t -> {
                    eng.dealDamage(p, t, dmg);
                    t.setVelocity(t.getLocation().subtract(p.getLocation()).toVector().normalize().multiply(1.2));
                });
                p.getWorld().spawnParticle(Particle.ENCHANT, p.getLocation().add(0, 1, 0), 60, 2, 1, 2, 0.2);
                p.getWorld().playSound(p.getLocation(), Sound.ENTITY_ILLUSIONER_CAST_SPELL, 1f, 1.2f);
            }));

        // ── FUEGO subrama ──────────────────────────────────────────────────────
        register("STAFF", new SkillDefinition("staff_bola_fuego", "Bola de Fuego",
            "Hurl a fireball that ignites on impact.",
            SkillSlot.SLOT_1, 60, "FUEGO",
            (p, eng) -> {
                Fireball fb = p.getWorld().spawn(p.getEyeLocation().add(p.getLocation().getDirection()),
                    Fireball.class);
                fb.setShooter(p);
                fb.setDirection(p.getLocation().getDirection().multiply(2));
                fb.setIsIncendiary(true);
                fb.setYield(1.5f);
                p.getWorld().playSound(p.getLocation(), Sound.ENTITY_GHAST_SHOOT, 0.6f, 1.5f);
            }));

        register("STAFF", new SkillDefinition("staff_muro_fuego", "Muro de Fuego",
            "Set the ground ablaze around you.",
            SkillSlot.SLOT_2, 400, "FUEGO",
            (p, eng) -> {
                Location base = p.getLocation();
                eng.getEntitiesInRadius(p, 4).forEach(t -> {
                    t.setFireTicks(80);
                    eng.applyStatus(t, "BURNING", 2);
                });
                for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
                    Location l = base.clone().add(dx, 0.1, dz);
                    p.getWorld().spawnParticle(Particle.FLAME, l, 2, 0.1, 0.1, 0.1, 0.01);
                    p.getWorld().spawnParticle(Particle.SMOKE, l, 1, 0.1, 0.05, 0.1, 0.005);
                }
                p.getWorld().playSound(base, Sound.BLOCK_FIRE_AMBIENT, 0.9f, 1.0f);
            }));

        register("STAFF", new SkillDefinition("staff_inferno", "Infierno",
            "Erupt in flames — burning AoE 6 blocks.",
            SkillSlot.SLOT_3, 600, "FUEGO",
            (p, eng) -> {
                int lvl = eng.getSkillLevel(p, "staff_inferno");
                double dmg = 5.0 + 0.5 * (lvl - 1);
                eng.getEntitiesInRadius(p, 6).forEach(t -> {
                    t.setFireTicks(100);
                    eng.applyStatus(t, "BURNING", 2);
                    eng.dealDamage(p, t, dmg);
                });
                p.getWorld().spawnParticle(Particle.FLAME, p.getLocation().add(0,1,0), 40, 3,1,3, 0.05);
                p.getWorld().playSound(p.getLocation(), Sound.ENTITY_GHAST_SHOOT, 0.8f, 0.7f);
            }));

        // ── HIELO subrama ──────────────────────────────────────────────────────
        register("STAFF", new SkillDefinition("staff_lanza_hielo", "Lanza de Hielo",
            "Launch a shard of ice that slows and freezes.",
            SkillSlot.SLOT_1, 60, "HIELO",
            (p, eng) -> {
                var snowball = p.getWorld().spawnEntity(
                    p.getEyeLocation(), org.bukkit.entity.EntityType.SNOWBALL);
                if (snowball instanceof org.bukkit.entity.Snowball sb) {
                    sb.setShooter(p);
                    sb.setVelocity(p.getLocation().getDirection().multiply(3));
                }
                eng.getPlugin().getServer().getScheduler().runTaskLater(eng.getPlugin(), () ->
                    eng.getEntitiesInRadius(p, 5).forEach(t -> {
                        t.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 2));
                        eng.applyStatus(t, "FROZEN", 1);
                    }), 10L);
            }));

        register("STAFF", new SkillDefinition("staff_ventisca", "Ventisca",
            "Blast enemies in front with a cone of frost.",
            SkillSlot.SLOT_2, 300, "HIELO",
            (p, eng) -> {
                int lvl = eng.getSkillLevel(p, "staff_ventisca");
                double dmg = 4.0 + 0.4 * (lvl - 1);
                eng.getEntitiesInRadius(p, 5).forEach(t -> {
                    t.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 80, 3));
                    eng.applyStatus(t, "FROZEN", 2);
                    eng.dealDamage(p, t, dmg);
                });
                p.getWorld().spawnParticle(Particle.SNOWFLAKE, p.getLocation().add(0,1,0), 30, 2,1,2);
            }));

        register("STAFF", new SkillDefinition("staff_tormenta_hielo", "Tormenta de Hielo",
            "Summon a blizzard — freeze AoE 8 blocks.",
            SkillSlot.SLOT_3, 600, "HIELO",
            (p, eng) -> {
                int lvl = eng.getSkillLevel(p, "staff_tormenta_hielo");
                double dmg = 6.0 + 0.6 * (lvl - 1);
                eng.getEntitiesInRadius(p, 8).forEach(t -> {
                    t.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 120, 4));
                    eng.applyStatus(t, "FROZEN", 3);
                    eng.dealDamage(p, t, dmg);
                });
                p.getWorld().spawnParticle(Particle.SNOWFLAKE, p.getLocation().add(0,1,0), 60, 4,2,4);
                p.getWorld().playSound(p.getLocation(), Sound.WEATHER_RAIN, 0.6f, 1.8f);
            }));

        // ── RAYO subrama ───────────────────────────────────────────────────────
        register("STAFF", new SkillDefinition("staff_descarga", "Descarga",
            "Strike the nearest enemy with lightning.",
            SkillSlot.SLOT_1, 60, "RAYO",
            (p, eng) -> {
                int lvl = eng.getSkillLevel(p, "staff_descarga");
                double dmg = 8.0 + 0.8 * (lvl - 1);
                eng.getTargetEntity(p, 10).ifPresent(t -> {
                    p.getWorld().strikeLightningEffect(t.getLocation());
                    eng.dealDamage(p, t, dmg);
                    eng.applyStatus(t, "CHAIN", 1);
                });
            }));

        register("STAFF", new SkillDefinition("staff_sobrecarga", "Sobrecarga",
            "Overload — chain lightning to 3 enemies.",
            SkillSlot.SLOT_2, 300, "RAYO",
            (p, eng) -> {
                int lvl = eng.getSkillLevel(p, "staff_sobrecarga");
                double dmg = 6.0 + 0.6 * (lvl - 1);
                List<LivingEntity> targets = eng.getEntitiesInRadius(p, 8);
                int count = 0;
                for (LivingEntity t : targets) {
                    if (count >= 3) break;
                    p.getWorld().strikeLightningEffect(t.getLocation());
                    eng.dealDamage(p, t, dmg);
                    eng.applyStatus(t, "CHAIN", 1);
                    count++;
                }
            }));

        register("STAFF", new SkillDefinition("staff_tormenta_electrica", "Tormenta Eléctrica",
            "Call down 5 lightning strikes on random nearby enemies.",
            SkillSlot.SLOT_3, 600, "RAYO",
            (p, eng) -> {
                int lvl = eng.getSkillLevel(p, "staff_tormenta_electrica");
                double dmg = 5.0 + 0.5 * (lvl - 1);
                List<LivingEntity> targets = eng.getEntitiesInRadius(p, 10);
                if (targets.isEmpty()) { p.sendActionBar(Component.text("§cTormenta §7— Sin objetivos en rango")); return; }
                Random rng = new Random();
                for (int i = 0; i < 5; i++) {
                    final int fi = i;
                    final double finalDmg = dmg;
                    LivingEntity t = targets.get(rng.nextInt(targets.size()));
                    eng.getPlugin().getServer().getScheduler().runTaskLater(eng.getPlugin(), () -> {
                        p.getWorld().strikeLightningEffect(t.getLocation());
                        eng.dealDamage(p, t, finalDmg);
                    }, fi * 10L);
                }
            }));

        // SLOT_4 for STAFF subramas — Mana Abilities (cost 50 MP)
        register("STAFF", new SkillDefinition("staff_meteorito", "Meteorito",
            "Call a meteor from the sky — massive explosion + burning.",
            SkillSlot.SLOT_4, 1600, 0, 50, "FUEGO",
            (p, eng) -> eng.getTargetEntity(p, 12).ifPresent(t -> {
                Location loc = t.getLocation();
                p.getWorld().createExplosion(loc, 3.0f, true, false, p);
                eng.getEntitiesInRadius(p, 5).forEach(e -> {
                    e.setFireTicks(200);
                    eng.applyStatus(e, "BURNING", 3);
                });
                p.getWorld().playSound(loc, Sound.ENTITY_GENERIC_EXPLODE, 1f, 0.5f);
                p.getWorld().spawnParticle(Particle.FLAME, loc.clone().add(0,2,0), 30, 1, 1, 1, 0.1f);
                p.sendActionBar(Component.text("§c§l☄ METEORITO §7— ¡Impacto!"));
            })));

        register("STAFF", new SkillDefinition("staff_glaciar", "Glaciar",
            "Encase all nearby enemies in ice — full freeze 8 blocks.",
            SkillSlot.SLOT_4, 1600, 0, 50, "HIELO",
            (p, eng) -> {
                int lvl = eng.getSkillLevel(p, "staff_glaciar");
                double dmg = 4.0 + 0.4 * (lvl - 1);
                eng.getEntitiesInRadius(p, 8).forEach(t -> {
                    t.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 200, 10));
                    t.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, 200, 2));
                    eng.applyStatus(t, "FROZEN", 5);
                    eng.dealDamage(p, t, dmg);
                });
                p.getWorld().spawnParticle(Particle.SNOWFLAKE, p.getLocation().add(0,1,0), 80, 4,2,4);
                p.getWorld().playSound(p.getLocation(), Sound.WEATHER_RAIN, 0.5f, 2.0f);
                p.sendActionBar(Component.text("§b§l❄ GLACIAR §7— ¡Todo congelado!"));
            }));

        register("STAFF", new SkillDefinition("staff_supernova_electrica", "Supernova Eléctrica",
            "Lightning strikes all nearby enemies simultaneously.",
            SkillSlot.SLOT_4, 1600, 0, 50, "RAYO",
            (p, eng) -> {
                int lvl = eng.getSkillLevel(p, "staff_supernova_electrica");
                double dmg = 12.0 + 1.2 * (lvl - 1);
                eng.getEntitiesInRadius(p, 10).forEach(t -> {
                    p.getWorld().strikeLightningEffect(t.getLocation());
                    eng.dealDamage(p, t, dmg);
                    eng.applyStatus(t, "CHAIN", 2);
                });
                p.sendActionBar(Component.text("§e§l⚡ SUPERNOVA §7— ¡Tormenta de rayos!"));
            }));
    }

    // ── Lookup ────────────────────────────────────────────────────────────────

    /**
     * Resolve which skill to use for a given weapon key, slot, and optional subrama.
     * Preference: subrama-specific > base (null subrama).
     */
    public SkillDefinition resolve(String weaponKey, SkillSlot slot, String subrama) {
        // Built-in skills have priority
        SkillDefinition found = resolveFrom(skills.getOrDefault(weaponKey, Collections.emptyList()), slot, subrama);
        if (found != null) return found;
        // Fallback to external skills
        return resolveFrom(externalSkills.getOrDefault(weaponKey, Collections.emptyList()), slot, subrama);
    }

    private static SkillDefinition resolveFrom(List<SkillDefinition> list, SkillSlot slot, String subrama) {
        if (subrama != null) {
            for (SkillDefinition d : list)
                if (d.slot == slot && subrama.equals(d.subrama)) return d;
        }
        for (SkillDefinition d : list)
            if (d.slot == slot && d.subrama == null) return d;
        return null;
    }

    public List<SkillDefinition> getSkillsForWeapon(String weaponKey) {
        List<SkillDefinition> builtin  = skills.getOrDefault(weaponKey, Collections.emptyList());
        List<SkillDefinition> external = externalSkills.getOrDefault(weaponKey, Collections.emptyList());
        if (external.isEmpty()) return Collections.unmodifiableList(builtin);
        List<SkillDefinition> combined = new ArrayList<>(builtin.size() + external.size());
        combined.addAll(builtin);
        combined.addAll(external);
        return Collections.unmodifiableList(combined);
    }
}
