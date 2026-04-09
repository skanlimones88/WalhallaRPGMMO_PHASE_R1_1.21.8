package walhalla.mmo.dungeons;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.dungeons.model.DungeonDefinition;
import walhalla.mmo.dungeons.model.DungeonMode;
import walhalla.mmo.dungeons.model.DungeonType;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Builds and manages dungeon portals, world-rift spawns, and portal entry.
 */
public class DungeonPortalManager {

    private static final long PORTAL_ENTRY_COOLDOWN_MS = 1800L;
    private static final int PROXIMITY_PORTAL_SEARCH_RADIUS = 1;
    private static final int RIFT_SPAWN_ANNOUNCE_RADIUS = 96;

    private enum Facing {
        NORTH(0, -1, 1, 0),
        SOUTH(0, 1, -1, 0),
        EAST(1, 0, 0, 1),
        WEST(-1, 0, 0, -1);

        private final int forwardX;
        private final int forwardZ;
        private final int rightX;
        private final int rightZ;

        Facing(int forwardX, int forwardZ, int rightX, int rightZ) {
            this.forwardX = forwardX;
            this.forwardZ = forwardZ;
            this.rightX = rightX;
            this.rightZ = rightZ;
        }
    }

    private static final class BlockSnapshot {
        private final Location loc;
        private final Material type;
        private final BlockData data;

        private BlockSnapshot(Location loc, Material type, BlockData data) {
            this.loc = loc.clone();
            this.type = type;
            this.data = data.clone();
        }
    }

    private static final class ActivePortal {
        private final UUID id = UUID.randomUUID();
        private final String dungeonId;
        private final String displayName;
        private final DungeonType type;
        private final Location center;
        private final Facing facing;
        private final boolean permanent;
        private final long createdAt;
        private final long ttlMillis;
        private final Map<String, BlockSnapshot> replaced = new LinkedHashMap<>();
        private final Set<String> mappedCells = new HashSet<>();
        private final Set<String> triggerCells = new HashSet<>();
        private final List<Location> fxPoints = new ArrayList<>();
        private final Set<UUID> sessionPlayers = new HashSet<>();
        private UUID sessionId;
        private long lastAmbientFxAt = 0L;

        private ActivePortal(
            String dungeonId,
            String displayName,
            DungeonType type,
            Location center,
            Facing facing,
            boolean permanent,
            int ttlSeconds
        ) {
            this.dungeonId = dungeonId;
            this.displayName = displayName;
            this.type = type;
            this.center = center.clone();
            this.facing = facing;
            this.permanent = permanent;
            this.createdAt = System.currentTimeMillis();
            this.ttlMillis = Math.max(60, ttlSeconds) * 1000L;
        }

        private boolean isExpired(long now) {
            return !permanent && sessionId == null && (now - createdAt) >= ttlMillis;
        }
    }

    private final JavaPlugin plugin;
    private final DungeonManager dungeonManager;
    private final Object zoneManager;
    private final Map<UUID, ActivePortal> portals = new LinkedHashMap<>();
    private final Map<String, UUID> locationToPortal = new LinkedHashMap<>();
    private final Map<String, UUID> triggerToPortal = new LinkedHashMap<>();
    private final Map<UUID, Long> playerPortalCooldown = new LinkedHashMap<>();

    private long lastRiftSpawnAttempt = 0L;

    public DungeonPortalManager(JavaPlugin plugin, DungeonManager dungeonManager) {
        this.plugin = plugin;
        this.dungeonManager = dungeonManager;
        this.zoneManager = resolveZoneManager(plugin);
    }

    private Object resolveZoneManager(JavaPlugin plugin) {
        Plugin zones = plugin.getServer().getPluginManager().getPlugin("WalhallaZones");
        if (zones == null) return null;
        try {
            return zones.getClass().getMethod("getZoneManager").invoke(zones);
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
    }

    private DungeonType parseZoneTierName(String zoneName) {
        String normalized = zoneName == null ? "" : zoneName.trim().toUpperCase(Locale.ROOT);
        return switch (normalized) {
            case "INTRAMUROS", "SAFE" -> DungeonType.CONTESTED;
            case "CONTESTED" -> DungeonType.DANGEROUS;
            case "DANGEROUS" -> DungeonType.BLACK;
            case "BLACK" -> DungeonType.CORRUPTED;
            default -> DungeonType.DANGEROUS;
        };
    }

    private String resolveZoneTypeName(Player player) {
        if (zoneManager == null) return null;
        try {
            Object zoneType = zoneManager.getClass().getMethod("getZoneType", Player.class).invoke(zoneManager, player);
            return zoneType == null ? null : zoneType.toString();
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
    }

    private DungeonType inferRiftTier(Player player) {
        String zoneName = resolveZoneTypeName(player);
        if (zoneName == null) return DungeonType.DANGEROUS;
        return parseZoneTierName(zoneName);
    }

    private Location findSpawnLocation(Location around) {
        World world = around.getWorld();
        if (world == null) return null;
        int minDist = Math.max(8, plugin.getConfig().getInt("world-rifts.min-distance", 20));
        int maxDist = Math.max(minDist + 1, plugin.getConfig().getInt("world-rifts.max-distance", 50));

        for (int i = 0; i < 16; i++) {
            double angle = ThreadLocalRandom.current().nextDouble(0.0, Math.PI * 2.0);
            int dist = ThreadLocalRandom.current().nextInt(minDist, maxDist + 1);
            int x = around.getBlockX() + (int) Math.round(Math.cos(angle) * dist);
            int z = around.getBlockZ() + (int) Math.round(Math.sin(angle) * dist);
            int y = world.getHighestBlockYAt(x, z) + 1;
            Location test = new Location(world, x, y, z, around.getYaw(), around.getPitch());
            if (test.getBlock().getType().isAir() && test.clone().add(0, 1, 0).getBlock().getType().isAir()) {
                return test;
            }
        }
        return null;
    }

    public void bootstrapPermanentPortals() {
        clearAllPortals();
        for (DungeonDefinition def : dungeonManager.getAllDefinitions()) {
            if (!def.getMode().isPortalDriven()) continue;
            if (!def.isPermanentPortal()) continue;
            World world = Bukkit.getWorld(def.getWorldName());
            if (world == null) continue;
            Location center = def.createEntryLocation(world);
            placePortal(def, center, true, def.getPortalTtlSeconds());
        }
    }

    public void shutdown() {
        clearAllPortals();
    }

    public void tick() {
        long now = System.currentTimeMillis();
        List<UUID> toRemove = new ArrayList<>();
        for (ActivePortal portal : portals.values()) {
            if (portal.sessionId != null) {
                if (!isPortalSessionStillActive(portal)) {
                    portal.sessionId = null;
                    portal.sessionPlayers.clear();
                    if (!portal.permanent) toRemove.add(portal.id);
                }
                continue;
            }
            if (portal.isExpired(now)) toRemove.add(portal.id);
        }
        for (UUID id : toRemove) removePortal(id);

        animatePortals(now);
        trySpawnRandomRift(now);
    }

    private boolean isPortalSessionStillActive(ActivePortal portal) {
        if (portal.sessionPlayers.isEmpty()) return false;
        for (UUID playerId : portal.sessionPlayers) {
            if (dungeonManager.isInDungeon(playerId)) return true;
        }
        return false;
    }

    private void trySpawnRandomRift(long now) {
        if (!plugin.getConfig().getBoolean("world-rifts.enabled", true)) return;
        int intervalTicks = Math.max(20, plugin.getConfig().getInt("world-rifts.spawn-interval-ticks", 200));
        long intervalMillis = intervalTicks * 50L;
        if (now - lastRiftSpawnAttempt < intervalMillis) return;
        lastRiftSpawnAttempt = now;

        int maxActive = Math.max(1, plugin.getConfig().getInt("world-rifts.max-active", 6));
        long activeRifts = portals.values().stream().filter(p -> !p.permanent).count();
        if (activeRifts >= maxActive) return;

        double chance = plugin.getConfig().getDouble("world-rifts.spawn-chance", 0.65);
        if (ThreadLocalRandom.current().nextDouble() > chance) return;

        List<Player> online = new ArrayList<>(plugin.getServer().getOnlinePlayers());
        if (online.isEmpty()) return;
        Player anchor = online.get(ThreadLocalRandom.current().nextInt(online.size()));

        DungeonType tier = inferRiftTier(anchor);
        List<DungeonDefinition> candidates = dungeonManager.getAllDefinitions().stream()
            .filter(d -> d.getMode() == DungeonMode.WORLD_RIFT)
            .filter(DungeonDefinition::isRandomRiftEnabled)
            .filter(d -> d.getType() == tier)
            .toList();
        if (candidates.isEmpty()) return;

        DungeonDefinition picked = candidates.get(ThreadLocalRandom.current().nextInt(candidates.size()));
        Location candidateLoc = findSpawnLocation(anchor.getLocation());
        if (candidateLoc == null) return;
        placePortal(picked, candidateLoc, false, picked.getPortalTtlSeconds());
    }

    private void placePortal(DungeonDefinition def, Location center, boolean permanent, int ttlSeconds) {
        Location normalized = normalizeCenter(center);
        ActivePortal portal = new ActivePortal(
            def.getId(),
            def.getDisplayName(),
            def.getType(),
            normalized,
            facingFromYaw(normalized.getYaw()),
            permanent,
            ttlSeconds
        );
        buildCaveMouthPortal(portal);
        portals.put(portal.id, portal);
        if (!permanent) announceRiftSpawn(portal);
    }

    private Location normalizeCenter(Location source) {
        return new Location(
            source.getWorld(),
            source.getBlockX(),
            source.getBlockY(),
            source.getBlockZ(),
            source.getYaw(),
            source.getPitch()
        );
    }

    private Facing facingFromYaw(float yaw) {
        float normalized = yaw % 360.0f;
        if (normalized < -180.0f) normalized += 360.0f;
        if (normalized > 180.0f) normalized -= 360.0f;

        if (normalized >= -45.0f && normalized < 45.0f) return Facing.SOUTH;
        if (normalized >= 45.0f && normalized < 135.0f) return Facing.WEST;
        if (normalized >= -135.0f && normalized < -45.0f) return Facing.EAST;
        return Facing.NORTH;
    }

    private void buildCaveMouthPortal(ActivePortal portal) {
        Material[] framePalette = framePalette(portal.type);
        Material[] floorPalette = floorPalette(portal.type);
        Material[] moundPalette = moundPalette(portal.type);

        // local-space: right [-4..4], up [-1..6], forward [-2..5]
        for (int right = -4; right <= 4; right++) {
            for (int up = -1; up <= 6; up++) {
                for (int forward = -2; forward <= 5; forward++) {
                    Location loc = local(portal, right, up, forward);

                    boolean cavity = Math.abs(right) <= 2 && up >= 1 && up <= 4 && forward >= 0 && forward <= 3;
                    boolean tunnel = Math.abs(right) <= 1 && (
                        (forward == 4 && up >= 1 && up <= 3) ||
                        (forward == 5 && up >= 0 && up <= 2)
                    );

                    if (cavity || tunnel) {
                        setPortalBlock(portal, loc, Material.AIR, false);
                        if (forward >= 0 && forward <= 4 && up >= 0 && up <= 2) registerTriggerCell(portal, loc);
                        continue;
                    }

                    boolean floor = up == 0 && Math.abs(right) <= 3 && forward >= 0 && forward <= 4;
                    boolean tunnelFloor = up == -1 && Math.abs(right) <= 1 && forward >= 3 && forward <= 5;
                    boolean arch = (
                        (Math.abs(right) == 3 && up >= 1 && up <= 4 && forward >= 0 && forward <= 3) ||
                        (up == 5 && Math.abs(right) <= 3 && forward >= 0 && forward <= 3) ||
                        (forward == 4 && Math.abs(right) <= 2 && up >= 1 && up <= 4) ||
                        (forward == 5 && Math.abs(right) <= 1 && up >= 0 && up <= 3)
                    );
                    boolean buttress = Math.abs(right) == 4 && up >= 0 && up <= 3 && forward >= 0 && forward <= 2;
                    boolean mound = forward <= 0 && up <= 3 && Math.abs(right) <= 4;

                    if (floor || tunnelFloor) {
                        setPortalBlock(portal, loc, pick(floorPalette), true);
                    } else if (arch || buttress) {
                        setPortalBlock(portal, loc, pick(framePalette), true);
                    } else if (mound && loc.getBlock().getType().isAir()) {
                        setPortalBlock(portal, loc, pick(moundPalette), false);
                    }
                }
            }
        }

        // Signature accents so the portal is visible from distance.
        setPortalBlock(portal, local(portal, 0, 6, 0), Material.SOUL_CAMPFIRE, true);
        setPortalBlock(portal, local(portal, -2, 5, 1), Material.SOUL_LANTERN, true);
        setPortalBlock(portal, local(portal, 2, 5, 1), Material.SOUL_LANTERN, true);
        setPortalBlock(portal, local(portal, -3, 1, 0), Material.CRYING_OBSIDIAN, true);
        setPortalBlock(portal, local(portal, 3, 1, 0), Material.CRYING_OBSIDIAN, true);
        setPortalBlock(portal, local(portal, 0, 0, 1), Material.RESPAWN_ANCHOR, true);
    }

    private Location local(ActivePortal portal, int right, int up, int forward) {
        int x = portal.center.getBlockX() + right * portal.facing.rightX + forward * portal.facing.forwardX;
        int y = portal.center.getBlockY() + up;
        int z = portal.center.getBlockZ() + right * portal.facing.rightZ + forward * portal.facing.forwardZ;
        return new Location(portal.center.getWorld(), x, y, z, portal.center.getYaw(), portal.center.getPitch());
    }

    private void setPortalBlock(ActivePortal portal, Location loc, Material material, boolean clickable) {
        captureSnapshot(portal, loc);
        Block block = loc.getBlock();
        block.setType(material, false);
        if (clickable) registerMappedCell(portal, loc);
    }

    private void captureSnapshot(ActivePortal portal, Location loc) {
        String locKey = key(loc);
        if (portal.replaced.containsKey(locKey)) return;
        Block block = loc.getBlock();
        portal.replaced.put(locKey, new BlockSnapshot(loc, block.getType(), block.getBlockData()));
    }

    private void registerMappedCell(ActivePortal portal, Location loc) {
        String locKey = key(loc);
        portal.mappedCells.add(locKey);
        locationToPortal.put(locKey, portal.id);
    }

    private void registerTriggerCell(ActivePortal portal, Location loc) {
        String locKey = key(loc);
        portal.triggerCells.add(locKey);
        triggerToPortal.put(locKey, portal.id);
        portal.fxPoints.add(loc.clone().add(0.5, 0.12, 0.5));
    }

    private Material[] framePalette(DungeonType tier) {
        return switch (tier) {
            case CONTESTED -> new Material[]{Material.STONE_BRICKS, Material.MOSSY_STONE_BRICKS, Material.COBBLESTONE};
            case DANGEROUS -> new Material[]{Material.DEEPSLATE_BRICKS, Material.CRACKED_DEEPSLATE_BRICKS, Material.POLISHED_DEEPSLATE};
            case BLACK -> new Material[]{Material.POLISHED_BLACKSTONE_BRICKS, Material.CRACKED_POLISHED_BLACKSTONE_BRICKS, Material.BLACKSTONE};
            case CORRUPTED -> new Material[]{Material.OBSIDIAN, Material.CRYING_OBSIDIAN, Material.POLISHED_BLACKSTONE};
        };
    }

    private Material[] floorPalette(DungeonType tier) {
        return switch (tier) {
            case CONTESTED -> new Material[]{Material.COBBLESTONE, Material.STONE_BRICKS};
            case DANGEROUS -> new Material[]{Material.COBBLED_DEEPSLATE, Material.DEEPSLATE_TILES};
            case BLACK -> new Material[]{Material.BLACKSTONE, Material.POLISHED_BLACKSTONE};
            case CORRUPTED -> new Material[]{Material.OBSIDIAN, Material.CRYING_OBSIDIAN};
        };
    }

    private Material[] moundPalette(DungeonType tier) {
        return switch (tier) {
            case CONTESTED -> new Material[]{Material.COBBLESTONE, Material.ANDESITE, Material.MOSSY_COBBLESTONE};
            case DANGEROUS -> new Material[]{Material.COBBLED_DEEPSLATE, Material.TUFF, Material.DEEPSLATE};
            case BLACK -> new Material[]{Material.BLACKSTONE, Material.BASALT, Material.POLISHED_BLACKSTONE};
            case CORRUPTED -> new Material[]{Material.OBSIDIAN, Material.CRYING_OBSIDIAN, Material.BLACKSTONE};
        };
    }

    private Material pick(Material[] palette) {
        return palette[ThreadLocalRandom.current().nextInt(palette.length)];
    }

    private void announceRiftSpawn(ActivePortal portal) {
        World world = portal.center.getWorld();
        if (world == null) return;
        double maxDistSq = RIFT_SPAWN_ANNOUNCE_RADIUS * RIFT_SPAWN_ANNOUNCE_RADIUS;
        for (Player online : world.getPlayers()) {
            if (online.getLocation().distanceSquared(portal.center) > maxDistSq) continue;
            online.sendMessage("\u00A75A dungeon rift has appeared nearby: \u00A7f" + portal.displayName);
            online.playSound(portal.center, Sound.BLOCK_END_PORTAL_FRAME_FILL, 0.8f, 1.2f);
        }
    }

    private void animatePortals(long now) {
        for (ActivePortal portal : portals.values()) {
            World world = portal.center.getWorld();
            if (world == null) continue;

            Location mouth = portal.center.clone().add(0.5, 1.2, 0.5);
            world.spawnParticle(Particle.PORTAL, mouth, 12, 0.55, 0.85, 0.55, 0.08);
            world.spawnParticle(Particle.SOUL_FIRE_FLAME, mouth, 4, 0.35, 0.45, 0.35, 0.01);
            world.spawnParticle(Particle.SOUL, mouth.clone().add(0.0, 3.4, 0.0), 6, 0.4, 0.35, 0.4, 0.01);
            world.spawnParticle(Particle.SMOKE, mouth.clone().add(0.0, 4.8, 0.0), 3, 0.25, 0.2, 0.25, 0.005);

            for (Location fxPoint : portal.fxPoints) {
                world.spawnParticle(Particle.ENCHANT, fxPoint, 2, 0.18, 0.12, 0.18, 0.02);
            }

            if (now - portal.lastAmbientFxAt >= 2800L) {
                portal.lastAmbientFxAt = now;
                world.playSound(mouth, Sound.BLOCK_PORTAL_AMBIENT, 0.35f, 1.4f);
            }
        }
    }

    public boolean handleInteract(Player player, Block clicked) {
        if (clicked == null) return false;
        UUID portalId = resolvePortalFromClicked(clicked);
        if (portalId == null) return false;
        ActivePortal portal = portals.get(portalId);
        if (portal == null) return false;
        return attemptEnterPortal(player, portal, false);
    }

    public boolean handleProximity(Player player, Location at) {
        if (player == null || at == null) return false;
        if (dungeonManager.isInDungeon(player.getUniqueId())) return false;
        UUID portalId = resolvePortalFromTrigger(at);
        if (portalId == null) return false;
        ActivePortal portal = portals.get(portalId);
        if (portal == null) return false;
        return attemptEnterPortal(player, portal, true);
    }

    private UUID resolvePortalFromClicked(Block clicked) {
        UUID direct = locationToPortal.get(key(clicked.getLocation()));
        if (direct != null) return direct;
        for (BlockFace face : BlockFace.values()) {
            if (face.getModX() == 0 && face.getModY() == 0 && face.getModZ() == 0) continue;
            UUID near = locationToPortal.get(key(clicked.getRelative(face).getLocation()));
            if (near != null) return near;
        }
        return null;
    }

    private UUID resolvePortalFromTrigger(Location at) {
        for (int y = 0; y <= 1; y++) {
            int by = at.getBlockY() + y;
            for (int dx = -PROXIMITY_PORTAL_SEARCH_RADIUS; dx <= PROXIMITY_PORTAL_SEARCH_RADIUS; dx++) {
                for (int dz = -PROXIMITY_PORTAL_SEARCH_RADIUS; dz <= PROXIMITY_PORTAL_SEARCH_RADIUS; dz++) {
                    Location probe = new Location(at.getWorld(), at.getBlockX() + dx, by, at.getBlockZ() + dz);
                    UUID hit = triggerToPortal.get(key(probe));
                    if (hit != null) return hit;
                }
            }
        }
        return null;
    }

    private boolean attemptEnterPortal(Player player, ActivePortal portal, boolean fromProximity) {
        long now = System.currentTimeMillis();
        Long cooldownUntil = playerPortalCooldown.get(player.getUniqueId());
        if (cooldownUntil != null && now < cooldownUntil) return true;
        playerPortalCooldown.put(player.getUniqueId(), now + PORTAL_ENTRY_COOLDOWN_MS);

        if (portal.sessionId != null) {
            if (fromProximity) {
                player.sendActionBar(Component.text("Portal occupied.", NamedTextColor.RED));
            } else {
                player.sendMessage("\u00A7cThis portal is currently occupied.");
            }
            return true;
        }

        DungeonDefinition def = dungeonManager.getDefinition(portal.dungeonId);
        if (def == null) {
            player.sendMessage("\u00A7cPortal definition missing.");
            return true;
        }

        List<Player> party = dungeonManager.resolvePartyMembers(player);
        boolean adminBypass = player.hasPermission("walhalla.admin") || player.isOp();

        player.sendActionBar(Component.text("Stabilizing portal...", NamedTextColor.LIGHT_PURPLE));
        player.playSound(player.getLocation(), Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, 0.9f, 1.2f);

        DungeonManager.StartResult result = dungeonManager.startSession(player, def.getId(), party, adminBypass);
        if (result != DungeonManager.StartResult.OK) {
            if (fromProximity) {
                player.sendActionBar(Component.text(failureReason(result), NamedTextColor.RED));
            } else {
                player.sendMessage("\u00A7cUnable to enter portal: " + failureReason(result));
            }
            return true;
        }

        var session = dungeonManager.getSessionOf(player.getUniqueId());
        portal.sessionPlayers.clear();
        for (Player member : party) {
            portal.sessionPlayers.add(member.getUniqueId());
        }
        if (session != null) portal.sessionId = session.getSessionId();

        for (Player member : party) {
            member.sendMessage("\u00A7dDungeon portal engaged: \u00A7f" + def.getDisplayName());
            member.playSound(member.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 0.95f);
        }
        return true;
    }

    private String failureReason(DungeonManager.StartResult result) {
        return switch (result) {
            case DUNGEON_NOT_FOUND -> "Dungeon not found";
            case WORLD_NOT_FOUND -> "Dungeon world is offline";
            case ALREADY_IN_DUNGEON -> "Your party is already in a dungeon";
            case NOT_ENOUGH_PLAYERS -> "Not enough party members";
            case NO_KEY -> "You need a valid dungeon key";
            case OK -> "ready";
            default -> result.name();
        };
    }

    private void removePortal(UUID portalId) {
        ActivePortal portal = portals.remove(portalId);
        if (portal == null) return;
        for (String locKey : portal.mappedCells) {
            locationToPortal.remove(locKey);
        }
        for (String locKey : portal.triggerCells) {
            triggerToPortal.remove(locKey);
        }
        for (BlockSnapshot snapshot : portal.replaced.values()) {
            Block block = snapshot.loc.getBlock();
            block.setType(snapshot.type, false);
            block.setBlockData(snapshot.data, false);
        }
    }

    private void clearAllPortals() {
        List<UUID> ids = new ArrayList<>(portals.keySet());
        for (UUID id : ids) removePortal(id);
        portals.clear();
        locationToPortal.clear();
        triggerToPortal.clear();
        playerPortalCooldown.clear();
    }

    private String key(Location loc) {
        World world = loc.getWorld();
        String worldName = world == null ? "null" : world.getName().toLowerCase(Locale.ROOT);
        return worldName + ":" + loc.getBlockX() + ":" + loc.getBlockY() + ":" + loc.getBlockZ();
    }

    public int getActivePortalCount() {
        return portals.size();
    }

    public Collection<String> debugPortalIds() {
        return portals.values().stream().map(p -> p.dungeonId + "@" + key(p.center)).toList();
    }
}
