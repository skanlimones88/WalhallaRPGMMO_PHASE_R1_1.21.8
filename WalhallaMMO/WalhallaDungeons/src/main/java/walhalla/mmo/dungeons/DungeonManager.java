package walhalla.mmo.dungeons;

import org.bukkit.Bukkit;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.WorldType;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import walhalla.mmo.core.integration.IntegrationBus;
import walhalla.mmo.dungeons.model.DungeonDefinition;
import walhalla.mmo.dungeons.model.DungeonKey;
import walhalla.mmo.dungeons.model.DungeonMobSpawn;
import walhalla.mmo.dungeons.model.DungeonSession;
import walhalla.mmo.dungeons.model.DungeonType;
import walhalla.mmo.dungeons.world.VoidDungeonChunkGenerator;
import walhalla.mmo.zones.api.ZoneType;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

/**
 * Central manager for dungeon definitions and active sessions.
 */
public class DungeonManager {

    private final Map<String, DungeonDefinition> definitions = new LinkedHashMap<>();
    private final Map<UUID, DungeonSession> activeSessions = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> playerSession = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> encounterMobSession = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> bossMobSession = new ConcurrentHashMap<>();
    private final Map<UUID, EncounterPlan> encounterPlans = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> sessionSlot = new ConcurrentHashMap<>();
    private final Map<Integer, UUID> slotSession = new ConcurrentHashMap<>();

    private final JavaPlugin plugin;
    private final TokenManager tokenManager;
    private final walhalla.mmo.party.PartyManager partyManager;
    private final Type1LayoutManager type1LayoutManager;
    private final AtomicInteger nextInstanceSlot = new AtomicInteger(0);
    private volatile String activeInstanceWorldName = INSTANCE_WORLD_NAME;
    private volatile DungeonPortalManager portalManager;
    private int sessionTimeoutSeconds = 1800;
    private int encounterStallTimeoutSeconds = 180;
    private int watchdogTaskId = -1;

    private static final String INSTANCE_WORLD_NAME = "walhalla_dungeons_void_instances";
    private static final String LEGACY_INSTANCE_WORLD_NAME = "walhalla_dungeons_instances";
    private static final int INSTANCE_BASE_X = 7080;
    private static final int INSTANCE_BASE_Z = 7080;
    private static final int INSTANCE_GRID_SPACING = 320;
    private static final int INSTANCE_GRID_WIDTH = 24;
    private static final int INSTANCE_SLOT_COUNT = INSTANCE_GRID_WIDTH * INSTANCE_GRID_WIDTH;
    private static final int INSTANCE_ENTRY_Y = 78;
    private static final int INSTANCE_SLOT_RADIUS = 18;
    private static final int INSTANCE_SLOT_WALL_HEIGHT = 8;
    private static final int INSTANCE_SLOT_HALF_SPACING = (INSTANCE_GRID_SPACING / 2) - 4;
    private static final int MIN_TARGET_ENCOUNTER_MOBS = 10;
    private static final int MAX_TARGET_ENCOUNTER_MOBS = 100;
    private static final int ENCOUNTER_NODE_SAMPLE_ATTEMPTS = 220;
    private static final int ENCOUNTER_NODE_TARGET_MIN = 8;
    private static final int ENCOUNTER_NODE_TARGET_MAX = 22;
    private static final double ENCOUNTER_NODE_MIN_SPACING = 9.0;
    private static final double ENCOUNTER_PLAYER_SAFE_RADIUS = 11.0;

    private record DefaultEntry(double x, double y, double z, float yaw, float pitch) {}

    public DungeonManager(JavaPlugin plugin, TokenManager tokenManager, walhalla.mmo.party.PartyManager partyManager) {
        this.plugin = plugin;
        this.tokenManager = tokenManager;
        this.partyManager = partyManager;
        this.type1LayoutManager = new Type1LayoutManager(plugin);
        startWatchdogTask();
    }

    public void loadDefinitions(FileConfiguration config) {
        definitions.clear();
        type1LayoutManager.reload(config);
        sessionTimeoutSeconds = Math.max(300, config.getInt("settings.session-timeout-seconds", 1800));
        encounterStallTimeoutSeconds = Math.max(60, config.getInt("settings.encounter-stall-timeout-seconds", 180));
        ConfigurationSection root = config.getConfigurationSection("dungeons");
        if (root == null) {
            registerDefault();
            return;
        }

        for (String id : root.getKeys(false)) {
            ConfigurationSection section = root.getConfigurationSection(id);
            if (section == null) continue;

            String displayName = section.getString("display-name", id);
            String typeName = section.getString("type", "CONTESTED").toUpperCase(Locale.ROOT);
            String worldName = section.getString("world", "world");

            DungeonType type;
            try {
                type = DungeonType.valueOf(typeName);
            } catch (Exception ignored) {
                type = DungeonType.CONTESTED;
            }

            DefaultEntry fallback = defaultEntry(type);
            ConfigurationSection entry = section.getConfigurationSection("entry");
            double entryX = entry != null ? entry.getDouble("x", fallback.x()) : fallback.x();
            double entryY = entry != null ? entry.getDouble("y", fallback.y()) : fallback.y();
            double entryZ = entry != null ? entry.getDouble("z", fallback.z()) : fallback.z();
            float entryYaw = entry != null ? (float) entry.getDouble("yaw", fallback.yaw()) : fallback.yaw();
            float entryPitch = entry != null ? (float) entry.getDouble("pitch", fallback.pitch()) : fallback.pitch();

            List<DungeonMobSpawn> encounterMobs = parseEncounterMobs(section, type);
            String configuredBossId = null;
            ConfigurationSection encounterSection = section.getConfigurationSection("encounter");
            if (encounterSection != null) {
                configuredBossId = encounterSection.getString("boss-id");
            }
            if (configuredBossId == null || configuredBossId.isBlank()) {
                configuredBossId = defaultBossId(type);
            }
            definitions.put(id, new DungeonDefinition(
                id,
                displayName,
                type,
                worldName,
                entryX,
                entryY,
                entryZ,
                entryYaw,
                entryPitch,
                encounterMobs,
                configuredBossId
            ));
        }

        if (definitions.isEmpty()) {
            registerDefault();
        }
    }

    private void registerDefault() {
        putDefault("dungeon_contested_1", "The Hollow Crypt", DungeonType.CONTESTED);
        putDefault("dungeon_dangerous_1", "Ironwood Fortress", DungeonType.DANGEROUS);
        putDefault("dungeon_black_1", "Abyss of Shadows", DungeonType.BLACK);
        putDefault("dungeon_corrupted_1", "The Corrupted Spire", DungeonType.CORRUPTED);
    }

    private void putDefault(String id, String displayName, DungeonType type) {
        DefaultEntry entry = defaultEntry(type);
        definitions.put(id, new DungeonDefinition(
            id,
            displayName,
            type,
            "world",
            entry.x(),
            entry.y(),
            entry.z(),
            entry.yaw(),
            entry.pitch(),
            defaultEncounter(type),
            defaultBossId(type)
        ));
    }

    private String defaultBossId(DungeonType type) {
        return switch (type) {
            case CONTESTED -> "guardian_foso";
            case DANGEROUS -> "senor_tinieblas";
            case BLACK -> "alma_maldita";
            case CORRUPTED -> "campeon_corrupto";
        };
    }

    private DefaultEntry defaultEntry(DungeonType type) {
        return switch (type) {
            case CONTESTED -> new DefaultEntry(1500.5, 80.0, 1500.5, 180f, 0f);
            case DANGEROUS -> new DefaultEntry(1700.5, 82.0, 1700.5, 180f, 0f);
            case BLACK -> new DefaultEntry(1900.5, 84.0, 1900.5, 180f, 0f);
            case CORRUPTED -> new DefaultEntry(2100.5, 86.0, 2100.5, 180f, 0f);
        };
    }

    private List<DungeonMobSpawn> parseEncounterMobs(ConfigurationSection dungeonSection, DungeonType type) {
        ConfigurationSection encounter = dungeonSection.getConfigurationSection("encounter");
        if (encounter == null) return defaultEncounter(type);

        List<Map<?, ?>> rows = encounter.getMapList("mobs");
        List<DungeonMobSpawn> result = new ArrayList<>();
        for (Map<?, ?> row : rows) {
            Object typeObj = row.get("type");
            Object countObj = row.get("count");
            if (typeObj == null || countObj == null) continue;

            EntityType entityType;
            try {
                entityType = EntityType.valueOf(String.valueOf(typeObj).toUpperCase(Locale.ROOT));
            } catch (Exception ignored) {
                continue;
            }
            if (entityType.getEntityClass() == null || !LivingEntity.class.isAssignableFrom(entityType.getEntityClass())) {
                continue;
            }

            int count;
            try {
                count = Integer.parseInt(String.valueOf(countObj));
            } catch (Exception ignored) {
                continue;
            }
            if (count <= 0) continue;
            result.add(new DungeonMobSpawn(entityType, count));
        }
        return result.isEmpty() ? defaultEncounter(type) : List.copyOf(result);
    }

    private List<DungeonMobSpawn> defaultEncounter(DungeonType type) {
        return switch (type) {
            case CONTESTED -> List.of(
                new DungeonMobSpawn(EntityType.HUSK, 6),
                new DungeonMobSpawn(EntityType.SPIDER, 3)
            );
            case DANGEROUS -> List.of(
                new DungeonMobSpawn(EntityType.HUSK, 8),
                new DungeonMobSpawn(EntityType.CAVE_SPIDER, 6),
                new DungeonMobSpawn(EntityType.PILLAGER, 4)
            );
            case BLACK -> List.of(
                new DungeonMobSpawn(EntityType.WITHER_SKELETON, 8),
                new DungeonMobSpawn(EntityType.BLAZE, 6),
                new DungeonMobSpawn(EntityType.VINDICATOR, 4)
            );
            case CORRUPTED -> List.of(
                new DungeonMobSpawn(EntityType.WITHER_SKELETON, 10),
                new DungeonMobSpawn(EntityType.BLAZE, 8),
                new DungeonMobSpawn(EntityType.EVOKER, 3)
            );
        };
    }

    public DungeonDefinition getDefinition(String id) {
        return definitions.get(id);
    }

    public Collection<DungeonDefinition> getAllDefinitions() {
        return Collections.unmodifiableCollection(definitions.values());
    }

    public List<DungeonDefinition> getDefinitionsByType(DungeonType type) {
        return definitions.values().stream()
            .filter(d -> d.getType() == type)
            .collect(Collectors.toList());
    }

    public DungeonSession getSessionOf(UUID playerUuid) {
        UUID sessionId = playerSession.get(playerUuid);
        return sessionId == null ? null : activeSessions.get(sessionId);
    }

    public boolean isInDungeon(UUID playerUuid) {
        return playerSession.containsKey(playerUuid);
    }

    public boolean isPartyIntegrationEnabled() {
        return partyManager != null;
    }

    public void setPortalManager(DungeonPortalManager portalManager) {
        this.portalManager = portalManager;
    }

    public void shutdown() {
        if (watchdogTaskId != -1) {
            Bukkit.getScheduler().cancelTask(watchdogTaskId);
            watchdogTaskId = -1;
        }
    }

    public boolean warmupInstanceWorld() {
        return ensureInstanceWorld() != null;
    }

    public String getInstanceWorldStatusLine() {
        World world = Bukkit.getWorld(activeInstanceWorldName);
        if (world == null) {
            return "instanceWorld=" + activeInstanceWorldName + ", loaded=false";
        }
        return "instanceWorld=" + world.getName()
            + ", loaded=true"
            + ", minY=" + world.getMinHeight()
            + ", maxY=" + world.getMaxHeight()
            + ", players=" + world.getPlayers().size();
    }

    public List<Player> resolvePartyMembers(Player initiator) {
        if (partyManager == null) return List.of(initiator);

        List<Player> members = new ArrayList<>();
        for (UUID memberId : partyManager.getPartyMembers(initiator.getUniqueId())) {
            Player online = Bukkit.getPlayer(memberId);
            if (online != null && online.isOnline()) {
                members.add(online);
            }
        }
        if (members.stream().noneMatch(p -> p.getUniqueId().equals(initiator.getUniqueId()))) {
            members.add(initiator);
        }
        return members;
    }

    public enum StartResult {
        OK,
        DUNGEON_NOT_FOUND,
        WORLD_NOT_FOUND,
        ALREADY_IN_DUNGEON,
        NOT_ENOUGH_PLAYERS,
        TOO_MANY_PLAYERS,
        NO_KEY
    }

    public record PendingSessionResult(StartResult result, UUID sessionId) {}

    public StartResult startSession(Player initiator, String dungeonId, List<Player> party) {
        return startSession(initiator, dungeonId, party, false);
    }

    /**
     * Portal flow always opens in the dedicated instance world.
     */
    public StartResult startSessionFromPortal(Player initiator, String dungeonId) {
        boolean adminBypass = initiator.hasPermission("walhalla.admin") || initiator.isOp();
        List<Player> party = resolvePartyMembers(initiator);
        return startInstancedSession(initiator, dungeonId, party, adminBypass);
    }

    public StartResult startSession(Player initiator, String dungeonId, List<Player> party, boolean bypassKeyRequirement) {
        return startInstancedSession(initiator, dungeonId, party, bypassKeyRequirement);
    }

    public PendingSessionResult createPendingWorldSession(String dungeonId, List<Player> party, ZoneType originZone) {
        DungeonDefinition baseDef = definitions.get(dungeonId);
        if (baseDef == null) return new PendingSessionResult(StartResult.DUNGEON_NOT_FOUND, null);

        World instanceWorld = ensureInstanceWorld();
        if (instanceWorld == null) return new PendingSessionResult(StartResult.WORLD_NOT_FOUND, null);
        if (party.size() < baseDef.getType().minPlayers) return new PendingSessionResult(StartResult.NOT_ENOUGH_PLAYERS, null);
        if (party.size() > baseDef.getType().maxPlayers) return new PendingSessionResult(StartResult.TOO_MANY_PLAYERS, null);

        List<UUID> expected = party.stream().map(Player::getUniqueId).toList();

        // Atomic claim: prevents two concurrent portal clicks from double-booking
        // overlapping parties into separate pending sessions.
        UUID placeholder = UUID.randomUUID();
        List<UUID> claimed = new ArrayList<>(expected.size());
        for (UUID memberId : expected) {
            UUID prev = playerSession.putIfAbsent(memberId, placeholder);
            if (prev != null) {
                for (UUID done : claimed) playerSession.remove(done, placeholder);
                return new PendingSessionResult(StartResult.ALREADY_IN_DUNGEON, null);
            }
            claimed.add(memberId);
        }

        DungeonSession session;
        try {
            session = createPortalSession(baseDef, instanceWorld, expected, false, originZone);
            session.setManualExitOnly(true);
            activeSessions.put(session.getSessionId(), session);
        } catch (RuntimeException ex) {
            for (UUID done : claimed) playerSession.remove(done, placeholder);
            throw ex;
        }

        // Release placeholders — expected players enter lazily via enterPendingSession.
        for (UUID done : claimed) playerSession.remove(done, placeholder);

        if (portalManager != null) {
            Location entry = resolveEntryLocation(session.getDef(), instanceWorld);
            portalManager.ensureSessionEntryReturnPortal(session.getSessionId(), entry);
        }
        return new PendingSessionResult(StartResult.OK, session.getSessionId());
    }

    public DungeonSession getSession(UUID sessionId) {
        if (sessionId == null) {
            return null;
        }
        return activeSessions.get(sessionId);
    }

    public boolean isPlayerInSession(UUID sessionId, UUID playerId) {
        DungeonSession session = getSession(sessionId);
        return session != null && session.getPlayers().contains(playerId);
    }

    public boolean isExpectedPlayer(UUID sessionId, UUID playerId) {
        DungeonSession session = getSession(sessionId);
        return session != null && session.isExpectedPlayer(playerId);
    }

    public boolean enterPendingSession(UUID sessionId, Player player) {
        DungeonSession session = getSession(sessionId);
        if (session == null || player == null) return false;
        if (session.isCompleted() || session.isFailed()) return false;
        if (!session.isExpectedPlayer(player.getUniqueId())) return false;

        UUID currentSession = playerSession.get(player.getUniqueId());
        if (currentSession != null && !currentSession.equals(sessionId)) {
            return false;
        }

        World world = Bukkit.getWorld(session.getDef().getWorldName());
        if (world == null) return false;

        if (session.getReturnLocation(player.getUniqueId()) == null) {
            session.setReturnLocation(player.getUniqueId(), findSafeReturnLocation(player.getLocation()));
        }
        session.addPlayer(player.getUniqueId());
        playerSession.put(player.getUniqueId(), sessionId);

        teleportSinglePlayerToDungeon(session, world, player);
        return true;
    }

    public boolean areAllExpectedPlayersInside(UUID sessionId) {
        DungeonSession session = getSession(sessionId);
        return session != null && session.allExpectedPlayersInside();
    }

    public boolean startPendingEncounter(UUID sessionId) {
        DungeonSession session = getSession(sessionId);
        if (session == null || session.isCompleted() || session.isFailed()) return false;
        if (session.isEncounterStarted()) return true;

        World world = Bukkit.getWorld(session.getDef().getWorldName());
        if (world == null) return false;

        session.markEncounterStarted();
        List<Player> onlinePlayers = session.getPlayers().stream()
            .map(Bukkit::getPlayer)
            .filter(p -> p != null && p.isOnline())
            .toList();
        spawnEncounter(session, world, onlinePlayers);
        if (remainingEncounterObjectives(session) == 0) {
            session.markEncounterCleared();
            if (!spawnBossForSession(session)) {
                if (session.isManualExitOnly()) {
                    completeSessionManual(session, "encounter complete");
                } else {
                    completeSession(session.getSessionId());
                }
            }
        }
        return true;
    }

    private StartResult startInstancedSession(
        Player initiator,
        String dungeonId,
        List<Player> party,
        boolean bypassKeyRequirement
    ) {
        DungeonDefinition baseDef = definitions.get(dungeonId);
        if (baseDef == null) return StartResult.DUNGEON_NOT_FOUND;

        World instanceWorld = ensureInstanceWorld();
        if (instanceWorld == null) return StartResult.WORLD_NOT_FOUND;
        if (party.size() < baseDef.getType().minPlayers) return StartResult.NOT_ENOUGH_PLAYERS;
        if (party.size() > baseDef.getType().maxPlayers) return StartResult.TOO_MANY_PLAYERS;

        List<UUID> uuids = party.stream().map(Player::getUniqueId).toList();

        // Atomic claim: reserve every party member under a placeholder session id.
        // Any concurrent start for the same player fails on putIfAbsent, and we
        // roll back the partial reservation before returning ALREADY_IN_DUNGEON.
        UUID placeholder = UUID.randomUUID();
        List<UUID> claimed = new ArrayList<>(uuids.size());
        try {
            for (UUID memberId : uuids) {
                UUID prev = playerSession.putIfAbsent(memberId, placeholder);
                if (prev != null) {
                    for (UUID done : claimed) playerSession.remove(done, placeholder);
                    return StartResult.ALREADY_IN_DUNGEON;
                }
                claimed.add(memberId);
            }

            if (!bypassKeyRequirement && !consumeKey(initiator, dungeonId)) {
                for (UUID done : claimed) playerSession.remove(done, placeholder);
                return StartResult.NO_KEY;
            }

            DungeonSession session = createPortalSession(baseDef, instanceWorld, uuids, true, null);
            for (Player member : party) {
                Location returnAnchor = member.getLocation();
                session.setReturnLocation(member.getUniqueId(), findSafeReturnLocation(returnAnchor));
            }

            activeSessions.put(session.getSessionId(), session);
            for (UUID memberId : uuids) {
                playerSession.replace(memberId, placeholder, session.getSessionId());
            }

            teleportPartyToDungeon(session, instanceWorld, party);
            session.markEncounterStarted();
            spawnEncounter(session, instanceWorld, party);
            if (remainingEncounterObjectives(session) == 0) {
                session.markEncounterCleared();
                if (!spawnBossForSession(session)) {
                    completeSession(session.getSessionId());
                }
            }
            return StartResult.OK;
        } catch (RuntimeException ex) {
            for (UUID done : claimed) playerSession.remove(done, placeholder);
            throw ex;
        }
    }

    public void completeSession(UUID sessionId) {
        DungeonSession session = activeSessions.get(sessionId);
        if (session == null || session.isCompleted()) return;

        session.markCompleted();
        grantCompletionRewards(session);
        teleportPlayersToReturn(session);
        closeSession(sessionId);
    }

    private void completeSessionManual(DungeonSession session, String reason) {
        if (session == null || session.isCompleted()) {
            return;
        }
        session.markCompleted();
        grantCompletionRewards(session);

        if (portalManager != null) {
            World world = Bukkit.getWorld(session.getDef().getWorldName());
            if (world != null) {
                Location entry = resolveEntryLocation(session.getDef(), world);
                portalManager.openSessionVictoryPortal(session.getSessionId(), entry);
            }
        }

        for (UUID playerUuid : session.getPlayers()) {
            Player online = Bukkit.getPlayer(playerUuid);
            if (online != null) {
                online.sendMessage("\u00A7aDungeon completed (\u00A77" + reason + "\u00A7a).");
                online.sendMessage("\u00A77Use the exit portal or \u00A7e/dungeon exit\u00A77 when you want to leave.");
            }
        }
    }

    private void grantCompletionRewards(DungeonSession session) {
        tokenManager.rewardClear(session);
        for (UUID playerUuid : session.getPlayers()) {
            IntegrationBus.fireQuestProgress(playerUuid, "COMPLETE_DUNGEON", session.getDef().getId(), 1);
        }
        for (UUID playerUuid : session.getPlayers()) {
            IntegrationBus.fireDailyObjectiveIncrement(playerUuid, "DUNGEON", 1);
        }
    }

    public void removePlayerFromSession(UUID playerUuid) {
        UUID sessionId = playerSession.remove(playerUuid);
        if (sessionId == null) return;

        DungeonSession session = activeSessions.get(sessionId);
        if (session == null) return;
        session.removePlayer(playerUuid);
        if (session.isEmpty()) {
            closeSession(sessionId);
        }
    }

    public boolean exitPlayer(Player player) {
        if (player == null) return false;
        UUID sessionId = playerSession.get(player.getUniqueId());
        if (sessionId == null) return false;

        DungeonSession session = activeSessions.get(sessionId);
        if (session == null) {
            playerSession.remove(player.getUniqueId());
            return false;
        }

        Location returnLocation = session.getReturnLocation(player.getUniqueId());
        if (returnLocation != null && returnLocation.getWorld() != null) {
            player.teleport(findSafeReturnLocation(returnLocation));
        }
        playerSession.remove(player.getUniqueId());
        session.removePlayer(player.getUniqueId());

        if (session.isEmpty()) {
            closeSession(sessionId);
        } else {
            for (UUID memberId : session.getPlayers()) {
                Player online = Bukkit.getPlayer(memberId);
                if (online != null) {
                    online.sendMessage("\u00A7e" + player.getName() + " left the dungeon run.");
                }
            }
        }
        return true;
    }

    public String getSessionStatusLine(Player player) {
        if (player == null) return null;
        DungeonSession session = getSessionOf(player.getUniqueId());
        if (session == null) return null;

        long elapsedSec = Math.max(0L, (System.currentTimeMillis() - session.getStartedAt()) / 1000L);
        int remaining = remainingEncounterObjectives(session);
        String phase;
        if (session.isFailed()) {
            phase = "FAILED";
        } else if (session.isCompleted()) {
            phase = "COMPLETED";
        } else if (!session.isEncounterStarted()) {
            phase = "WAITING_PARTY";
        } else if (!session.isEncounterCleared()) {
            phase = "ENCOUNTER";
        } else if (session.getBossEntityId() != null) {
            phase = "BOSS";
        } else {
            phase = "RETURNING";
        }

        return "id=" + session.getDef().getId()
            + ", phase=" + phase
            + ", mobsRemaining=" + remaining
            + ", players=" + session.getPlayers().size()
            + ", elapsed=" + elapsedSec + "s";
    }

    public void handleEncounterMobDeath(LivingEntity entity) {
        if (entity == null) return;

        UUID bossSessionId = bossMobSession.remove(entity.getUniqueId());
        if (bossSessionId != null) {
            DungeonSession session = activeSessions.get(bossSessionId);
            if (session != null && !session.isCompleted() && !session.isFailed()) {
                session.clearBossEntityId();
                for (UUID playerUuid : session.getPlayers()) {
                    Player online = Bukkit.getPlayer(playerUuid);
                    if (online != null) {
                        online.sendMessage("\u00A7aDungeon boss defeated!");
                    }
                }
                if (session.isManualExitOnly()) {
                    completeSessionManual(session, "boss defeated");
                } else {
                    completeSession(bossSessionId);
                }
            }
            return;
        }

        UUID sessionId = encounterMobSession.remove(entity.getUniqueId());
        if (sessionId == null) return;

        DungeonSession session = activeSessions.get(sessionId);
        if (session == null || session.isCompleted() || session.isFailed()) return;
        session.removeEncounterMob(entity.getUniqueId());

        EncounterPlan plan = encounterPlans.get(sessionId);
        World world = Bukkit.getWorld(session.getDef().getWorldName());
        List<Player> onlinePlayers = session.getPlayers().stream()
            .map(Bukkit::getPlayer)
            .filter(p -> p != null && p.isOnline())
            .toList();

        if (plan != null && plan.hasPendingMobs() && world != null) {
            spawnEncounterBatch(session, world, onlinePlayers, plan, false);
        }

        int activeRemaining = session.getRemainingEncounterMobs();
        int pendingRemaining = plan != null ? plan.pendingCount() : 0;
        int totalRemaining = activeRemaining + pendingRemaining;
        if (totalRemaining > 0) {
            notifySessionProgress(session, totalRemaining);
            return;
        }

        session.markEncounterCleared();
        if (spawnBossForSession(session)) {
            return;
        }
        encounterPlans.remove(session.getSessionId());

        for (UUID playerUuid : session.getPlayers()) {
            Player online = Bukkit.getPlayer(playerUuid);
            if (online != null) {
                online.sendMessage("\u00A7aDungeon cleared!");
            }
        }
        if (session.isManualExitOnly()) {
            completeSessionManual(session, "encounter complete");
        } else {
            completeSession(sessionId);
        }
    }

    private void closeSession(UUID sessionId) {
        DungeonSession session = activeSessions.remove(sessionId);
        if (session == null) return;

        encounterPlans.remove(sessionId);
        cleanupEncounterMobs(session);
        cleanupBossMob(session);
        session.getPlayers().forEach(playerSession::remove);
        Integer slot = sessionSlot.remove(sessionId);
        if (slot != null) {
            slotSession.remove(slot, sessionId);
            World world = Bukkit.getWorld(session.getDef().getWorldName());
            if (isInstanceWorld(world)) {
                purgeSlotEntities(world, slot);
            }
        }
        if (portalManager != null) {
            portalManager.unregisterSessionPortals(sessionId);
        }
    }

    private void teleportPartyToDungeon(DungeonSession session, World world, List<Player> party) {
        Location entry = resolveEntryLocation(session.getDef(), world);
        if (!entry.getChunk().isLoaded()) {
            entry.getChunk().load(true);
        }

        Location safeEntry = findSafeStandingLocation(entry);
        if (isInstanceWorld(world) && !isInteriorStandingLocation(safeEntry)) {
            Location interior = findInteriorStandingLocationInInstance(safeEntry, (int) session.getSpawnRadius());
            if (interior != null) {
                safeEntry = interior;
            }
        }
        for (int i = 0; i < party.size(); i++) {
            Player member = party.get(i);
            double angle = (Math.PI * 2.0 * i) / Math.max(1, party.size());
            double radius = party.size() <= 1 ? 0.0 : 1.6;
            Location candidate = safeEntry.clone().add(Math.cos(angle) * radius, 0.0, Math.sin(angle) * radius);
            Location target = findSafeStandingLocation(candidate);
            if (isInstanceWorld(world) && !isInteriorStandingLocation(target)) {
                Location interior = findInteriorStandingLocationInInstance(safeEntry, (int) session.getSpawnRadius());
                if (interior != null) {
                    target = interior;
                }
            }
            member.teleport(target);
        }
    }

    private void teleportSinglePlayerToDungeon(DungeonSession session, World world, Player player) {
        Location entry = resolveEntryLocation(session.getDef(), world);
        if (!entry.getChunk().isLoaded()) {
            entry.getChunk().load(true);
        }

        Location safeEntry = findSafeStandingLocation(entry);
        if (isInstanceWorld(world) && !isInteriorStandingLocation(safeEntry)) {
            Location interior = findInteriorStandingLocationInInstance(safeEntry, (int) session.getSpawnRadius());
            if (interior != null) {
                safeEntry = interior;
            }
        }
        int occupied = Math.max(0, session.getPlayers().size() - 1);
        double angle = (Math.PI * 2.0 * occupied) / Math.max(1, session.getExpectedPlayers().size());
        double radius = session.getExpectedPlayers().size() <= 1 ? 0.0 : 1.8;
        Location candidate = safeEntry.clone().add(Math.cos(angle) * radius, 0.0, Math.sin(angle) * radius);
        Location target = findSafeStandingLocation(candidate);
        if (isInstanceWorld(world) && !isInteriorStandingLocation(target)) {
            Location interior = findInteriorStandingLocationInInstance(safeEntry, (int) session.getSpawnRadius());
            if (interior != null) {
                target = interior;
            }
        }
        player.teleport(target);
    }

    private void spawnEncounter(DungeonSession session, World world, List<Player> party) {
        Location center = resolveEntryLocation(session.getDef(), world);
        List<DungeonMobSpawn> encounter = session.getDef().getEncounterMobs();
        if (encounter.isEmpty()) {
            for (Player player : party) {
                player.sendMessage("\u00A7cNo encounter configured for this dungeon.");
            }
            return;
        }

        EncounterPlan plan = buildEncounterPlan(
            session,
            world,
            center,
            encounter,
            party == null ? 1 : Math.max(1, party.size())
        );
        encounterPlans.put(session.getSessionId(), plan);
        spawnEncounterBatch(session, world, party, plan, true);

        int total = plan.totalTargetMobs;
        for (Player player : party) {
            player.sendMessage("\u00A76Dungeon Objective: \u00A7fDefeat all enemies \u00A77(" + total + " total)");
            player.sendMessage("\u00A77Enemies are spread through the dungeon. Explore deeper to find the boss room.");
        }
    }

    public int getEncounterObjectiveTarget(DungeonSession session) {
        if (session == null) {
            return 0;
        }
        EncounterPlan plan = encounterPlans.get(session.getSessionId());
        if (plan != null) {
            return plan.totalTargetMobs;
        }
        int partySize = Math.max(1, session.getExpectedPlayers().isEmpty()
            ? session.getPlayers().size()
            : session.getExpectedPlayers().size());
        return estimateEncounterTarget(session, partySize);
    }

    private int remainingEncounterObjectives(DungeonSession session) {
        if (session == null) {
            return 0;
        }
        int activeRemaining = session.getRemainingEncounterMobs();
        EncounterPlan plan = encounterPlans.get(session.getSessionId());
        int pendingRemaining = plan != null ? plan.pendingCount() : 0;
        return activeRemaining + pendingRemaining;
    }

    private EncounterPlan buildEncounterPlan(
        DungeonSession session,
        World world,
        Location center,
        List<DungeonMobSpawn> encounter,
        int partySize
    ) {
        DungeonType type = session.getDef().getType();
        int totalTargetMobs = estimateEncounterTarget(session, partySize);
        int activeCap = activeCapForType(type);
        int batchSize = batchSizeForType(type);

        List<EntityType> weightedPool = new ArrayList<>();
        for (DungeonMobSpawn row : encounter) {
            if (row == null || row.count() <= 0 || row.type() == null) {
                continue;
            }
            for (int i = 0; i < row.count(); i++) {
                weightedPool.add(row.type());
            }
        }
        if (weightedPool.isEmpty()) {
            for (DungeonMobSpawn fallback : defaultEncounter(type)) {
                for (int i = 0; i < fallback.count(); i++) {
                    weightedPool.add(fallback.type());
                }
            }
        }
        if (weightedPool.isEmpty()) {
            weightedPool.add(EntityType.ZOMBIE);
        }

        List<EntityType> pendingTypes = new ArrayList<>(totalTargetMobs);
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; i < totalTargetMobs; i++) {
            pendingTypes.add(weightedPool.get(random.nextInt(weightedPool.size())));
        }

        List<Location> sampledNodes = collectEncounterNodes(session, world, center);
        if (sampledNodes.isEmpty()) {
            sampledNodes.add(findSafeStandingLocationInInstance(center.clone(), 10));
        }

        Location bossRoom = sampledNodes.stream()
            .max(Comparator.comparingDouble(loc -> loc.distanceSquared(center)))
            .map(Location::clone)
            .orElse(center.clone());

        List<Location> mobNodes = new ArrayList<>(sampledNodes);
        if (mobNodes.size() > 1) {
            mobNodes.removeIf(loc -> loc.distanceSquared(bossRoom) <= 0.25D);
        }
        if (mobNodes.isEmpty()) {
            mobNodes.add(center.clone());
        }

        return new EncounterPlan(
            center.clone(),
            bossRoom,
            mobNodes,
            pendingTypes,
            totalTargetMobs,
            activeCap,
            batchSize
        );
    }

    private List<Location> collectEncounterNodes(DungeonSession session, World world, Location center) {
        List<Location> nodes = new ArrayList<>();
        if (world == null || center == null) {
            return nodes;
        }

        Location anchor = isInstanceWorld(world)
            ? findSafeStandingLocationInInstance(center.clone(), 12)
            : findSafeStandingLocation(center.clone());
        if (anchor != null) {
            nodes.add(anchor);
        }

        double maxRadius = Math.max(22.0, Math.min(session.getSpawnRadius(), INSTANCE_SLOT_HALF_SPACING - 8.0));
        double minRadius = Math.max(8.0, Math.min(18.0, maxRadius * 0.33));
        double minSpacingSq = ENCOUNTER_NODE_MIN_SPACING * ENCOUNTER_NODE_MIN_SPACING;
        Set<GridPos> reachableCells = Collections.emptySet();
        if (isInstanceWorld(world)) {
            Location reachAnchor = anchor != null ? anchor : findSafeStandingLocationInInstance(center.clone(), 8);
            if (reachAnchor != null) {
                int reachRadius = Math.max(20, (int) Math.ceil(maxRadius) + 10);
                reachableCells = computeReachableInstanceCells(reachAnchor, reachRadius);
            }
        }

        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int attempt = 0; attempt < ENCOUNTER_NODE_SAMPLE_ATTEMPTS && nodes.size() < ENCOUNTER_NODE_TARGET_MAX; attempt++) {
            double angle = random.nextDouble(0.0, Math.PI * 2.0);
            double radius = random.nextDouble(minRadius, maxRadius);
            Location probe = center.clone().add(Math.cos(angle) * radius, 0.0, Math.sin(angle) * radius);

            Location candidate = isInstanceWorld(world)
                ? findSafeStandingLocationInInstance(probe, 10)
                : findSafeStandingLocation(probe);
            if (candidate == null) {
                continue;
            }
            if (isInstanceWorld(world)) {
                if (!isInteriorStandingLocation(candidate)) {
                    continue;
                }
                if (!isReachableInstanceLocation(candidate, reachableCells)) {
                    continue;
                }
            }
            if (candidate.distanceSquared(center) < 49.0) {
                continue;
            }

            boolean tooClose = false;
            for (Location existing : nodes) {
                if (existing.getWorld() == candidate.getWorld() && existing.distanceSquared(candidate) < minSpacingSq) {
                    tooClose = true;
                    break;
                }
            }
            if (tooClose) {
                continue;
            }
            nodes.add(candidate);
        }

        int targetMin = Math.max(ENCOUNTER_NODE_TARGET_MIN, Math.min(ENCOUNTER_NODE_TARGET_MAX, (int) Math.round(maxRadius / 5.5)));
        if (nodes.size() < targetMin) {
            int ringPoints = 14;
            for (int i = 0; i < ringPoints && nodes.size() < targetMin; i++) {
                double angle = (Math.PI * 2.0 * i) / ringPoints;
                double radius = Math.max(minRadius, maxRadius * 0.78);
                Location probe = center.clone().add(Math.cos(angle) * radius, 0.0, Math.sin(angle) * radius);
                Location candidate = isInstanceWorld(world)
                    ? findSafeStandingLocationInInstance(probe, 8)
                    : findSafeStandingLocation(probe);
                if (candidate == null) {
                    continue;
                }
                if (isInstanceWorld(world)) {
                    if (!isInteriorStandingLocation(candidate)) {
                        continue;
                    }
                    if (!isReachableInstanceLocation(candidate, reachableCells)) {
                        continue;
                    }
                }
                boolean tooClose = false;
                for (Location existing : nodes) {
                    if (existing.getWorld() == candidate.getWorld() && existing.distanceSquared(candidate) < minSpacingSq) {
                        tooClose = true;
                        break;
                    }
                }
                if (!tooClose) {
                    nodes.add(candidate);
                }
            }
        }

        if (nodes.size() > 1) {
            nodes.sort(Comparator.comparingDouble(loc -> loc.distanceSquared(center)));
        }
        return nodes;
    }

    private void spawnEncounterBatch(
        DungeonSession session,
        World world,
        List<Player> onlinePlayers,
        EncounterPlan plan,
        boolean initial
    ) {
        if (session == null || world == null || plan == null || session.isCompleted() || session.isFailed()) {
            return;
        }

        int activeNow = session.getRemainingEncounterMobs();
        int availableSlots = Math.max(0, plan.activeCap - activeNow);
        if (availableSlots <= 0 || !plan.hasPendingMobs()) {
            return;
        }

        int desired = initial
            ? Math.min(plan.activeCap, Math.max(plan.batchSize + 1, plan.batchSize * 2))
            : plan.batchSize;
        desired = Math.min(desired, availableSlots);
        desired = Math.min(desired, plan.pendingCount());
        if (desired <= 0) {
            return;
        }

        int spawned = 0;
        int attempts = desired * 3;
        for (int attempt = 0; attempt < attempts && spawned < desired && plan.hasPendingMobs(); attempt++) {
            EntityType mobType = plan.pollPendingMob();
            if (mobType == null) {
                break;
            }

            Location spawnLocation = pickEncounterSpawnLocation(world, session, plan, onlinePlayers);
            if (spawnLocation == null) {
                plan.requeueMob(mobType);
                continue;
            }

            LivingEntity mob;
            try {
                mob = (LivingEntity) world.spawnEntity(spawnLocation, mobType);
            } catch (Throwable throwable) {
                plan.requeueMob(mobType);
                continue;
            }
            if (mob == null || mob.isDead()) {
                plan.requeueMob(mobType);
                continue;
            }

            applyMobScaling(
                mob,
                baseMobHealthMultiplier(session.getDef().getType()),
                baseMobDamageMultiplier(session.getDef().getType())
            );
            mob.setCustomName("\u00A77[Dungeon] \u00A7f" + toDisplayName(mobType));
            mob.setCustomNameVisible(true);
            mob.setRemoveWhenFarAway(false);
            mob.addScoreboardTag("walhalla_dungeon_mob");

            session.addEncounterMob(mob.getUniqueId());
            encounterMobSession.put(mob.getUniqueId(), session.getSessionId());
            spawned++;
        }
    }

    private Location pickEncounterSpawnLocation(
        World world,
        DungeonSession session,
        EncounterPlan plan,
        List<Player> onlinePlayers
    ) {
        int nodeAttempts = Math.max(10, plan.mobNodes.size() * 2);
        for (int i = 0; i < nodeAttempts; i++) {
            Location node = plan.nextMobNode();
            if (node == null) {
                break;
            }
            Location candidate = isInstanceWorld(world)
                ? findSafeStandingLocationInInstance(node.clone(), 6)
                : findSafeStandingLocation(node.clone());
            if (candidate == null) {
                continue;
            }
            if (isInstanceWorld(world) && !isInteriorStandingLocation(candidate)) {
                continue;
            }
            if (isTooCloseToPlayers(candidate, onlinePlayers, ENCOUNTER_PLAYER_SAFE_RADIUS)) {
                continue;
            }
            return candidate;
        }

        Location fallback = randomSpawnLocation(world, plan.entryCenter, session);
        if (fallback != null && !isTooCloseToPlayers(fallback, onlinePlayers, ENCOUNTER_PLAYER_SAFE_RADIUS * 0.7)) {
            return fallback;
        }
        if (isInstanceWorld(world) && plan.entryCenter != null) {
            Location anchor = findSafeStandingLocationInInstance(plan.entryCenter.clone(), 6);
            if (anchor != null && !isTooCloseToPlayers(anchor, onlinePlayers, ENCOUNTER_PLAYER_SAFE_RADIUS * 0.5)) {
                return anchor;
            }
        }
        return fallback;
    }

    private boolean isTooCloseToPlayers(Location location, List<Player> players, double minDistance) {
        if (location == null || players == null || players.isEmpty()) {
            return false;
        }
        double minDistanceSq = minDistance * minDistance;
        for (Player player : players) {
            if (player == null || !player.isOnline()) {
                continue;
            }
            Location playerLoc = player.getLocation();
            if (playerLoc.getWorld() != location.getWorld()) {
                continue;
            }
            if (playerLoc.distanceSquared(location) < minDistanceSq) {
                return true;
            }
        }
        return false;
    }

    private int estimateEncounterTarget(DungeonSession session, int partySize) {
        int baseCount = Math.max(12, session.getDef().getEncounterMobCount());
        double mapFactor = Math.max(0.9, Math.min(2.6, session.getSpawnRadius() / 34.0));
        double tierFactor = switch (session.getDef().getType()) {
            case CONTESTED -> 1.00;
            case DANGEROUS -> 1.75;
            case BLACK -> 2.55;
            case CORRUPTED -> 3.15;
        };
        double partyFactor = Math.max(1.0, Math.min(2.0, 1.0 + (Math.max(1, partySize) - 1) * 0.14));

        int target = (int) Math.round(baseCount * mapFactor * tierFactor * partyFactor);
        return Math.max(MIN_TARGET_ENCOUNTER_MOBS, Math.min(MAX_TARGET_ENCOUNTER_MOBS, target));
    }

    private int activeCapForType(DungeonType type) {
        return switch (type) {
            case CONTESTED -> 8;
            case DANGEROUS -> 12;
            case BLACK -> 16;
            case CORRUPTED -> 20;
        };
    }

    private int batchSizeForType(DungeonType type) {
        return switch (type) {
            case CONTESTED -> 3;
            case DANGEROUS -> 4;
            case BLACK -> 5;
            case CORRUPTED -> 6;
        };
    }

    private double baseMobHealthMultiplier(DungeonType type) {
        return switch (type) {
            case CONTESTED -> 1.00;
            case DANGEROUS -> 1.35;
            case BLACK -> 1.75;
            case CORRUPTED -> 2.20;
        };
    }

    private double baseMobDamageMultiplier(DungeonType type) {
        return switch (type) {
            case CONTESTED -> 1.00;
            case DANGEROUS -> 1.20;
            case BLACK -> 1.45;
            case CORRUPTED -> 1.80;
        };
    }

    private double bossHealthMultiplier(DungeonType type) {
        return switch (type) {
            case CONTESTED -> 3.20;
            case DANGEROUS -> 4.10;
            case BLACK -> 5.20;
            case CORRUPTED -> 6.30;
        };
    }

    private double bossDamageMultiplier(DungeonType type) {
        return switch (type) {
            case CONTESTED -> 1.45;
            case DANGEROUS -> 1.80;
            case BLACK -> 2.20;
            case CORRUPTED -> 2.70;
        };
    }

    private void applyMobScaling(LivingEntity mob, double healthMultiplier, double damageMultiplier) {
        if (mob == null) {
            return;
        }
        AttributeInstance maxHealth = mob.getAttribute(Attribute.MAX_HEALTH);
        if (maxHealth != null) {
            double scaledMaxHealth = Math.max(2.0, maxHealth.getBaseValue() * Math.max(0.2, healthMultiplier));
            maxHealth.setBaseValue(scaledMaxHealth);
            // setHealth() throws if the target exceeds the effective max (attribute
            // modifiers can push it below the base value). Clamp and guard so a
            // half-initialised mob cannot leak out of the spawn loop.
            double effectiveMax = maxHealth.getValue();
            double healthTarget = Math.max(1.0, Math.min(effectiveMax, scaledMaxHealth));
            try {
                mob.setHealth(healthTarget);
            } catch (IllegalArgumentException ignored) {
                // Effective max driven below 1 by modifiers; leave vanilla health.
            }
        }
        AttributeInstance attackDamage = mob.getAttribute(Attribute.ATTACK_DAMAGE);
        if (attackDamage != null) {
            double scaledAttackDamage = Math.max(1.0, attackDamage.getBaseValue() * Math.max(0.2, damageMultiplier));
            attackDamage.setBaseValue(scaledAttackDamage);
        }
    }

    private EntityType fallbackBossType(DungeonType type) {
        return switch (type) {
            case CONTESTED -> EntityType.VINDICATOR;
            case DANGEROUS -> EntityType.WITHER_SKELETON;
            case BLACK -> EntityType.PIGLIN_BRUTE;
            case CORRUPTED -> EntityType.EVOKER;
        };
    }

    private String buildBossDisplayName(DungeonSession session) {
        String bossId = session.getDef().getBossId();
        if (bossId == null || bossId.isBlank()) {
            return session.getDef().getDisplayName();
        }
        String[] parts = bossId.toLowerCase(Locale.ROOT).replace('_', ' ').split(" ");
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (part.isBlank()) {
                continue;
            }
            if (!out.isEmpty()) {
                out.append(' ');
            }
            out.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return out.toString();
    }

    private boolean spawnBossForSession(DungeonSession session) {
        if (session == null || session.getBossEntityId() != null) {
            return false;
        }

        World world = Bukkit.getWorld(session.getDef().getWorldName());
        if (world == null) {
            return false;
        }

        EncounterPlan plan = encounterPlans.get(session.getSessionId());
        Location spawnLocation = null;
        if (plan != null && plan.bossRoom != null) {
            spawnLocation = findSafeStandingLocationInInstance(plan.bossRoom.clone(), 8);
        }
        if (spawnLocation == null) {
            Location center = resolveEntryLocation(session.getDef(), world);
            spawnLocation = findSafeStandingLocationInInstance(center.clone().add(0.0, 0.0, 6.0), 10);
        }

        EntityType bossType = fallbackBossType(session.getDef().getType());
        LivingEntity boss;
        try {
            boss = (LivingEntity) world.spawnEntity(spawnLocation, bossType);
        } catch (Throwable throwable) {
            Bukkit.getLogger().warning("[WalhallaDungeons] Boss spawn failed: " + throwable.getMessage());
            return false;
        }
        if (boss == null || boss.isDead()) {
            return false;
        }

        applyMobScaling(
            boss,
            bossHealthMultiplier(session.getDef().getType()),
            bossDamageMultiplier(session.getDef().getType())
        );
        boss.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, Integer.MAX_VALUE, 0, false, false));
        boss.setCustomName("\u00A75[Boss] \u00A7d" + buildBossDisplayName(session));
        boss.setCustomNameVisible(true);
        boss.setRemoveWhenFarAway(false);
        boss.addScoreboardTag("walhalla_dungeon_boss");

        session.setBossEntityId(boss.getUniqueId());
        bossMobSession.put(boss.getUniqueId(), session.getSessionId());
        encounterPlans.remove(session.getSessionId());

        for (UUID playerUuid : session.getPlayers()) {
            Player online = Bukkit.getPlayer(playerUuid);
            if (online != null) {
                online.sendMessage("\u00A7cDungeon boss appeared in the deepest chamber!");
            }
        }
        return true;
    }

    private Location randomSpawnLocation(World world, Location center, DungeonSession session) {
        if (isInstanceWorld(world)) {
            double maxRadius = session != null ? session.getSpawnRadius() : 8.0;
            double minRadius = Math.max(2.0, Math.min(10.0, maxRadius * 0.25));
            for (int attempt = 0; attempt < 18; attempt++) {
                double angle = ThreadLocalRandom.current().nextDouble(0.0, Math.PI * 2.0);
                double radius = ThreadLocalRandom.current().nextDouble(minRadius, maxRadius);
                int x = (int) Math.floor(center.getX() + Math.cos(angle) * radius);
                int z = (int) Math.floor(center.getZ() + Math.sin(angle) * radius);
                Location candidate = new Location(world, x + 0.5, center.getBlockY(), z + 0.5, center.getYaw(), center.getPitch());
                if (isInteriorStandingLocation(candidate)) {
                    return candidate;
                }
            }
            Location interior = findInteriorStandingLocationInInstance(center, (int) Math.max(6, maxRadius));
            if (interior != null) {
                return interior;
            }
            return findSafeStandingLocationInInstance(center, (int) Math.max(6, maxRadius));
        }

        double angle = ThreadLocalRandom.current().nextDouble(0.0, Math.PI * 2.0);
        double radius = ThreadLocalRandom.current().nextDouble(4.0, 9.0);
        int x = (int) Math.floor(center.getX() + Math.cos(angle) * radius);
        int z = (int) Math.floor(center.getZ() + Math.sin(angle) * radius);
        int y = Math.max(world.getHighestBlockYAt(x, z) + 1, world.getMinHeight() + 2);
        return new Location(world, x + 0.5, y, z + 0.5, center.getYaw(), center.getPitch());
    }

    private Location findInteriorStandingLocationInInstance(Location source, int maxRadius) {
        if (source == null || source.getWorld() == null) return null;
        World world = source.getWorld();
        int baseX = source.getBlockX();
        int baseZ = source.getBlockZ();
        int baseY = source.getBlockY();

        Location best = null;
        int bestScore = Integer.MIN_VALUE;
        for (int radius = 0; radius <= maxRadius; radius++) {
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (radius > 0 && Math.max(Math.abs(dx), Math.abs(dz)) != radius) continue;
                    for (int y = baseY - 4; y <= baseY + 12; y++) {
                        Location candidate = new Location(
                            world,
                            baseX + dx + 0.5,
                            y,
                            baseZ + dz + 0.5,
                            source.getYaw(),
                            source.getPitch()
                        );
                        int score = scoreInteriorStandingLocation(candidate);
                        if (score > bestScore) {
                            bestScore = score;
                            best = candidate;
                        }
                    }
                }
            }
        }
        return bestScore >= 42 ? best : null;
    }

    private int scoreInteriorStandingLocation(Location location) {
        if (!isSafeStandingLocation(location)) {
            return Integer.MIN_VALUE;
        }
        int roof = roofDistance(location, 14);
        if (roof < 3 || roof > 10) {
            return Integer.MIN_VALUE;
        }
        World world = location.getWorld();
        if (world == null) {
            return Integer.MIN_VALUE;
        }
        int x = location.getBlockX();
        int y = location.getBlockY();
        int z = location.getBlockZ();
        int[][] dirs = {
            {1, 0}, {-1, 0}, {0, 1}, {0, -1},
            {1, 1}, {1, -1}, {-1, 1}, {-1, -1}
        };
        int covered = 0;
        for (int[] dir : dirs) {
            int sx = x + dir[0] * 2;
            int sz = z + dir[1] * 2;
            boolean solidSide = !world.getBlockAt(sx, y, sz).isPassable()
                || !world.getBlockAt(sx, y + 1, sz).isPassable();
            if (solidSide) covered++;
        }
        if (covered > 7) {
            return Integer.MIN_VALUE;
        }

        int openAdj = adjacentWalkableCount(location);
        if (openAdj < 3) {
            return Integer.MIN_VALUE;
        }
        int openDirs = openDirections(location, 2);
        if (openDirs < 2) {
            return Integer.MIN_VALUE;
        }
        int reach = corridorReach(location, 4);

        int score = 0;
        score += openAdj * 5;
        score += openDirs * 10;
        score += reach;
        score += (10 - Math.abs(roof - 6)) * 2;
        score += (8 - Math.abs(covered - 3)) * 2;
        return score;
    }

    private boolean isInteriorStandingLocation(Location location) {
        return scoreInteriorStandingLocation(location) >= 42;
    }

    private boolean hasRoofAbove(Location location, int maxDistance) {
        if (location == null || location.getWorld() == null) return false;
        World world = location.getWorld();
        int x = location.getBlockX();
        int z = location.getBlockZ();
        int y = location.getBlockY();
        for (int dy = 2; dy <= maxDistance; dy++) {
            if (!world.getBlockAt(x, y + dy, z).isPassable()) {
                return true;
            }
        }
        return false;
    }

    private int roofDistance(Location location, int maxDistance) {
        if (location == null || location.getWorld() == null) return -1;
        World world = location.getWorld();
        int x = location.getBlockX();
        int z = location.getBlockZ();
        int y = location.getBlockY();
        for (int dy = 2; dy <= maxDistance; dy++) {
            if (!world.getBlockAt(x, y + dy, z).isPassable()) {
                return dy;
            }
        }
        return -1;
    }

    private int adjacentWalkableCount(Location origin) {
        World world = origin.getWorld();
        if (world == null) {
            return 0;
        }
        int x = origin.getBlockX();
        int y = origin.getBlockY();
        int z = origin.getBlockZ();
        int[][] dirs = {
            {1, 0}, {-1, 0}, {0, 1}, {0, -1},
            {1, 1}, {1, -1}, {-1, 1}, {-1, -1}
        };
        int open = 0;
        for (int[] dir : dirs) {
            Location probe = new Location(world, x + dir[0] + 0.5, y, z + dir[1] + 0.5, origin.getYaw(), origin.getPitch());
            if (isSafeStandingLocation(probe)) {
                open++;
            }
        }
        return open;
    }

    private int openDirections(Location origin, int minSteps) {
        int[][] dirs = {
            {1, 0}, {-1, 0}, {0, 1}, {0, -1}
        };
        int count = 0;
        for (int[] dir : dirs) {
            if (contiguousSafeSteps(origin, dir[0], dir[1], minSteps) >= minSteps) {
                count++;
            }
        }
        return count;
    }

    private int corridorReach(Location origin, int maxSteps) {
        int[][] dirs = {
            {1, 0}, {-1, 0}, {0, 1}, {0, -1}
        };
        int score = 0;
        for (int[] dir : dirs) {
            score += contiguousSafeSteps(origin, dir[0], dir[1], maxSteps);
        }
        return score;
    }

    private int contiguousSafeSteps(Location origin, int dx, int dz, int maxSteps) {
        World world = origin.getWorld();
        if (world == null) {
            return 0;
        }
        int x = origin.getBlockX();
        int y = origin.getBlockY();
        int z = origin.getBlockZ();
        int steps = 0;
        for (int i = 1; i <= maxSteps; i++) {
            Location probe = new Location(world, x + (dx * i) + 0.5, y, z + (dz * i) + 0.5, origin.getYaw(), origin.getPitch());
            if (!isSafeStandingLocation(probe)) {
                break;
            }
            steps++;
        }
        return steps;
    }

    private void notifySessionProgress(DungeonSession session, int remaining) {
        if (remaining > 3 && remaining % 5 != 0) return;
        for (UUID playerUuid : session.getPlayers()) {
            Player online = Bukkit.getPlayer(playerUuid);
            if (online != null) {
                online.sendMessage("\u00A77Dungeon mobs remaining: \u00A7c" + remaining);
            }
        }
    }

    public void failSession(UUID sessionId, String reason) {
        DungeonSession session = activeSessions.get(sessionId);
        if (session == null || session.isCompleted() || session.isFailed()) return;
        session.markFailed();

        String failReason = (reason == null || reason.isBlank()) ? "run failed" : reason;
        for (UUID playerUuid : session.getPlayers()) {
            Player online = Bukkit.getPlayer(playerUuid);
            if (online != null) {
                online.sendMessage("§cDungeon failed: §7" + failReason);
            }
        }

        teleportPlayersToReturn(session);
        closeSession(sessionId);
    }

    private void startWatchdogTask() {
        if (watchdogTaskId != -1) {
            Bukkit.getScheduler().cancelTask(watchdogTaskId);
        }
        watchdogTaskId = Bukkit.getScheduler().scheduleSyncRepeatingTask(plugin, () -> {
            long now = System.currentTimeMillis();
            for (DungeonSession session : new ArrayList<>(activeSessions.values())) {
                if (session == null || session.isCompleted() || session.isFailed()) {
                    continue;
                }

                long elapsedSec = Math.max(0L, (now - session.getStartedAt()) / 1000L);
                if (elapsedSec > sessionTimeoutSeconds) {
                    failSession(session.getSessionId(), "time limit reached");
                    continue;
                }

                if (!session.isEncounterCleared() && remainingEncounterObjectives(session) > 0) {
                    long idleSec = Math.max(0L, (now - session.getLastProgressAt()) / 1000L);
                    if (idleSec > encounterStallTimeoutSeconds) {
                        forceAdvanceEncounter(session, "encounter timeout safeguard");
                        continue;
                    }
                }

                if (allPlayersOffline(session)) {
                    closeSession(session.getSessionId());
                    continue;
                }

                if (allPlayersDown(session)) {
                    failSession(session.getSessionId(), "party wipe");
                }
            }
        }, 20L * 10L, 20L * 10L);
    }

    private void forceAdvanceEncounter(DungeonSession session, String reason) {
        if (session == null || session.isCompleted() || session.isFailed()) return;

        cleanupEncounterMobs(session);
        encounterPlans.remove(session.getSessionId());
        session.markEncounterCleared();

        for (UUID playerUuid : session.getPlayers()) {
            Player online = Bukkit.getPlayer(playerUuid);
            if (online != null) {
                online.sendMessage("\u00A7eDungeon encounter auto-advanced (\u00A77" + reason + "\u00A7e).");
            }
        }

        if (!spawnBossForSession(session)) {
            if (session.isManualExitOnly()) {
                completeSessionManual(session, "encounter auto-advanced");
            } else {
                completeSession(session.getSessionId());
            }
        }
    }

    private boolean allPlayersOffline(DungeonSession session) {
        for (UUID playerUuid : session.getPlayers()) {
            Player online = Bukkit.getPlayer(playerUuid);
            if (online != null && online.isOnline()) {
                return false;
            }
        }
        return true;
    }

    private boolean allPlayersDown(DungeonSession session) {
        boolean foundOnline = false;
        for (UUID playerUuid : session.getPlayers()) {
            Player online = Bukkit.getPlayer(playerUuid);
            if (online == null || !online.isOnline()) continue;
            foundOnline = true;
            if (!online.isDead() && online.getHealth() > 0.0) {
                return false;
            }
        }
        return foundOnline;
    }

    private void cleanupEncounterMobs(DungeonSession session) {
        for (UUID mobId : new ArrayList<>(session.getEncounterMobs())) {
            encounterMobSession.remove(mobId);
            var entity = Bukkit.getEntity(mobId);
            if (entity instanceof LivingEntity living && !living.isDead()) {
                living.remove();
            }
            session.removeEncounterMob(mobId);
        }
    }

    private void cleanupBossMob(DungeonSession session) {
        UUID bossEntityId = session.getBossEntityId();
        if (bossEntityId == null) return;
        bossMobSession.remove(bossEntityId);
        var entity = Bukkit.getEntity(bossEntityId);
        if (entity instanceof LivingEntity living && !living.isDead()) {
            living.remove();
        }
        session.clearBossEntityId();
    }

    private String toDisplayName(EntityType type) {
        String raw = type.name().toLowerCase(Locale.ROOT).replace('_', ' ');
        String[] parts = raw.split(" ");
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) continue;
            if (!out.isEmpty()) out.append(' ');
            out.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return out.toString();
    }

    private Location resolveEntryLocation(DungeonDefinition def, World world) {
        Location configured = def.createEntryLocation(world);
        if (isInstanceWorld(world)) {
            return findSafeStandingLocationInInstance(configured, 5);
        }
        int minSafeY = world.getMinHeight() + 2;
        if (configured.getY() <= minSafeY) {
            int safeY = world.getHighestBlockYAt(configured.getBlockX(), configured.getBlockZ()) + 1;
            configured.setY(Math.max(safeY, minSafeY));
        }
        return configured;
    }

    private void teleportPlayersToReturn(DungeonSession session) {
        for (UUID playerUuid : session.getPlayers()) {
            Player online = Bukkit.getPlayer(playerUuid);
            if (online == null) continue;

            Location returnLocation = session.getReturnLocation(playerUuid);
            if (returnLocation == null || returnLocation.getWorld() == null) continue;
            online.teleport(findSafeReturnLocation(returnLocation));
        }
    }

    private World ensureInstanceWorld() {
        World activeLoaded = Bukkit.getWorld(activeInstanceWorldName);
        if (activeLoaded != null) {
            configureInstanceWorld(activeLoaded);
            return activeLoaded;
        }

        if (!INSTANCE_WORLD_NAME.equals(activeInstanceWorldName)) {
            World recreatedActive = tryCreateInstanceWorld(activeInstanceWorldName);
            if (recreatedActive != null) {
                configureInstanceWorld(recreatedActive);
                return recreatedActive;
            }
        }

        World loadedPrimary = Bukkit.getWorld(INSTANCE_WORLD_NAME);
        if (loadedPrimary != null) {
            activeInstanceWorldName = INSTANCE_WORLD_NAME;
            configureInstanceWorld(loadedPrimary);
            return loadedPrimary;
        }

        World createdPrimary = tryCreateInstanceWorld(INSTANCE_WORLD_NAME);
        if (createdPrimary != null) {
            activeInstanceWorldName = INSTANCE_WORLD_NAME;
            configureInstanceWorld(createdPrimary);
            return createdPrimary;
        }

        Bukkit.getLogger().warning("[WalhallaDungeons] Failed to create '" + INSTANCE_WORLD_NAME
            + "'. Falling back to legacy world '" + LEGACY_INSTANCE_WORLD_NAME + "'.");

        World legacy = Bukkit.getWorld(LEGACY_INSTANCE_WORLD_NAME);
        if (legacy == null) {
            legacy = tryCreateInstanceWorld(LEGACY_INSTANCE_WORLD_NAME);
        }
        if (legacy != null) {
            activeInstanceWorldName = LEGACY_INSTANCE_WORLD_NAME;
            configureInstanceWorld(legacy);
            return legacy;
        }

        Bukkit.getLogger().severe("[WalhallaDungeons] Could not load any dungeon instance world.");
        return null;
    }

    private World tryCreateInstanceWorld(String worldName) {
        // Attempt 1: strict void generator.
        try {
            WorldCreator creator = new WorldCreator(worldName);
            creator.generateStructures(false);
            creator.generator(new VoidDungeonChunkGenerator());
            World created = Bukkit.createWorld(creator);
            if (created != null) {
                return created;
            }
        } catch (Throwable throwable) {
            Bukkit.getLogger().warning("[WalhallaDungeons] World creation attempt (void generator) failed for '"
                + worldName + "': " + throwable.getMessage());
        }

        // Attempt 2: FLAT + no structures.
        try {
            WorldCreator creator = new WorldCreator(worldName);
            creator.type(WorldType.FLAT);
            creator.generateStructures(false);
            World created = Bukkit.createWorld(creator);
            if (created != null) {
                return created;
            }
        } catch (Throwable throwable) {
            Bukkit.getLogger().warning("[WalhallaDungeons] World creation attempt (flat) failed for '"
                + worldName + "': " + throwable.getMessage());
        }

        return null;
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

    private DungeonSession createPortalSession(
        DungeonDefinition baseDef,
        World instanceWorld,
        List<UUID> players,
        boolean joinImmediately,
        ZoneType originZone
    ) {
        int slot = allocateFreeSlot();
        purgeSlotEntities(instanceWorld, slot);
        PreparedSlot preparedSlot = prepareInstanceSlot(instanceWorld, slot, baseDef);
        Location slotEntry = preparedSlot.entry != null
            ? preparedSlot.entry
            : instanceEntryForSlot(instanceWorld, baseDef, slot);
        String runtimeDisplayName = preparedSlot.layoutDisplayName != null
            ? preparedSlot.layoutDisplayName
            : baseDef.getDisplayName();
        DungeonDefinition runtimeDef = new DungeonDefinition(
            baseDef.getId(),
            runtimeDisplayName,
            baseDef.getType(),
            instanceWorld.getName(),
            slotEntry.getX(),
            slotEntry.getY(),
            slotEntry.getZ(),
            slotEntry.getYaw(),
            slotEntry.getPitch(),
            baseDef.getEncounterMobs(),
            baseDef.getBossId()
        );
        DungeonSession session = new DungeonSession(runtimeDef, players, joinImmediately, originZone);
        session.setSpawnRadius(preparedSlot.spawnRadius);
        sessionSlot.put(session.getSessionId(), slot);
        slotSession.put(slot, session.getSessionId());
        return session;
    }

    private int allocateFreeSlot() {
        for (int i = 0; i < INSTANCE_SLOT_COUNT; i++) {
            int candidate = Math.floorMod(nextInstanceSlot.getAndIncrement(), INSTANCE_SLOT_COUNT);
            if (activeSessionInSlot(candidate) == null) {
                return candidate;
            }
        }
        return Math.floorMod(nextInstanceSlot.getAndIncrement(), INSTANCE_SLOT_COUNT);
    }

    private Location instanceEntryForSlot(World world, DungeonDefinition baseDef, int slot) {
        int x = slotCenterX(slot);
        int z = slotCenterZ(slot);
        int y = INSTANCE_ENTRY_Y;
        return new Location(world, x + 0.5, y, z + 0.5, baseDef.getEntryYaw(), baseDef.getEntryPitch());
    }

    private PreparedSlot prepareInstanceSlot(World world, int slot, DungeonDefinition definition) {
        int centerX = slotCenterX(slot);
        int centerZ = slotCenterZ(slot);
        if (definition != null) {
            Type1LayoutManager.PreparedLayout layout = type1LayoutManager.prepareLayout(world, centerX, INSTANCE_ENTRY_Y, centerZ);
            if (layout != null) {
                return new PreparedSlot(layout.entry(), layout.spawnRadius(), layout.layoutDisplayName());
            }
        }
        prepareDefaultArenaSlot(world, centerX, centerZ);
        Location defaultEntry = instanceEntryForSlot(world, definition, slot);
        double defaultSpawnRadius = Math.max(12.0, Math.min(INSTANCE_SLOT_RADIUS - 3.0, INSTANCE_SLOT_RADIUS * 0.72));
        return new PreparedSlot(defaultEntry, defaultSpawnRadius, null);
    }

    private void prepareDefaultArenaSlot(World world, int centerX, int centerZ) {
        int floorY = INSTANCE_ENTRY_Y - 1;
        int clearMinY = Math.max(world.getMinHeight(), INSTANCE_ENTRY_Y - 8);
        int clearMaxY = Math.min(world.getMaxHeight() - 1, INSTANCE_ENTRY_Y + INSTANCE_SLOT_WALL_HEIGHT + 3);

        for (int dx = -INSTANCE_SLOT_RADIUS; dx <= INSTANCE_SLOT_RADIUS; dx++) {
            for (int dz = -INSTANCE_SLOT_RADIUS; dz <= INSTANCE_SLOT_RADIUS; dz++) {
                int x = centerX + dx;
                int z = centerZ + dz;
                boolean boundary = Math.abs(dx) == INSTANCE_SLOT_RADIUS || Math.abs(dz) == INSTANCE_SLOT_RADIUS;

                for (int y = clearMinY; y <= clearMaxY; y++) {
                    world.getBlockAt(x, y, z).setType(Material.AIR, false);
                }
                world.getBlockAt(x, floorY, z).setType(boundary ? Material.POLISHED_DEEPSLATE : Material.STONE_BRICKS, false);
                for (int y = INSTANCE_ENTRY_Y; y <= INSTANCE_ENTRY_Y + INSTANCE_SLOT_WALL_HEIGHT; y++) {
                    world.getBlockAt(x, y, z).setType(boundary ? Material.DEEPSLATE_BRICKS : Material.AIR, false);
                }
                world.getBlockAt(x, INSTANCE_ENTRY_Y + INSTANCE_SLOT_WALL_HEIGHT + 1, z)
                    .setType(boundary ? Material.POLISHED_DEEPSLATE : Material.DEEPSLATE_TILES, false);
            }
        }
    }

    private int slotCenterX(int slot) {
        int gx = slot % INSTANCE_GRID_WIDTH;
        return INSTANCE_BASE_X + (gx * INSTANCE_GRID_SPACING);
    }

    private int slotCenterZ(int slot) {
        int gz = slot / INSTANCE_GRID_WIDTH;
        return INSTANCE_BASE_Z + (gz * INSTANCE_GRID_SPACING);
    }

    private record PreparedSlot(Location entry, double spawnRadius, String layoutDisplayName) {}

    private static final class EncounterPlan {
        private final Location entryCenter;
        private final Location bossRoom;
        private final List<Location> mobNodes;
        private final Deque<EntityType> pendingMobTypes;
        private final int totalTargetMobs;
        private final int activeCap;
        private final int batchSize;
        private int nodeCursor = 0;

        private EncounterPlan(
            Location entryCenter,
            Location bossRoom,
            List<Location> mobNodes,
            List<EntityType> pendingMobTypes,
            int totalTargetMobs,
            int activeCap,
            int batchSize
        ) {
            this.entryCenter = entryCenter == null ? null : entryCenter.clone();
            this.bossRoom = bossRoom == null ? null : bossRoom.clone();
            this.mobNodes = mobNodes == null ? new ArrayList<>() : mobNodes.stream()
                .filter(loc -> loc != null && loc.getWorld() != null)
                .map(Location::clone)
                .toList();
            this.pendingMobTypes = new ArrayDeque<>(pendingMobTypes == null ? List.of() : pendingMobTypes);
            this.totalTargetMobs = Math.max(0, totalTargetMobs);
            this.activeCap = Math.max(1, activeCap);
            this.batchSize = Math.max(1, batchSize);
        }

        private boolean hasPendingMobs() {
            return !pendingMobTypes.isEmpty();
        }

        private int pendingCount() {
            return pendingMobTypes.size();
        }

        private EntityType pollPendingMob() {
            return pendingMobTypes.pollFirst();
        }

        private void requeueMob(EntityType type) {
            if (type != null) {
                pendingMobTypes.addLast(type);
            }
        }

        private Location nextMobNode() {
            if (mobNodes.isEmpty()) {
                return entryCenter == null ? null : entryCenter.clone();
            }
            if (nodeCursor >= mobNodes.size()) {
                nodeCursor = 0;
            }
            Location next = mobNodes.get(nodeCursor);
            nodeCursor++;
            return next == null ? null : next.clone();
        }
    }


    private Location findSafeReturnLocation(Location source) {
        if (source == null || source.getWorld() == null) return source;
        World world = source.getWorld();
        int baseX = source.getBlockX();
        int baseZ = source.getBlockZ();

        for (int radius = 0; radius <= 4; radius++) {
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (radius > 0 && Math.max(Math.abs(dx), Math.abs(dz)) != radius) continue;
                    int x = baseX + dx;
                    int z = baseZ + dz;
                    int y = Math.max(world.getHighestBlockYAt(x, z) + 1, world.getMinHeight() + 2);
                    Location candidate = new Location(world, x + 0.5, y, z + 0.5, source.getYaw(), source.getPitch());
                    if (isSafeStandingLocation(candidate)) {
                        return candidate;
                    }
                }
            }
        }
        Location fallback = source.clone();
        fallback.setY(Math.max(source.getY() + 1.0, world.getHighestBlockYAt(baseX, baseZ) + 1.0));
        return fallback;
    }

    private Location findSafeStandingLocation(Location source) {
        if (source == null || source.getWorld() == null) return source;
        if (isInstanceWorld(source.getWorld())) {
            return findSafeStandingLocationInInstance(source, 6);
        }
        World world = source.getWorld();
        int baseX = source.getBlockX();
        int baseZ = source.getBlockZ();

        for (int radius = 0; radius <= 3; radius++) {
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (radius > 0 && Math.max(Math.abs(dx), Math.abs(dz)) != radius) continue;
                    int x = baseX + dx;
                    int z = baseZ + dz;
                    int y = Math.max(world.getHighestBlockYAt(x, z) + 1, world.getMinHeight() + 2);
                    Location candidate = new Location(world, x + 0.5, y, z + 0.5, source.getYaw(), source.getPitch());
                    if (isSafeStandingLocation(candidate)) {
                        return candidate;
                    }
                }
            }
        }
        return source.clone();
    }

    private Location findSafeStandingLocationInInstance(Location source, int maxRadius) {
        if (source == null || source.getWorld() == null) return source;
        World world = source.getWorld();
        int baseX = source.getBlockX();
        int baseZ = source.getBlockZ();
        int y = source.getBlockY();

        Location interiorFirst = findInteriorStandingLocationInInstance(source, Math.max(maxRadius, 12));
        if (interiorFirst != null) {
            return interiorFirst;
        }

        for (int radius = 0; radius <= maxRadius; radius++) {
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (radius > 0 && Math.max(Math.abs(dx), Math.abs(dz)) != radius) continue;
                    Location candidate = new Location(world, baseX + dx + 0.5, y, baseZ + dz + 0.5, source.getYaw(), source.getPitch());
                    if (isInteriorStandingLocation(candidate)) {
                        return candidate;
                    }
                }
            }
        }
        return buildEmergencyInstanceChamber(world, baseX, y, baseZ, source.getYaw(), source.getPitch());
    }

    private Location buildEmergencyInstanceChamber(World world, int centerX, int baseY, int centerZ, float yaw, float pitch) {
        int floorY = Math.max(world.getMinHeight() + 4, baseY - 1);
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                int x = centerX + dx;
                int z = centerZ + dz;
                boolean boundary = Math.abs(dx) == 3 || Math.abs(dz) == 3;
                world.getBlockAt(x, floorY, z).setType(Material.POLISHED_DEEPSLATE, false);
                for (int y = floorY + 1; y <= floorY + 3; y++) {
                    world.getBlockAt(x, y, z).setType(boundary ? Material.DEEPSLATE_BRICKS : Material.AIR, false);
                }
                world.getBlockAt(x, floorY + 4, z).setType(Material.DEEPSLATE_TILES, false);
            }
        }
        for (int x = centerX - 1; x <= centerX + 1; x++) {
            world.getBlockAt(x, floorY + 1, centerZ + 3).setType(Material.AIR, false);
            world.getBlockAt(x, floorY + 2, centerZ + 3).setType(Material.AIR, false);
        }
        return new Location(world, centerX + 0.5, floorY + 1.0, centerZ + 0.5, yaw, pitch);
    }

    public boolean isDungeonInstanceWorld(World world) {
        return isInstanceWorld(world);
    }

    public boolean enforceInstanceIsolation(Player player) {
        if (player == null || player.getWorld() == null) {
            return false;
        }
        if (!isInstanceWorld(player.getWorld())) {
            return false;
        }
        if (player.hasPermission("walhalla.admin") || player.isOp()) {
            return false;
        }

        UUID playerId = player.getUniqueId();
        int currentSlot = slotIndexFromLocation(player.getLocation());
        UUID playerSessionId = playerSession.get(playerId);

        if (playerSessionId != null) {
            DungeonSession session = activeSessions.get(playerSessionId);
            if (session == null) {
                playerSession.remove(playerId);
            } else {
                Integer assignedSlot = sessionSlot.get(playerSessionId);
                if (assignedSlot != null && assignedSlot == currentSlot) {
                    return false;
                }
                Location ownEntry = resolveEntryLocation(session.getDef(), player.getWorld());
                Location safeOwnEntry = findSafeStandingLocationInInstance(ownEntry, 8);
                player.teleport(safeOwnEntry);
                player.sendMessage("\u00A7eMoved back to your dungeon instance.");
                return true;
            }
        }

        UUID occupantSessionId = activeSessionInSlot(currentSlot);
        Location fallback = fallbackOutsideLocation(player);
        player.teleport(fallback);
        if (occupantSessionId != null) {
            player.sendMessage("\u00A7cThis dungeon instance belongs to another party.");
        } else {
            player.sendMessage("\u00A7eThis dungeon instance is inactive.");
        }
        return true;
    }

    public boolean isTrackedDungeonEntity(UUID entityId) {
        if (entityId == null) return false;
        return encounterMobSession.containsKey(entityId) || bossMobSession.containsKey(entityId);
    }

    private UUID activeSessionInSlot(int slot) {
        if (slot < 0 || slot >= INSTANCE_SLOT_COUNT) {
            return null;
        }
        UUID sessionId = slotSession.get(slot);
        if (sessionId == null) {
            return null;
        }
        if (!activeSessions.containsKey(sessionId)) {
            slotSession.remove(slot, sessionId);
            return null;
        }
        return sessionId;
    }

    private int slotIndexFromLocation(Location location) {
        if (location == null) {
            return -1;
        }
        int x = location.getBlockX();
        int z = location.getBlockZ();
        int gx = Math.floorDiv((x - INSTANCE_BASE_X) + (INSTANCE_GRID_SPACING / 2), INSTANCE_GRID_SPACING);
        int gz = Math.floorDiv((z - INSTANCE_BASE_Z) + (INSTANCE_GRID_SPACING / 2), INSTANCE_GRID_SPACING);
        if (gx < 0 || gz < 0 || gx >= INSTANCE_GRID_WIDTH || gz >= INSTANCE_GRID_WIDTH) {
            return -1;
        }
        return gz * INSTANCE_GRID_WIDTH + gx;
    }

    private Set<GridPos> computeReachableInstanceCells(Location anchor, int searchRadius) {
        if (anchor == null || anchor.getWorld() == null) {
            return Collections.emptySet();
        }
        World world = anchor.getWorld();
        int radius = Math.max(8, Math.min(searchRadius, INSTANCE_SLOT_HALF_SPACING - 6));
        int centerX = anchor.getBlockX();
        int centerZ = anchor.getBlockZ();
        int startY = findNearestSafeStandingY(world, centerX, anchor.getBlockY(), centerZ, 3);
        if (startY == Integer.MIN_VALUE) {
            return Collections.emptySet();
        }

        GridPos start = new GridPos(centerX, startY, centerZ);
        Set<GridPos> visited = new HashSet<>();
        ArrayDeque<GridPos> queue = new ArrayDeque<>();
        visited.add(start);
        queue.add(start);

        int[][] directions = {
            {1, 0}, {-1, 0}, {0, 1}, {0, -1}
        };
        int maxNodes = Math.max(4096, radius * radius * 6);

        while (!queue.isEmpty() && visited.size() < maxNodes) {
            GridPos current = queue.pollFirst();
            for (int[] direction : directions) {
                int nx = current.x() + direction[0];
                int nz = current.z() + direction[1];
                if (Math.abs(nx - centerX) > radius || Math.abs(nz - centerZ) > radius) {
                    continue;
                }
                int ny = findNearestSafeStandingY(world, nx, current.y(), nz, 2);
                if (ny == Integer.MIN_VALUE || Math.abs(ny - current.y()) > 2) {
                    continue;
                }
                GridPos next = new GridPos(nx, ny, nz);
                if (visited.add(next)) {
                    queue.addLast(next);
                }
            }
        }

        return visited;
    }

    private boolean isReachableInstanceLocation(Location location, Set<GridPos> reachableCells) {
        if (location == null) {
            return false;
        }
        if (reachableCells == null || reachableCells.isEmpty()) {
            return true;
        }
        int x = location.getBlockX();
        int y = location.getBlockY();
        int z = location.getBlockZ();
        for (int dy = -2; dy <= 2; dy++) {
            if (reachableCells.contains(new GridPos(x, y + dy, z))) {
                return true;
            }
        }
        return false;
    }

    private int findNearestSafeStandingY(World world, int x, int preferredY, int z, int verticalRange) {
        if (world == null) {
            return Integer.MIN_VALUE;
        }
        for (int dy = 0; dy <= verticalRange; dy++) {
            int up = preferredY + dy;
            if (isSafeStandingBlock(world, x, up, z)) {
                return up;
            }
            if (dy > 0) {
                int down = preferredY - dy;
                if (isSafeStandingBlock(world, x, down, z)) {
                    return down;
                }
            }
        }
        return Integer.MIN_VALUE;
    }

    private Location fallbackOutsideLocation(Player player) {
        Location respawn = player.getRespawnLocation();
        if (respawn != null && respawn.getWorld() != null && !isInstanceWorld(respawn.getWorld())) {
            return findSafeReturnLocation(respawn);
        }
        for (World world : Bukkit.getWorlds()) {
            if (world != null && !isInstanceWorld(world)) {
                return findSafeReturnLocation(world.getSpawnLocation());
            }
        }
        return player.getLocation();
    }

    private void purgeSlotEntities(World world, int slot) {
        if (world == null || slot < 0 || slot >= INSTANCE_SLOT_COUNT) {
            return;
        }
        Location center = new Location(world, slotCenterX(slot) + 0.5, INSTANCE_ENTRY_Y, slotCenterZ(slot) + 0.5);
        for (var entity : world.getNearbyEntities(center, INSTANCE_SLOT_HALF_SPACING, 96.0, INSTANCE_SLOT_HALF_SPACING)) {
            if (entity instanceof Player) {
                continue;
            }
            entity.remove();
        }
    }

    private boolean isInstanceWorld(World world) {
        if (world == null) {
            return false;
        }
        String name = world.getName();
        return name.equals(activeInstanceWorldName)
            || INSTANCE_WORLD_NAME.equals(name)
            || LEGACY_INSTANCE_WORLD_NAME.equals(name);
    }

    private boolean isSafeStandingLocation(Location location) {
        if (location == null || location.getWorld() == null) return false;
        return isSafeStandingBlock(
            location.getWorld(),
            location.getBlockX(),
            location.getBlockY(),
            location.getBlockZ()
        );
    }

    private boolean isSafeStandingBlock(World world, int x, int y, int z) {
        if (world == null || y <= world.getMinHeight() || y >= world.getMaxHeight() - 1) {
            return false;
        }
        return world.getBlockAt(x, y - 1, z).getType().isSolid()
            && world.getBlockAt(x, y, z).isPassable()
            && world.getBlockAt(x, y + 1, z).isPassable();
    }

    public boolean hasKey(Player player, String dungeonId) {
        return findKeySlot(player, dungeonId) >= 0;
    }

    private boolean consumeKey(Player player, String dungeonId) {
        int slot = findKeySlot(player, dungeonId);
        if (slot < 0) return false;

        var inventory = player.getInventory();
        var item = inventory.getItem(slot);
        if (item == null) return false;
        item.setAmount(item.getAmount() - 1);
        if (item.getAmount() <= 0) {
            inventory.setItem(slot, null);
        }
        return true;
    }

    private int findKeySlot(Player player, String dungeonId) {
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getSize(); i++) {
            var item = inventory.getItem(i);
            if (DungeonKey.isKey(item) && dungeonId.equals(DungeonKey.getDungeonId(item))) {
                return i;
            }
        }
        return -1;
    }

    private record GridPos(int x, int y, int z) {}
}
