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
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.dungeons.model.DungeonDefinition;
import walhalla.mmo.dungeons.model.DungeonSession;
import walhalla.mmo.dungeons.model.DungeonType;
import walhalla.mmo.zones.WalhallaZonesPlugin;
import walhalla.mmo.zones.api.ZoneType;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Handles dungeon portal visuals and interaction.
 * Portals are rendered as vertical cave mouths inspired by Albion's style.
 */
public class DungeonPortalManager {

    private static final long ACTIVATION_COOLDOWN_MS = 1500L;
    private static final double INTERACT_FALLBACK_DISTANCE_SQ = 16.0;
    private static final double INTERACT_PLAYER_DISTANCE_SQ = 20.25;
    private static final double HINT_DISTANCE_SQ = 20.25; // 4.5 blocks radius
    private static final long CONTESTED_PORTAL_LIFETIME_MS = 20L * 60L * 1000L;
    private static final long CONTESTED_START_DELAY_MS = 30L * 1000L;
    private static final int CONTESTED_NEARBY_CHUNK_RADIUS = 3;
    private static final int CONTESTED_TARGET_MIN = 4;
    private static final int CONTESTED_TARGET_PER_PLAYER = 2;
    private static final int CONTESTED_TARGET_MAX = 24;
    private static final double CONTESTED_MIN_PORTAL_DISTANCE_SQ = 48.0 * 48.0;

    private final JavaPlugin plugin;
    private final DungeonManager dungeonManager;
    private final Type2StaticDungeonManager staticDungeonManager;
    private final Type3TowerManager towerManager;

    private final Map<BlockKey, String> triggerBlocks = new ConcurrentHashMap<>();
    private final Map<String, Location> portalCenters = new ConcurrentHashMap<>();
    private final Map<String, Map<BlockKey, Material>> configuredPortalOriginalBlocks = new ConcurrentHashMap<>();
    private final Map<String, Set<BlockKey>> configuredPortalTrackedBlocks = new ConcurrentHashMap<>();
    private final Map<UUID, Long> activationCooldown = new ConcurrentHashMap<>();
    private final Map<UUID, ContestedWorldPortal> contestedPortals = new ConcurrentHashMap<>();
    private final Map<BlockKey, UUID> contestedTriggerBlocks = new ConcurrentHashMap<>();
    private final Map<UUID, Map<BlockKey, Material>> contestedPortalOriginalBlocks = new ConcurrentHashMap<>();
    private final Map<UUID, Set<BlockKey>> contestedPortalTrackedBlocks = new ConcurrentHashMap<>();
    private final Map<BlockKey, UUID> sessionExitTriggerBlocks = new ConcurrentHashMap<>();
    private final Map<UUID, Map<BlockKey, Material>> sessionExitOriginalBlocks = new ConcurrentHashMap<>();
    private final Map<UUID, Set<BlockKey>> sessionExitTrackedBlocks = new ConcurrentHashMap<>();
    private final Map<UUID, Location> sessionExitCenters = new ConcurrentHashMap<>();
    private final Set<String> activatingConfiguredPortals = ConcurrentHashMap.newKeySet();
    private final Set<UUID> activatingContestedPortals = ConcurrentHashMap.newKeySet();

    private int fxTaskId = -1;
    private long fxTicks = 0L;

    public DungeonPortalManager(
        JavaPlugin plugin,
        DungeonManager dungeonManager,
        Type2StaticDungeonManager staticDungeonManager,
        Type3TowerManager towerManager
    ) {
        this.plugin = plugin;
        this.dungeonManager = dungeonManager;
        this.staticDungeonManager = staticDungeonManager;
        this.towerManager = towerManager;
    }

    public int rebuildConfiguredPortals() {
        clearState();
        int built = 0;
        for (DungeonDefinition definition : dungeonManager.getAllDefinitions()) {
            if (definition.getType() == DungeonType.CONTESTED) {
                continue;
            }
            if (buildPortal(definition)) {
                built++;
            }
        }
        startFxTask();
        return built;
    }

    public boolean rebuildPortal(String dungeonId) {
        DungeonDefinition definition = dungeonManager.getDefinition(dungeonId);
        if (definition == null) {
            return false;
        }
        if (definition.getType() == DungeonType.CONTESTED) {
            return false;
        }
        removePortal(dungeonId);
        boolean built = buildPortal(definition);
        if (built) {
            startFxTask();
        }
        return built;
    }

    public boolean clearConfiguredPortal(String dungeonId) {
        if (dungeonId == null || dungeonId.isBlank()) {
            return false;
        }
        boolean known = portalCenters.containsKey(dungeonId)
            || configuredPortalTrackedBlocks.containsKey(dungeonId)
            || triggerBlocks.containsValue(dungeonId);
        removePortal(dungeonId);
        return known;
    }

    public int clearConfiguredPortals() {
        Set<String> ids = new HashSet<>(portalCenters.keySet());
        ids.addAll(configuredPortalTrackedBlocks.keySet());
        for (String dungeonId : triggerBlocks.values()) {
            if (dungeonId != null) {
                ids.add(dungeonId);
            }
        }
        for (String dungeonId : ids) {
            removePortal(dungeonId);
        }
        return ids.size();
    }

    public void shutdown() {
        if (fxTaskId != -1) {
            Bukkit.getScheduler().cancelTask(fxTaskId);
            fxTaskId = -1;
        }
        clearState();
    }

    public boolean handleInteract(Player player, Block clickedBlock) {
        if (staticDungeonManager != null && staticDungeonManager.handleExitInteract(player, clickedBlock)) {
            return true;
        }
        if (towerManager != null && towerManager.handleRunPortalInteract(player, clickedBlock)) {
            return true;
        }

        if (clickedBlock != null) {
            UUID exitSessionId = sessionExitTriggerBlocks.get(key(clickedBlock));
            if (exitSessionId != null) {
                return handleSessionExitInteract(player, exitSessionId);
            }
        }

        UUID contestedPortalId = resolveContestedPortal(clickedBlock, player);
        if (contestedPortalId != null) {
            return handleContestedPortalInteract(player, contestedPortalId);
        }

        String dungeonId = null;
        if (clickedBlock != null) {
            dungeonId = triggerBlocks.get(key(clickedBlock));
            if (dungeonId == null) {
                dungeonId = findNearestPortal(clickedBlock.getLocation(), INTERACT_FALLBACK_DISTANCE_SQ);
            }
        } else {
            dungeonId = findNearestPortal(player.getLocation(), INTERACT_PLAYER_DISTANCE_SQ);
        }
        if (dungeonId == null) {
            return false;
        }

        // Avoid duplicate activation on the same configured portal when multiple players click at once.
        if (!activatingConfiguredPortals.add(dungeonId)) {
            player.sendActionBar(Component.text("Portal busy...", NamedTextColor.GRAY));
            return true;
        }
        try {

        if (towerManager != null && towerManager.isTowerDungeon(dungeonId)) {
            if (isCoolingDown(player.getUniqueId())) {
                player.sendActionBar(Component.text("Portal charging...", NamedTextColor.GRAY));
                return true;
            }
            setCooldown(player.getUniqueId());
            player.sendActionBar(Component.text("Entering tower " + dungeonId + "...", NamedTextColor.AQUA));
            player.playSound(player.getLocation(), Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, 0.8f, 1.2f);
            if (towerManager.handlePortalEnter(player, dungeonId)) {
                player.playSound(player.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.8f, 1.0f);
            } else {
                player.sendMessage("§cCould not enter this tower right now.");
            }
            return true;
        }

        if (staticDungeonManager != null && staticDungeonManager.isStaticDungeon(dungeonId)) {
            if (isCoolingDown(player.getUniqueId())) {
                player.sendActionBar(Component.text("Portal charging...", NamedTextColor.GRAY));
                return true;
            }
            setCooldown(player.getUniqueId());
            player.sendActionBar(Component.text("Entering " + dungeonId + "...", NamedTextColor.AQUA));
            player.playSound(player.getLocation(), Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, 0.8f, 1.2f);
            if (staticDungeonManager.handlePortalEnter(player, dungeonId)) {
                player.playSound(player.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.8f, 1.0f);
            } else {
                player.sendMessage("§cCould not enter this static dungeon right now.");
            }
            return true;
        }

        if (isCoolingDown(player.getUniqueId())) {
            player.sendActionBar(Component.text("Portal charging...", NamedTextColor.GRAY));
            return true;
        }

        setCooldown(player.getUniqueId());
        player.sendActionBar(Component.text("Entering " + dungeonId + "...", NamedTextColor.AQUA));
        player.playSound(player.getLocation(), Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, 0.8f, 1.2f);

        DungeonManager.StartResult result = dungeonManager.startSessionFromPortal(player, dungeonId);
        switch (result) {
            case OK -> {
                player.playSound(player.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.8f, 1.0f);
                player.sendMessage("\u00A7aPortal activated: \u00A7e" + dungeonId);
            }
            case DUNGEON_NOT_FOUND -> player.sendMessage("\u00A7cUnknown dungeon: " + dungeonId);
            case WORLD_NOT_FOUND -> player.sendMessage("\u00A7cDungeon world is not loaded. Ask an admin to run /dungeon worldcheck.");
            case ALREADY_IN_DUNGEON -> player.sendMessage("\u00A7cYou are already inside a dungeon.");
            case NOT_ENOUGH_PLAYERS -> player.sendMessage("\u00A7cYour party does not meet this dungeon's requirements.");
            case TOO_MANY_PLAYERS -> player.sendMessage("\u00A7cYour party is too large for this dungeon.");
            case NO_KEY -> player.sendMessage("\u00A7cYou need a key to use this portal.");
        }
        return true;
        } finally {
            activatingConfiguredPortals.remove(dungeonId);
        }
    }

    public void handleProximityHint(Player player) {
        if (findNearestSessionExitCenter(player.getLocation(), HINT_DISTANCE_SQ) != null) {
            player.sendActionBar(Component.text(
                "Exit Portal: click to leave dungeon",
                NamedTextColor.GRAY
            ));
            return;
        }
        if (findNearestContestedPortal(player.getLocation(), HINT_DISTANCE_SQ) != null) {
            player.sendActionBar(Component.text(
                "Open World Dungeon: click portal to reserve and enter",
                NamedTextColor.GRAY
            ));
            return;
        }
        String nearestPortal = findNearestPortal(player.getLocation(), HINT_DISTANCE_SQ);
        if (nearestPortal == null) {
            return;
        }
        player.sendActionBar(Component.text(
            "Dungeon Portal: click the cave entrance to enter",
            NamedTextColor.GRAY
        ));
    }

    public void clearPlayerState(UUID playerId) {
        if (playerId == null) {
            return;
        }
        activationCooldown.remove(playerId);
    }

    private void clearState() {
        clearContestedPortals();
        clearSessionExitPortals();
        clearConfiguredPortals();
        triggerBlocks.clear();
        portalCenters.clear();
        activationCooldown.clear();
        activatingConfiguredPortals.clear();
        activatingContestedPortals.clear();
    }

    private void removePortal(String dungeonId) {
        if (dungeonId == null || dungeonId.isBlank()) {
            return;
        }
        triggerBlocks.entrySet().removeIf(entry -> dungeonId.equals(entry.getValue()));
        portalCenters.remove(dungeonId);
        restoreConfiguredPortalBlocks(dungeonId);
    }

    private boolean buildPortal(DungeonDefinition definition) {
        World world = Bukkit.getWorld(definition.getWorldName());
        if (world == null) {
            return false;
        }

        Location center = definition.createEntryLocation(world);
        Facing facing = Facing.fromYaw(center.getYaw());
        int baseX = center.getBlockX();
        int baseY = center.getBlockY();
        int baseZ = center.getBlockZ();

        carveTunnel(world, definition.getId(), baseX, baseY, baseZ, facing);
        shapeOuterMound(world, definition.getId(), baseX, baseY, baseZ, facing);
        placeEntranceFrame(world, definition.getId(), baseX, baseY, baseZ, facing);
        placePortalDecor(world, definition.getId(), baseX, baseY, baseZ, facing);
        registerTriggerVolume(definition.getId(), world, baseX, baseY, baseZ, facing);

        Location centerHint = blockToLocation(world, baseX, baseY, baseZ, facing, 0, 1, 0);
        portalCenters.put(definition.getId(), centerHint);
        return true;
    }

    private void carveTunnel(World world, String dungeonId, int baseX, int baseY, int baseZ, Facing facing) {
        for (int z = 0; z <= 6; z++) {
            int drop = z / 2;
            for (int x = -2; x <= 2; x++) {
                for (int y = 0; y <= 3; y++) {
                    setConfiguredType(dungeonId, world, baseX, baseY, baseZ, facing, x, y - drop, z, Material.AIR);
                }
                setConfiguredType(dungeonId, world, baseX, baseY, baseZ, facing, x, -1 - drop, z, floorMaterial(z));
                if (Math.abs(x) == 2) {
                    setConfiguredType(dungeonId, world, baseX, baseY, baseZ, facing, x, 0 - drop, z, Material.COBBLED_DEEPSLATE);
                }
            }

            for (int x = -3; x <= 3; x++) {
                for (int y = -1 - drop; y <= 4 - drop; y++) {
                    boolean boundary = Math.abs(x) == 3 || y == -1 - drop || y == 4 - drop;
                    if (boundary) {
                        setConfiguredType(dungeonId, world, baseX, baseY, baseZ, facing, x, y, z, caveMaterial(y));
                    }
                }
            }
        }
    }

    private void shapeOuterMound(World world, String dungeonId, int baseX, int baseY, int baseZ, Facing facing) {
        for (int z = -1; z <= 3; z++) {
            for (int x = -4; x <= 4; x++) {
                for (int y = -2; y <= 0; y++) {
                    if (Math.abs(x) + Math.max(0, z) > 7) {
                        continue;
                    }
                    setConfiguredType(dungeonId, world, baseX, baseY, baseZ, facing, x, y, z, moundMaterial());
                }
            }
        }
    }

    private void placeEntranceFrame(World world, String dungeonId, int baseX, int baseY, int baseZ, Facing facing) {
        for (int y = 0; y <= 4; y++) {
            setConfiguredType(dungeonId, world, baseX, baseY, baseZ, facing, -2, y, 0, Material.DEEPSLATE_BRICKS);
            setConfiguredType(dungeonId, world, baseX, baseY, baseZ, facing, 2, y, 0, Material.DEEPSLATE_BRICKS);
        }
        for (int x = -2; x <= 2; x++) {
            setConfiguredType(dungeonId, world, baseX, baseY, baseZ, facing, x, 4, 0, Material.POLISHED_DEEPSLATE);
        }

        setConfiguredType(dungeonId, world, baseX, baseY, baseZ, facing, -1, 2, 0, Material.CRYING_OBSIDIAN);
        setConfiguredType(dungeonId, world, baseX, baseY, baseZ, facing, 1, 2, 0, Material.CRYING_OBSIDIAN);
        setConfiguredType(dungeonId, world, baseX, baseY, baseZ, facing, 0, 0, -1, Material.RESPAWN_ANCHOR);

        registerTrigger(dungeonId, world, baseX, baseY, baseZ, facing, -2, 1, 0);
        registerTrigger(dungeonId, world, baseX, baseY, baseZ, facing, 2, 1, 0);
        registerTrigger(dungeonId, world, baseX, baseY, baseZ, facing, 0, 0, 0);
        registerTrigger(dungeonId, world, baseX, baseY, baseZ, facing, 0, 1, 0);
    }

    private void placePortalDecor(World world, String dungeonId, int baseX, int baseY, int baseZ, Facing facing) {
        setConfiguredType(dungeonId, world, baseX, baseY, baseZ, facing, -3, 0, 0, Material.SOUL_CAMPFIRE);
        setConfiguredType(dungeonId, world, baseX, baseY, baseZ, facing, 3, 0, 0, Material.SOUL_CAMPFIRE);
        setConfiguredType(dungeonId, world, baseX, baseY, baseZ, facing, -1, 3, 1, Material.SOUL_LANTERN);
        setConfiguredType(dungeonId, world, baseX, baseY, baseZ, facing, 1, 3, 1, Material.SOUL_LANTERN);
        setConfiguredType(dungeonId, world, baseX, baseY, baseZ, facing, 0, 3, 0, Material.CHISELED_DEEPSLATE);
    }

    private void registerTriggerVolume(String dungeonId, World world, int baseX, int baseY, int baseZ, Facing facing) {
        for (int z = -1; z <= 1; z++) {
            for (int x = -2; x <= 2; x++) {
                for (int y = 0; y <= 3; y++) {
                    registerTrigger(dungeonId, world, baseX, baseY, baseZ, facing, x, y, z);
                }
            }
        }
    }

    private void registerTrigger(
        String dungeonId,
        World world,
        int baseX,
        int baseY,
        int baseZ,
        Facing facing,
        int localX,
        int localY,
        int localZ
    ) {
        Block block = blockAt(world, baseX, baseY, baseZ, facing, localX, localY, localZ);
        triggerBlocks.put(key(block), dungeonId);
    }

    private String findNearestPortal(Location location, double maxDistanceSquared) {
        if (location == null || location.getWorld() == null) {
            return null;
        }
        String nearestId = null;
        double nearestDistance = maxDistanceSquared;
        for (Map.Entry<String, Location> entry : portalCenters.entrySet()) {
            Location portal = entry.getValue();
            if (portal == null || portal.getWorld() == null) {
                continue;
            }
            if (!portal.getWorld().getUID().equals(location.getWorld().getUID())) {
                continue;
            }
            double distance = portal.distanceSquared(location);
            if (distance <= nearestDistance) {
                nearestDistance = distance;
                nearestId = entry.getKey();
            }
        }
        return nearestId;
    }

    private void startFxTask() {
        if (fxTaskId != -1) {
            return;
        }
        fxTaskId = Bukkit.getScheduler().scheduleSyncRepeatingTask(plugin, () -> {
            fxTicks++;
            if (fxTicks % 10L == 0L) {
                tickContestedWorldPortals();
            }
            Collection<Location> centers = collectAllPortalCenters();
            for (Location center : centers) {
                if (center == null || center.getWorld() == null) {
                    continue;
                }
                World world = center.getWorld();
                world.spawnParticle(Particle.PORTAL, center.clone().add(0.0, 1.1, 0.0), 18, 0.9, 1.2, 0.9, 0.06);
                world.spawnParticle(Particle.SOUL, center.clone().add(0.0, 0.6, 0.0), 8, 0.5, 0.8, 0.5, 0.01);
                world.spawnParticle(Particle.SMOKE, center.clone().add(0.0, 0.2, 0.0), 4, 0.6, 0.4, 0.6, 0.01);
                if (fxTicks % 20L == 0L) {
                    world.playSound(center, Sound.BLOCK_RESPAWN_ANCHOR_AMBIENT, 0.45f, 1.0f);
                }
            }
        }, 20L, 10L);
    }

    private Collection<Location> collectAllPortalCenters() {
        List<Location> centers = new ArrayList<>(portalCenters.values());
        for (ContestedWorldPortal portal : contestedPortals.values()) {
            if (portal != null && portal.center != null) {
                centers.add(portal.center);
            }
        }
        centers.addAll(sessionExitCenters.values());
        return centers;
    }

    private void tickContestedWorldPortals() {
        long now = System.currentTimeMillis();

        for (ContestedWorldPortal portal : new ArrayList<>(contestedPortals.values())) {
            if (portal == null) {
                continue;
            }
            if (portal.reservedSessionId == null && now >= portal.expiresAt) {
                removeContestedPortal(portal.portalId, true);
                continue;
            }
            if (portal.reservedSessionId == null) {
                continue;
            }

            DungeonSession session = dungeonManager.getSession(portal.reservedSessionId);
            if (session == null || session.isCompleted() || session.isFailed()) {
                removeContestedPortal(portal.portalId, true);
                continue;
            }

            if (session.isEncounterStarted()) {
                removeContestedPortal(portal.portalId, true);
                continue;
            }

            if (!session.allExpectedPlayersInside()) {
                portal.countdownStartedAt = -1L;
                portal.lastCountdownSecond = Integer.MIN_VALUE;
                continue;
            }

            if (portal.countdownStartedAt <= 0L) {
                portal.countdownStartedAt = now;
                for (UUID playerId : session.getPlayers()) {
                    Player online = Bukkit.getPlayer(playerId);
                    if (online != null) {
                        online.sendMessage("Â§dParty complete. Dungeon starts in 30 seconds...");
                    }
                }
            }

            long remainingMs = CONTESTED_START_DELAY_MS - (now - portal.countdownStartedAt);
            int remainingSeconds = (int) Math.ceil(Math.max(0L, remainingMs) / 1000.0D);
            if (remainingSeconds != portal.lastCountdownSecond) {
                sendCountdownOverlay(session, remainingSeconds);
                portal.lastCountdownSecond = remainingSeconds;
            }

            if (remainingMs <= 0L) {
                boolean started = dungeonManager.startPendingEncounter(session.getSessionId());
                if (started) {
                    removeContestedPortal(portal.portalId, true);
                } else {
                    portal.countdownStartedAt = -1L;
                    portal.lastCountdownSecond = Integer.MIN_VALUE;
                }
            }
        }

        spawnContestedPortalsIfNeeded();
    }

    private void spawnContestedPortalsIfNeeded() {
        Map<DungeonType, List<DungeonDefinition>> definitionsByType = collectType1Definitions();
        if (definitionsByType.isEmpty()) {
            return;
        }

        List<Player> onlinePlayers = new ArrayList<>();
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (!online.isOnline()) continue;
            if (online.getWorld() == null) continue;
            if (dungeonManager.isDungeonInstanceWorld(online.getWorld())) continue;
            if (isLocationProtectedCityZone(online.getLocation())) continue;
            onlinePlayers.add(online);
        }
        if (onlinePlayers.isEmpty()) {
            return;
        }

        int target = Math.max(CONTESTED_TARGET_MIN, onlinePlayers.size() * CONTESTED_TARGET_PER_PLAYER);
        target = Math.min(target, CONTESTED_TARGET_MAX);
        if (contestedPortals.size() >= target) {
            return;
        }

        int attempts = Math.max(4, target * 3);
        while (contestedPortals.size() < target && attempts-- > 0) {
            if (!trySpawnContestedPortal(definitionsByType, onlinePlayers)) {
                continue;
            }
        }
    }

    private Map<DungeonType, List<DungeonDefinition>> collectType1Definitions() {
        Map<DungeonType, List<DungeonDefinition>> byType = new EnumMap<>(DungeonType.class);
        for (DungeonType type : DungeonType.values()) {
            if (type == DungeonType.CORRUPTED) continue; // CORRUPTED is not an open-world portal type
            List<DungeonDefinition> defs = dungeonManager.getDefinitionsByType(type);
            if (!defs.isEmpty()) {
                byType.put(type, defs);
            }
        }
        return byType;
    }

    private boolean trySpawnContestedPortal(Map<DungeonType, List<DungeonDefinition>> definitionsByType, List<Player> onlinePlayers) {
        if (definitionsByType.isEmpty() || onlinePlayers.isEmpty()) {
            return false;
        }
        Player anchor = onlinePlayers.get(ThreadLocalRandom.current().nextInt(onlinePlayers.size()));
        Location spawnLocation = pickContestedSpawnLocation(anchor);
        if (spawnLocation == null) {
            return false;
        }
        DungeonType spawnType = resolveType1DungeonType(spawnLocation);
        if (spawnType == null) {
            return false;
        }
        List<DungeonDefinition> candidates = definitionsByType.get(spawnType);
        if ((candidates == null || candidates.isEmpty()) && spawnType != DungeonType.CONTESTED) {
            candidates = definitionsByType.get(DungeonType.CONTESTED);
        }
        if (candidates == null || candidates.isEmpty()) {
            return false;
        }
        DungeonDefinition definition = candidates.get(ThreadLocalRandom.current().nextInt(candidates.size()));

        UUID portalId = UUID.randomUUID();
        ZoneType originZone = resolveZoneType(spawnLocation);
        ContestedWorldPortal portal = new ContestedWorldPortal(
            portalId,
            definition.getId(),
            spawnLocation,
            System.currentTimeMillis(),
            System.currentTimeMillis() + CONTESTED_PORTAL_LIFETIME_MS,
            originZone
        );
        if (!buildContestedPortal(portal)) {
            removeContestedPortal(portalId, true);
            return false;
        }

        contestedPortals.put(portalId, portal);
        return true;
    }

    private Location pickContestedSpawnLocation(Player anchor) {
        if (anchor == null || anchor.getWorld() == null) {
            return null;
        }
        World world = anchor.getWorld();

        for (int attempt = 0; attempt < 24; attempt++) {
            int chunkDx = ThreadLocalRandom.current().nextInt(-CONTESTED_NEARBY_CHUNK_RADIUS, CONTESTED_NEARBY_CHUNK_RADIUS + 1);
            int chunkDz = ThreadLocalRandom.current().nextInt(-CONTESTED_NEARBY_CHUNK_RADIUS, CONTESTED_NEARBY_CHUNK_RADIUS + 1);
            if (chunkDx == 0 && chunkDz == 0) {
                continue;
            }

            int chunkX = anchor.getLocation().getChunk().getX() + chunkDx;
            int chunkZ = anchor.getLocation().getChunk().getZ() + chunkDz;
            int blockX = (chunkX << 4) + ThreadLocalRandom.current().nextInt(2, 14);
            int blockZ = (chunkZ << 4) + ThreadLocalRandom.current().nextInt(2, 14);
            int blockY = Math.max(world.getHighestBlockYAt(blockX, blockZ) + 1, world.getMinHeight() + 2);

            Location candidate = new Location(
                world,
                blockX + 0.5D,
                blockY,
                blockZ + 0.5D,
                ThreadLocalRandom.current().nextFloat() * 360.0F,
                0.0F
            );
            if (!isSpawnLocationSafe(candidate)) {
                continue;
            }
            if (!hasNearbyPlayerInAdjacentChunks(candidate, CONTESTED_NEARBY_CHUNK_RADIUS)) {
                continue;
            }
            if (isLocationProtectedCityZone(candidate)) {
                continue;
            }
            if (isPortalTooClose(candidate)) {
                continue;
            }
            return candidate;
        }
        return null;
    }

    private DungeonType resolveType1DungeonType(Location location) {
        ZoneType zoneType = resolveZoneType(location);
        if (zoneType == null) return DungeonType.CONTESTED;
        return switch (zoneType) {
            case INTRAMUROS -> null; // no portals inside protected city
            case SAFE, CONTESTED -> DungeonType.CONTESTED;
            case DANGEROUS -> DungeonType.DANGEROUS;
            case BLACK -> DungeonType.BLACK;
        };
    }

    private boolean isLocationProtectedCityZone(Location location) {
        ZoneType zoneType = resolveZoneType(location);
        return zoneType == ZoneType.INTRAMUROS;
    }

    private ZoneType resolveZoneType(Location location) {
        if (location == null || location.getWorld() == null) {
            return null;
        }
        WalhallaZonesPlugin zonesPlugin = (WalhallaZonesPlugin) Bukkit.getPluginManager().getPlugin("WalhallaZones");
        if (zonesPlugin == null || !zonesPlugin.isEnabled()) {
            return null;
        }
        var zone = zonesPlugin.getZoneManager().getZone(location);
        return zone != null ? zone.getType() : null;
    }

    private boolean isSpawnLocationSafe(Location location) {
        if (location == null || location.getWorld() == null) {
            return false;
        }
        Block feet = location.getBlock();
        Block head = location.clone().add(0.0, 1.0, 0.0).getBlock();
        Block below = location.clone().add(0.0, -1.0, 0.0).getBlock();
        return below.getType().isSolid() && feet.isPassable() && head.isPassable();
    }

    private boolean hasNearbyPlayerInAdjacentChunks(Location center, int chunkRadius) {
        if (center == null || center.getWorld() == null) {
            return false;
        }
        int maxDistanceBlocks = Math.max(1, chunkRadius) * 16;
        double maxDistanceSq = maxDistanceBlocks * maxDistanceBlocks;
        for (Player player : center.getWorld().getPlayers()) {
            if (player.getLocation().distanceSquared(center) <= maxDistanceSq) {
                return true;
            }
        }
        return false;
    }

    private boolean isPortalTooClose(Location candidate) {
        for (Location center : portalCenters.values()) {
            if (center != null
                && center.getWorld() != null
                && candidate.getWorld() != null
                && center.getWorld().getUID().equals(candidate.getWorld().getUID())
                && center.distanceSquared(candidate) < CONTESTED_MIN_PORTAL_DISTANCE_SQ) {
                return true;
            }
        }
        for (ContestedWorldPortal portal : contestedPortals.values()) {
            if (portal == null || portal.center == null || portal.center.getWorld() == null) {
                continue;
            }
            if (candidate.getWorld() != null
                && portal.center.getWorld().getUID().equals(candidate.getWorld().getUID())
                && portal.center.distanceSquared(candidate) < CONTESTED_MIN_PORTAL_DISTANCE_SQ) {
                return true;
            }
        }
        return false;
    }

    private UUID resolveContestedPortal(Block clickedBlock, Player player) {
        if (clickedBlock != null) {
            UUID fromBlock = contestedTriggerBlocks.get(key(clickedBlock));
            if (fromBlock != null) {
                return fromBlock;
            }
            return findNearestContestedPortal(clickedBlock.getLocation(), INTERACT_FALLBACK_DISTANCE_SQ);
        }
        return findNearestContestedPortal(player.getLocation(), INTERACT_PLAYER_DISTANCE_SQ);
    }

    private UUID findNearestContestedPortal(Location location, double maxDistanceSquared) {
        if (location == null || location.getWorld() == null) {
            return null;
        }
        UUID nearestId = null;
        double nearestDistance = maxDistanceSquared;
        for (ContestedWorldPortal portal : contestedPortals.values()) {
            if (portal == null || portal.center == null || portal.center.getWorld() == null) {
                continue;
            }
            if (!portal.center.getWorld().getUID().equals(location.getWorld().getUID())) {
                continue;
            }
            double distance = portal.center.distanceSquared(location);
            if (distance <= nearestDistance) {
                nearestDistance = distance;
                nearestId = portal.portalId;
            }
        }
        return nearestId;
    }

    private Location findNearestSessionExitCenter(Location location, double maxDistanceSquared) {
        if (location == null || location.getWorld() == null) {
            return null;
        }
        Location nearest = null;
        double nearestDistance = maxDistanceSquared;
        for (Location center : sessionExitCenters.values()) {
            if (center == null || center.getWorld() == null) {
                continue;
            }
            if (!center.getWorld().getUID().equals(location.getWorld().getUID())) {
                continue;
            }
            double distance = center.distanceSquared(location);
            if (distance <= nearestDistance) {
                nearestDistance = distance;
                nearest = center;
            }
        }
        return nearest;
    }

    private boolean handleContestedPortalInteract(Player player, UUID portalId) {
        if (!activatingContestedPortals.add(portalId)) {
            player.sendActionBar(Component.text("Portal busy...", NamedTextColor.GRAY));
            return true;
        }
        try {
        ContestedWorldPortal portal = contestedPortals.get(portalId);
        if (portal == null) {
            return false;
        }

        if (isCoolingDown(player.getUniqueId())) {
            player.sendActionBar(Component.text("Portal charging...", NamedTextColor.GRAY));
            return true;
        }
        setCooldown(player.getUniqueId());

        if (portal.reservedSessionId == null) {
            List<Player> party = dungeonManager.resolvePartyMembers(player);
            DungeonManager.PendingSessionResult created = dungeonManager.createPendingWorldSession(portal.dungeonId, party, portal.originZone);
            if (created.result() != DungeonManager.StartResult.OK || created.sessionId() == null) {
                switch (created.result()) {
                    case DUNGEON_NOT_FOUND -> player.sendMessage("\u00A7cUnknown dungeon: " + portal.dungeonId);
                    case WORLD_NOT_FOUND -> player.sendMessage("\u00A7cDungeon world is not loaded. Ask an admin to run /dungeon worldcheck.");
                    case ALREADY_IN_DUNGEON -> player.sendMessage("\u00A7cA party member is already in a dungeon.");
                    case NOT_ENOUGH_PLAYERS -> player.sendMessage("\u00A7cYour party does not meet this dungeon's requirements.");
                    case TOO_MANY_PLAYERS -> player.sendMessage("\u00A7cYour party is too large for this dungeon.");
                    case NO_KEY, OK -> player.sendMessage("\u00A7cCould not reserve this portal right now.");
                }
                return true;
            }
            portal.reservedSessionId = created.sessionId();
            portal.allowedPlayers.clear();
            for (Player member : party) {
                portal.allowedPlayers.add(member.getUniqueId());
            }
            player.sendMessage("\u00A7dPortal reserved for your party. Everyone must enter to begin.");
        }

        if (!portal.allowedPlayers.contains(player.getUniqueId())) {
            player.sendMessage("\u00A7cThis portal is reserved by another party.");
            return true;
        }

        boolean entered = dungeonManager.enterPendingSession(portal.reservedSessionId, player);
        if (!entered) {
            player.sendMessage("\u00A7cYou cannot enter this dungeon right now.");
            return true;
        }

        player.playSound(player.getLocation(), Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, 0.8f, 1.2f);
        player.sendActionBar(Component.text("Entering " + portal.dungeonId + "...", NamedTextColor.AQUA));
        DungeonSession session = dungeonManager.getSession(portal.reservedSessionId);
        if (session == null) {
            return true;
        }

        int inside = session.getPlayers().size();
        int expected = session.getExpectedPlayers().size();
        if (inside < expected) {
            player.sendMessage("\u00A77Waiting for party: \u00A7e" + inside + "\u00A77/\u00A7e" + expected + "\u00A77 inside.");
            return true;
        }

        if (portal.countdownStartedAt <= 0L) {
            portal.countdownStartedAt = System.currentTimeMillis();
            portal.lastCountdownSecond = Integer.MIN_VALUE;
            for (UUID playerId : session.getPlayers()) {
                Player online = Bukkit.getPlayer(playerId);
                if (online != null) {
                    online.sendMessage("\u00A7dAll party members are inside. Dungeon starts in 30 seconds.");
                }
            }
        }
        return true;
        } finally {
            activatingContestedPortals.remove(portalId);
        }
    }

    private boolean handleSessionExitInteract(Player player, UUID sessionId) {
        if (!dungeonManager.isPlayerInSession(sessionId, player.getUniqueId())) {
            player.sendMessage("\u00A7cThis exit portal is not linked to your dungeon run.");
            return true;
        }
        if (dungeonManager.exitPlayer(player)) {
            player.playSound(player.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 0.7f, 1.1f);
            player.sendMessage("\u00A7aYou left the dungeon.");
        } else {
            player.sendMessage("\u00A7cCould not leave dungeon right now.");
        }
        return true;
    }

    private void sendCountdownOverlay(DungeonSession session, int secondsRemaining) {
        if (session == null) {
            return;
        }
        DungeonDefinition definition = session.getDef();
        int mobs = Math.max(1, dungeonManager.getEncounterObjectiveTarget(session));
        String title = "\u00A7d" + definition.getDisplayName();
        String subtitle = "\u00A77Start in \u00A7f" + secondsRemaining + "s \u00A78| \u00A77Objective \u00A7f" + mobs + " mobs + boss";
        String rewardLine = "\u00A7eReward: \u00A7f" + definition.getType().baseWcoin
            + " WCOIN \u00A78+ \u00A7b" + definition.getType().baseTokens + " tokens";

        for (UUID playerId : session.getPlayers()) {
            Player online = Bukkit.getPlayer(playerId);
            if (online == null) {
                continue;
            }
            online.sendTitle(title, subtitle, 0, 25, 0);
            online.sendActionBar(Component.text(rewardLine));
        }
    }

    public void ensureSessionEntryReturnPortal(UUID sessionId, Location entry) {
        buildSessionExitPortal(sessionId, entry, false);
    }

    public void openSessionVictoryPortal(UUID sessionId, Location entry) {
        buildSessionExitPortal(sessionId, entry, true);
    }

    public void unregisterSessionPortals(UUID sessionId) {
        sessionExitTriggerBlocks.entrySet().removeIf(entry -> sessionId.equals(entry.getValue()));
        restoreTrackedBlocks(sessionId, sessionExitOriginalBlocks, sessionExitTrackedBlocks);
        sessionExitCenters.remove(sessionId);
    }

    private void buildSessionExitPortal(UUID sessionId, Location anchor, boolean victoryPortal) {
        if (sessionId == null || anchor == null || anchor.getWorld() == null) {
            return;
        }
        World world = anchor.getWorld();
        Facing facing = Facing.fromYaw(anchor.getYaw());
        int baseX = anchor.getBlockX();
        int baseY = anchor.getBlockY();
        int baseZ = anchor.getBlockZ();
        int localZ = victoryPortal ? 6 : -3;

        for (int x = -1; x <= 1; x++) {
            for (int y = 0; y <= 3; y++) {
                boolean frame = Math.abs(x) == 1 || y == 3;
                Material material = frame ? Material.CRYING_OBSIDIAN : Material.AIR;
                setSessionTrackedType(sessionId, world, baseX, baseY, baseZ, facing, x, y, localZ, material);
            }
            setSessionTrackedType(sessionId, world, baseX, baseY, baseZ, facing, x, -1, localZ, Material.POLISHED_DEEPSLATE);
        }
        setSessionTrackedType(sessionId, world, baseX, baseY, baseZ, facing, 0, 0, localZ, Material.RESPAWN_ANCHOR);
        setSessionTrackedType(sessionId, world, baseX, baseY, baseZ, facing, -2, 0, localZ, Material.SOUL_CAMPFIRE);
        setSessionTrackedType(sessionId, world, baseX, baseY, baseZ, facing, 2, 0, localZ, Material.SOUL_CAMPFIRE);

        for (int x = -1; x <= 1; x++) {
            for (int y = 0; y <= 3; y++) {
                registerSessionExitTrigger(sessionId, world, baseX, baseY, baseZ, facing, x, y, localZ);
            }
        }
        sessionExitCenters.put(sessionId, blockToLocation(world, baseX, baseY, baseZ, facing, 0, 1, localZ));
    }

    private void registerSessionExitTrigger(
        UUID sessionId,
        World world,
        int baseX,
        int baseY,
        int baseZ,
        Facing facing,
        int localX,
        int localY,
        int localZ
    ) {
        Block block = blockAt(world, baseX, baseY, baseZ, facing, localX, localY, localZ);
        sessionExitTriggerBlocks.put(key(block), sessionId);
    }

    private boolean buildContestedPortal(ContestedWorldPortal portal) {
        if (portal == null || portal.center == null || portal.center.getWorld() == null) {
            return false;
        }
        World world = portal.center.getWorld();
        Facing facing = Facing.fromYaw(portal.center.getYaw());
        int baseX = portal.center.getBlockX();
        int baseY = portal.center.getBlockY();
        int baseZ = portal.center.getBlockZ();

        for (int z = -1; z <= 2; z++) {
            for (int x = -2; x <= 2; x++) {
                for (int y = -2; y <= 4; y++) {
                    boolean inner = Math.abs(x) <= 1 && y >= 0 && y <= 3 && z >= 0 && z <= 1;
                    Material material = inner
                        ? Material.AIR
                        : (y <= -1 ? Material.COBBLED_DEEPSLATE : Material.DEEPSLATE_BRICKS);
                    setContestedTrackedType(portal.portalId, world, baseX, baseY, baseZ, facing, x, y, z, material);
                }
            }
        }

        for (int y = 0; y <= 3; y++) {
            setContestedTrackedType(portal.portalId, world, baseX, baseY, baseZ, facing, -1, y, 0, Material.CRYING_OBSIDIAN);
            setContestedTrackedType(portal.portalId, world, baseX, baseY, baseZ, facing, 1, y, 0, Material.CRYING_OBSIDIAN);
        }
        for (int x = -1; x <= 1; x++) {
            setContestedTrackedType(portal.portalId, world, baseX, baseY, baseZ, facing, x, 3, 0, Material.CRYING_OBSIDIAN);
        }

        setContestedTrackedType(portal.portalId, world, baseX, baseY, baseZ, facing, 0, 0, 0, Material.RESPAWN_ANCHOR);
        setContestedTrackedType(portal.portalId, world, baseX, baseY, baseZ, facing, -2, 0, 0, Material.SOUL_CAMPFIRE);
        setContestedTrackedType(portal.portalId, world, baseX, baseY, baseZ, facing, 2, 0, 0, Material.SOUL_CAMPFIRE);

        for (int z = -1; z <= 1; z++) {
            for (int x = -1; x <= 1; x++) {
                for (int y = 0; y <= 3; y++) {
                    registerContestedTrigger(portal.portalId, world, baseX, baseY, baseZ, facing, x, y, z);
                }
            }
        }

        return true;
    }

    private void registerContestedTrigger(
        UUID portalId,
        World world,
        int baseX,
        int baseY,
        int baseZ,
        Facing facing,
        int localX,
        int localY,
        int localZ
    ) {
        Block block = blockAt(world, baseX, baseY, baseZ, facing, localX, localY, localZ);
        contestedTriggerBlocks.put(key(block), portalId);
    }

    private void setContestedTrackedType(
        UUID portalId,
        World world,
        int baseX,
        int baseY,
        int baseZ,
        Facing facing,
        int localX,
        int localY,
        int localZ,
        Material material
    ) {
        setTrackedType(portalId, contestedPortalOriginalBlocks, contestedPortalTrackedBlocks,
            world, baseX, baseY, baseZ, facing, localX, localY, localZ, material);
    }

    private void setSessionTrackedType(
        UUID sessionId,
        World world,
        int baseX,
        int baseY,
        int baseZ,
        Facing facing,
        int localX,
        int localY,
        int localZ,
        Material material
    ) {
        setTrackedType(sessionId, sessionExitOriginalBlocks, sessionExitTrackedBlocks,
            world, baseX, baseY, baseZ, facing, localX, localY, localZ, material);
    }

    private void setTrackedType(
        UUID ownerId,
        Map<UUID, Map<BlockKey, Material>> originals,
        Map<UUID, Set<BlockKey>> tracked,
        World world,
        int baseX,
        int baseY,
        int baseZ,
        Facing facing,
        int localX,
        int localY,
        int localZ,
        Material material
    ) {
        Block block = blockAt(world, baseX, baseY, baseZ, facing, localX, localY, localZ);
        BlockKey key = key(block);
        originals.computeIfAbsent(ownerId, ignored -> new HashMap<>()).putIfAbsent(key, block.getType());
        tracked.computeIfAbsent(ownerId, ignored -> new HashSet<>()).add(key);
        block.setType(material, false);
    }

    private void restoreTrackedBlocks(
        UUID ownerId,
        Map<UUID, Map<BlockKey, Material>> originals,
        Map<UUID, Set<BlockKey>> tracked
    ) {
        Map<BlockKey, Material> original = originals.remove(ownerId);
        Set<BlockKey> keys = tracked.remove(ownerId);
        if (keys == null) {
            return;
        }
        for (BlockKey key : keys) {
            World world = Bukkit.getWorld(key.worldId);
            if (world == null) {
                continue;
            }
            Material restoreTo = original != null ? original.getOrDefault(key, Material.AIR) : Material.AIR;
            world.getBlockAt(key.x, key.y, key.z).setType(restoreTo, false);
        }
    }

    private void removeContestedPortal(UUID portalId, boolean restoreBlocks) {
        contestedPortals.remove(portalId);
        contestedTriggerBlocks.entrySet().removeIf(entry -> portalId.equals(entry.getValue()));
        if (restoreBlocks) {
            restoreTrackedBlocks(portalId, contestedPortalOriginalBlocks, contestedPortalTrackedBlocks);
        } else {
            contestedPortalOriginalBlocks.remove(portalId);
            contestedPortalTrackedBlocks.remove(portalId);
        }
    }

    private void clearContestedPortals() {
        for (UUID portalId : new ArrayList<>(contestedPortals.keySet())) {
            removeContestedPortal(portalId, true);
        }
        contestedPortals.clear();
        contestedTriggerBlocks.clear();
        contestedPortalOriginalBlocks.clear();
        contestedPortalTrackedBlocks.clear();
    }

    private void clearSessionExitPortals() {
        for (UUID sessionId : new ArrayList<>(sessionExitTrackedBlocks.keySet())) {
            unregisterSessionPortals(sessionId);
        }
        sessionExitTriggerBlocks.clear();
        sessionExitOriginalBlocks.clear();
        sessionExitTrackedBlocks.clear();
        sessionExitCenters.clear();
    }

    private boolean isCoolingDown(UUID playerId) {
        Long lastUse = activationCooldown.get(playerId);
        return lastUse != null && (System.currentTimeMillis() - lastUse) < ACTIVATION_COOLDOWN_MS;
    }

    private void setCooldown(UUID playerId) {
        activationCooldown.put(playerId, System.currentTimeMillis());
    }

    private BlockKey key(Block block) {
        return new BlockKey(block.getWorld().getUID(), block.getX(), block.getY(), block.getZ());
    }

    private Location blockToLocation(
        World world,
        int baseX,
        int baseY,
        int baseZ,
        Facing facing,
        int localX,
        int localY,
        int localZ
    ) {
        int x = baseX + (localX * facing.rightX) + (localZ * facing.forwardX);
        int y = baseY + localY;
        int z = baseZ + (localX * facing.rightZ) + (localZ * facing.forwardZ);
        return new Location(world, x + 0.5, y + 0.5, z + 0.5);
    }

    private Block blockAt(
        World world,
        int baseX,
        int baseY,
        int baseZ,
        Facing facing,
        int localX,
        int localY,
        int localZ
    ) {
        int x = baseX + (localX * facing.rightX) + (localZ * facing.forwardX);
        int y = baseY + localY;
        int z = baseZ + (localX * facing.rightZ) + (localZ * facing.forwardZ);
        return world.getBlockAt(x, y, z);
    }

    private void setConfiguredType(
        String dungeonId,
        World world,
        int baseX,
        int baseY,
        int baseZ,
        Facing facing,
        int localX,
        int localY,
        int localZ,
        Material material
    ) {
        Block block = blockAt(world, baseX, baseY, baseZ, facing, localX, localY, localZ);
        BlockKey key = key(block);
        configuredPortalOriginalBlocks
            .computeIfAbsent(dungeonId, ignored -> new HashMap<>())
            .putIfAbsent(key, block.getType());
        configuredPortalTrackedBlocks
            .computeIfAbsent(dungeonId, ignored -> new HashSet<>())
            .add(key);
        block.setType(material, false);
    }

    private void restoreConfiguredPortalBlocks(String dungeonId) {
        Set<BlockKey> tracked = configuredPortalTrackedBlocks.remove(dungeonId);
        Map<BlockKey, Material> original = configuredPortalOriginalBlocks.remove(dungeonId);
        if (tracked == null || tracked.isEmpty()) {
            return;
        }
        for (BlockKey key : tracked) {
            World world = Bukkit.getWorld(key.worldId);
            if (world == null) {
                continue;
            }
            Material restoreTo = original != null ? original.getOrDefault(key, Material.AIR) : Material.AIR;
            world.getBlockAt(key.x, key.y, key.z).setType(restoreTo, false);
        }
    }

    private Material floorMaterial(int depth) {
        if (depth <= 1) {
            return Material.COBBLED_DEEPSLATE;
        }
        return depth % 2 == 0 ? Material.POLISHED_DEEPSLATE : Material.DEEPSLATE_TILES;
    }

    private Material caveMaterial(int y) {
        Material[] high = {Material.DEEPSLATE_BRICKS, Material.TUFF_BRICKS, Material.COBBLED_DEEPSLATE};
        Material[] low = {Material.STONE, Material.ANDESITE, Material.COBBLESTONE, Material.MOSSY_COBBLESTONE};
        Material[] pool = y <= 0 ? low : high;
        return pool[ThreadLocalRandom.current().nextInt(pool.length)];
    }

    private Material moundMaterial() {
        Material[] pool = {Material.STONE, Material.ANDESITE, Material.COARSE_DIRT, Material.COBBLESTONE};
        return pool[ThreadLocalRandom.current().nextInt(pool.length)];
    }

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

        private static Facing fromYaw(float yaw) {
            float normalized = yaw % 360.0f;
            if (normalized < 0.0f) {
                normalized += 360.0f;
            }
            if (normalized >= 45.0f && normalized < 135.0f) {
                return WEST;
            }
            if (normalized >= 135.0f && normalized < 225.0f) {
                return NORTH;
            }
            if (normalized >= 225.0f && normalized < 315.0f) {
                return EAST;
            }
            return SOUTH;
        }
    }

    private static final class ContestedWorldPortal {
        private final UUID portalId;
        private final String dungeonId;
        private final Location center;
        private final long createdAt;
        private final long expiresAt;
        private final ZoneType originZone; // zone where this portal spawned — determines loot/death rules
        private final Set<UUID> allowedPlayers = new HashSet<>();
        private UUID reservedSessionId;
        private long countdownStartedAt = -1L;
        private int lastCountdownSecond = Integer.MIN_VALUE;

        private ContestedWorldPortal(UUID portalId, String dungeonId, Location center, long createdAt, long expiresAt, ZoneType originZone) {
            this.portalId = portalId;
            this.dungeonId = dungeonId;
            this.center = center;
            this.createdAt = createdAt;
            this.expiresAt = expiresAt;
            this.originZone = originZone;
        }
    }

    private static final class BlockKey {
        private final UUID worldId;
        private final int x;
        private final int y;
        private final int z;

        private BlockKey(UUID worldId, int x, int y, int z) {
            this.worldId = worldId;
            this.x = x;
            this.y = y;
            this.z = z;
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) {
                return true;
            }
            if (!(obj instanceof BlockKey other)) {
                return false;
            }
            return x == other.x && y == other.y && z == other.z && worldId.equals(other.worldId);
        }

        @Override
        public int hashCode() {
            int result = worldId.hashCode();
            result = 31 * result + x;
            result = 31 * result + y;
            result = 31 * result + z;
            return result;
        }

        @Override
        public String toString() {
            return worldId + ":" + x + "," + y + "," + z;
        }
    }
}
