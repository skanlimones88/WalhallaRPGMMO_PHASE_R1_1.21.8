package walhalla.mmo.dungeons;

import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.extent.clipboard.Clipboard;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardFormat;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardFormats;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardReader;
import com.sk89q.worldedit.function.operation.Operation;
import com.sk89q.worldedit.function.operation.Operations;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.session.ClipboardHolder;
import com.sk89q.worldedit.util.SideEffectSet;
import org.bukkit.Bukkit;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.WorldType;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import walhalla.mmo.dungeons.model.DungeonDefinition;
import walhalla.mmo.dungeons.world.VoidDungeonChunkGenerator;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.logging.Level;

public final class Type3TowerManager {

    private static final String ROOT = "type3.towers";
    private static final String EXIT_MENU_TITLE = "§0Tower Exit";
    private static final int EXIT_MENU_CONFIRM_SLOT = 2;
    private static final int EXIT_MENU_CANCEL_SLOT = 6;
    private static final String DEFAULT_INSTANCE_WORLD = "walhalla_dungeons_tower_instances";
    private static final int INSTANCE_BASE_X = 9400;
    private static final int INSTANCE_BASE_Z = 9400;
    private static final int INSTANCE_GRID_SPACING = 320;
    private static final int INSTANCE_GRID_WIDTH = 24;
    private static final int INSTANCE_SLOT_COUNT = INSTANCE_GRID_WIDTH * INSTANCE_GRID_WIDTH;
    private static final int INSTANCE_ENTRY_Y = 78;
    private static final int INSTANCE_SLOT_HALF_SPACING = (INSTANCE_GRID_SPACING / 2) - 4;
    private static final int MIN_STAGE_SPAWN_RADIUS = 8;
    private static final int DEFAULT_STAGE_SPAWN_RADIUS = 24;
    private static final int MAX_STAGE_SPAWN_RADIUS = 96;
    private static final int MOB_NODE_RANDOM_RADIUS = 4;
    private static final boolean DEFAULT_STAGE_PASTE_IGNORE_AIR = true;
    private static final int DEFAULT_STAGE_PASTE_VOLUME_HARD_LIMIT = 2_500_000;
    private static final int DEFAULT_STAGE_PASTE_BLOCKS_PER_TICK = 8_000;
    private static final long DEFAULT_STAGE_PASTE_MAX_MILLIS_PER_TICK = 8L;
    private static final int AUTO_DUPLICATE_STAGE_ORIGIN_VERTICAL_GAP = 64;
    private static final int DEFAULT_PRELOAD_STAGES_ON_ENTRY = 1;

    public record TowerAdminStatus(
        String towerId,
        String dungeonId,
        String world,
        boolean active,
        String runId,
        String phase,
        int players,
        int alivePlayers,
        long secondsToNextPhase,
        double entryX,
        double entryY,
        double entryZ
    ) {}

    public record TowerMapPasteResult(boolean success, String message) {}
    public record ActiveRunEditContext(
        String towerId,
        String dungeonId,
        String stageKey,
        Location stageOrigin,
        Location slotOrigin,
        boolean instancedRun
    ) {}

    private final JavaPlugin plugin;
    private final DungeonManager dungeonManager;
    private final TokenManager tokenManager;
    private final Type3TemplateRuntimeManager templateRuntimeManager;

    private final Map<String, TowerConfig> towersByDungeon = new ConcurrentHashMap<>();
    private final Map<UUID, TowerRun> runs = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> playerRun = new ConcurrentHashMap<>();
    private final Map<UUID, Location> playerReturn = new ConcurrentHashMap<>();
    private final Map<UUID, CorpseData> corpseByPlayer = new ConcurrentHashMap<>();
    private final Map<UUID, CorpseData> corpseByEntity = new ConcurrentHashMap<>();
    private final Map<UUID, TowerExitPrompt> exitPromptByPlayer = new ConcurrentHashMap<>();
    private final Map<UUID, Set<BlockKey>> runExitTriggers = new ConcurrentHashMap<>();
    private final Map<UUID, Map<BlockKey, Material>> runExitOriginalBlocks = new ConcurrentHashMap<>();
    private final Map<Integer, UUID> slotRun = new ConcurrentHashMap<>();
    private final NamespacedKey abandonItemKey;
    private volatile String activeInstanceWorldName = DEFAULT_INSTANCE_WORLD;
    private volatile boolean stagePasteIgnoreAir = DEFAULT_STAGE_PASTE_IGNORE_AIR;
    private volatile int stagePasteVolumeHardLimit = DEFAULT_STAGE_PASTE_VOLUME_HARD_LIMIT;
    private volatile int stagePasteBlocksPerTick = DEFAULT_STAGE_PASTE_BLOCKS_PER_TICK;
    private volatile long stagePasteMaxMillisPerTick = DEFAULT_STAGE_PASTE_MAX_MILLIS_PER_TICK;
    private volatile int preloadStagesOnEntry = DEFAULT_PRELOAD_STAGES_ON_ENTRY;
    private final AtomicInteger nextInstanceSlot = new AtomicInteger(0);

    private int tickTaskId = -1;

    public Type3TowerManager(JavaPlugin plugin, DungeonManager dungeonManager, TokenManager tokenManager) {
        this.plugin = plugin;
        this.dungeonManager = dungeonManager;
        this.tokenManager = tokenManager;
        this.templateRuntimeManager = new Type3TemplateRuntimeManager(plugin);
        this.abandonItemKey = new NamespacedKey(plugin, "tower_abandon_item");
    }

    public void reload(FileConfiguration config) {
        shutdown();
        applyRuntimeSettings(config);
        towersByDungeon.clear();
        towersByDungeon.putAll(loadTowerConfigs(config));
        scheduleTickIfNeeded();
    }

    public void refreshRuntimeConfig(FileConfiguration config) {
        applyRuntimeSettings(config);
        towersByDungeon.clear();
        towersByDungeon.putAll(loadTowerConfigs(config));

        for (TowerRun run : new ArrayList<>(runs.values())) {
            if (run == null || run.tower == null) {
                continue;
            }
            TowerConfig refreshedTower = towersByDungeon.get(run.tower.dungeonId);
            if (refreshedTower == null) {
                closeRun(run, true, "Tower configuration changed. Run closed.");
                continue;
            }
            run.tower = refreshedTower;
        }

        scheduleTickIfNeeded();
    }

    private void applyRuntimeSettings(FileConfiguration config) {
        templateRuntimeManager.reload(config);
        activeInstanceWorldName = config.getString("type3.instance-world", DEFAULT_INSTANCE_WORLD);
        if (activeInstanceWorldName == null || activeInstanceWorldName.isBlank()) {
            activeInstanceWorldName = DEFAULT_INSTANCE_WORLD;
        }
        stagePasteIgnoreAir = config.getBoolean("type3.stage-paste-ignore-air", DEFAULT_STAGE_PASTE_IGNORE_AIR);
        stagePasteVolumeHardLimit = Math.max(100_000, config.getInt("type3.stage-paste-volume-hard-limit", DEFAULT_STAGE_PASTE_VOLUME_HARD_LIMIT));
        stagePasteBlocksPerTick = Math.max(250, config.getInt("type3.stage-paste-blocks-per-tick", DEFAULT_STAGE_PASTE_BLOCKS_PER_TICK));
        stagePasteMaxMillisPerTick = Math.max(1L, config.getLong("type3.stage-paste-max-millis-per-tick", DEFAULT_STAGE_PASTE_MAX_MILLIS_PER_TICK));
        preloadStagesOnEntry = Math.max(1, config.getInt("type3.preload-stages-on-entry", DEFAULT_PRELOAD_STAGES_ON_ENTRY));
    }

    private Map<String, TowerConfig> loadTowerConfigs(FileConfiguration config) {
        Map<String, TowerConfig> loaded = new HashMap<>();
        ConfigurationSection root = config.getConfigurationSection(ROOT);
        if (root == null) {
            return loaded;
        }

        for (String key : root.getKeys(false)) {
            ConfigurationSection section = root.getConfigurationSection(key);
            if (section == null || !section.getBoolean("enabled", true)) {
                continue;
            }

            String dungeonId = section.getString("dungeon-id", key);
            var definition = dungeonManager.getDefinition(dungeonId);
            if (definition == null) {
                plugin.getLogger().warning("[WalhallaDungeons] Type3 tower skipped (unknown dungeon-id): " + dungeonId);
                continue;
            }

            World world = Bukkit.getWorld(section.getString("world", definition.getWorldName()));
            if (world == null) {
                plugin.getLogger().warning("[WalhallaDungeons] Type3 tower skipped (world not loaded): " + dungeonId);
                continue;
            }

            Location defaultEntry = definition.createEntryLocation(world);
            Location entry = readLocation(section.getConfigurationSection("entry"), world, defaultEntry);
            Location arena = readLocation(section.getConfigurationSection("arena-spawn"), world, entry.clone().add(0.0, 0.0, 6.0));

            int minPlayers = clamp(section.getInt("min-players", 1), 1, 5);
            int maxPlayers = clamp(section.getInt("max-players", 5), minPlayers, 5);
            int baseMobs = Math.max(4, section.getInt("waves.base-mobs", 10));
            int mobsPerWave = Math.max(1, section.getInt("waves.mobs-per-wave", 3));
            int maxMobs = Math.max(baseMobs, section.getInt("waves.max-mobs", 100));
            int rewardBase = Math.max(0, section.getInt("rewards.base-wcoin", 60));
            int rewardPerWave = Math.max(0, section.getInt("rewards.wcoin-per-wave", 30));
            int startDelaySeconds = Math.max(2, section.getInt("timers.start-delay-seconds", 8));
            int voteSeconds = Math.max(10, section.getInt("timers.vote-seconds", 60));
            int arenaRadius = Math.max(8, section.getInt("arena-radius", 24));
            String zoneMode = section.getString("zone-mode", "safe_pve").toLowerCase(Locale.ROOT);
            boolean instancedRuns = section.getBoolean("instanced-runs", true);
            boolean lootOnCorpse = zoneMode.contains("red") || zoneMode.contains("black");
            long corpseDurationMs = Math.max(60, section.getInt("corpse-duration-seconds", 1200)) * 1000L;
            List<StageConfig> stages = readTowerStages(section, world, arena, arenaRadius);
            if (stages.isEmpty()) {
                plugin.getLogger().warning("[WalhallaDungeons] Type3 tower skipped (no valid stages): " + key);
                continue;
            }

            TowerConfig tower = new TowerConfig(
                key,
                dungeonId,
                entry,
                arena,
                minPlayers,
                maxPlayers,
                baseMobs,
                mobsPerWave,
                maxMobs,
                rewardBase,
                rewardPerWave,
                startDelaySeconds * 1000L,
                voteSeconds * 1000L,
                zoneMode,
                instancedRuns,
                lootOnCorpse,
                corpseDurationMs,
                arenaRadius,
                stages
            );
            loaded.put(dungeonId, tower);
        }
        return loaded;
    }

    private void scheduleTickIfNeeded() {
        if (tickTaskId != -1) {
            Bukkit.getScheduler().cancelTask(tickTaskId);
            tickTaskId = -1;
        }
        if (!towersByDungeon.isEmpty()) {
            tickTaskId = Bukkit.getScheduler().scheduleSyncRepeatingTask(plugin, this::tick, 20L, 20L);
            plugin.getLogger().info("[WalhallaDungeons] Type3 tower dungeons enabled: " + towersByDungeon.size());
        }
    }

    public void shutdown() {
        if (tickTaskId != -1) {
            Bukkit.getScheduler().cancelTask(tickTaskId);
            tickTaskId = -1;
        }
        for (TowerRun run : new ArrayList<>(runs.values())) {
            closeRun(run, true, "Tower closed.");
        }
        runs.clear();
        playerRun.clear();
        playerReturn.clear();
        exitPromptByPlayer.clear();
        runExitTriggers.clear();
        runExitOriginalBlocks.clear();
        slotRun.clear();
        templateRuntimeManager.shutdown();
    }

    public boolean isTowerDungeon(String dungeonId) {
        return towersByDungeon.containsKey(dungeonId);
    }

    public List<TowerAdminStatus> getTowerAdminStatuses() {
        long now = System.currentTimeMillis();
        List<TowerAdminStatus> statuses = new ArrayList<>();
        for (TowerConfig tower : towersByDungeon.values()) {
            List<TowerRun> towerRuns = new ArrayList<>();
            for (TowerRun run : runs.values()) {
                if (run.tower.id.equalsIgnoreCase(tower.id)) {
                    towerRuns.add(run);
                }
            }
            boolean active = !towerRuns.isEmpty();
            String runId = "-";
            String phase = "IDLE";
            int players = 0;
            int alive = 0;
            long seconds = 0L;
            if (active) {
                runId = towerRuns.get(0).runId.toString();
                if (towerRuns.size() == 1) {
                    phase = towerRuns.get(0).phase.name();
                } else {
                    phase = "MULTI(" + towerRuns.size() + ")";
                }
                long minSeconds = Long.MAX_VALUE;
                for (TowerRun run : towerRuns) {
                    players += run.players.size();
                    alive += run.alivePlayers.size();
                    if (run.nextPhaseAt > 0L) {
                        long current = Math.max(0L, (run.nextPhaseAt - now + 999L) / 1000L);
                        minSeconds = Math.min(minSeconds, current);
                    }
                }
                if (minSeconds != Long.MAX_VALUE) {
                    seconds = minSeconds;
                }
            }
            String worldName = tower.entry.getWorld() == null ? "?" : tower.entry.getWorld().getName();
            statuses.add(new TowerAdminStatus(
                tower.id,
                tower.dungeonId,
                worldName,
                active,
                runId,
                phase,
                players,
                alive,
                seconds,
                tower.entry.getX(),
                tower.entry.getY(),
                tower.entry.getZ()
            ));
        }
        statuses.sort(Comparator.comparing(TowerAdminStatus::towerId));
        return statuses;
    }

    public ActiveRunEditContext getActiveRunEditContext(Player player) {
        if (player == null) {
            return null;
        }
        TowerRun run = runFor(player.getUniqueId());
        if (run == null || run.currentStageOrigin == null || run.tower == null || run.tower.stages.isEmpty()) {
            return null;
        }
        StageConfig stage = run.tower.stages.get(Math.floorMod(run.currentStageIndex, run.tower.stages.size()));
        String stageKey = stage.id == null || stage.id.isBlank()
            ? String.valueOf(run.currentStageIndex + 1)
            : stage.id;
        return new ActiveRunEditContext(
            run.tower.id,
            run.tower.dungeonId,
            stageKey.toLowerCase(Locale.ROOT),
            run.currentStageOrigin.clone(),
            run.slot >= 0 && run.slotOrigin != null ? run.slotOrigin.clone() : null,
            run.slot >= 0
        );
    }

    public TowerMapPasteResult pasteTowerMapNow(String towerId) {
        if (towerId == null || towerId.isBlank()) {
            return new TowerMapPasteResult(false, "Tower id is required.");
        }
        ConfigurationSection root = plugin.getConfig().getConfigurationSection(ROOT + "." + towerId);
        if (root == null) {
            return new TowerMapPasteResult(false, "Unknown tower id: " + towerId);
        }
        String dungeonId = root.getString("dungeon-id", towerId);
        DungeonDefinition definition = dungeonManager.getDefinition(dungeonId);
        if (definition == null) {
            return new TowerMapPasteResult(false, "Unknown dungeon-id linked to tower: " + dungeonId);
        }
        World world = Bukkit.getWorld(root.getString("world", definition.getWorldName()));
        if (world == null) {
            return new TowerMapPasteResult(false, "World is not loaded for tower: " + towerId);
        }
        if (!world.getName().equalsIgnoreCase(activeInstanceWorldName)) {
            return new TowerMapPasteResult(
                false,
                "Manual pastemap is blocked outside instance world '" + activeInstanceWorldName + "' to protect build worlds."
            );
        }
        Location entry = readLocation(root.getConfigurationSection("entry"), world, definition.createEntryLocation(world));
        Location arena = readLocation(root.getConfigurationSection("arena-spawn"), world, entry.clone().add(0.0, 0.0, 6.0));
        boolean ok = pasteSchematicIfConfigured(root.getConfigurationSection("map"), world, dungeonId, arena);
        if (!ok) {
            return new TowerMapPasteResult(false, "Map paste failed. Check map.schematic path and origin.");
        }
        return new TowerMapPasteResult(true, "Type3 map pasted for tower " + towerId + ".");
    }

    public int forceResetTower(String towerId) {
        if (towerId == null || towerId.isBlank()) {
            return 0;
        }
        String normalized = towerId.toLowerCase(Locale.ROOT);
        int closed = 0;
        for (TowerRun run : new ArrayList<>(runs.values())) {
            if (!run.tower.id.equalsIgnoreCase(normalized) && !run.tower.dungeonId.equalsIgnoreCase(normalized)) {
                continue;
            }
            closeRun(run, true, "§eTower reset by admin.");
            closed++;
        }
        for (TowerConfig tower : towersByDungeon.values()) {
            if (tower.id.equalsIgnoreCase(normalized) || tower.dungeonId.equalsIgnoreCase(normalized)) {
                tower.activeRunId = null;
            }
        }
        return closed;
    }

    public boolean handlePortalEnter(Player player, String dungeonId) {
        TowerConfig tower = towersByDungeon.get(dungeonId);
        if (tower == null || player == null) {
            return false;
        }
        if (playerRun.containsKey(player.getUniqueId())) {
            player.sendMessage("§cYou are already inside the tower.");
            return true;
        }
        if (tower.instancedRuns && startInstancedRun(player, tower)) {
            return true;
        }
        if (tower.activeRunId != null && runs.containsKey(tower.activeRunId)) {
            player.sendMessage("§cThe tower is already active. Wait for the current run to end.");
            return true;
        }

        List<Player> party = dungeonManager.resolvePartyMembers(player).stream()
            .filter(p -> p != null && p.isOnline())
            .filter(p -> !playerRun.containsKey(p.getUniqueId()))
            .limit(tower.maxPlayers)
            .toList();
        if (party.size() < tower.minPlayers) {
            player.sendMessage("§cTower requires " + tower.minPlayers + "-" + tower.maxPlayers + " players.");
            return true;
        }

        TowerRun run = new TowerRun(tower);
        runs.put(run.runId, run);
        tower.activeRunId = run.runId;
        buildRunExitPortal(run);

        for (Player member : party) {
            UUID playerId = member.getUniqueId();
            run.players.add(playerId);
            run.alivePlayers.add(playerId);
            run.wcoinBank.put(playerId, 0);
            playerRun.put(playerId, run.runId);
            playerReturn.put(playerId, member.getLocation().clone());
            member.teleport(tower.arenaSpawn.clone());
            member.sendMessage("§dTower started. Survive waves and defeat each boss.");
        }

        run.phase = Phase.PREPARING;
        run.nextPhaseAt = System.currentTimeMillis() + tower.startDelayMs;
        broadcast(run, "§7First wave starts in " + (tower.startDelayMs / 1000L) + " seconds.");
        broadcast(run, "§7Touch the portal to open the exit menu. Confirm to abandon or vote exit.");
        return true;
    }

    private boolean startInstancedRun(Player player, TowerConfig tower) {
        List<Player> party = dungeonManager.resolvePartyMembers(player).stream()
            .filter(p -> p != null && p.isOnline())
            .filter(p -> !playerRun.containsKey(p.getUniqueId()))
            .limit(tower.maxPlayers)
            .toList();
        if (party.size() < tower.minPlayers) {
            player.sendMessage("§cTower requires " + tower.minPlayers + "-" + tower.maxPlayers + " players.");
            return true;
        }

        World instanceWorld = ensureInstanceWorld();
        if (instanceWorld == null) {
            player.sendMessage("§cTower instance world is not available.");
            return true;
        }

        int slot = allocateFreeSlot();
        Location slotOrigin = slotOrigin(instanceWorld, slot);
        TowerRun run = new TowerRun(tower, instanceWorld, slot, slotOrigin);
        runs.put(run.runId, run);
        slotRun.put(slot, run.runId);
        for (Player member : party) {
            UUID playerId = member.getUniqueId();
            run.players.add(playerId);
            run.alivePlayers.add(playerId);
            run.wcoinBank.put(playerId, 0);
            playerRun.put(playerId, run.runId);
            playerReturn.put(playerId, member.getLocation().clone());
            giveAbandonItem(member);
            member.setInvulnerable(true);
            member.sendMessage("\u00A77Preparing tower rooms...");
            member.sendMessage("§dTower started. Survive each room and defeat each boss.");
        }

        prepareRunStageLayoutsAsync(
            run,
            () -> {
                if (!runs.containsKey(run.runId)) {
                    return;
                }
                if (!loadStage(run, 0, true)) {
                    closeRun(run, true, "\u00A7cCould not initialize tower stage.");
                }
            },
            () -> closeRun(run, true, "\u00A7cCould not prepare tower stage layouts.")
        );
        return true;
    }

    private boolean loadStage(TowerRun run, int stageIndex, boolean resetWaveCounter) {
        if (run == null || run.tower.stages.isEmpty()) {
            return false;
        }

        int normalizedStage = Math.floorMod(stageIndex, run.tower.stages.size());
        StageConfig stage = run.tower.stages.get(normalizedStage);
        if (!run.preparedStageOrigins.containsKey(normalizedStage)) {
            plugin.getLogger().warning("[WalhallaDungeons] Type3 stage was requested before it finished preparation for "
                + run.tower.id + " stage " + stage.id + ".");
            return false;
        }
        Location preparedOrigin = run.preparedStageOrigins.get(normalizedStage);
        if (preparedOrigin == null) {
            plugin.getLogger().warning("[WalhallaDungeons] Type3 stage origin missing for " + run.tower.id + " stage " + stage.id);
            return false;
        }
        Location origin = preparedOrigin.clone();

        String previousStageWorldName = run.activeStageWorldName;
        String nextStageWorldName = run.preparedStageWorldNames.get(normalizedStage);
        run.currentStageIndex = normalizedStage;
        run.currentStageOrigin = origin;
        run.currentStageSpawn = resolveSafeStageSpawn(run, stage, origin);
        run.currentBossSpawn = offsetLocation(origin, stage.bossOffsetX, stage.bossOffsetY, stage.bossOffsetZ, stage.spawnYaw, stage.spawnPitch);
        run.currentDoorAnchor = offsetLocation(origin, stage.doorOffsetX, stage.doorOffsetY, stage.doorOffsetZ, stage.spawnYaw, stage.spawnPitch);
        run.activeStageWorldName = nextStageWorldName;
        run.currentStageRadius = clamp(stage.spawnRadius, MIN_STAGE_SPAWN_RADIUS, MAX_STAGE_SPAWN_RADIUS);
        run.currentStageMobNodes.clear();
        for (RelativeLocation rel : stage.mobSpawnOffsets) {
            run.currentStageMobNodes.add(offsetLocation(origin, rel.x, rel.y, rel.z, rel.yaw, rel.pitch));
        }

        if (resetWaveCounter) {
            run.wave = 0;
        }
        run.bossSpawnWave = -1;
        run.voteOpenedWave = -1;
        run.phase = Phase.PREPARING;
        run.nextPhaseAt = System.currentTimeMillis() + run.tower.startDelayMs;
        run.votedExit.clear();
        run.waveMobs.clear();
        run.bossEntityId = null;
        unregisterRunExitPortal(run.runId);

        for (UUID playerId : run.players) {
            Player online = Bukkit.getPlayer(playerId);
            if (online == null || !online.isOnline()) {
                continue;
            }
            CorpseData corpse = corpseByPlayer.get(playerId);
            if (corpse != null) {
                cleanupCorpse(corpse, false);
            }
            online.setInvulnerable(false);
            if (online.getGameMode() == org.bukkit.GameMode.SPECTATOR) {
                online.setGameMode(org.bukkit.GameMode.SURVIVAL);
            }
            if (online.isInsideVehicle()) {
                online.leaveVehicle();
            }
            boolean teleported = online.teleport(run.currentStageSpawn.clone());
            if (!teleported) {
                plugin.getLogger().warning("[WalhallaDungeons] Type3 stage teleport failed for player " + online.getName()
                    + " in run " + run.runId + " stage " + (run.currentStageIndex + 1) + ".");
                closeRun(run, true, "§cCould not teleport to tower stage. Run cancelled safely.");
                return false;
            }
            online.setFallDistance(0.0f);
            online.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 60, 0, false, false, false));
            run.alivePlayers.add(playerId);
            giveAbandonItem(online);
        }
        if (templateRuntimeManager.isEnabled()
            && previousStageWorldName != null
            && nextStageWorldName != null
            && !previousStageWorldName.equalsIgnoreCase(nextStageWorldName)) {
            templateRuntimeManager.unloadAndDeleteRunWorld(previousStageWorldName)
                .exceptionally(ex -> {
                    plugin.getLogger().log(Level.WARNING,
                        "[WalhallaDungeons] Could not unload previous Type3 stage world " + previousStageWorldName
                            + " for run " + run.runId,
                        ex);
                    return null;
                });
        }

        int stageNumber = run.currentStageIndex + 1;
        int totalStages = run.tower.stages.size();
        broadcast(run, "§7Entering room " + stageNumber + "/" + totalStages + ". Next wave starts in " + (run.tower.startDelayMs / 1000L) + " seconds.");
        return true;
    }

    private void prepareRunStageLayoutsAsync(TowerRun run, Runnable onSuccess, Runnable onFailure) {
        if (run == null || run.tower == null || run.tower.stages.isEmpty()) {
            onFailure.run();
            return;
        }
        int stageCount = run.tower.stages.size();
        int stagesToPrepare = Math.min(stageCount, Math.max(1, preloadStagesOnEntry));
        run.phase = Phase.LOADING;
        run.nextPhaseAt = Long.MAX_VALUE;
        broadcast(run, "\u00A77Preparing room layouts (" + stagesToPrepare + "/" + stageCount + ")...");
        prepareStageRangeAsync(run, 0, stagesToPrepare, onSuccess, onFailure);
    }

    private void prepareStageRangeAsync(TowerRun run, int stageIndex, int stageEndExclusive, Runnable onSuccess, Runnable onFailure) {
        if (run == null || !runs.containsKey(run.runId)) {
            return;
        }
        if (stageIndex >= stageEndExclusive) {
            if (stageEndExclusive < run.tower.stages.size()) {
                plugin.getLogger().info("[WalhallaDungeons] Type3 deferred stage preload for " + run.tower.id + ": prepared "
                    + stageEndExclusive + "/" + run.tower.stages.size() + " stages on entry. Remaining stages will paste on first access.");
            }
            onSuccess.run();
            return;
        }
        prepareStageAsync(
            run,
            stageIndex,
            () -> {
                int prepared = stageIndex + 1;
                if (prepared < stageEndExclusive) {
                    broadcast(run, "\u00A77Room layout " + prepared + "/" + stageEndExclusive + " ready...");
                }
                Bukkit.getScheduler().runTaskLater(
                    plugin,
                    () -> prepareStageRangeAsync(run, stageIndex + 1, stageEndExclusive, onSuccess, onFailure),
                    1L
                );
            },
            onFailure
        );
    }

    private void prepareStageAsync(TowerRun run, int stageIndex, Runnable onSuccess, Runnable onFailure) {
        if (run == null || run.tower == null || run.tower.stages.isEmpty() || !runs.containsKey(run.runId)) {
            onFailure.run();
            return;
        }
        int normalizedStage = Math.floorMod(stageIndex, run.tower.stages.size());
        StageConfig stage = run.tower.stages.get(normalizedStage);
        ensureStagePreparedAsync(
            run,
            normalizedStage,
            stage,
            onSuccess,
            onFailure
        );
    }

    private void ensureStagePreparedAsync(TowerRun run, int stageIndex, StageConfig stage, Runnable onSuccess, Runnable onFailure) {
        if (templateRuntimeManager.isEnabled()) {
            ensureStagePreparedTemplateAsync(run, stageIndex, stage, onSuccess, onFailure);
            return;
        }
        ensureStagePreparedLegacyAsync(run, stageIndex, stage, onSuccess, onFailure);
    }

    private void ensureStagePreparedTemplateAsync(TowerRun run, int stageIndex, StageConfig stage, Runnable onSuccess, Runnable onFailure) {
        if (run == null || stage == null || run.tower == null || run.tower.stages.isEmpty() || !runs.containsKey(run.runId)) {
            onFailure.run();
            return;
        }
        if (run.preparedStageOrigins.containsKey(stageIndex) && run.preparedStageWorldNames.containsKey(stageIndex)) {
            onSuccess.run();
            return;
        }
        if (run.preparingStages.contains(stageIndex)) {
            plugin.getLogger().info("[WalhallaDungeons] Type3 stage prep already running for " + run.tower.id + " stage "
                + (stageIndex + 1) + "; attaching callback.");
            run.pendingStagePrepareCallbacks.computeIfAbsent(stageIndex, ignored -> new ArrayList<>())
                .add(new StagePrepareCallback(onSuccess, onFailure));
            return;
        }
        run.preparingStages.add(stageIndex);
        run.stagePrepareStartedAtMs.put(stageIndex, System.currentTimeMillis());
        run.pendingStagePrepareCallbacks.computeIfAbsent(stageIndex, ignored -> new ArrayList<>())
            .add(new StagePrepareCallback(onSuccess, onFailure));

        String stageTemplateId = stageTemplateId(stage, stageIndex);
        plugin.getLogger().info("[WalhallaDungeons] Type3 template stage prep started for " + run.tower.id
            + " stage " + (stageIndex + 1) + " template=" + run.tower.id + "/" + stageTemplateId);

        templateRuntimeManager
            .createRunWorldFromTemplate(run.tower.id, stageTemplateId, run.runId)
            .whenComplete((world, throwable) -> Bukkit.getScheduler().runTask(plugin, () -> {
                if (!runs.containsKey(run.runId)) {
                    if (world != null) {
                        templateRuntimeManager.unloadAndDeleteRunWorld(world.getName());
                    }
                    return;
                }
                if (throwable != null || world == null) {
                    plugin.getLogger().log(
                        Level.WARNING,
                        "[WalhallaDungeons] Type3 template stage prep failed for " + run.tower.id
                            + " stage " + (stageIndex + 1) + " template=" + run.tower.id + "/" + stageTemplateId,
                        throwable
                    );
                    completeStagePreparation(run, stageIndex, false);
                    return;
                }
                Location origin = resolveTemplateStageOrigin(world, stage);
                run.preparedStageOrigins.put(stageIndex, origin);
                run.preparedStageWorldNames.put(stageIndex, world.getName());
                completeStagePreparation(run, stageIndex, true);
            }));
    }

    private void ensureStagePreparedLegacyAsync(TowerRun run, int stageIndex, StageConfig stage, Runnable onSuccess, Runnable onFailure) {
        if (run == null || stage == null || run.tower == null || run.tower.stages.isEmpty() || !runs.containsKey(run.runId)) {
            onFailure.run();
            return;
        }
        if (run.preparedStageOrigins.containsKey(stageIndex)) {
            onSuccess.run();
            return;
        }
        if (run.preparingStages.contains(stageIndex)) {
            plugin.getLogger().info("[WalhallaDungeons] Type3 stage prep already running for " + run.tower.id + " stage "
                + (stageIndex + 1) + "; attaching callback.");
            run.pendingStagePrepareCallbacks.computeIfAbsent(stageIndex, ignored -> new ArrayList<>())
                .add(new StagePrepareCallback(onSuccess, onFailure));
            return;
        }
        run.preparingStages.add(stageIndex);
        run.stagePrepareStartedAtMs.put(stageIndex, System.currentTimeMillis());
        run.pendingStagePrepareCallbacks.computeIfAbsent(stageIndex, ignored -> new ArrayList<>())
            .add(new StagePrepareCallback(onSuccess, onFailure));

        File schematic = resolveFile(stage.schematicPath);
        if (schematic == null || !schematic.isFile()) {
            plugin.getLogger().warning("[WalhallaDungeons] Type3 stage file missing for " + run.tower.id + ": " + stage.schematicPath);
            completeStagePreparation(run, stageIndex, false);
            return;
        }
        int duplicateOrdinal = duplicateOriginOrdinal(run.tower.stages, stageIndex);
        Location origin = resolveStageOrigin(run, stage, duplicateOrdinal);
        if (duplicateOrdinal > 0) {
            plugin.getLogger().warning("[WalhallaDungeons] Auto-separated duplicate Type3 stage origin for "
                + run.tower.id + " stage " + stage.id + " by Y " + autoDuplicateStageYOffset(duplicateOrdinal)
                + " to avoid stage overlap. Configure explicit origin-offsets to override this.");
        }
        plugin.getLogger().info("[WalhallaDungeons] Type3 stage prep started for " + run.tower.id
            + " stage " + (stageIndex + 1) + " (" + schematic.getName() + ")"
            + " origin=" + origin.getBlockX() + "," + origin.getBlockY() + "," + origin.getBlockZ());

        pasteSchematicAsync(run.instanceWorld, schematic, origin, stagePasteIgnoreAir, success -> {
            if (!runs.containsKey(run.runId)) {
                return;
            }
            if (!success) {
                if (!stagePasteIgnoreAir) {
                    pasteSchematicAsync(run.instanceWorld, schematic, origin, true, fallbackSuccess -> {
                        if (!runs.containsKey(run.runId)) {
                            return;
                        }
                        if (fallbackSuccess) {
                            plugin.getLogger().warning("[WalhallaDungeons] Type3 stage pasted with ignoreAir fallback for "
                                + run.tower.id + ": " + schematic.getName());
                            run.preparedStageOrigins.put(stageIndex, origin.clone());
                        } else {
                            plugin.getLogger().warning("[WalhallaDungeons] Type3 stage paste failed for "
                                + run.tower.id + ": " + schematic.getName());
                        }
                        completeStagePreparation(run, stageIndex, fallbackSuccess);
                    }, task -> run.activeStagePasteTasks.put(stageIndex, task));
                    return;
                }
                plugin.getLogger().warning("[WalhallaDungeons] Type3 stage paste failed for " + run.tower.id + ": " + schematic.getName());
                completeStagePreparation(run, stageIndex, false);
                return;
            }
            run.preparedStageOrigins.put(stageIndex, origin.clone());
            completeStagePreparation(run, stageIndex, true);
        }, task -> run.activeStagePasteTasks.put(stageIndex, task));
    }

    private void completeStagePreparation(TowerRun run, int stageIndex, boolean success) {
        run.preparingStages.remove(stageIndex);
        run.activeStagePasteTasks.remove(stageIndex);
        long elapsed = -1L;
        Long startedAt = run.stagePrepareStartedAtMs.remove(stageIndex);
        if (startedAt != null) {
            elapsed = Math.max(0L, System.currentTimeMillis() - startedAt);
        }
        String stageName = "stage " + (stageIndex + 1);
        if (run.tower != null && stageIndex >= 0 && stageIndex < run.tower.stages.size()) {
            stageName = run.tower.stages.get(stageIndex).id;
        }
        plugin.getLogger().info("[WalhallaDungeons] Type3 stage prep " + (success ? "completed" : "failed")
            + " for " + run.tower.id + " " + stageName + (elapsed >= 0 ? (" in " + elapsed + "ms.") : "."));
        List<StagePrepareCallback> callbacks = run.pendingStagePrepareCallbacks.remove(stageIndex);
        if (callbacks == null || callbacks.isEmpty()) {
            return;
        }
        for (StagePrepareCallback callback : callbacks) {
            if (success) {
                callback.onSuccess.run();
            } else {
                callback.onFailure.run();
            }
        }
    }

    private void loadStageAsync(TowerRun run, int stageIndex, boolean resetWaveCounter, String prepareMessage, String failMessage) {
        if (run == null || !runs.containsKey(run.runId)) {
            return;
        }
        String towerId = run.tower == null ? "unknown" : run.tower.id;
        int normalizedStage = run.tower == null || run.tower.stages.isEmpty()
            ? stageIndex
            : Math.floorMod(stageIndex, run.tower.stages.size());
        long startedAtMs = System.currentTimeMillis();
        plugin.getLogger().info("[WalhallaDungeons] Type3 stage transition started. tower=" + towerId
            + ", run=" + run.runId
            + ", fromStage=" + (run.currentStageIndex + 1)
            + ", targetStage=" + (normalizedStage + 1)
            + ", world=" + activeRunWorldName(run)
            + ", templatesEnabled=" + templateRuntimeManager.isEnabled());
        run.phase = Phase.LOADING;
        run.nextPhaseAt = Long.MAX_VALUE;
        if (prepareMessage != null && !prepareMessage.isBlank()) {
            broadcast(run, prepareMessage);
        }
        prepareStageAsync(
            run,
            normalizedStage,
            () -> {
                if (!runs.containsKey(run.runId)) {
                    return;
                }
                if (!loadStage(run, normalizedStage, resetWaveCounter)) {
                    plugin.getLogger().warning("[WalhallaDungeons] Type3 stage transition failed after preparation. tower=" + towerId
                        + ", run=" + run.runId
                        + ", targetStage=" + (normalizedStage + 1)
                        + ", elapsedMs=" + Math.max(0L, System.currentTimeMillis() - startedAtMs));
                    closeRun(run, true, failMessage);
                    return;
                }
                plugin.getLogger().info("[WalhallaDungeons] Type3 stage transition completed. tower=" + towerId
                    + ", run=" + run.runId
                    + ", activeStage=" + (run.currentStageIndex + 1)
                    + ", elapsedMs=" + Math.max(0L, System.currentTimeMillis() - startedAtMs));
            },
            () -> {
                plugin.getLogger().warning("[WalhallaDungeons] Type3 stage preparation failed. tower=" + towerId
                    + ", run=" + run.runId
                    + ", targetStage=" + (normalizedStage + 1)
                    + ", elapsedMs=" + Math.max(0L, System.currentTimeMillis() - startedAtMs));
                closeRun(run, true, failMessage);
            }
        );
    }

    private Location resolveStageOrigin(TowerRun run, StageConfig stage, int duplicateOrdinal) {
        Location origin = run.slotOrigin.clone().add(stage.originOffsetX, stage.originOffsetY, stage.originOffsetZ);
        if (run.slot >= 0 && duplicateOrdinal > 0) {
            origin.add(0.0, autoDuplicateStageYOffset(duplicateOrdinal), 0.0);
        }
        return origin;
    }

    private Location resolveTemplateStageOrigin(World world, StageConfig stage) {
        boolean explicitOrigin = Math.abs(stage.originOffsetX) > 1.0
            || Math.abs(stage.originOffsetZ) > 1.0
            || Math.abs(stage.originOffsetY) > 2.0;
        if (explicitOrigin) {
            return new Location(
                world,
                stage.originOffsetX,
                stage.originOffsetY,
                stage.originOffsetZ,
                stage.spawnYaw,
                stage.spawnPitch
            );
        }
        Location spawn = world == null ? null : world.getSpawnLocation();
        if (spawn == null) {
            spawn = new Location(world, 0.5, 80.0, 0.5, stage.spawnYaw, stage.spawnPitch);
        } else {
            spawn.setYaw(stage.spawnYaw);
            spawn.setPitch(stage.spawnPitch);
        }
        return spawn;
    }

    private String stageTemplateId(StageConfig stage, int stageIndex) {
        if (stage == null || stage.id == null || stage.id.isBlank()) {
            return String.valueOf(stageIndex + 1);
        }
        return stage.id.trim().toLowerCase(Locale.ROOT);
    }

    private int duplicateOriginOrdinal(List<StageConfig> stages, int stageIndex) {
        if (stages == null || stageIndex < 0 || stageIndex >= stages.size()) {
            return 0;
        }
        StageConfig target = stages.get(stageIndex);
        int duplicateCount = 0;
        for (int i = 0; i < stageIndex; i++) {
            if (sameOriginOffsets(target, stages.get(i))) {
                duplicateCount++;
            }
        }
        return duplicateCount;
    }

    private boolean sameOriginOffsets(StageConfig left, StageConfig right) {
        return nearlyEqual(left.originOffsetX, right.originOffsetX)
            && nearlyEqual(left.originOffsetY, right.originOffsetY)
            && nearlyEqual(left.originOffsetZ, right.originOffsetZ);
    }

    private boolean nearlyEqual(double a, double b) {
        return Math.abs(a - b) <= 1.0E-4;
    }

    private int autoDuplicateStageYOffset(int duplicateOrdinal) {
        return Math.max(0, duplicateOrdinal) * AUTO_DUPLICATE_STAGE_ORIGIN_VERTICAL_GAP;
    }

    private World ensureInstanceWorld() {
        World loaded = Bukkit.getWorld(activeInstanceWorldName);
        if (loaded != null) {
            configureInstanceWorld(loaded);
            return loaded;
        }

        World created = tryCreateInstanceWorld(activeInstanceWorldName);
        if (created != null) {
            configureInstanceWorld(created);
            return created;
        }

        if (!DEFAULT_INSTANCE_WORLD.equals(activeInstanceWorldName)) {
            World fallback = Bukkit.getWorld(DEFAULT_INSTANCE_WORLD);
            if (fallback != null) {
                activeInstanceWorldName = DEFAULT_INSTANCE_WORLD;
                configureInstanceWorld(fallback);
                return fallback;
            }
            fallback = tryCreateInstanceWorld(DEFAULT_INSTANCE_WORLD);
            if (fallback != null) {
                activeInstanceWorldName = DEFAULT_INSTANCE_WORLD;
                configureInstanceWorld(fallback);
                return fallback;
            }
        }
        return null;
    }

    private World tryCreateInstanceWorld(String worldName) {
        try {
            WorldCreator creator = new WorldCreator(worldName);
            creator.environment(World.Environment.NORMAL);
            creator.type(WorldType.FLAT);
            creator.generateStructures(false);
            creator.generator(new VoidDungeonChunkGenerator());
            return Bukkit.createWorld(creator);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private void configureInstanceWorld(World world) {
        if (world == null) {
            return;
        }
        world.setGameRule(GameRule.DO_MOB_SPAWNING, false);
        world.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
        world.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
        world.setStorm(false);
        world.setThundering(false);
        world.setTime(6000L);
    }

    private int allocateFreeSlot() {
        for (int i = 0; i < INSTANCE_SLOT_COUNT; i++) {
            int candidate = Math.floorMod(nextInstanceSlot.getAndIncrement(), INSTANCE_SLOT_COUNT);
            UUID runId = slotRun.get(candidate);
            if (runId == null || !runs.containsKey(runId)) {
                return candidate;
            }
        }
        return Math.floorMod(nextInstanceSlot.getAndIncrement(), INSTANCE_SLOT_COUNT);
    }

    private Location slotOrigin(World world, int slot) {
        return new Location(
            world,
            slotCenterX(slot) + 0.5,
            INSTANCE_ENTRY_Y,
            slotCenterZ(slot) + 0.5,
            180f,
            0f
        );
    }

    private int slotCenterX(int slot) {
        int gx = slot % INSTANCE_GRID_WIDTH;
        return INSTANCE_BASE_X + (gx * INSTANCE_GRID_SPACING);
    }

    private int slotCenterZ(int slot) {
        int gz = slot / INSTANCE_GRID_WIDTH;
        return INSTANCE_BASE_Z + (gz * INSTANCE_GRID_SPACING);
    }

    private void giveAbandonItem(Player player) {
        if (player == null) {
            return;
        }
        for (ItemStack stack : player.getInventory().getContents()) {
            if (isAbandonItem(stack)) {
                return;
            }
        }
        ItemStack stack = new ItemStack(Material.NETHER_STAR);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setDisplayName("\u00A7cAbandon Tower");
            meta.setLore(List.of(
                "\u00A77Right-click to leave the tower.",
                "\u00A77A confirmation menu will open."
            ));
            meta.getPersistentDataContainer().set(abandonItemKey, PersistentDataType.BYTE, (byte) 1);
            stack.setItemMeta(meta);
        }
        player.getInventory().addItem(stack);
    }

    private boolean isAbandonItem(ItemStack stack) {
        if (stack == null || stack.getType() != Material.NETHER_STAR) {
            return false;
        }
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) {
            return false;
        }
        Byte tag = meta.getPersistentDataContainer().get(abandonItemKey, PersistentDataType.BYTE);
        return tag != null && tag == (byte) 1;
    }

    public boolean handleRunPortalInteract(Player player, Block clickedBlock) {
        if (player == null || clickedBlock == null) {
            return false;
        }
        TowerRun run = runFor(player.getUniqueId());
        if (run == null) {
            return false;
        }
        Set<BlockKey> triggers = runExitTriggers.get(run.runId);
        if (triggers == null || !triggers.contains(BlockKey.of(clickedBlock))) {
            return false;
        }
        openExitPrompt(player, run, null);
        return true;
    }

    public boolean handlePlayerInteract(PlayerInteractEvent event) {
        if (event == null) {
            return false;
        }
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) {
            return false;
        }
        Player player = event.getPlayer();
        TowerRun run = runFor(player.getUniqueId());
        if (run == null) {
            return false;
        }
        if (!isAbandonItem(event.getItem())) {
            return false;
        }
        openExitPrompt(player, run, ExitMode.ABANDON);
        return true;
    }

    public boolean handleDropItem(PlayerDropItemEvent event) {
        if (event == null || event.getPlayer() == null) {
            return false;
        }
        if (runFor(event.getPlayer().getUniqueId()) == null) {
            return false;
        }
        if (!isAbandonItem(event.getItemDrop().getItemStack())) {
            return false;
        }
        event.getPlayer().sendMessage("\u00A77You cannot drop the tower abandon item.");
        return true;
    }

    public boolean handleExitMenuClick(InventoryClickEvent event) {
        if (event == null || !(event.getWhoClicked() instanceof Player player)) {
            return false;
        }
        TowerExitPrompt prompt = exitPromptByPlayer.get(player.getUniqueId());
        if (prompt == null) {
            return false;
        }
        if (!EXIT_MENU_TITLE.equals(event.getView().getTitle())) {
            return false;
        }

        event.setCancelled(true);
        int slot = event.getRawSlot();
        if (slot == EXIT_MENU_CANCEL_SLOT) {
            exitPromptByPlayer.remove(player.getUniqueId());
            player.closeInventory();
            player.sendMessage("\u00A77Exit cancelled. You remain in the tower.");
            return true;
        }
        if (slot != EXIT_MENU_CONFIRM_SLOT) {
            return true;
        }

        exitPromptByPlayer.remove(player.getUniqueId());
        TowerRun run = runs.get(prompt.runId);
        if (run == null) {
            player.closeInventory();
            player.sendMessage("\u00A7cThis tower run is no longer active.");
            return true;
        }

        if (prompt.mode == ExitMode.VOTE_EXIT) {
            if (run.phase != Phase.VOTING) {
                player.closeInventory();
                player.sendMessage("\u00A7cVoting phase has ended.");
                return true;
            }
            run.votedExit.add(player.getUniqueId());
            player.closeInventory();
            player.sendMessage("\u00A7eVote registered: EXIT");
            return true;
        }

        run.wcoinBank.put(player.getUniqueId(), 0);
        player.closeInventory();
        removePlayerFromRun(run, player.getUniqueId(), false, "\u00A7cYou abandoned the tower and lost your accumulated WCOIN.");
        return true;
    }

    public void handleExitMenuClose(InventoryCloseEvent event) {
        if (event == null || !(event.getPlayer() instanceof Player player)) {
            return;
        }
        if (!EXIT_MENU_TITLE.equals(event.getView().getTitle())) {
            return;
        }
        exitPromptByPlayer.remove(player.getUniqueId());
    }

    public boolean handleVote(Player player, String vote) {
        TowerRun run = runFor(player.getUniqueId());
        if (run == null) {
            return false;
        }
        if (run.phase != Phase.VOTING) {
            player.sendMessage("§cThere is no active vote right now.");
            return true;
        }
        if ("exit".equalsIgnoreCase(vote)) {
            run.votedExit.add(player.getUniqueId());
            player.sendMessage("§eVote registered: EXIT");
        } else {
            run.votedExit.remove(player.getUniqueId());
            player.sendMessage("§aVote registered: CONTINUE");
        }
        return true;
    }

    public boolean handleAbandon(Player player) {
        TowerRun run = runFor(player.getUniqueId());
        if (run == null) {
            return false;
        }
        run.wcoinBank.put(player.getUniqueId(), 0);
        removePlayerFromRun(run, player.getUniqueId(), false, "§cYou abandoned the tower and lost your accumulated WCOIN.");
        return true;
    }

    public boolean handleAdminAdvanceStage(Player player) {
        TowerRun run = runFor(player.getUniqueId());
        if (run == null || run.tower == null || run.tower.stages.isEmpty()) {
            return false;
        }
        if (run.phase == Phase.LOADING) {
            player.sendMessage("\u00A7eStage loading is still in progress. Please wait.");
            return true;
        }
        despawnTracked(run.waveMobs);
        despawnEntity(run.bossEntityId);
        run.bossEntityId = null;
        run.votedExit.clear();
        int nextStage = Math.floorMod(run.currentStageIndex + 1, run.tower.stages.size());
        plugin.getLogger().info("[WalhallaDungeons] Type3 adminnext requested. tower=" + run.tower.id
            + ", run=" + run.runId
            + ", fromStage=" + (run.currentStageIndex + 1)
            + ", toStage=" + (nextStage + 1)
            + ", world=" + activeRunWorldName(run)
            + ", templatesEnabled=" + templateRuntimeManager.isEnabled());
        loadStageAsync(
            run,
            nextStage,
            false,
            "\u00A77[Admin] Preparing next room...",
            "\u00A7cCould not load next stage."
        );
        return true;
    }

    public boolean handlePotentialLethalDamage(Player player, double finalDamage) {
        if (player == null) {
            return false;
        }
        TowerRun run = runFor(player.getUniqueId());
        if (run == null) {
            return false;
        }
        if (!run.alivePlayers.contains(player.getUniqueId())) {
            return true;
        }
        if (player.getHealth() - finalDamage > 0.0) {
            return false;
        }

        Location corpseLoc = player.getLocation().clone();
        if (corpseLoc.getWorld() == null) {
            return false;
        }
        ArmorStand stand;
        try {
            stand = corpseLoc.getWorld().spawn(corpseLoc, ArmorStand.class, armor -> {
                armor.setVisible(false);
                armor.setGravity(false);
                armor.setSmall(true);
                armor.setMarker(false);
                armor.setInvulnerable(true);
                armor.setCustomName("§cCorpse: §f" + player.getName());
                armor.setCustomNameVisible(true);
            });
        } catch (RuntimeException ex) {
            plugin.getLogger().warning("Type3 corpse spawn failed for " + player.getName() + ": " + ex.getMessage());
            return false;
        }

        run.alivePlayers.remove(player.getUniqueId());
        AttributeInstance downedMax = player.getAttribute(Attribute.MAX_HEALTH);
        double downedCap = downedMax != null ? downedMax.getValue() : 20.0;
        double downedHp = Math.min(downedCap, Math.max(1.0, downedCap * 0.25));
        try {
            player.setHealth(downedHp);
        } catch (IllegalArgumentException ignored) {
            // health out of range — leave as-is
        }
        player.setGameMode(org.bukkit.GameMode.SPECTATOR);
        player.setInvulnerable(true);

        CorpseData corpse = new CorpseData(run.runId, player.getUniqueId(), stand.getUniqueId(), corpseLoc, run.tower.corpseDurationMs);
        if (run.tower.lootOnCorpse) {
            corpse.loot = copyInventory(player);
            player.getInventory().clear();
            player.getInventory().setArmorContents(null);
            player.getInventory().setItemInOffHand(null);
        }
        corpseByPlayer.put(player.getUniqueId(), corpse);
        corpseByEntity.put(corpse.corpseEntityId, corpse);
        player.teleport(corpseLoc);

        broadcast(run, "§c" + player.getName() + " is down. Revive at the corpse.");
        if (run.alivePlayers.isEmpty()) {
            closeRun(run, true, "§cTower failed. Everyone is down.");
        }
        return true;
    }

    public boolean handleCorpseInteract(Player interactor, Entity clickedEntity) {
        if (interactor == null || clickedEntity == null) {
            return false;
        }
        CorpseData corpse = corpseByEntity.get(clickedEntity.getUniqueId());
        if (corpse == null) {
            return false;
        }
        TowerRun run = runs.get(corpse.runId);
        if (run == null) {
            cleanupCorpse(corpse, false);
            return true;
        }

        if (run.tower.lootOnCorpse && !corpse.looted) {
            if (interactor.getUniqueId().equals(corpse.ownerPlayerId) && !run.alivePlayers.contains(interactor.getUniqueId())) {
                interactor.sendMessage("§7Wait for revive or use /dungeon tower abandon.");
                return true;
            }
            corpse.looted = true;
            deliverLoot(interactor, corpse.loot);
            run.wcoinBank.put(corpse.ownerPlayerId, 0);
            removePlayerFromRun(run, corpse.ownerPlayerId, false, "§cYour corpse was looted. Tower rewards lost.");
            cleanupCorpse(corpse, false);
            interactor.sendMessage("§eYou looted a fallen player's corpse.");
            return true;
        }

        if (!run.players.contains(interactor.getUniqueId()) || !run.alivePlayers.contains(interactor.getUniqueId())) {
            interactor.sendMessage("§cOnly a living teammate can revive this player.");
            return true;
        }
        Player target = Bukkit.getPlayer(corpse.ownerPlayerId);
        if (target == null || !target.isOnline()) {
            cleanupCorpse(corpse, false);
            return true;
        }
        target.setInvulnerable(false);
        target.setGameMode(org.bukkit.GameMode.SURVIVAL);
        target.teleport(corpse.location.clone());
        AttributeInstance reviveMax = target.getAttribute(Attribute.MAX_HEALTH);
        double reviveCap = reviveMax != null ? reviveMax.getValue() : 20.0;
        double reviveHp = Math.min(reviveCap, Math.max(2.0, reviveCap * 0.35));
        try {
            target.setHealth(reviveHp);
        } catch (IllegalArgumentException ignored) {
            // health out of range — leave as-is
        }
        run.alivePlayers.add(target.getUniqueId());
        cleanupCorpse(corpse, false);
        broadcast(run, "§a" + interactor.getName() + " revived " + target.getName() + ".");
        return true;
    }

    public void handleEntityDeath(LivingEntity entity) {
        if (entity == null) {
            return;
        }
        UUID dead = entity.getUniqueId();
        for (TowerRun run : runs.values()) {
            if (run.waveMobs.remove(dead)) {
                if (run.phase == Phase.WAVE && run.waveMobs.isEmpty()) {
                    spawnBoss(run);
                }
                return;
            }
            if (dead.equals(run.bossEntityId)) {
                run.bossEntityId = null;
                onWaveBossDefeated(run);
                return;
            }
        }
    }

    public void clearPlayerState(UUID playerId) {
        if (playerId == null) {
            return;
        }
        exitPromptByPlayer.remove(playerId);
        CorpseData corpse = corpseByPlayer.remove(playerId);
        if (corpse != null) {
            cleanupCorpse(corpse, false);
        }
        UUID runId = playerRun.remove(playerId);
        playerReturn.remove(playerId);
        if (runId == null) {
            return;
        }
        TowerRun run = runs.get(runId);
        if (run != null) {
            run.players.remove(playerId);
            run.alivePlayers.remove(playerId);
            run.wcoinBank.remove(playerId);
            run.votedExit.remove(playerId);
            if (run.players.isEmpty()) {
                closeRun(run, false, null);
            }
        }
    }

    private void tick() {
        long now = System.currentTimeMillis();
        tickCorpses(now);
        for (TowerRun run : new ArrayList<>(runs.values())) {
            if (run.players.isEmpty()) {
                closeRun(run, false, null);
                continue;
            }
            run.waveMobs.removeIf(this::isEntityInvalid);
            if (run.bossEntityId != null && isEntityInvalid(run.bossEntityId)) {
                run.bossEntityId = null;
                if (run.phase == Phase.BOSS) {
                    onWaveBossDefeated(run);
                }
            }

            if (run.phase == Phase.PREPARING && now >= run.nextPhaseAt) {
                startWave(run);
            } else if (run.phase == Phase.VOTING) {
                long remainingMs = Math.max(0L, run.nextPhaseAt - now);
                if (remainingMs == 0L) {
                    resolveVote(run);
                } else {
                    int seconds = (int) Math.ceil(remainingMs / 1000.0D);
                    sendVotingActionbar(run, seconds);
                }
            }
        }
    }

    private void tickCorpses(long now) {
        for (CorpseData corpse : new ArrayList<>(corpseByPlayer.values())) {
            if (now >= corpse.expiresAtMs) {
                cleanupCorpse(corpse, true);
            }
        }
    }

    private void startWave(TowerRun run) {
        run.wave++;
        run.bossSpawnWave = -1;
        run.voteOpenedWave = -1;
        run.phase = Phase.WAVE;
        int targetMobs = clamp(run.tower.baseMobs + (run.wave - 1) * run.tower.mobsPerWave, run.tower.baseMobs, run.tower.maxMobs);
        int spawned = 0;

        for (int i = 0; i < targetMobs; i++) {
            LivingEntity mob = spawnMob(run, randomWaveType(run.wave), false);
            if (mob == null) {
                continue;
            }
            scaleMob(mob, 1.0 + (run.wave * 0.12), 1.0 + (run.wave * 0.08));
            mob.setCustomName("§7[Wave " + run.wave + "] §f" + displayName(mob.getType()));
            mob.setCustomNameVisible(true);
            mob.addScoreboardTag("walhalla_tower_wave");
            run.waveMobs.add(mob.getUniqueId());
            spawned++;
        }

        broadcast(run, "§6Wave " + run.wave + " started! §7Enemies: §f" + spawned);
        if (spawned == 0) {
            run.wave = Math.max(0, run.wave - 1);
            run.phase = Phase.PREPARING;
            run.nextPhaseAt = System.currentTimeMillis() + 2500L;
            broadcast(run, "§cNo enemies could spawn in this room. Retrying wave start...");
        }
    }

    private void spawnBoss(TowerRun run) {
        if (run == null || run.phase != Phase.WAVE) {
            return;
        }
        if (run.bossEntityId != null || run.bossSpawnWave == run.wave) {
            return;
        }
        LivingEntity boss = spawnMob(run, randomBossType(run.wave), true);
        if (boss == null) {
            onWaveBossDefeated(run);
            return;
        }
        run.bossSpawnWave = run.wave;
        run.phase = Phase.BOSS;
        run.bossEntityId = boss.getUniqueId();
        scaleMob(boss, 2.6 + run.wave * 0.35, 1.5 + run.wave * 0.20);
        boss.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, Integer.MAX_VALUE, 0, false, false));
        boss.setCustomName("§5[Tower Boss] §dWave " + run.wave);
        boss.setCustomNameVisible(true);
        boss.addScoreboardTag("walhalla_tower_boss");
        broadcast(run, "§cWave boss spawned! Defeat it to vote Continue/Exit.");
    }

    private void onWaveBossDefeated(TowerRun run) {
        if (!runs.containsKey(run.runId)) {
            return;
        }
        if (run.phase == Phase.VOTING && run.voteOpenedWave == run.wave) {
            return;
        }
        int reward = run.tower.rewardBaseWcoin + Math.max(0, run.wave - 1) * run.tower.rewardPerWave;
        for (UUID playerId : run.players) {
            run.wcoinBank.merge(playerId, reward, Integer::sum);
        }

        run.phase = Phase.VOTING;
        run.bossEntityId = null;
        run.voteOpenedWave = run.wave;
        run.votedExit.clear();
        run.nextPhaseAt = System.currentTimeMillis() + run.tower.voteDurationMs;
        buildRunExitPortal(run);
        int stageNumber = run.currentStageIndex + 1;
        int totalStages = run.tower.stages.size();
        broadcast(run, "\u00A7eRoom " + stageNumber + "/" + totalStages + " cleared (wave " + run.wave + ").");
        broadcast(run, "\u00A77Touch the exit door or vote with /dungeon tower vote <continue|exit>.");
        broadcast(run, "§eWave " + run.wave + " cleared. Vote with §f/dungeon tower vote <continue|exit>§e.");
        broadcast(run, "§7No vote = continue.");
    }

    private void resolveVote(TowerRun run) {
        List<UUID> exiting = new ArrayList<>();
        List<UUID> staying = new ArrayList<>();
        for (UUID playerId : run.players) {
            if (run.votedExit.contains(playerId)) {
                exiting.add(playerId);
            } else {
                staying.add(playerId);
            }
        }

        for (UUID playerId : exiting) {
            removePlayerFromRun(run, playerId, true, "§aYou exited the tower after wave " + run.wave + ".");
        }
        if (staying.isEmpty()) {
            closeRun(run, false, null);
            return;
        }

        run.players.retainAll(staying);
        run.wcoinBank.keySet().retainAll(staying);
        run.votedExit.clear();
        int nextStage = Math.floorMod(run.currentStageIndex + 1, run.tower.stages.size());
        loadStageAsync(
            run,
            nextStage,
            false,
            "\u00A77Preparing next room...",
            "\u00A7cCould not load next tower room."
        );
    }

    private void removePlayerFromRun(TowerRun run, UUID playerId, boolean payout, String message) {
        Player online = Bukkit.getPlayer(playerId);
        if (payout) {
            rewardPlayer(run, playerId);
        }

        Location back = playerReturn.remove(playerId);
        playerRun.remove(playerId);
        exitPromptByPlayer.remove(playerId);
        run.players.remove(playerId);
        run.alivePlayers.remove(playerId);
        run.wcoinBank.remove(playerId);
        run.votedExit.remove(playerId);
        CorpseData corpse = corpseByPlayer.get(playerId);
        if (corpse != null) {
            cleanupCorpse(corpse, false);
        }

        if (online != null && online.isOnline()) {
            removeAbandonItems(online);
            if (back != null && back.getWorld() != null) {
                online.teleport(back);
            }
            if (online.getGameMode() == org.bukkit.GameMode.SPECTATOR) {
                online.setGameMode(org.bukkit.GameMode.SURVIVAL);
            }
            online.setInvulnerable(false);
            if (message != null && !message.isBlank()) {
                online.sendMessage(message);
            }
        }
    }

    private void removeAbandonItems(Player player) {
        if (player == null) {
            return;
        }
        for (int slot = 0; slot < player.getInventory().getSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (isAbandonItem(stack)) {
                player.getInventory().setItem(slot, null);
            }
        }
        ItemStack offhand = player.getInventory().getItemInOffHand();
        if (isAbandonItem(offhand)) {
            player.getInventory().setItemInOffHand(null);
        }
    }

    private void closeRun(TowerRun run, boolean forceTeleport, String message) {
        if (!runs.containsKey(run.runId)) {
            return;
        }
        cancelStagePreparationTasks(run);
        for (UUID playerId : new ArrayList<>(run.players)) {
            removePlayerFromRun(run, playerId, !forceTeleport, message);
        }
        despawnTracked(run.waveMobs);
        despawnEntity(run.bossEntityId);
        unregisterRunExitPortal(run.runId);
        if (templateRuntimeManager.isEnabled()) {
            Set<String> worldsToCleanup = new HashSet<>(run.preparedStageWorldNames.values());
            if (run.activeStageWorldName != null && !run.activeStageWorldName.isBlank()) {
                worldsToCleanup.add(run.activeStageWorldName);
            }
            for (String worldName : worldsToCleanup) {
                if (worldName == null || worldName.isBlank()) {
                    continue;
                }
                templateRuntimeManager.unloadAndDeleteRunWorld(worldName)
                    .exceptionally(ex -> {
                        plugin.getLogger().log(
                            Level.WARNING,
                            "[WalhallaDungeons] Could not cleanup Type3 run world " + worldName + " for run " + run.runId,
                            ex
                        );
                        return null;
                    });
            }
            run.preparedStageWorldNames.clear();
            run.activeStageWorldName = null;
        }
        runs.remove(run.runId);
        if (run.slot >= 0) {
            slotRun.remove(run.slot, run.runId);
        }
        if (run.tower.activeRunId != null && run.tower.activeRunId.equals(run.runId)) {
            run.tower.activeRunId = null;
        }
    }

    private void cancelStagePreparationTasks(TowerRun run) {
        for (BukkitRunnable task : new ArrayList<>(run.activeStagePasteTasks.values())) {
            if (task != null) {
                task.cancel();
            }
        }
        run.activeStagePasteTasks.clear();
        run.preparingStages.clear();
        run.stagePrepareStartedAtMs.clear();
        run.pendingStagePrepareCallbacks.clear();
    }

    private void rewardPlayer(TowerRun run, UUID playerId) {
        int amount = run.wcoinBank.getOrDefault(playerId, 0);
        if (amount <= 0) {
            return;
        }
        Player player = Bukkit.getPlayer(playerId);
        if (player == null || !player.isOnline()) {
            return;
        }
        tokenManager.rewardDirect(player, amount, 0, "tower_wave:" + run.tower.dungeonId);
    }

    private void sendVotingActionbar(TowerRun run, int seconds) {
        for (UUID playerId : run.players) {
            Player player = Bukkit.getPlayer(playerId);
            if (player != null && player.isOnline()) {
                player.sendActionBar("§eVote: §acontinue §8| §cexit §7(" + seconds + "s)");
            }
        }
    }

    private void broadcast(TowerRun run, String message) {
        for (UUID playerId : run.players) {
            Player player = Bukkit.getPlayer(playerId);
            if (player != null && player.isOnline()) {
                player.sendMessage(message);
            }
        }
    }

    private TowerRun runFor(UUID playerId) {
        UUID runId = playerRun.get(playerId);
        return runId == null ? null : runs.get(runId);
    }

    private String activeRunWorldName(TowerRun run) {
        if (run == null) {
            return "null";
        }
        if (run.currentStageSpawn != null && run.currentStageSpawn.getWorld() != null) {
            return run.currentStageSpawn.getWorld().getName();
        }
        if (run.activeStageWorldName != null && !run.activeStageWorldName.isBlank()) {
            return run.activeStageWorldName;
        }
        if (run.instanceWorld != null) {
            return run.instanceWorld.getName();
        }
        return "null";
    }

    private LivingEntity spawnMob(TowerRun run, EntityType type, boolean boss) {
        World world = run.currentStageSpawn == null ? null : run.currentStageSpawn.getWorld();
        if (world == null) {
            world = run.instanceWorld;
        }
        if (world == null) {
            return null;
        }
        Location loc;
        if (boss && run.currentBossSpawn != null) {
            loc = findSafeStandingLocation(run.currentBossSpawn.clone());
        } else if (!run.currentStageMobNodes.isEmpty()) {
            int idx = ThreadLocalRandom.current().nextInt(run.currentStageMobNodes.size());
            loc = randomSpawn(run.currentStageMobNodes.get(idx), MOB_NODE_RANDOM_RADIUS);
        } else {
            loc = randomSpawn(run.currentStageSpawn, run.currentStageRadius);
        }
        try {
            return (LivingEntity) world.spawnEntity(loc, type);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private Location randomSpawn(Location center, int radius) {
        World world = center.getWorld();
        if (world == null) {
            return center.clone();
        }
        int horizontalRadius = Math.max(1, radius);
        int baseY = center.getBlockY();
        for (int i = 0; i < 20; i++) {
            int x = center.getBlockX() + ThreadLocalRandom.current().nextInt(-horizontalRadius, horizontalRadius + 1);
            int z = center.getBlockZ() + ThreadLocalRandom.current().nextInt(-horizontalRadius, horizontalRadius + 1);
            Location probe = new Location(world, x + 0.5, baseY, z + 0.5, center.getYaw(), center.getPitch());
            Location safe = findSafeStandingLocation(probe);
            if (isSafeStandingPosition(safe)) {
                safe.setYaw(center.getYaw());
                safe.setPitch(center.getPitch());
                return safe;
            }
        }
        Location fallback = findSafeStandingLocation(center.clone());
        if (isSafeStandingPosition(fallback)) {
            fallback.setYaw(center.getYaw());
            fallback.setPitch(center.getPitch());
            return fallback;
        }
        return center.clone();
    }

    private Location resolveSafeStageSpawn(TowerRun run, StageConfig stage, Location origin) {
        Location preferred = offsetLocation(origin, stage.spawnOffsetX, stage.spawnOffsetY, stage.spawnOffsetZ, stage.spawnYaw, stage.spawnPitch);
        if (!isChunkLoaded(preferred)) {
            plugin.getLogger().warning("[WalhallaDungeons] Stage spawn chunk not loaded for " + run.tower.id
                + " stage " + stage.id + ". Using configured spawn without safety scan to avoid main-thread stall.");
            return clampWorldY(preferred.clone());
        }
        Location safe = findSafeStandingLocation(preferred.clone());
        if (isSafeStandingPosition(safe)) {
            return safe;
        }

        Location originProbe = origin.clone().add(0.5, 1.0, 0.5);
        if (!isChunkLoaded(originProbe)) {
            plugin.getLogger().warning("[WalhallaDungeons] Stage origin chunk not loaded for " + run.tower.id
                + " stage " + stage.id + ". Using configured spawn fallback.");
            return clampWorldY(preferred.clone());
        }

        Location fallback = findSafeStandingLocation(origin.clone().add(0.5, 1.0, 0.5));
        if (isSafeStandingPosition(fallback)) {
            fallback.setYaw(preferred.getYaw());
            fallback.setPitch(preferred.getPitch());
            plugin.getLogger().warning("[WalhallaDungeons] Stage spawn looked unsafe for " + run.tower.id
                + " stage " + stage.id + ". Using stage-origin fallback spawn.");
            return fallback;
        }

        Location emergency = origin.clone().add(0.5, 1.0, 0.5);
        World world = emergency.getWorld();
        if (world != null) {
            int minY = world.getMinHeight() + 2;
            int maxY = world.getMaxHeight() - 2;
            emergency.setY(Math.max(minY, Math.min(maxY, emergency.getY())));

            if (isChunkLoaded(emergency)) {
                Block floor = emergency.clone().add(0.0, -1.0, 0.0).getBlock();
                if (!floor.getType().isSolid()) {
                    floor.setType(Material.BARRIER, false);
                }
                Block feet = emergency.getBlock();
                if (!feet.isPassable()) {
                    feet.setType(Material.AIR, false);
                }
                Block head = emergency.clone().add(0.0, 1.0, 0.0).getBlock();
                if (!head.isPassable()) {
                    head.setType(Material.AIR, false);
                }
            }
        }
        emergency.setYaw(preferred.getYaw());
        emergency.setPitch(preferred.getPitch());
        plugin.getLogger().warning("[WalhallaDungeons] Stage spawn fallback escalated to emergency platform for "
            + run.tower.id + " stage " + stage.id + ".");
        return emergency;
    }

    private Location findSafeStandingLocation(Location source) {
        if (source == null || source.getWorld() == null) {
            return source;
        }
        Location probe = source.clone();
        World world = probe.getWorld();
        int minY = Math.max(world.getMinHeight() + 1, probe.getBlockY() - 8);
        int maxY = Math.min(world.getMaxHeight() - 2, probe.getBlockY() + 16);

        for (int y = probe.getBlockY(); y <= maxY; y++) {
            probe.setY(y);
            if (isSafeStandingPosition(probe)) {
                return probe.clone();
            }
        }
        for (int y = probe.getBlockY() - 1; y >= minY; y--) {
            probe.setY(y);
            if (isSafeStandingPosition(probe)) {
                return probe.clone();
            }
        }
        return source.clone();
    }

    private boolean isSafeStandingPosition(Location location) {
        if (location == null || location.getWorld() == null) {
            return false;
        }
        if (!isChunkLoaded(location)) {
            return false;
        }
        Block feet = location.getBlock();
        Block head = location.clone().add(0.0, 1.0, 0.0).getBlock();
        Block floor = location.clone().add(0.0, -1.0, 0.0).getBlock();
        return feet.isPassable() && head.isPassable() && floor.getType().isSolid();
    }

    private boolean isChunkLoaded(Location location) {
        if (location == null || location.getWorld() == null) {
            return false;
        }
        World world = location.getWorld();
        int chunkX = location.getBlockX() >> 4;
        int chunkZ = location.getBlockZ() >> 4;
        return world.isChunkLoaded(chunkX, chunkZ);
    }

    private Location clampWorldY(Location location) {
        if (location == null || location.getWorld() == null) {
            return location;
        }
        World world = location.getWorld();
        int minY = world.getMinHeight() + 2;
        int maxY = world.getMaxHeight() - 2;
        location.setY(Math.max(minY, Math.min(maxY, location.getY())));
        return location;
    }

    private boolean isEntityInvalid(UUID entityId) {
        var entity = Bukkit.getEntity(entityId);
        return !(entity instanceof LivingEntity living) || living.isDead() || !living.isValid();
    }

    private void despawnTracked(Set<UUID> ids) {
        for (UUID id : new ArrayList<>(ids)) {
            despawnEntity(id);
        }
        ids.clear();
    }

    private void despawnEntity(UUID id) {
        if (id == null) {
            return;
        }
        var entity = Bukkit.getEntity(id);
        if (entity instanceof LivingEntity living && living.isValid() && !living.isDead()) {
            living.remove();
        }
    }

    private List<ItemStack> copyInventory(Player player) {
        List<ItemStack> all = new ArrayList<>();
        for (ItemStack stack : player.getInventory().getContents()) {
            if (stack != null && stack.getType() != org.bukkit.Material.AIR) {
                all.add(stack.clone());
            }
        }
        for (ItemStack stack : player.getInventory().getArmorContents()) {
            if (stack != null && stack.getType() != org.bukkit.Material.AIR) {
                all.add(stack.clone());
            }
        }
        ItemStack offhand = player.getInventory().getItemInOffHand();
        if (offhand != null && offhand.getType() != org.bukkit.Material.AIR) {
            all.add(offhand.clone());
        }
        return all;
    }

    private void deliverLoot(Player looter, List<ItemStack> loot) {
        if (loot == null || loot.isEmpty()) {
            return;
        }
        for (ItemStack stack : loot) {
            if (stack == null || stack.getType() == org.bukkit.Material.AIR) {
                continue;
            }
            Map<Integer, ItemStack> overflow = looter.getInventory().addItem(stack.clone());
            if (!overflow.isEmpty()) {
                for (ItemStack remain : overflow.values()) {
                    looter.getWorld().dropItemNaturally(looter.getLocation(), remain);
                }
            }
        }
    }

    private void cleanupCorpse(CorpseData corpse, boolean notifyOwner) {
        if (corpse == null) {
            return;
        }
        corpseByPlayer.remove(corpse.ownerPlayerId);
        corpseByEntity.remove(corpse.corpseEntityId);
        var entity = Bukkit.getEntity(corpse.corpseEntityId);
        if (entity instanceof ArmorStand stand && stand.isValid() && !stand.isDead()) {
            stand.remove();
        }
        if (notifyOwner) {
            Player owner = Bukkit.getPlayer(corpse.ownerPlayerId);
            if (owner != null && owner.isOnline()) {
                owner.sendMessage("§7Your corpse vanished.");
            }
        }
    }

    private void openExitPrompt(Player player, TowerRun run, ExitMode explicitMode) {
        ExitMode mode = explicitMode != null ? explicitMode : (run.phase == Phase.VOTING ? ExitMode.VOTE_EXIT : ExitMode.ABANDON);
        String confirmName = mode == ExitMode.VOTE_EXIT ? "\u00A7aConfirm EXIT vote" : "\u00A7cConfirm ABANDON";
        String detail1 = mode == ExitMode.VOTE_EXIT
            ? "\u00A77You will leave after this round."
            : "\u00A77Leave now and lose banked WCOIN.";
        String detail2 = mode == ExitMode.VOTE_EXIT
            ? "\u00A77No vote means continue."
            : "\u00A77Use this if the run is too hard.";

        exitPromptByPlayer.put(player.getUniqueId(), new TowerExitPrompt(run.runId, mode));
        Inventory menu = Bukkit.createInventory(null, 9, EXIT_MENU_TITLE);
        menu.setItem(EXIT_MENU_CONFIRM_SLOT, menuItem(Material.LIME_DYE, confirmName, detail1, detail2));
        menu.setItem(EXIT_MENU_CANCEL_SLOT, menuItem(Material.BARRIER, "\u00A77Cancel", "\u00A77Stay in the tower."));
        player.openInventory(menu);
    }

    private ItemStack menuItem(Material material, String name, String... loreLines) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            List<String> lore = new ArrayList<>();
            if (loreLines != null) {
                for (String line : loreLines) {
                    if (line != null && !line.isBlank()) {
                        lore.add(line);
                    }
                }
            }
            if (!lore.isEmpty()) {
                meta.setLore(lore);
            }
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private void buildRunExitPortal(TowerRun run) {
        if (run == null || run.tower == null) {
            return;
        }
        Location anchor = run.currentDoorAnchor != null
            ? run.currentDoorAnchor.clone()
            : (run.currentStageSpawn != null ? run.currentStageSpawn.clone() : (run.tower.arenaSpawn != null ? run.tower.arenaSpawn.clone() : null));
        if (anchor == null || anchor.getWorld() == null) {
            return;
        }
        World world = anchor.getWorld();
        Facing facing = Facing.fromYaw(anchor.getYaw());
        int baseX = anchor.getBlockX();
        int baseY = anchor.getBlockY();
        int baseZ = anchor.getBlockZ();
        int localZ = -4;

        for (int x = -1; x <= 1; x++) {
            for (int y = 0; y <= 3; y++) {
                boolean frame = Math.abs(x) == 1 || y == 3;
                Material material = frame ? Material.CRYING_OBSIDIAN : Material.AIR;
                setRunTrackedType(run.runId, world, baseX, baseY, baseZ, facing, x, y, localZ, material);
                registerRunExitTrigger(run.runId, world, baseX, baseY, baseZ, facing, x, y, localZ);
            }
            setRunTrackedType(run.runId, world, baseX, baseY, baseZ, facing, x, -1, localZ, Material.POLISHED_DEEPSLATE);
        }

        setRunTrackedType(run.runId, world, baseX, baseY, baseZ, facing, 0, 0, localZ, Material.RESPAWN_ANCHOR);
        setRunTrackedType(run.runId, world, baseX, baseY, baseZ, facing, -2, 0, localZ, Material.SOUL_CAMPFIRE);
        setRunTrackedType(run.runId, world, baseX, baseY, baseZ, facing, 2, 0, localZ, Material.SOUL_CAMPFIRE);
    }

    private void unregisterRunExitPortal(UUID runId) {
        Map<BlockKey, Material> original = runExitOriginalBlocks.remove(runId);
        if (original != null) {
            for (Map.Entry<BlockKey, Material> entry : original.entrySet()) {
                BlockKey key = entry.getKey();
                World world = Bukkit.getWorld(key.worldId);
                if (world == null) {
                    continue;
                }
                Block block = world.getBlockAt(key.x, key.y, key.z);
                block.setType(entry.getValue(), false);
            }
        }
        runExitTriggers.remove(runId);
    }

    private void registerRunExitTrigger(
        UUID runId,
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
        runExitTriggers.computeIfAbsent(runId, ignored -> new HashSet<>()).add(BlockKey.of(block));
    }

    private void setRunTrackedType(
        UUID runId,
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
        BlockKey blockKey = BlockKey.of(block);
        runExitOriginalBlocks
            .computeIfAbsent(runId, ignored -> new HashMap<>())
            .putIfAbsent(blockKey, block.getType());
        block.setType(material, false);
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
        return switch (facing) {
            case NORTH -> world.getBlockAt(baseX + localX, baseY + localY, baseZ + localZ);
            case SOUTH -> world.getBlockAt(baseX - localX, baseY + localY, baseZ - localZ);
            case EAST -> world.getBlockAt(baseX - localZ, baseY + localY, baseZ + localX);
            case WEST -> world.getBlockAt(baseX + localZ, baseY + localY, baseZ - localX);
        };
    }

    private void scaleMob(LivingEntity mob, double healthMultiplier, double damageMultiplier) {
        AttributeInstance maxHealth = mob.getAttribute(Attribute.MAX_HEALTH);
        if (maxHealth != null) {
            double scaled = Math.max(2.0, maxHealth.getBaseValue() * Math.max(0.2, healthMultiplier));
            maxHealth.setBaseValue(scaled);
            mob.setHealth(scaled);
        }
        AttributeInstance attack = mob.getAttribute(Attribute.ATTACK_DAMAGE);
        if (attack != null) {
            double scaled = Math.max(1.0, attack.getBaseValue() * Math.max(0.2, damageMultiplier));
            attack.setBaseValue(scaled);
        }
    }

    private EntityType randomWaveType(int wave) {
        if (wave <= 2) return pick(EntityType.ZOMBIE, EntityType.HUSK, EntityType.SPIDER);
        if (wave <= 5) return pick(EntityType.HUSK, EntityType.CAVE_SPIDER, EntityType.PILLAGER, EntityType.SKELETON);
        if (wave <= 8) return pick(EntityType.WITHER_SKELETON, EntityType.PILLAGER, EntityType.VINDICATOR, EntityType.BLAZE);
        return pick(EntityType.WITHER_SKELETON, EntityType.BLAZE, EntityType.VINDICATOR, EntityType.PIGLIN_BRUTE);
    }

    private EntityType randomBossType(int wave) {
        if (wave <= 3) return pick(EntityType.VINDICATOR, EntityType.RAVAGER);
        if (wave <= 6) return pick(EntityType.WITHER_SKELETON, EntityType.PIGLIN_BRUTE, EntityType.EVOKER);
        return pick(EntityType.EVOKER, EntityType.WARDEN, EntityType.PIGLIN_BRUTE);
    }

    private EntityType pick(EntityType... candidates) {
        return candidates[ThreadLocalRandom.current().nextInt(candidates.length)];
    }

    private String displayName(EntityType type) {
        String[] parts = type.name().toLowerCase(Locale.ROOT).split("_");
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (part.isBlank()) continue;
            if (!out.isEmpty()) out.append(' ');
            out.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return out.toString();
    }

    private int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private List<StageConfig> readTowerStages(
        ConfigurationSection towerSection,
        World world,
        Location legacyArena,
        int defaultSpawnRadius
    ) {
        List<StageConfig> stages = new ArrayList<>();
        if (towerSection == null || world == null) {
            return stages;
        }

        ConfigurationSection stagesSection = towerSection.getConfigurationSection("stages");
        if (stagesSection != null) {
            List<String> keys = new ArrayList<>(stagesSection.getKeys(false));
            keys.sort((a, b) -> {
                try {
                    return Integer.compare(Integer.parseInt(a), Integer.parseInt(b));
                } catch (NumberFormatException ignored) {
                    return a.compareToIgnoreCase(b);
                }
            });
            for (String key : keys) {
                ConfigurationSection stageSection = stagesSection.getConfigurationSection(key);
                if (stageSection == null) {
                    continue;
                }
                String schematicPath = stageSection.getString("map.schematic", stageSection.getString("schematic", ""));
                if (schematicPath == null || schematicPath.isBlank()) {
                    continue;
                }

                RelativeLocation spawnDefault = new RelativeLocation(0.5, 1.0, 0.5, legacyArena.getYaw(), legacyArena.getPitch());
                RelativeLocation bossDefault = new RelativeLocation(8.5, 1.0, 0.5, legacyArena.getYaw(), legacyArena.getPitch());
                RelativeLocation doorDefault = new RelativeLocation(-4.0, 0.0, 0.0, legacyArena.getYaw(), legacyArena.getPitch());
                RelativeLocation originDefault = new RelativeLocation(0.0, 0.0, 0.0, legacyArena.getYaw(), legacyArena.getPitch());

                RelativeLocation originOffset = readRelativeLocation(
                    stageSection.getConfigurationSection("origin-offset"),
                    originDefault
                );
                RelativeLocation spawnOffset = readRelativeLocation(
                    stageSection.getConfigurationSection("spawn-offset"),
                    spawnDefault
                );
                RelativeLocation bossOffset = readRelativeLocation(
                    stageSection.getConfigurationSection("boss-offset"),
                    bossDefault
                );
                RelativeLocation doorOffset = readRelativeLocation(
                    stageSection.getConfigurationSection("door-offset"),
                    doorDefault
                );

                int stageRadius = clamp(stageSection.getInt("spawn-radius", defaultSpawnRadius), MIN_STAGE_SPAWN_RADIUS, MAX_STAGE_SPAWN_RADIUS);
                List<RelativeLocation> mobOffsets = readRelativeLocations(stageSection.getMapList("mob-spawns"));
                stages.add(new StageConfig(
                    key,
                    schematicPath,
                    originOffset.x,
                    originOffset.y,
                    originOffset.z,
                    spawnOffset.x,
                    spawnOffset.y,
                    spawnOffset.z,
                    spawnOffset.yaw,
                    spawnOffset.pitch,
                    bossOffset.x,
                    bossOffset.y,
                    bossOffset.z,
                    doorOffset.x,
                    doorOffset.y,
                    doorOffset.z,
                    stageRadius,
                    mobOffsets
                ));
            }
        }

        if (!stages.isEmpty()) {
            return stages;
        }

        String legacyPath = towerSection.getString("map.schematic", "");
        if (legacyPath == null || legacyPath.isBlank()) {
            return stages;
        }

        Location legacyOrigin = readLocation(towerSection.getConfigurationSection("map.origin"), world, legacyArena);
        Location legacySpawn = readLocation(towerSection.getConfigurationSection("arena-spawn"), world, legacyArena);
        RelativeLocation spawnOffset = relativeFromAbsolute(legacyOrigin, legacySpawn);
        RelativeLocation bossOffset = new RelativeLocation(spawnOffset.x + 8.0, spawnOffset.y, spawnOffset.z, legacySpawn.getYaw(), legacySpawn.getPitch());
        RelativeLocation doorOffset = new RelativeLocation(spawnOffset.x - 4.0, Math.max(0.0, spawnOffset.y - 1.0), spawnOffset.z, legacySpawn.getYaw(), legacySpawn.getPitch());

        stages.add(new StageConfig(
            "1",
            legacyPath,
            0.0,
            0.0,
            0.0,
            spawnOffset.x,
            spawnOffset.y,
            spawnOffset.z,
            legacySpawn.getYaw(),
            legacySpawn.getPitch(),
            bossOffset.x,
            bossOffset.y,
            bossOffset.z,
            doorOffset.x,
            doorOffset.y,
            doorOffset.z,
            Math.max(8, defaultSpawnRadius),
            List.of()
        ));
        return stages;
    }

    private RelativeLocation relativeFromAbsolute(Location origin, Location absolute) {
        if (origin == null || absolute == null) {
            return new RelativeLocation(0.0, 0.0, 0.0, 0f, 0f);
        }
        return new RelativeLocation(
            absolute.getX() - origin.getX(),
            absolute.getY() - origin.getY(),
            absolute.getZ() - origin.getZ(),
            absolute.getYaw(),
            absolute.getPitch()
        );
    }

    private List<RelativeLocation> readRelativeLocations(List<Map<?, ?>> rows) {
        List<RelativeLocation> result = new ArrayList<>();
        if (rows == null || rows.isEmpty()) {
            return result;
        }
        for (Map<?, ?> row : rows) {
            if (row == null) {
                continue;
            }
            double x = readMapDouble(row, "x", Double.NaN);
            double y = readMapDouble(row, "y", Double.NaN);
            double z = readMapDouble(row, "z", Double.NaN);
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
                continue;
            }
            float yaw = (float) readMapDouble(row, "yaw", 0.0);
            float pitch = (float) readMapDouble(row, "pitch", 0.0);
            result.add(new RelativeLocation(x, y, z, yaw, pitch));
        }
        return result;
    }

    private double readMapDouble(Map<?, ?> row, String key, double fallback) {
        if (row == null || key == null) {
            return fallback;
        }
        Object raw = row.get(key);
        if (raw instanceof Number number) {
            return number.doubleValue();
        }
        if (raw instanceof String str) {
            try {
                return Double.parseDouble(str);
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    private RelativeLocation readRelativeLocation(ConfigurationSection section, RelativeLocation fallback) {
        if (fallback == null) {
            fallback = new RelativeLocation(0.0, 0.0, 0.0, 0f, 0f);
        }
        if (section == null) {
            return fallback;
        }
        return new RelativeLocation(
            section.getDouble("x", fallback.x),
            section.getDouble("y", fallback.y),
            section.getDouble("z", fallback.z),
            (float) section.getDouble("yaw", fallback.yaw),
            (float) section.getDouble("pitch", fallback.pitch)
        );
    }

    private Location offsetLocation(Location origin, double offsetX, double offsetY, double offsetZ, float yaw, float pitch) {
        return new Location(
            origin.getWorld(),
            origin.getX() + offsetX,
            origin.getY() + offsetY,
            origin.getZ() + offsetZ,
            yaw,
            pitch
        );
    }

    private Location readLocation(ConfigurationSection section, World world, Location fallback) {
        if (section == null) return fallback.clone();
        return new Location(
            world,
            section.getDouble("x", fallback.getX()),
            section.getDouble("y", fallback.getY()),
            section.getDouble("z", fallback.getZ()),
            (float) section.getDouble("yaw", fallback.getYaw()),
            (float) section.getDouble("pitch", fallback.getPitch())
        );
    }

    private boolean pasteSchematicIfConfigured(ConfigurationSection mapSection, World world, String dungeonId, Location fallbackOrigin) {
        if (mapSection == null || world == null) return false;
        String schematicPath = mapSection.getString("schematic", "");
        if (schematicPath == null || schematicPath.isBlank()) return false;

        File schematic = resolveFile(schematicPath);
        if (schematic == null || !schematic.isFile()) {
            plugin.getLogger().warning("[WalhallaDungeons] Type3 map file missing for " + dungeonId + ": " + schematicPath);
            return false;
        }

        Location origin = readLocation(mapSection.getConfigurationSection("origin"), world, fallbackOrigin);
        if (pasteSchematic(world, schematic, origin, true)) {
            plugin.getLogger().info("[WalhallaDungeons] Type3 map pasted for " + dungeonId + ": " + schematic.getName());
            return true;
        } else {
            plugin.getLogger().warning("[WalhallaDungeons] Type3 map paste failed for " + dungeonId + ": " + schematic.getName());
            return false;
        }
    }

    private void pasteSchematicAsync(
        World world,
        File schematic,
        Location origin,
        boolean ignoreAirBlocks,
        Consumer<Boolean> callback,
        Consumer<BukkitRunnable> onTaskCreated
    ) {
        if (world == null || schematic == null || origin == null) {
            callback.accept(false);
            return;
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            PastePlan plan = null;
            try {
                plan = loadPastePlan(schematic, origin, ignoreAirBlocks);
            } catch (Throwable ex) {
                plugin.getLogger().log(
                    Level.SEVERE,
                    "[WalhallaDungeons] Type3 async stage plan failed for " + schematic.getAbsolutePath(),
                    ex
                );
            }
            PastePlan finalPlan = plan;
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (finalPlan == null) {
                    callback.accept(false);
                    return;
                }
                if (finalPlan.blocks.isEmpty()) {
                    callback.accept(true);
                    return;
                }
                plugin.getLogger().info("[WalhallaDungeons] Type3 incremental paste queued for " + schematic.getName()
                    + " blocks=" + finalPlan.blocks.size() + "/" + finalPlan.sourceVolume
                    + " ignoreAir=" + finalPlan.ignoreAir + ".");
                BukkitRunnable task = new BukkitRunnable() {
                    int index = 0;
                    final long startedAtMs = System.currentTimeMillis();

                    @Override
                    public void run() {
                        int placed = 0;
                        long deadlineNs = System.nanoTime() + (stagePasteMaxMillisPerTick * 1_000_000L);
                        try {
                            while (index < finalPlan.blocks.size()
                                && placed < stagePasteBlocksPerTick
                                && System.nanoTime() < deadlineNs) {
                                PasteBlock block = finalPlan.blocks.get(index++);
                                BlockData blockData = BukkitAdapter.adapt(block.state);
                                world.getBlockAt(block.x, block.y, block.z).setBlockData(blockData, false);
                                placed++;
                            }
                        } catch (Throwable ex) {
                            cancel();
                            plugin.getLogger().log(
                                Level.SEVERE,
                                "[WalhallaDungeons] Type3 incremental paste failed for " + schematic.getAbsolutePath()
                                    + " at block index " + index + "/" + finalPlan.blocks.size(),
                                ex
                            );
                            callback.accept(false);
                            return;
                        }
                        if (index >= finalPlan.blocks.size()) {
                            cancel();
                            long elapsed = Math.max(0L, System.currentTimeMillis() - startedAtMs);
                            plugin.getLogger().info("[WalhallaDungeons] Type3 incremental paste completed for " + schematic.getName()
                                + " in " + elapsed + "ms (" + finalPlan.blocks.size() + " blocks).");
                            callback.accept(true);
                        }
                    }
                };
                onTaskCreated.accept(task);
                task.runTaskTimer(plugin, 1L, 1L);
            });
        });
    }

    private PastePlan loadPastePlan(File schematic, Location origin, boolean ignoreAirBlocks) throws IOException {
        ClipboardFormat format = ClipboardFormats.findByFile(schematic);
        if (format == null) {
            plugin.getLogger().warning("[WalhallaDungeons] Unsupported schematic format: " + schematic.getAbsolutePath());
            return null;
        }
        Clipboard clipboard;
        try (ClipboardReader reader = format.getReader(new FileInputStream(schematic))) {
            clipboard = reader.read();
        }

        BlockVector3 min = clipboard.getRegion().getMinimumPoint();
        BlockVector3 max = clipboard.getRegion().getMaximumPoint();
        long sizeX = (long) max.x() - min.x() + 1L;
        long sizeY = (long) max.y() - min.y() + 1L;
        long sizeZ = (long) max.z() - min.z() + 1L;
        long volume = sizeX * sizeY * sizeZ;
        boolean finalIgnoreAir = ignoreAirBlocks;
        if (!finalIgnoreAir && volume > stagePasteVolumeHardLimit) {
            plugin.getLogger().warning("[WalhallaDungeons] Large stage schematic detected (" + volume + " blocks, " + schematic.getName()
                + "). Forcing ignoreAir to avoid watchdog stalls.");
            finalIgnoreAir = true;
        }

        List<PasteBlock> blocks = new ArrayList<>();
        int baseX = origin.getBlockX() - min.getBlockX();
        int baseY = origin.getBlockY() - min.getBlockY();
        int baseZ = origin.getBlockZ() - min.getBlockZ();

        for (int y = min.getBlockY(); y <= max.getBlockY(); y++) {
            for (int z = min.getBlockZ(); z <= max.getBlockZ(); z++) {
                for (int x = min.getBlockX(); x <= max.getBlockX(); x++) {
                    BlockVector3 source = BlockVector3.at(x, y, z);
                    com.sk89q.worldedit.world.block.BlockState state = clipboard.getBlock(source);
                    if (finalIgnoreAir && isWorldEditAir(state)) {
                        continue;
                    }
                    blocks.add(new PasteBlock(baseX + x, baseY + y, baseZ + z, state));
                }
            }
        }
        return new PastePlan(blocks, volume, finalIgnoreAir);
    }

    private boolean isWorldEditAir(com.sk89q.worldedit.world.block.BlockState state) {
        if (state == null) {
            return true;
        }
        try {
            return state.getBlockType().getMaterial().isAir();
        } catch (Throwable ignored) {
            String id = state.getBlockType().id();
            return "minecraft:air".equals(id)
                || "minecraft:cave_air".equals(id)
                || "minecraft:void_air".equals(id);
        }
    }

    private boolean pasteSchematic(World world, File schematic, Location origin, boolean ignoreAirBlocks) {
        try {
            ClipboardFormat format = ClipboardFormats.findByFile(schematic);
            if (format == null) {
                plugin.getLogger().warning("[WalhallaDungeons] Unsupported schematic format: " + schematic.getAbsolutePath());
                return false;
            }

            Clipboard clipboard;
            try (ClipboardReader reader = format.getReader(new FileInputStream(schematic))) {
                clipboard = reader.read();
            }
            BlockVector3 regionMin = clipboard.getRegion().getMinimumPoint();
            BlockVector3 regionMax = clipboard.getRegion().getMaximumPoint();
            long sizeX = (long) regionMax.x() - regionMin.x() + 1L;
            long sizeY = (long) regionMax.y() - regionMin.y() + 1L;
            long sizeZ = (long) regionMax.z() - regionMin.z() + 1L;
            long volume = sizeX * sizeY * sizeZ;
            if (!ignoreAirBlocks && volume > stagePasteVolumeHardLimit) {
                plugin.getLogger().warning("[WalhallaDungeons] Large stage schematic detected (" + volume + " blocks, " + schematic.getName()
                    + "). Forcing ignoreAir to avoid watchdog stalls.");
                ignoreAirBlocks = true;
            }
            BlockVector3 min = clipboard.getRegion().getMinimumPoint();
            int pasteX = origin.getBlockX() - min.getBlockX();
            int pasteY = origin.getBlockY() - min.getBlockY();
            int pasteZ = origin.getBlockZ() - min.getBlockZ();
            BlockVector3 to = BlockVector3.at(pasteX, pasteY, pasteZ);

            try (EditSession editSession = WorldEdit.getInstance().newEditSession(BukkitAdapter.adapt(world))) {
                editSession.setFastMode(true);
                editSession.setTrackingHistory(false);
                editSession.setSideEffectApplier(SideEffectSet.none());
                Operation operation = new ClipboardHolder(clipboard)
                    .createPaste(editSession)
                    .to(to)
                    .ignoreAirBlocks(ignoreAirBlocks)
                    .build();
                Operations.complete(operation);
            }
            return true;
        } catch (Throwable ex) {
            String worldName = world == null ? "null" : world.getName();
            String originText = origin == null
                ? "null"
                : (origin.getBlockX() + "," + origin.getBlockY() + "," + origin.getBlockZ());
            plugin.getLogger().log(
                Level.SEVERE,
                "[WalhallaDungeons] Type3 stage paste exception. schematic="
                    + schematic.getAbsolutePath()
                    + ", world=" + worldName
                    + ", origin=" + originText
                    + ", ignoreAir=" + ignoreAirBlocks,
                ex
            );
            return false;
        }
    }

    private File resolveFile(String path) {
        if (path == null || path.isBlank()) return null;
        File configured = new File(path);
        if (configured.isAbsolute()) return configured;
        File resolved = new File(plugin.getDataFolder(), path);
        if (resolved.isFile()) return resolved;

        String resourcePath = path.replace('\\', '/');
        try (InputStream resource = plugin.getResource(resourcePath)) {
            if (resource == null) return resolved;
            File parent = resolved.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            Files.copy(resource, resolved.toPath(), StandardCopyOption.REPLACE_EXISTING);
            plugin.getLogger().info("[WalhallaDungeons] Extracted bundled Type3 schematic: " + resourcePath);
        } catch (IOException ex) {
            plugin.getLogger().warning("[WalhallaDungeons] Could not extract Type3 schematic " + resourcePath + ": " + ex.getMessage());
        }
        return resolved;
    }

    private enum ExitMode {
        ABANDON,
        VOTE_EXIT
    }

    private static final class TowerExitPrompt {
        private final UUID runId;
        private final ExitMode mode;

        private TowerExitPrompt(UUID runId, ExitMode mode) {
            this.runId = runId;
            this.mode = mode;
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

        private static BlockKey of(Block block) {
            return new BlockKey(block.getWorld().getUID(), block.getX(), block.getY(), block.getZ());
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof BlockKey other)) {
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
    }

    private enum Facing {
        NORTH,
        SOUTH,
        EAST,
        WEST;

        private static Facing fromYaw(float yaw) {
            float normalized = yaw % 360f;
            if (normalized < 0f) {
                normalized += 360f;
            }
            if (normalized >= 45f && normalized < 135f) {
                return WEST;
            }
            if (normalized >= 135f && normalized < 225f) {
                return NORTH;
            }
            if (normalized >= 225f && normalized < 315f) {
                return EAST;
            }
            return SOUTH;
        }
    }

    private enum Phase {
        LOADING,
        PREPARING,
        WAVE,
        BOSS,
        VOTING
    }

    private static final class TowerConfig {
        private final String id;
        private final String dungeonId;
        private final Location entry;
        private final Location arenaSpawn;
        private final int minPlayers;
        private final int maxPlayers;
        private final int baseMobs;
        private final int mobsPerWave;
        private final int maxMobs;
        private final int rewardBaseWcoin;
        private final int rewardPerWave;
        private final long startDelayMs;
        private final long voteDurationMs;
        private final int arenaRadius;
        private final String zoneMode;
        private final boolean instancedRuns;
        private final boolean lootOnCorpse;
        private final long corpseDurationMs;
        private final List<StageConfig> stages;
        private volatile UUID activeRunId;

        private TowerConfig(
            String id,
            String dungeonId,
            Location entry,
            Location arenaSpawn,
            int minPlayers,
            int maxPlayers,
            int baseMobs,
            int mobsPerWave,
            int maxMobs,
            int rewardBaseWcoin,
            int rewardPerWave,
            long startDelayMs,
            long voteDurationMs,
            String zoneMode,
            boolean instancedRuns,
            boolean lootOnCorpse,
            long corpseDurationMs,
            int arenaRadius,
            List<StageConfig> stages
        ) {
            this.id = id;
            this.dungeonId = dungeonId;
            this.entry = entry;
            this.arenaSpawn = arenaSpawn;
            this.minPlayers = minPlayers;
            this.maxPlayers = maxPlayers;
            this.baseMobs = baseMobs;
            this.mobsPerWave = mobsPerWave;
            this.maxMobs = maxMobs;
            this.rewardBaseWcoin = rewardBaseWcoin;
            this.rewardPerWave = rewardPerWave;
            this.startDelayMs = startDelayMs;
            this.voteDurationMs = voteDurationMs;
            this.arenaRadius = arenaRadius;
            this.zoneMode = zoneMode;
            this.instancedRuns = instancedRuns;
            this.lootOnCorpse = lootOnCorpse;
            this.corpseDurationMs = corpseDurationMs;
            this.stages = stages == null ? List.of() : List.copyOf(stages);
        }
    }

    private static final class StageConfig {
        private final String id;
        private final String schematicPath;
        private final double originOffsetX;
        private final double originOffsetY;
        private final double originOffsetZ;
        private final double spawnOffsetX;
        private final double spawnOffsetY;
        private final double spawnOffsetZ;
        private final float spawnYaw;
        private final float spawnPitch;
        private final double bossOffsetX;
        private final double bossOffsetY;
        private final double bossOffsetZ;
        private final double doorOffsetX;
        private final double doorOffsetY;
        private final double doorOffsetZ;
        private final int spawnRadius;
        private final List<RelativeLocation> mobSpawnOffsets;

        private StageConfig(
            String id,
            String schematicPath,
            double originOffsetX,
            double originOffsetY,
            double originOffsetZ,
            double spawnOffsetX,
            double spawnOffsetY,
            double spawnOffsetZ,
            float spawnYaw,
            float spawnPitch,
            double bossOffsetX,
            double bossOffsetY,
            double bossOffsetZ,
            double doorOffsetX,
            double doorOffsetY,
            double doorOffsetZ,
            int spawnRadius,
            List<RelativeLocation> mobSpawnOffsets
        ) {
            this.id = id;
            this.schematicPath = schematicPath;
            this.originOffsetX = originOffsetX;
            this.originOffsetY = originOffsetY;
            this.originOffsetZ = originOffsetZ;
            this.spawnOffsetX = spawnOffsetX;
            this.spawnOffsetY = spawnOffsetY;
            this.spawnOffsetZ = spawnOffsetZ;
            this.spawnYaw = spawnYaw;
            this.spawnPitch = spawnPitch;
            this.bossOffsetX = bossOffsetX;
            this.bossOffsetY = bossOffsetY;
            this.bossOffsetZ = bossOffsetZ;
            this.doorOffsetX = doorOffsetX;
            this.doorOffsetY = doorOffsetY;
            this.doorOffsetZ = doorOffsetZ;
            this.spawnRadius = spawnRadius;
            this.mobSpawnOffsets = mobSpawnOffsets == null ? List.of() : List.copyOf(mobSpawnOffsets);
        }
    }

    private static final class RelativeLocation {
        private final double x;
        private final double y;
        private final double z;
        private final float yaw;
        private final float pitch;

        private RelativeLocation(double x, double y, double z, float yaw, float pitch) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
            this.pitch = pitch;
        }
    }

    private static final class StagePrepareCallback {
        private final Runnable onSuccess;
        private final Runnable onFailure;

        private StagePrepareCallback(Runnable onSuccess, Runnable onFailure) {
            this.onSuccess = onSuccess;
            this.onFailure = onFailure;
        }
    }

    private static final class PastePlan {
        private final List<PasteBlock> blocks;
        private final long sourceVolume;
        private final boolean ignoreAir;

        private PastePlan(List<PasteBlock> blocks, long sourceVolume, boolean ignoreAir) {
            this.blocks = blocks == null ? List.of() : blocks;
            this.sourceVolume = sourceVolume;
            this.ignoreAir = ignoreAir;
        }
    }

    private static final class PasteBlock {
        private final int x;
        private final int y;
        private final int z;
        private final com.sk89q.worldedit.world.block.BlockState state;

        private PasteBlock(int x, int y, int z, com.sk89q.worldedit.world.block.BlockState state) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.state = state;
        }
    }

    private static final class CorpseData {
        private final UUID runId;
        private final UUID ownerPlayerId;
        private final UUID corpseEntityId;
        private final Location location;
        private final long expiresAtMs;
        private List<ItemStack> loot = List.of();
        private boolean looted;

        private CorpseData(UUID runId, UUID ownerPlayerId, UUID corpseEntityId, Location location, long durationMs) {
            this.runId = runId;
            this.ownerPlayerId = ownerPlayerId;
            this.corpseEntityId = corpseEntityId;
            this.location = location.clone();
            this.expiresAtMs = System.currentTimeMillis() + durationMs;
        }
    }

    private static final class TowerRun {
        private final UUID runId = UUID.randomUUID();
        private TowerConfig tower;
        private final Set<UUID> players = new HashSet<>();
        private final Set<UUID> alivePlayers = new HashSet<>();
        private final Set<UUID> votedExit = new HashSet<>();
        private final Set<UUID> waveMobs = new HashSet<>();
        private final Map<UUID, Integer> wcoinBank = new HashMap<>();
        private final World instanceWorld;
        private final int slot;
        private final Location slotOrigin;
        private final Map<Integer, Location> preparedStageOrigins = new HashMap<>();
        private final Map<Integer, String> preparedStageWorldNames = new HashMap<>();
        private final Set<Integer> preparingStages = new HashSet<>();
        private final Map<Integer, List<StagePrepareCallback>> pendingStagePrepareCallbacks = new HashMap<>();
        private final Map<Integer, BukkitRunnable> activeStagePasteTasks = new HashMap<>();
        private final Map<Integer, Long> stagePrepareStartedAtMs = new HashMap<>();
        private int currentStageIndex = 0;
        private String activeStageWorldName;
        private Location currentStageOrigin;
        private Location currentStageSpawn;
        private Location currentBossSpawn;
        private Location currentDoorAnchor;
        private int currentStageRadius;
        private final List<Location> currentStageMobNodes = new ArrayList<>();
        private int wave = 0;
        private Phase phase = Phase.PREPARING;
        private long nextPhaseAt = 0L;
        private UUID bossEntityId;
        private int bossSpawnWave = -1;
        private int voteOpenedWave = -1;

        private TowerRun(TowerConfig tower) {
            this(tower, tower.entry.getWorld(), -1, tower.entry);
        }

        private TowerRun(TowerConfig tower, World instanceWorld, int slot, Location slotOrigin) {
            this.tower = tower;
            this.instanceWorld = instanceWorld;
            this.slot = slot;
            this.slotOrigin = slotOrigin == null ? tower.entry.clone() : slotOrigin.clone();
            this.currentStageSpawn = tower.arenaSpawn.clone();
            this.currentBossSpawn = tower.arenaSpawn.clone().add(8.0, 0.0, 0.0);
            this.currentDoorAnchor = tower.arenaSpawn.clone().add(-4.0, -1.0, 0.0);
            this.currentStageRadius = tower.arenaRadius;
        }
    }
}

