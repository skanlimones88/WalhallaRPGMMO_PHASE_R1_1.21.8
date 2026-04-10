package walhalla.mmo.zones.managers;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.metadata.FixedMetadataValue;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import walhalla.mmo.zones.api.ZoneType;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

/**
 * Continuously spawns zone-tiered elite encounters around active players.
 *
 * <p>Goal: provide a reliable combat source so key drops, rewards, quests and
 * dungeon progression do not depend on unrelated external spawn systems.
 */
public class ZoneEncounterDirector implements Listener {

    private final JavaPlugin plugin;
    private final ZoneManager zoneManager;
    private final Logger log;
    private final Random random = new Random();

    private final Map<UUID, ActiveEncounter> activeEncounters = new ConcurrentHashMap<>();
    private final Map<ZoneType, ZoneProfile> profiles = new EnumMap<>(ZoneType.class);
    private final Set<String> excludedWorlds = ConcurrentHashMap.newKeySet();

    private BukkitTask tickTask;
    private boolean enabled;
    private int tickIntervalTicks;
    private int maxSpawnsPerTick;
    private int maxActiveGlobal;
    private long encounterLifetimeMs;
    private double leashDistanceBlocks;
    private boolean announceSpawns;
    private boolean showSpawnEffects;

    public ZoneEncounterDirector(JavaPlugin plugin, ZoneManager zoneManager) {
        this.plugin = plugin;
        this.zoneManager = zoneManager;
        this.log = plugin.getLogger();
        reloadFromConfig();
    }

    public void start() {
        stop();
        tickTask = plugin.getServer().getScheduler().runTaskTimer(
            plugin,
            this::tick,
            Math.max(20L, tickIntervalTicks),
            Math.max(20L, tickIntervalTicks)
        );
    }

    public void stop() {
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
        clearEncounters(true);
    }

    public void reloadFromConfig() {
        ConfigurationSection root = plugin.getConfig().getConfigurationSection("encounters");
        if (root == null) {
            enabled = false;
            profiles.clear();
            excludedWorlds.clear();
            return;
        }

        enabled = root.getBoolean("enabled", true);
        tickIntervalTicks = Math.max(20, root.getInt("tick-interval-ticks", 160));
        maxSpawnsPerTick = Math.max(1, root.getInt("max-spawns-per-tick", 2));
        maxActiveGlobal = Math.max(1, root.getInt("max-active-global", 36));
        encounterLifetimeMs = Math.max(30_000L, root.getLong("encounter-lifetime-seconds", 300L) * 1000L);
        leashDistanceBlocks = Math.max(16.0, root.getDouble("leash-distance", 96.0));
        announceSpawns = root.getBoolean("announce-spawns", true);
        showSpawnEffects = root.getBoolean("show-spawn-effects", true);
        excludedWorlds.clear();
        for (String worldName : root.getStringList("excluded-worlds")) {
            String normalized = worldName == null ? "" : worldName.trim().toLowerCase(Locale.ROOT);
            if (!normalized.isBlank()) {
                excludedWorlds.add(normalized);
            }
        }

        profiles.clear();
        loadZoneProfile(root, ZoneType.CONTESTED);
        loadZoneProfile(root, ZoneType.DANGEROUS);
        loadZoneProfile(root, ZoneType.BLACK);
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public int getActiveCount() {
        cleanupInactive(false);
        return activeEncounters.size();
    }

    public int getActiveCount(ZoneType zoneType) {
        cleanupInactive(false);
        int count = 0;
        for (ActiveEncounter encounter : activeEncounters.values()) {
            if (encounter.zoneType() == zoneType) count++;
        }
        return count;
    }

    public Map<ZoneType, Integer> snapshotByZone() {
        cleanupInactive(false);
        Map<ZoneType, Integer> out = new EnumMap<>(ZoneType.class);
        out.put(ZoneType.CONTESTED, 0);
        out.put(ZoneType.DANGEROUS, 0);
        out.put(ZoneType.BLACK, 0);
        for (ActiveEncounter encounter : activeEncounters.values()) {
            out.compute(encounter.zoneType(), (_k, v) -> (v == null ? 0 : v) + 1);
        }
        return out;
    }

    public void clearEncounters(boolean removeEntities) {
        if (removeEntities) {
            for (UUID entityId : activeEncounters.keySet()) {
                Entity entity = Bukkit.getEntity(entityId);
                if (entity != null && entity.isValid() && !entity.isDead()) {
                    entity.remove();
                }
            }
        }
        activeEncounters.clear();
    }

    public int forceSpawn(Player anchor, ZoneType zoneType, int requestedCount) {
        if (anchor == null || !anchor.isOnline()) return 0;
        if (isExcludedWorld(anchor.getWorld())) return 0;
        ZoneProfile profile = profiles.get(zoneType);
        if (profile == null || !profile.enabled()) return 0;

        int count = Math.max(1, Math.min(30, requestedCount));
        int spawned = 0;
        for (int i = 0; i < count; i++) {
            if (activeEncounters.size() >= maxActiveGlobal) break;
            Location loc = findSpawnLocationNear(anchor, zoneType, profile);
            if (loc == null) break;
            if (spawnEncounter(loc, zoneType, profile, anchor.getUniqueId())) {
                spawned++;
            }
        }
        return spawned;
    }

    @EventHandler
    public void onEncounterDeath(EntityDeathEvent event) {
        UUID entityId = event.getEntity().getUniqueId();
        if (!activeEncounters.containsKey(entityId)) return;
        activeEncounters.remove(entityId);
        removeEncounterMetadata(event.getEntity());
    }

    private void tick() {
        cleanupInactive(false);
        if (!enabled) return;
        if (activeEncounters.size() >= maxActiveGlobal) return;

        int spawnedThisTick = 0;
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            if (spawnedThisTick >= maxSpawnsPerTick) break;
            if (!player.isOnline() || player.isDead()) continue;
            if (isExcludedWorld(player.getWorld())) continue;

            ZoneType zoneType = zoneManager.getPlayerZone(player).getType();
            if (zoneType.isProtectedCityZone()) continue;
            ZoneProfile profile = profiles.get(zoneType);
            if (profile == null || !profile.enabled()) continue;

            if (countForPlayer(player.getUniqueId()) >= profile.maxPerPlayer()) continue;
            if (getActiveCount(zoneType) >= profile.maxActiveInZone()) continue;
            if (activeEncounters.size() >= maxActiveGlobal) break;
            if (random.nextDouble() > profile.spawnChancePerTick()) continue;

            Location spawnLoc = findSpawnLocationNear(player, zoneType, profile);
            if (spawnLoc == null) continue;

            if (spawnEncounter(spawnLoc, zoneType, profile, player.getUniqueId())) {
                spawnedThisTick++;
            }
        }
    }

    private void cleanupInactive(boolean removeExpiredOnly) {
        long now = System.currentTimeMillis();
        activeEncounters.entrySet().removeIf(entry -> {
            ActiveEncounter encounter = entry.getValue();
            Entity entity = Bukkit.getEntity(entry.getKey());
            boolean expired = now >= encounter.expiresAtMs();
            boolean invalid = entity == null || !entity.isValid() || entity.isDead();
            boolean outOfBounds = !invalid && isOutOfBounds(encounter, entity);
            if (!expired && !invalid && !outOfBounds) return false;
            if (removeExpiredOnly && !expired && !outOfBounds) return false;

            if (entity != null && entity.isValid() && !entity.isDead()) {
                removeEncounterMetadata(entity);
                entity.remove();
            }
            return true;
        });
    }

    private int countForPlayer(UUID owner) {
        int count = 0;
        for (ActiveEncounter encounter : activeEncounters.values()) {
            if (encounter.owner().equals(owner)) count++;
        }
        return count;
    }

    private Location findSpawnLocationNear(Player anchor, ZoneType zoneType, ZoneProfile profile) {
        World world = anchor.getWorld();
        Location base = anchor.getLocation();
        int attempts = 10;
        int minDist = Math.max(6, profile.minDistance());
        int maxDist = Math.max(minDist + 2, profile.maxDistance());

        for (int i = 0; i < attempts; i++) {
            double angle = random.nextDouble() * Math.PI * 2.0;
            double radius = minDist + random.nextDouble() * (maxDist - minDist);
            int x = (int) Math.floor(base.getX() + Math.cos(angle) * radius);
            int z = (int) Math.floor(base.getZ() + Math.sin(angle) * radius);
            int y = world.getHighestBlockYAt(x, z) + 1;
            Location loc = new Location(world, x + 0.5, y, z + 0.5);

            Chunk chunk = loc.getChunk();
            if (!chunk.isLoaded()) continue;
            if (zoneManager.getZone(loc).getType() != zoneType) continue;
            if (hasNearbyEncounter(loc, 12.0)) continue;
            return loc;
        }
        return null;
    }

    private boolean isExcludedWorld(World world) {
        if (world == null) return true;
        String worldName = world.getName().toLowerCase(Locale.ROOT);
        if (worldName.startsWith("walhalla_dungeons")) {
            return true;
        }
        return excludedWorlds.contains(worldName);
    }

    private boolean hasNearbyEncounter(Location location, double radius) {
        return !location.getWorld().getNearbyEntities(location, radius, radius, radius,
            e -> activeEncounters.containsKey(e.getUniqueId())).isEmpty();
    }

    private boolean spawnEncounter(Location location, ZoneType zoneType, ZoneProfile profile, UUID owner) {
        EntityType mobType = chooseMobType(profile.mobWeights());
        if (mobType == null) return false;

        Entity raw = location.getWorld().spawnEntity(location, mobType);
        if (!(raw instanceof LivingEntity mob)) {
            raw.remove();
            return false;
        }

        int level = profile.minLevel() + random.nextInt(profile.maxLevel() - profile.minLevel() + 1);
        applyEliteStats(mob, profile);
        markEliteIdentity(mob, zoneType, level);

        long expiresAt = System.currentTimeMillis() + encounterLifetimeMs;
        activeEncounters.put(mob.getUniqueId(), new ActiveEncounter(
            mob.getUniqueId(),
            owner,
            zoneType,
            location.clone(),
            expiresAt
        ));

        if (showSpawnEffects) {
            location.getWorld().spawnParticle(Particle.LARGE_SMOKE, location.clone().add(0, 1.1, 0), 14, 0.35, 0.45, 0.35, 0.02);
            location.getWorld().playSound(location, Sound.ENTITY_WITHER_SPAWN, 0.4f, 1.7f);
        }
        if (announceSpawns) {
            for (Player nearby : location.getWorld().getNearbyPlayers(location, 28.0)) {
                nearby.sendActionBar(Component.text("§c⚠ Elite encounter detected nearby"));
            }
        }
        return true;
    }

    private void applyEliteStats(LivingEntity mob, ZoneProfile profile) {
        if (mob.getAttribute(Attribute.MAX_HEALTH) != null) {
            var maxHealth = mob.getAttribute(Attribute.MAX_HEALTH);
            double base = Math.max(4.0, maxHealth.getBaseValue());
            double scaled = Math.max(6.0, base * profile.healthMultiplier());
            maxHealth.setBaseValue(scaled);
            mob.setHealth(scaled);
        }

        if (mob.getAttribute(Attribute.ATTACK_DAMAGE) != null) {
            var attack = mob.getAttribute(Attribute.ATTACK_DAMAGE);
            double base = Math.max(1.0, attack.getBaseValue());
            attack.setBaseValue(Math.max(1.0, base * profile.damageMultiplier()));
        }
    }

    private void markEliteIdentity(LivingEntity mob, ZoneType zoneType, int level) {
        String name = prettifyEntityType(mob.getType());
        Component title = Component.text("[Elite] ", NamedTextColor.RED)
            .append(Component.text(name + " ", NamedTextColor.WHITE))
            .append(Component.text("Lv." + level + " " + zoneType.name(), NamedTextColor.GRAY));
        mob.customName(title);
        mob.setCustomNameVisible(true);
        mob.setRemoveWhenFarAway(true);

        mob.setMetadata("elite_mob", new FixedMetadataValue(plugin, true));
        mob.setMetadata("EliteMobs", new FixedMetadataValue(plugin, true));
        mob.setMetadata("EliteMobLevel", new FixedMetadataValue(plugin, level));

        mob.addScoreboardTag("elite");
        mob.addScoreboardTag("elitemob");
        mob.addScoreboardTag("walhalla_encounter");
        mob.addScoreboardTag("walhalla_" + zoneType.name().toLowerCase(Locale.ROOT));
    }

    private EntityType chooseMobType(Map<EntityType, Integer> weights) {
        if (weights.isEmpty()) return null;
        int total = 0;
        for (int weight : weights.values()) total += Math.max(0, weight);
        if (total <= 0) return null;
        int roll = random.nextInt(total);
        int cursor = 0;
        for (Map.Entry<EntityType, Integer> entry : weights.entrySet()) {
            cursor += Math.max(0, entry.getValue());
            if (roll < cursor) return entry.getKey();
        }
        return null;
    }

    private String prettifyEntityType(EntityType type) {
        String raw = type.name().toLowerCase(Locale.ROOT).replace('_', ' ');
        String[] parts = raw.split(" ");
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (part.isBlank()) continue;
            if (!out.isEmpty()) out.append(' ');
            out.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return out.toString();
    }

    private void loadZoneProfile(ConfigurationSection root, ZoneType zoneType) {
        String path = "zone-types." + zoneType.name().toLowerCase(Locale.ROOT);
        ConfigurationSection sec = root.getConfigurationSection(path);
        if (sec == null) {
            profiles.put(zoneType, ZoneProfile.disabled());
            return;
        }

        boolean enabledProfile = sec.getBoolean("enabled", true);
        double spawnChance = clamp(sec.getDouble("spawn-chance-per-tick", 0.15), 0.0, 1.0);
        int maxPerPlayer = Math.max(1, sec.getInt("max-active-per-player", 2));
        int maxActive = Math.max(1, sec.getInt("max-active-zone", 12));
        int minDistance = Math.max(6, sec.getInt("min-distance", 12));
        int maxDistance = Math.max(minDistance + 2, sec.getInt("max-distance", 28));
        double hpMult = Math.max(1.0, sec.getDouble("health-multiplier", 1.8));
        double damageMult = Math.max(1.0, sec.getDouble("damage-multiplier", 1.25));
        int minLevel = Math.max(1, sec.getInt("level-min", 10));
        int maxLevel = Math.max(minLevel, sec.getInt("level-max", 20));

        Map<EntityType, Integer> mobWeights = new EnumMap<>(EntityType.class);
        ConfigurationSection pool = sec.getConfigurationSection("mob-pool");
        if (pool != null) {
            for (String key : pool.getKeys(false)) {
                try {
                    EntityType type = EntityType.valueOf(key.toUpperCase(Locale.ROOT));
                    if (type.getEntityClass() == null || !LivingEntity.class.isAssignableFrom(type.getEntityClass())) {
                        continue;
                    }
                    int weight = Math.max(0, pool.getInt(key, 0));
                    if (weight > 0) mobWeights.put(type, weight);
                } catch (IllegalArgumentException ignored) {
                    log.warning("[Zones] Unknown encounter mob type in config: " + key);
                }
            }
        }

        if (mobWeights.isEmpty()) {
            mobWeights.put(EntityType.ZOMBIE, 5);
            mobWeights.put(EntityType.SKELETON, 3);
            mobWeights.put(EntityType.SPIDER, 2);
        }

        profiles.put(zoneType, new ZoneProfile(
            enabledProfile,
            spawnChance,
            maxPerPlayer,
            maxActive,
            minDistance,
            maxDistance,
            hpMult,
            damageMult,
            minLevel,
            maxLevel,
            mobWeights
        ));
    }

    private void removeEncounterMetadata(Entity entity) {
        entity.removeMetadata("elite_mob",      plugin);
        entity.removeMetadata("EliteMobs",      plugin);
        entity.removeMetadata("EliteMobLevel",  plugin);
        entity.removeScoreboardTag("elite");
        entity.removeScoreboardTag("elitemob");
        entity.removeScoreboardTag("walhalla_encounter");
        for (ZoneType zt : ZoneType.values()) {
            entity.removeScoreboardTag("walhalla_" + zt.name().toLowerCase(Locale.ROOT));
        }
    }

    private boolean isOutOfBounds(ActiveEncounter encounter, Entity entity) {
        if (encounter == null || entity == null || entity.getWorld() == null) return false;

        ZoneType currentZone = zoneManager.getZone(entity.getLocation()).getType();
        if (currentZone != encounter.zoneType()) {
            return true;
        }

        Location origin = encounter.origin();
        if (origin == null || origin.getWorld() == null) return false;
        if (!origin.getWorld().equals(entity.getWorld())) return true;
        return origin.distanceSquared(entity.getLocation()) > (leashDistanceBlocks * leashDistanceBlocks);
    }

    private double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private record ActiveEncounter(UUID entityId, UUID owner, ZoneType zoneType, Location origin, long expiresAtMs) {}

    private record ZoneProfile(
        boolean enabled,
        double spawnChancePerTick,
        int maxPerPlayer,
        int maxActiveInZone,
        int minDistance,
        int maxDistance,
        double healthMultiplier,
        double damageMultiplier,
        int minLevel,
        int maxLevel,
        Map<EntityType, Integer> mobWeights
    ) {
        static ZoneProfile disabled() {
            return new ZoneProfile(false, 0.0, 1, 1, 8, 16, 1.0, 1.0, 1, 1, Map.of());
        }
    }
}
