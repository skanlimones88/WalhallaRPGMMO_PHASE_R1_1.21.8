package walhalla.mmo.dungeons;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.dungeons.model.DungeonDefinition;
import walhalla.mmo.dungeons.model.DungeonMode;
import walhalla.mmo.dungeons.model.DungeonType;
import walhalla.mmo.zones.WalhallaZonesPlugin;
import walhalla.mmo.zones.api.ZoneType;
import walhalla.mmo.zones.managers.ZoneManager;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Builds custom dungeon portals, handles world-rift random spawns and interaction entry.
 */
public class DungeonPortalManager {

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
        private final Location center;
        private final boolean permanent;
        private final long createdAt;
        private final long ttlMillis;
        private final Map<String, BlockSnapshot> replaced = new LinkedHashMap<>();
        private final Set<String> portalBlocks = new java.util.HashSet<>();
        private UUID sessionId;

        private ActivePortal(String dungeonId, Location center, boolean permanent, int ttlSeconds) {
            this.dungeonId = dungeonId;
            this.center = center.clone();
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
    private final ZoneManager zoneManager;
    private final Map<UUID, ActivePortal> portals = new LinkedHashMap<>();
    private final Map<String, UUID> locationToPortal = new LinkedHashMap<>();

    private long lastRiftSpawnAttempt = 0L;

    public DungeonPortalManager(JavaPlugin plugin, DungeonManager dungeonManager) {
        this.plugin = plugin;
        this.dungeonManager = dungeonManager;
        this.zoneManager = resolveZoneManager(plugin);
    }

    private ZoneManager resolveZoneManager(JavaPlugin plugin) {
        Plugin zones = plugin.getServer().getPluginManager().getPlugin("WalhallaZones");
        if (zones instanceof WalhallaZonesPlugin wp) return wp.getZoneManager();
        return null;
    }

    public void bootstrapPermanentPortals() {
        clearAllPortals();
        for (DungeonDefinition def : dungeonManager.getAllDefinitions()) {
            if (!def.getMode().isPortalDriven()) continue;
            if (!def.isPermanentPortal()) continue;
            World world = Bukkit.getWorld(def.getWorldName());
            if (world == null) continue;
            Location center = new Location(world, def.getEntryX(), def.getEntryY(), def.getEntryZ(), def.createEntryLocation(world).getYaw(), def.createEntryLocation(world).getPitch());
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
                if (dungeonManager.getSessionOfSessionId(portal.sessionId) == null) {
                    portal.sessionId = null;
                    if (!portal.permanent) toRemove.add(portal.id);
                }
                continue;
            }
            if (portal.isExpired(now)) toRemove.add(portal.id);
        }
        for (UUID id : toRemove) removePortal(id);

        trySpawnRandomRift(now);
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
        List<DungeonDefinition> candidates = dungeonManager.getDefinitionsByMode(DungeonMode.WORLD_RIFT).stream()
            .filter(DungeonDefinition::isRandomRiftEnabled)
            .filter(d -> d.getType() == tier)
            .toList();
        if (candidates.isEmpty()) return;
        DungeonDefinition picked = candidates.get(ThreadLocalRandom.current().nextInt(candidates.size()));

        Location candidateLoc = findSpawnLocation(anchor.getLocation());
        if (candidateLoc == null) return;
        placePortal(picked, candidateLoc, false, picked.getPortalTtlSeconds());
    }

    private DungeonType inferRiftTier(Player player) {
        if (zoneManager == null) return DungeonType.DANGEROUS;
        ZoneType zoneType = zoneManager.getZoneType(player);
        return switch (zoneType) {
            case INTRAMUROS, SAFE -> DungeonType.CONTESTED;
            case CONTESTED -> DungeonType.DANGEROUS;
            case DANGEROUS -> DungeonType.BLACK;
            case BLACK -> DungeonType.CORRUPTED;
        };
    }

    private Location findSpawnLocation(Location around) {
        int minDist = Math.max(8, plugin.getConfig().getInt("world-rifts.min-distance", 20));
        int maxDist = Math.max(minDist + 1, plugin.getConfig().getInt("world-rifts.max-distance", 50));
        World world = around.getWorld();
        if (world == null) return null;

        for (int i = 0; i < 16; i++) {
            double angle = ThreadLocalRandom.current().nextDouble(0.0, Math.PI * 2.0);
            int dist = ThreadLocalRandom.current().nextInt(minDist, maxDist + 1);
            int x = around.getBlockX() + (int) Math.round(Math.cos(angle) * dist);
            int z = around.getBlockZ() + (int) Math.round(Math.sin(angle) * dist);
            int y = world.getHighestBlockYAt(x, z) + 1;
            Location test = new Location(world, x, y, z);
            if (test.getBlock().getType().isAir() && test.clone().add(0, 1, 0).getBlock().getType().isAir()) {
                return test;
            }
        }
        return null;
    }

    private void placePortal(DungeonDefinition def, Location center, boolean permanent, int ttlSeconds) {
        ActivePortal portal = new ActivePortal(def.getId(), normalizeCenter(center), permanent, ttlSeconds);
        List<Location> shape = portalShape(portal.center);
        for (Location loc : shape) {
            Block block = loc.getBlock();
            portal.replaced.put(key(loc), new BlockSnapshot(loc, block.getType(), block.getBlockData()));
        }
        for (int i = 0; i < shape.size(); i++) {
            Location loc = shape.get(i);
            Material material;
            if (i == 0) material = Material.RESPAWN_ANCHOR;
            else if (i <= 4) material = Material.CRYING_OBSIDIAN;
            else material = Material.AMETHYST_BLOCK;
            Block block = loc.getBlock();
            block.setType(material, false);
            portal.portalBlocks.add(key(loc));
            locationToPortal.put(key(loc), portal.id);
        }
        portals.put(portal.id, portal);
    }

    private Location normalizeCenter(Location source) {
        return new Location(source.getWorld(), source.getBlockX(), source.getBlockY(), source.getBlockZ(), source.getYaw(), source.getPitch());
    }

    private List<Location> portalShape(Location c) {
        List<Location> out = new ArrayList<>();
        out.add(c.clone());
        out.add(c.clone().add(1, 0, 0));
        out.add(c.clone().add(-1, 0, 0));
        out.add(c.clone().add(0, 0, 1));
        out.add(c.clone().add(0, 0, -1));
        out.add(c.clone().add(1, 0, 1));
        out.add(c.clone().add(-1, 0, 1));
        out.add(c.clone().add(1, 0, -1));
        out.add(c.clone().add(-1, 0, -1));
        return out;
    }

    public boolean handleInteract(Player player, Block clicked) {
        if (clicked == null) return false;
        UUID portalId = locationToPortal.get(key(clicked.getLocation()));
        if (portalId == null) return false;
        ActivePortal portal = portals.get(portalId);
        if (portal == null) return false;
        if (portal.sessionId != null) {
            player.sendMessage("§cThis portal is currently occupied.");
            return true;
        }

        DungeonDefinition def = dungeonManager.getDefinition(portal.dungeonId);
        if (def == null) {
            player.sendMessage("§cPortal definition missing.");
            return true;
        }
        List<Player> party = dungeonManager.resolvePartyMembers(player);
        boolean adminBypass = player.hasPermission("walhalla.admin") || player.isOp();
        DungeonManager.StartResult result = dungeonManager.startSession(player, def.getId(), party, adminBypass);
        if (result != DungeonManager.StartResult.OK) {
            player.sendMessage("§cUnable to enter portal: " + result.name());
            return true;
        }

        var session = dungeonManager.getSessionOf(player.getUniqueId());
        if (session != null) portal.sessionId = session.getSessionId();
        for (Player member : party) {
            member.sendMessage("§dPortal opened: §f" + def.getDisplayName());
        }
        return true;
    }

    private void removePortal(UUID portalId) {
        ActivePortal portal = portals.remove(portalId);
        if (portal == null) return;
        for (String locKey : portal.portalBlocks) {
            locationToPortal.remove(locKey);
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
