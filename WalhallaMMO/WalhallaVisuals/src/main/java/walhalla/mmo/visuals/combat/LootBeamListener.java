package walhalla.mmo.visuals.combat;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.Item;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.ItemDespawnEvent;
import org.bukkit.event.entity.ItemMergeEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.player.PlayerAttemptPickupItemEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import walhalla.mmo.visuals.config.VisualsConfig;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Loot beam — the classic MMO vertical particle pillar over dropped "rare"
 * items. Any item whose {@link ItemMeta} carries a {@code CustomModelData}
 * value counts as a Walhalla artifact for this purpose (weapons, mods,
 * relics). Plain vanilla drops are ignored.
 *
 * <p>Colour encodes quality bucket from the CMD range:</p>
 * <ul>
 *   <li>CMD 1000..1099  → white (common)</li>
 *   <li>CMD 1100..1199  → blue (magic)</li>
 *   <li>CMD 1200..1299  → purple (rare)</li>
 *   <li>CMD &ge; 1300   → gold (epic / legendary)</li>
 *   <li>anything else with CMD set → cyan (unclassified but custom)</li>
 * </ul>
 *
 * <p>Implementation notes:</p>
 * <ul>
 *   <li>A single tracker task per {@link Item} entity, stored in a
 *       {@code ConcurrentHashMap} keyed by UUID.</li>
 *   <li>We spawn {@link Particle#DUST} points along the vertical column so
 *       the beam reads as a solid column even at distance, not a fountain.</li>
 *   <li>Merges and despawns cancel the tracker — otherwise we'd leak tasks
 *       pointing at dead entities.</li>
 *   <li>All work runs on the main thread (Bukkit scheduler).</li>
 * </ul>
 */
public final class LootBeamListener implements Listener {

    private final JavaPlugin plugin;
    private final VisualsConfig config;

    private final Map<UUID, BukkitTask> beams = new ConcurrentHashMap<>();

    public LootBeamListener(JavaPlugin plugin, VisualsConfig config) {
        this.plugin = plugin;
        this.config = config;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Event plumbing
    // ─────────────────────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onItemSpawn(ItemSpawnEvent event) {
        if (config != null && !config.lootBeamEnabled()) return;
        Item item = event.getEntity();
        if (!isRareDrop(item.getItemStack())) return;
        startBeam(item);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onItemDespawn(ItemDespawnEvent event) {
        stopBeam(event.getEntity().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onItemMerge(ItemMergeEvent event) {
        // The source entity is about to be removed — cancel its tracker.
        stopBeam(event.getEntity().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPickup(PlayerAttemptPickupItemEvent event) {
        stopBeam(event.getItem().getUniqueId());
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Tracker
    // ─────────────────────────────────────────────────────────────────────────

    private void startBeam(Item item) {
        UUID id = item.getUniqueId();
        if (beams.containsKey(id)) return;

        long interval = config != null ? config.lootBeamIntervalTicks()
                                       : VisualsConfig.DEFAULT_LOOT_BEAM_INTERVAL_TICKS;
        Color color = resolveColor(item.getItemStack());

        BukkitTask task = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            if (!item.isValid() || item.isDead()) {
                stopBeam(id);
                return;
            }
            drawBeam(item.getLocation(), color);
        }, 1L, interval);

        beams.put(id, task);
    }

    private void stopBeam(UUID id) {
        BukkitTask task = beams.remove(id);
        if (task != null) {
            try { task.cancel(); } catch (IllegalStateException ignored) {}
        }
    }

    private void drawBeam(Location origin, Color color) {
        if (origin.getWorld() == null) return;
        double height = config != null ? config.lootBeamHeight()
                                       : VisualsConfig.DEFAULT_LOOT_BEAM_HEIGHT;
        int perMeter = config != null ? config.lootBeamParticlesPerMeter()
                                      : VisualsConfig.DEFAULT_LOOT_BEAM_PARTICLES_PER_METER;
        int points = Math.max(1, (int) Math.round(height * perMeter));

        Particle.DustOptions dust = new Particle.DustOptions(color, 1.1f);
        double step = height / points;
        Location p = origin.clone().add(0.0, 0.2, 0.0);
        for (int i = 0; i < points; i++) {
            origin.getWorld().spawnParticle(Particle.DUST, p, 1, 0.05, 0.0, 0.05, 0.0, dust);
            p.add(0.0, step, 0.0);
        }
    }

    public void shutdown() {
        for (BukkitTask task : beams.values()) {
            try { task.cancel(); } catch (IllegalStateException ignored) {}
        }
        beams.clear();
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Classification
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * A drop is "rare" (gets a beam) if its meta advertises a custom model
     * data value. Every Walhalla weapon/mod/relic ships with one, so this is
     * a cheap and reliable filter that doesn't require reading any NBT key.
     */
    private static boolean isRareDrop(ItemStack stack) {
        if (stack == null) return false;
        ItemMeta meta = stack.getItemMeta();
        return meta != null && meta.hasCustomModelData();
    }

    private static Color resolveColor(ItemStack stack) {
        ItemMeta meta = stack == null ? null : stack.getItemMeta();
        if (meta == null || !meta.hasCustomModelData()) {
            return Color.fromRGB(0x55FFFF); // cyan — shouldn't hit this path
        }
        int cmd = meta.getCustomModelData();
        if (cmd >= 1300) return Color.fromRGB(0xFFD54F); // gold
        if (cmd >= 1200) return Color.fromRGB(0xB388FF); // purple
        if (cmd >= 1100) return Color.fromRGB(0x40C4FF); // blue
        if (cmd >= 1000) return Color.fromRGB(0xECEFF1); // white/common
        return Color.fromRGB(0x80DEEA); // cyan — custom but outside known ranges
    }
}
