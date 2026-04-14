package walhalla.mmo.zones.managers;

import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.Branch;
import walhalla.mmo.core.api.player.PlayerProfile;
import walhalla.mmo.zones.api.Zone;
import walhalla.mmo.zones.api.ZoneType;
import walhalla.mmo.zones.api.events.ZoneChangeEvent;
import walhalla.mmo.zones.integration.WorldGuardZoneResolver;
import walhalla.mmo.zones.util.ProtectedHarvestRules;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

public class ZoneManager {

    private final JavaPlugin plugin;
    private final Logger log;
    private final int dangerousRecommendedLevel;
    private final int blackRecommendedLevel;

    private final List<Zone> zones = new ArrayList<>();
    private Zone overworldDefaultZone;
    private WorldGuardZoneResolver worldGuardResolver;
    private Object dungeonManager;
    private Method dungeonGetSessionOf;
    private Method dungeonSessionGetOriginZone;

    private final Map<UUID, Zone> playerZoneCache = new ConcurrentHashMap<>();

    private BukkitTask detectTask;
    private BukkitTask ambientTask;
    private static final long DETECT_INTERVAL = 40L;
    private static final long AMBIENT_INTERVAL = 60L;

    public ZoneManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.log = plugin.getLogger();
        this.dangerousRecommendedLevel = Math.max(0, plugin.getConfig().getInt("recommended-entry.dangerous-min-level", 15));
        this.blackRecommendedLevel = Math.max(0, plugin.getConfig().getInt("recommended-entry.black-min-level", 30));
    }

    public void loadZones() {
        zones.clear();
        overworldDefaultZone = new Zone("dangerous_default", "Tierras Salvajes", ZoneType.DANGEROUS);
        loadWorldGuardResolver();

        File file = new File(plugin.getDataFolder(), "zones.yml");
        if (!file.exists()) {
            plugin.saveResource("zones.yml", false);
        }
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);

        String defaultZoneId = cfg.getString("defaults.defaultZoneId", "global_safe");
        ConfigurationSection zonesSec = cfg.getConfigurationSection("zones");
        if (zonesSec == null) {
            log.warning("zones.yml has no 'zones' section.");
            return;
        }

        Zone configuredDefault = null;
        for (String id : zonesSec.getKeys(false)) {
            ConfigurationSection sec = zonesSec.getConfigurationSection(id);
            if (sec == null) continue;

            Zone zone = parseZone(id, sec);
            if (zone == null) continue;
            zones.add(zone);
            if (id.equalsIgnoreCase(defaultZoneId)) configuredDefault = zone;
        }

        zones.sort(zonePriorityComparator());

        // Legacy compatibility: only keep SAFE fallback when explicitly configured and not radialized.
        if (configuredDefault != null && configuredDefault.getType() == ZoneType.SAFE && !hasAnyRadialCity()) {
            overworldDefaultZone = configuredDefault;
        }

        log.info("Loaded " + zones.size() + " zones. Overworld fallback: " + overworldDefaultZone.getType());
    }

    private Zone parseZone(String id, ConfigurationSection sec) {
        String name = sec.getString("name", sec.getString("city_name", id));
        String rulesetId = sec.getString("rulesetId", sec.getString("type", "SAFE"));
        ZoneType type;
        try {
            type = ZoneType.valueOf(rulesetId.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            log.warning("Unknown rulesetId/type '" + rulesetId + "' for zone " + id + ", defaulting to SAFE");
            type = ZoneType.SAFE;
        }

        int priority = sec.getInt("priority", defaultPriority(type));
        String cityName = sec.getString("city_name", sec.getString("cityName"));

        if (sec.contains("origin_x") || sec.contains("centerX") || sec.contains("center_x")) {
            String world = sec.getString("world", "world");
            int centerX = sec.getInt("origin_x", sec.getInt("centerX", sec.getInt("center_x", 0)));
            int centerZ = sec.getInt("origin_z", sec.getInt("centerZ", sec.getInt("center_z", 0)));
            int outerRadius = sec.getInt("radius", sec.getInt("outerRadius", sec.getInt("outer_radius", 0)));
            int innerRadius = sec.getInt("innerRadius", sec.getInt("inner_radius", 0));
            return new Zone(id, name, type, world, priority, cityName, centerX, centerZ, innerRadius, outerRadius);
        }

        ConfigurationSection polygon = sec.getConfigurationSection("polygon");
        if (polygon != null) {
            String world = polygon.getString("world", sec.getString("world", "world"));
            int minY = polygon.getInt("minY", sec.getInt("minY", -64));
            int maxY = polygon.getInt("maxY", sec.getInt("maxY", 320));
            List<Zone.PolygonPoint> points = new ArrayList<>();
            List<?> rawPoints = polygon.getList("points");
            if (rawPoints != null) {
                for (Object raw : rawPoints) {
                    if (raw instanceof Map<?, ?> map) {
                        Object xObj = map.get("x");
                        Object zObj = map.get("z");
                        if (xObj instanceof Number xNum && zObj instanceof Number zNum) {
                            points.add(new Zone.PolygonPoint(xNum.intValue(), zNum.intValue()));
                        }
                    }
                }
            }
            if (points.size() >= 3) {
                return new Zone(id, name, type, world, priority, cityName, minY, maxY, points);
            }
            log.warning("Polygon zone " + id + " ignored because it has fewer than 3 valid points.");
            return null;
        }

        ConfigurationSection bounds = sec.getConfigurationSection("bounds");
        if (bounds != null) {
            return new Zone(id, name, type,
                    bounds.getString("world", "world"),
                    priority,
                    cityName,
                    bounds.getInt("minX"), bounds.getInt("minY", -64), bounds.getInt("minZ"),
                    bounds.getInt("maxX"), bounds.getInt("maxY", 320), bounds.getInt("maxZ"));
        }

        ConfigurationSection cuboid = sec.getConfigurationSection("cuboid");
        if (cuboid != null) {
            String world = sec.getString("world", "world");
            return new Zone(id, name, type,
                    world,
                    priority,
                    cityName,
                    cuboid.getInt("x1"), cuboid.getInt("y1", -64), cuboid.getInt("z1"),
                    cuboid.getInt("x2"), cuboid.getInt("y2", 320), cuboid.getInt("z2"));
        }

        return new Zone(id, name, type);
    }

    private boolean hasAnyRadialCity() {
        return zones.stream().anyMatch(Zone::isRadial);
    }

    private Comparator<Zone> zonePriorityComparator() {
        return Comparator
                .comparingInt(this::resolutionTier)
                .thenComparingInt((Zone z) -> -z.getPriority())
                .thenComparingInt((Zone z) -> z.isRadial() ? z.getOuterRadius() : Integer.MAX_VALUE)
                .thenComparing(Zone::getId, String.CASE_INSENSITIVE_ORDER);
    }

    private int resolutionTier(Zone zone) {
        return switch (zone.getType()) {
            case INTRAMUROS -> 0;
            case SAFE -> 1;
            case CONTESTED -> 2;
            case DANGEROUS -> 3;
            case BLACK -> 4;
        };
    }

    private int defaultPriority(ZoneType type) {
        return switch (type) {
            case INTRAMUROS -> 200;
            case SAFE -> 100;
            case CONTESTED -> 90;
            case DANGEROUS -> 80;
            case BLACK -> 70;
        };
    }

    public void startDetector() {
        detectTask = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            for (Player player : plugin.getServer().getOnlinePlayers()) {
                Zone current = resolveZoneForPlayer(player);
                Zone prev = playerZoneCache.put(player.getUniqueId(), current);
                if (prev == null || !prev.getId().equals(current.getId())) {
                    ZoneChangeEvent event = new ZoneChangeEvent(player, prev, current);
                    plugin.getServer().getPluginManager().callEvent(event);
                    if (prev != null) {
                        announceZoneEntry(player, current);
                    }
                }
            }
        }, DETECT_INTERVAL, DETECT_INTERVAL);
    }

    public void stopDetector() {
        if (detectTask != null) { detectTask.cancel(); detectTask = null; }
        if (ambientTask != null) { ambientTask.cancel(); ambientTask = null; }
    }

    public void startAmbient() {
        ambientTask = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            for (Player player : plugin.getServer().getOnlinePlayers()) {
                ZoneType type = getPlayerZone(player).getType();
                spawnAmbientParticles(player, type);
            }
        }, AMBIENT_INTERVAL, AMBIENT_INTERVAL);
    }

    private void spawnAmbientParticles(Player player, ZoneType type) {
        var loc = player.getLocation().add(0, 1, 0);
        var world = player.getWorld();
        switch (type) {
            case CONTESTED -> world.spawnParticle(Particle.FLAME, loc, 3, 1.2, 0.8, 1.2, 0.01f);
            case DANGEROUS -> {
                world.spawnParticle(Particle.LARGE_SMOKE, loc, 5, 1.5, 0.5, 1.5, 0.01f);
                world.spawnParticle(Particle.FLAME, loc, 4, 1.5, 0.3, 1.5, 0.005f);
            }
            case BLACK -> {
                world.spawnParticle(Particle.SOUL, loc, 4, 1.5, 0.8, 1.5, 0.02f);
                world.spawnParticle(Particle.LARGE_SMOKE, loc, 8, 2.0, 0.6, 2.0, 0.01f);
                world.spawnParticle(Particle.DUST, loc, 6, 1.5, 0.5, 1.5,
                        new Particle.DustOptions(org.bukkit.Color.fromRGB(120, 0, 0), 1.2f));
            }
            default -> {
            }
        }
    }

    private void announceZoneEntry(Player player, Zone zone) {
        Location loc = player.getLocation();
        var world = player.getWorld();
        switch (zone.getType()) {
            case INTRAMUROS -> {
                player.sendTitle("§b" + zone.getName(), "§7Intramuros — ciudad protegida", 8, 40, 15);
                world.playSound(loc, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.8f, 1.4f);
                world.spawnParticle(Particle.HAPPY_VILLAGER, loc.clone().add(0, 1, 0), 10, 0.4, 0.5, 0.4);
            }
            case SAFE -> {
                player.sendTitle("§a" + zone.getName(), "§7Zona Segura", 8, 40, 15);
                world.playSound(loc, Sound.BLOCK_NOTE_BLOCK_BELL, 0.7f, 1.5f);
                world.spawnParticle(Particle.HAPPY_VILLAGER, loc.clone().add(0, 1, 0), 12, 0.4, 0.5, 0.4);
            }
            case CONTESTED -> {
                player.sendTitle("§e§l" + zone.getName(), "§7Zona en Disputa — §c¡Cuidado!", 6, 45, 15);
                world.playSound(loc, Sound.ENTITY_WARDEN_NEARBY_CLOSER, 0.6f, 1.8f);
                world.spawnParticle(Particle.FLAME, loc.clone().add(0, 1, 0), 14, 0.4, 0.6, 0.4, 0.02f);
            }
            case DANGEROUS -> {
                player.sendTitle("§c§l" + zone.getName(), "§4Zona Peligrosa — Aquí mueres", 5, 50, 15);
                world.playSound(loc, Sound.ENTITY_WARDEN_NEARBY_CLOSEST, 0.8f, 0.8f);
                world.spawnParticle(Particle.FLAME, loc.clone().add(0, 1, 0), 22, 0.4, 0.7, 0.4, 0.04f);
                world.spawnParticle(Particle.LARGE_SMOKE, loc.clone().add(0, 1, 0), 8, 0.3, 0.5, 0.3);
                maybeWarnRecommendedLevel(player, dangerousRecommendedLevel, "DANGEROUS");
            }
            case BLACK -> {
                player.sendTitle("§4§l☠ " + zone.getName().toUpperCase(Locale.ROOT), "§8Zona Oscura — La ley no existe aquí", 4, 60, 20);
                world.playSound(loc, Sound.ENTITY_WITHER_SPAWN, 0.9f, 0.6f);
                world.spawnParticle(Particle.LARGE_SMOKE, loc.clone().add(0, 1.5, 0), 30, 0.5, 0.8, 0.5, 0.02f);
                world.spawnParticle(Particle.SOUL, loc.clone().add(0, 1, 0), 10, 0.4, 0.6, 0.4, 0.05f);
                maybeWarnRecommendedLevel(player, blackRecommendedLevel, "BLACK");
            }
        }
    }

    private void maybeWarnRecommendedLevel(Player player, int recommendedLevel, String zoneLabel) {
        if (recommendedLevel <= 0) return;
        int powerLevel = getCombatPowerLevel(player);
        if (powerLevel >= recommendedLevel) return;
        player.sendMessage("§e[Zona] §7Recomendado §fNv." + recommendedLevel
            + " §7para §e" + zoneLabel + "§7. Tu nivel de combate actual: §f" + powerLevel + "§7.");
    }

    private int getCombatPowerLevel(Player player) {
        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(player);
        if (profile == null) return 0;
        int max = 0;
        for (Branch branch : Branch.values()) {
            if (!branch.isCombat()) continue;
            if (!profile.hasBranch(branch)) continue;
            max = Math.max(max, WalhallaAPI.get().getXP().getBranchLevel(profile, branch));
        }
        return max;
    }

    public Zone getZone(Location loc) {
        if (loc == null || loc.getWorld() == null) return overworldDefaultZone;

        if (isBlackWorld(loc.getWorld())) {
            return new Zone("black_" + loc.getWorld().getName().toLowerCase(Locale.ROOT),
                    friendlyBlackWorldName(loc.getWorld()), ZoneType.BLACK);
        }

        Zone override = resolveWorldGuardOverride(loc);
        if (override != null) return override;

        List<Zone> matches = new ArrayList<>();
        for (Zone zone : zones) {
            if (zone.contains(loc)) matches.add(zone);
        }
        if (matches.isEmpty()) return overworldDefaultZone;

        matches.sort((a, b) -> compareResolvedMatches(a, b, loc));
        return matches.get(0);
    }

    private Zone resolveWorldGuardOverride(Location loc) {
        if (worldGuardResolver == null) return null;
        Zone override = worldGuardResolver.resolveOverride(loc);
        if (override == null) return null;
        return override.getType() == ZoneType.SAFE && hasAnyRadialCity() ? null : override;
    }

    private int compareResolvedMatches(Zone a, Zone b, Location loc) {
        int tier = Integer.compare(resolutionTier(a), resolutionTier(b));
        if (tier != 0) return tier;

        if (a.isRadial() && b.isRadial()) {
            int inner = Integer.compare(a.getInnerRadius(), b.getInnerRadius());
            if (inner != 0) return inner;
            int center = Double.compare(a.distanceToCenterSquared(loc), b.distanceToCenterSquared(loc));
            if (center != 0) return center;
            int outer = Integer.compare(a.getOuterRadius(), b.getOuterRadius());
            if (outer != 0) return outer;
        } else if (a.hasBounds() && b.hasBounds()) {
            int area = Double.compare(a.footprintMeasure(), b.footprintMeasure());
            if (area != 0) return area;
        } else if (a.hasBounds() != b.hasBounds()) {
            return a.hasBounds() ? -1 : 1;
        }

        int priority = Integer.compare(b.getPriority(), a.getPriority());
        if (priority != 0) return priority;
        return a.getId().compareToIgnoreCase(b.getId());
    }

    private long cuboidVolume(Zone zone) {
        return (long) (zone.getMaxX() - zone.getMinX() + 1)
                * (zone.getMaxY() - zone.getMinY() + 1)
                * (zone.getMaxZ() - zone.getMinZ() + 1);
    }

    private boolean isBlackWorld(World world) {
        if (world == null) return false;
        if (world.getEnvironment() == World.Environment.NETHER || world.getEnvironment() == World.Environment.THE_END) {
            return true;
        }
        List<String> extraBlack = plugin.getConfig().getStringList("world-defaults.extra-black-worlds");
        for (String name : extraBlack) {
            if (world.getName().equalsIgnoreCase(name)) return true;
        }
        return false;
    }

    private String friendlyBlackWorldName(World world) {
        return switch (world.getEnvironment()) {
            case NETHER -> "Inframundo";
            case THE_END -> "El Vacío";
            default -> "Zona Negra";
        };
    }

    public Zone getPlayerZone(Player player) {
        if (player == null) {
            return overworldDefaultZone;
        }
        return playerZoneCache.getOrDefault(player.getUniqueId(), resolveZoneForPlayer(player));
    }

    public void invalidatePlayer(UUID uuid) {
        playerZoneCache.remove(uuid);
    }

    public ZoneType getZoneType(Player player) {
        return getPlayerZone(player).getType();
    }

    private Zone resolveZoneForPlayer(Player player) {
        if (player == null) {
            return overworldDefaultZone;
        }
        Zone dungeonZone = resolveDungeonSessionZone(player);
        if (dungeonZone != null) {
            return dungeonZone;
        }
        return getZone(player.getLocation());
    }

    private Zone resolveDungeonSessionZone(Player player) {
        if (player == null || player.getWorld() == null) {
            return null;
        }
        String worldName = player.getWorld().getName().toLowerCase(Locale.ROOT);
        if (!worldName.startsWith("walhalla_dungeons")) {
            return null;
        }
        if (!resolveDungeonIntegrationIfNeeded()) {
            return null;
        }
        try {
            Object session = dungeonGetSessionOf.invoke(dungeonManager, player.getUniqueId());
            if (session == null) {
                return null;
            }
            if (dungeonSessionGetOriginZone == null) {
                dungeonSessionGetOriginZone = session.getClass().getMethod("getOriginZone");
            }
            Object rawZone = dungeonSessionGetOriginZone.invoke(session);
            if (rawZone instanceof ZoneType zoneType) {
                return dungeonVirtualZone(zoneType);
            }
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
        return null;
    }

    private boolean resolveDungeonIntegrationIfNeeded() {
        if (dungeonManager != null && dungeonGetSessionOf != null) {
            return true;
        }
        Plugin dungeons = plugin.getServer().getPluginManager().getPlugin("WalhallaDungeons");
        if (dungeons == null || !dungeons.isEnabled()) {
            return false;
        }
        Object manager = null;
        try {
            manager = dungeons.getClass().getMethod("getDungeonManager").invoke(dungeons);
        } catch (ReflectiveOperationException ignored) {
        }
        if (manager == null) {
            try {
                Field field = dungeons.getClass().getDeclaredField("dungeonManager");
                field.setAccessible(true);
                manager = field.get(dungeons);
            } catch (ReflectiveOperationException ignored) {
                return false;
            }
        }
        if (manager == null) {
            return false;
        }
        try {
            Method getSessionOf = manager.getClass().getMethod("getSessionOf", UUID.class);
            dungeonManager = manager;
            dungeonGetSessionOf = getSessionOf;
            return true;
        } catch (ReflectiveOperationException ignored) {
            return false;
        }
    }

    private Zone dungeonVirtualZone(ZoneType type) {
        String zoneName = switch (type) {
            case INTRAMUROS -> "Dungeon Intramuros";
            case SAFE -> "Dungeon Safe";
            case CONTESTED -> "Dungeon Contested";
            case DANGEROUS -> "Dungeon Dangerous";
            case BLACK -> "Dungeon Black";
        };
        return new Zone("dungeon_origin_" + type.name().toLowerCase(Locale.ROOT), zoneName, type);
    }

    public int getZoneCount() { return zones.size(); }
    public List<Zone> getZones() { return List.copyOf(zones); }

    public boolean canBuild(Player player, Location loc, boolean placing) {
        Zone zone = getZone(loc);
        if (zone == null) return true;

        if (zone.isPropertyZone()) {
            if (player.hasPermission("walhalla.admin.build")) return true;
            player.sendActionBar("§c✗ Propiedad privada.");
            return false;
        }

        if (zone.getType() == ZoneType.INTRAMUROS || zone.getType() == ZoneType.SAFE) {
            if (!placing && ProtectedHarvestRules.canPassProtection(player, loc.getBlock().getType())) {
                return true;
            }
            player.sendActionBar(zone.getType() == ZoneType.INTRAMUROS
                    ? "§c✗ Intramuros protegido: no puedes modificar la ciudad."
                    : "§c✗ Zona segura protegida: no puedes construir aquí.");
            return false;
        }

        return true;
    }

    public boolean canInteractPublic(Player player, Location loc) {
        Zone zone = getZone(loc);
        if (zone == null) return true;
        return !zone.isPropertyZone();
    }

    public boolean canInteractPrivateProperty(Player player, Zone zone) {
        return player.hasPermission("walhalla.admin.build");
    }

    public void saveZones() throws IOException {
        File file = new File(plugin.getDataFolder(), "zones.yml");
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("defaults.defaultZoneId", "dangerous_default");

        for (Zone zone : zones) {
            String base = "zones." + zone.getId() + ".";
            cfg.set(base + "name", zone.getName());
            cfg.set(base + "rulesetId", zone.getType().name());
            cfg.set(base + "type", zone.getType().name());
            cfg.set(base + "priority", zone.getPriority());
            if (zone.getCityName() != null) cfg.set(base + "city_name", zone.getCityName());

            if (zone.isRadial()) {
                cfg.set(base + "world", zone.getWorld());
                cfg.set(base + "origin_x", zone.getCenterX());
                cfg.set(base + "origin_z", zone.getCenterZ());
                cfg.set(base + "inner_radius", zone.getInnerRadius());
                cfg.set(base + "radius", zone.getOuterRadius());
            } else if (zone.isPolygon()) {
                cfg.set(base + "polygon.world", zone.getWorld());
                cfg.set(base + "polygon.minY", zone.getMinY());
                cfg.set(base + "polygon.maxY", zone.getMaxY());
                List<Map<String, Integer>> pointList = new ArrayList<>();
                for (Zone.PolygonPoint point : zone.getPolygonPoints()) {
                    Map<String, Integer> pointMap = new HashMap<>();
                    pointMap.put("x", point.getX());
                    pointMap.put("z", point.getZ());
                    pointList.add(pointMap);
                }
                cfg.set(base + "polygon.points", pointList);
            } else if (zone.isCuboid()) {
                cfg.set(base + "bounds.world", zone.getWorld());
                cfg.set(base + "bounds.minX", zone.getMinX());
                cfg.set(base + "bounds.minY", zone.getMinY());
                cfg.set(base + "bounds.minZ", zone.getMinZ());
                cfg.set(base + "bounds.maxX", zone.getMaxX());
                cfg.set(base + "bounds.maxY", zone.getMaxY());
                cfg.set(base + "bounds.maxZ", zone.getMaxZ());
            }
        }

        cfg.save(file);
    }


    public int removeCity(String cityName) throws IOException {
        String slug = slugify(cityName);
        int before = zones.size();
        zones.removeIf(zone -> {
            String id = zone.getId().toLowerCase(Locale.ROOT);
            String city = zone.getCityName() == null ? "" : zone.getCityName();
            return city.equalsIgnoreCase(cityName)
                    || id.equals("safe_" + slug)
                    || id.equals("contested_" + slug)
                    || id.equals("city_" + slug + "_intramuros");
        });
        int removed = before - zones.size();
        if (removed > 0) {
            saveZones();
            loadZones();
        }
        return removed;
    }

    public void resetZones() throws IOException {
        zones.clear();
        playerZoneCache.clear();
        saveZones();
        loadZones();
    }

    public void addOrReplaceZone(Zone zone) {
        zones.removeIf(existing -> existing.getId().equalsIgnoreCase(zone.getId()));
        zones.add(zone);
        zones.sort(zonePriorityComparator());
    }

    public void upsertRadialCity(String cityName, String world, int centerX, int centerZ,
                                 int safeRadius, int contestedAdditional) throws IOException {
        String slug = slugify(cityName);
        int safeOuter = Math.max(0, safeRadius);
        int contestedOuter = Math.max(safeOuter, safeRadius + Math.max(0, contestedAdditional));

        addOrReplaceZone(new Zone("safe_" + slug, cityName, ZoneType.SAFE, world, 100, cityName,
                centerX, centerZ, 0, safeOuter));
        addOrReplaceZone(new Zone("contested_" + slug, cityName, ZoneType.CONTESTED, world, 90, cityName,
                centerX, centerZ, safeOuter + 1, contestedOuter));
        saveZones();
        loadZones();
    }

    public void upsertIntramuros(String cityName, String world,
                                 int minX, int minY, int minZ,
                                 int maxX, int maxY, int maxZ) throws IOException {
        String slug = slugify(cityName);
        addOrReplaceZone(new Zone("city_" + slug + "_intramuros", cityName + " — Intramuros", ZoneType.INTRAMUROS,
                world, 200, cityName, minX, minY, minZ, maxX, maxY, maxZ));
        saveZones();
        loadZones();
    }

    public void upsertIntramurosPolygon(String cityName, String world,
                                        int minY, int maxY,
                                        List<Zone.PolygonPoint> points) throws IOException {
        if (points == null || points.size() < 3) {
            throw new IOException("Intramuros polygon requires at least 3 points.");
        }
        String slug = slugify(cityName);
        addOrReplaceZone(new Zone("city_" + slug + "_intramuros", cityName + " — Intramuros", ZoneType.INTRAMUROS,
                world, 200, cityName, minY, maxY, points));
        saveZones();
        loadZones();
    }

    private String slugify(String input) {
        return input.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "_")
                .replaceAll("^_+|_+$", "");
    }

    private void loadWorldGuardResolver() {
        boolean enabled = plugin.getConfig().getBoolean("integration.worldguard.enabled", true);
        Map<String, ZoneType> mapping = new HashMap<>();
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("integration.worldguard.region-zone-overrides");
        if (sec != null) {
            for (String regionId : sec.getKeys(false)) {
                String zoneTypeName = sec.getString(regionId, "").toUpperCase(Locale.ROOT);
                try {
                    ZoneType zoneType = ZoneType.valueOf(zoneTypeName);
                    mapping.put(regionId, zoneType);
                } catch (IllegalArgumentException ignored) {
                    log.warning("Invalid WorldGuard zone override type for '" + regionId + "': " + zoneTypeName);
                }
            }
        }
        worldGuardResolver = new WorldGuardZoneResolver(plugin, enabled, mapping);
        if (enabled) {
            log.info("WorldGuard zone bridge enabled with " + mapping.size() + " explicit region overrides.");
        }
    }
}
