package walhalla.mmo.visuals.spells;

import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Fireball;
import org.bukkit.entity.LargeFireball;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import walhalla.mmo.visuals.config.VisualsConfig;

/**
 * Plays cast + impact VFX/SFX for the handful of spells registered in
 * {@link SpellVfxRegistry}. Hooks:
 *   - {@link PlayerInteractEvent} → detects scroll/grimoire right-click, reads
 *     the embedded spellId from the item's PDC (no cross-module code call).
 *   - {@link ProjectileLaunchEvent} → tags the projectile with the spellId so
 *     trails + impact can be replayed later.
 *   - {@link ProjectileHitEvent} → plays impactParticle/impactSound.
 *
 * NamespacedKeys for scroll/grimoire come from WalhallaSpells' namespace,
 * which is {@code plugin.getName().toLowerCase()} = "walhallaspells". Safe to
 * construct deprecated-style; this is the standard pattern for reading another
 * plugin's PDC markers without a compile-time dep on it.
 */
@SuppressWarnings("deprecation")
public class SpellVfxListener implements Listener {

    private static final NamespacedKey KEY_SCROLL_SPELL   = new NamespacedKey("walhallaspells", "spell_scroll_id");
    private static final NamespacedKey KEY_GRIMOIRE_SPELL = new NamespacedKey("walhallaspells", "grimoire_spell_id");
    /** Walhalla combat/spells shared namespace for spawned-spell entities. */
    private static final NamespacedKey KEY_SPELL_SPAWN    = new NamespacedKey("walhalla", "spell_spawn");
    private static final NamespacedKey KEY_ICE_LANCE      = new NamespacedKey("walhalla", "spell_ice_lance");
    /** Private marker we attach to projectiles to remember which spell spawned them. */
    private final NamespacedKey keyVfxSpellId;

    private final JavaPlugin plugin;
    private final SpellVfxRegistry registry;
    private final VisualsConfig config;

    public SpellVfxListener(JavaPlugin plugin, SpellVfxRegistry registry, VisualsConfig config) {
        this.plugin = plugin;
        this.registry = registry;
        this.config = config;
        this.keyVfxSpellId = new NamespacedKey(plugin, "vfx_spell_id");
    }

    private boolean vfxDisabled() {
        return config != null && !config.spellVfxEnabled();
    }

    // ── Cast detection ────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = false)
    public void onInteract(PlayerInteractEvent event) {
        if (vfxDisabled()) return;
        if (event.getHand() != EquipmentSlot.HAND) return;
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;

        Player player = event.getPlayer();
        ItemStack held = player.getInventory().getItemInMainHand();
        String spellId = extractSpellId(held);
        if (spellId == null) return;

        SpellVfxProfile profile = registry.get(spellId).orElse(null);
        if (profile == null) return;

        Location castLoc = player.getEyeLocation();
        // A short delayed tick keeps us behind WalhallaSpells' cast logic —
        // if the cast fails (mana short, cooldown) the player's mana text will
        // still show but the VFX will have fired; acceptable and cheap.
        player.getWorld().spawnParticle(profile.castParticle, castLoc, 18, 0.35, 0.35, 0.35, 0.05);
        player.getWorld().playSound(castLoc, profile.castSound, 0.9f, 1.15f);

        // Instant-effect spells (no projectile we can trail) play impact VFX
        // immediately at the first living entity on sight, if any.
        if (profile.impactParticle != null && (spellId.equals("rayo_descarga") || spellId.equals("arcano_proyectil"))) {
            LivingEntity target = findTarget(player, 20.0);
            if (target != null) {
                Location hit = target.getLocation().add(0, target.getHeight() * 0.6, 0);
                target.getWorld().spawnParticle(profile.impactParticle, hit, 20, 0.35, 0.45, 0.35, 0.1);
                if (profile.impactSound != null) {
                    target.getWorld().playSound(hit, profile.impactSound, 0.9f, 1.25f);
                }
            }
        }
    }

    // ── Projectile tagging ────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onProjectileLaunch(ProjectileLaunchEvent event) {
        if (vfxDisabled()) return;
        Projectile proj = event.getEntity();
        if (!(proj.getShooter() instanceof Player shooter)) return;

        // Match launched projectile → held spell item to tag the entity.
        ItemStack held = shooter.getInventory().getItemInMainHand();
        String spellId = extractSpellId(held);
        if (spellId == null) return;
        if (!registry.has(spellId)) return;

        // Only tag projectiles whose type makes sense for this spellId.
        boolean matches = switch (spellId) {
            case "fuego_bola" -> proj instanceof Fireball;
            case "fuego_meteoro" -> proj instanceof LargeFireball;
            case "hielo_lanza" -> proj instanceof Arrow
                && proj.getPersistentDataContainer().has(KEY_ICE_LANCE, PersistentDataType.BYTE);
            default -> false;
        };
        if (!matches) return;

        proj.getPersistentDataContainer().set(keyVfxSpellId, PersistentDataType.STRING, spellId);

        // Attach a trail runnable — cheap, cancels on projectile death.
        SpellVfxProfile profile = registry.get(spellId).orElse(null);
        if (profile == null || profile.trailParticle == null) return;
        final var trail = profile.trailParticle;
        new BukkitRunnable() {
            @Override public void run() {
                if (!proj.isValid() || proj.isDead()) { cancel(); return; }
                Location l = proj.getLocation();
                proj.getWorld().spawnParticle(trail, l, 4, 0.08, 0.08, 0.08, 0.01);
            }
        }.runTaskTimer(plugin, 1L, 2L);
    }

    // Fallback tag for Ice Lance arrows (fired via launchProjectile, also covered above).
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onShoot(EntityShootBowEvent event) {
        if (vfxDisabled()) return;
        if (!(event.getEntity() instanceof Player shooter)) return;
        if (!(event.getProjectile() instanceof Arrow arrow)) return;
        if (!arrow.getPersistentDataContainer().has(KEY_ICE_LANCE, PersistentDataType.BYTE)) return;
        SpellVfxProfile profile = registry.get("hielo_lanza").orElse(null);
        if (profile == null) return;
        arrow.getPersistentDataContainer().set(keyVfxSpellId, PersistentDataType.STRING, "hielo_lanza");
        if (profile.trailParticle == null) return;
        final var trail = profile.trailParticle;
        new BukkitRunnable() {
            @Override public void run() {
                if (!arrow.isValid() || arrow.isDead()) { cancel(); return; }
                arrow.getWorld().spawnParticle(trail, arrow.getLocation(), 3, 0.05, 0.05, 0.05, 0.01);
            }
        }.runTaskTimer(plugin, 1L, 2L);
        // Silence unused shooter reference.
        if (!shooter.isOnline()) return;
    }

    // ── Impact detection ──────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.MONITOR)
    public void onProjectileHit(ProjectileHitEvent event) {
        if (vfxDisabled()) return;
        Projectile proj = event.getEntity();
        PersistentDataContainer pdc = proj.getPersistentDataContainer();
        String spellId = pdc.get(keyVfxSpellId, PersistentDataType.STRING);
        if (spellId == null) {
            // Fall back: a spell_spawn-tagged fireball/largefireball without our own tag.
            if (!pdc.has(KEY_SPELL_SPAWN, PersistentDataType.BYTE)) return;
            if (proj instanceof LargeFireball) spellId = "fuego_meteoro";
            else if (proj instanceof Fireball) spellId = "fuego_bola";
            else if (proj instanceof Arrow && pdc.has(KEY_ICE_LANCE, PersistentDataType.BYTE)) spellId = "hielo_lanza";
            else return;
        }

        SpellVfxProfile profile = registry.get(spellId).orElse(null);
        if (profile == null || profile.impactParticle == null) return;

        Location loc = proj.getLocation();
        proj.getWorld().spawnParticle(profile.impactParticle, loc, 25, 0.4, 0.45, 0.4, 0.12);
        if (profile.impactSound != null) {
            proj.getWorld().playSound(loc, profile.impactSound, 0.9f, 1.2f);
        }
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    /** Reads the spellId from a scroll or grimoire item by looking at the
     *  PDC keys WalhallaSpells writes. Returns null if the item is neither. */
    private String extractSpellId(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return null;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return null;
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        String id = pdc.get(KEY_SCROLL_SPELL, PersistentDataType.STRING);
        if (id == null) id = pdc.get(KEY_GRIMOIRE_SPELL, PersistentDataType.STRING);
        return id;
    }

    private LivingEntity findTarget(Player caster, double maxDist) {
        int range = Math.max(1, (int) Math.ceil(maxDist));
        var raw = caster.getTargetEntity(range);
        return raw instanceof LivingEntity le && le != caster ? le : null;
    }
}
