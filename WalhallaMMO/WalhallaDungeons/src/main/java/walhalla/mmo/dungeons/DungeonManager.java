package walhalla.mmo.dungeons;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.core.integration.IntegrationBus;
import walhalla.mmo.dungeons.model.DungeonDefinition;
import walhalla.mmo.dungeons.model.DungeonKey;
import walhalla.mmo.dungeons.model.DungeonMobSpawn;
import walhalla.mmo.dungeons.model.DungeonMode;
import walhalla.mmo.dungeons.model.DungeonSession;
import walhalla.mmo.dungeons.model.DungeonType;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

public class DungeonManager {

    private static final String TAG_DUNGEON_MOB = "walhalla_dungeon_mob";
    private static final String TAG_DUNGEON_BOSS = "walhalla_dungeon_boss";

    private final Map<String, DungeonDefinition> definitions = new LinkedHashMap<>();
    private final Map<UUID, DungeonSession> activeSessions = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> playerSession = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> encounterMobSession = new ConcurrentHashMap<>();

    private final JavaPlugin plugin;
    private final TokenManager tokenManager;
    private final DungeonBlueprintManager blueprintManager;
    private final DungeonInstanceManager instanceManager;
    private final walhalla.mmo.party.PartyManager partyManager;
    private final boolean vanillaMinimapsPresent;
    private final Set<UUID> minimapTemporarilyDisabled = ConcurrentHashMap.newKeySet();

    private static final record DefaultEntry(double x, double y, double z, float yaw, float pitch) {}
    public static final record PartyRange(int minPlayers, int maxPlayers, String policy) {}

    public DungeonManager(
        JavaPlugin plugin,
        TokenManager tokenManager,
        DungeonBlueprintManager blueprintManager,
        DungeonInstanceManager instanceManager,
        walhalla.mmo.party.PartyManager partyManager
    ) {
        this.plugin = plugin;
        this.tokenManager = tokenManager;
        this.blueprintManager = blueprintManager;
        this.instanceManager = instanceManager;
        this.partyManager = partyManager;
        this.vanillaMinimapsPresent = plugin.getServer().getPluginManager().getPlugin("VanillaMinimaps") != null;
    }

    public void loadDefinitions(FileConfiguration config) {
        definitions.clear();
        ConfigurationSection sec = config.getConfigurationSection("dungeons");
        if (sec == null) {
            registerDefault();
            return;
        }
        for (String id : sec.getKeys(false)) {
            ConfigurationSection d = sec.getConfigurationSection(id);
            if (d == null) continue;

            DungeonType type = parseType(d.getString("type", "CONTESTED"));
            DungeonMode mode = DungeonMode.fromConfig(
                d.getString("mode"),
                id.startsWith("rift_") ? DungeonMode.WORLD_RIFT : DungeonMode.KEY_INSTANCE
            );
            int minPlayers = d.getInt("min-players", type.minPlayers);
            int maxPlayers = d.getInt("max-players", type.maxPlayers);
            boolean keyRequired = d.getBoolean("key-required", mode == DungeonMode.KEY_INSTANCE);
            // Albion-like rule: random world rifts are first-come, first-served and never require keys.
            if (mode == DungeonMode.WORLD_RIFT) {
                keyRequired = false;
            }

            ConfigurationSection wavesSec = d.getConfigurationSection("waves");
            int waveCount = wavesSec == null ? 1 : wavesSec.getInt("count", 1);
            double waveScaling = wavesSec == null ? 0.18 : wavesSec.getDouble("scaling-per-wave", 0.18);
            ConfigurationSection bossSec = wavesSec == null ? null : wavesSec.getConfigurationSection("boss");
            EntityType bossType = parseEntityType(
                bossSec == null ? null : bossSec.getString("type"),
                defaultBoss(type)
            );
            int bossCount = bossSec == null ? 1 : bossSec.getInt("count", 1);
            int bossPhases = bossSec == null ? 1 : bossSec.getInt("phases", mode == DungeonMode.ADMIN_CAVE ? 3 : 1);

            double sessionRadius = d.getDouble("session-radius", mode.isPortalDriven() ? 80.0 : 120.0);
            int portalTtlSeconds = d.getInt("portal-ttl-seconds", 1200);
            boolean permanentPortal = d.getBoolean("portal.permanent", mode != DungeonMode.WORLD_RIFT);
            boolean randomRiftEnabled = d.getBoolean("random-rift-enabled", mode == DungeonMode.WORLD_RIFT);
            ConfigurationSection layoutSec = d.getConfigurationSection("layout");
            String mapPresetId = layoutSec == null ? "default" : layoutSec.getString("map-preset", "default");
            String blueprintId = layoutSec == null ? mapPresetId : layoutSec.getString("blueprint", mapPresetId);
            String mapBiome = layoutSec == null ? "generic" : layoutSec.getString("biome", "generic");
            int sectionCount = layoutSec == null ? waveCount : layoutSec.getInt("sections", waveCount);
            boolean indestructibleMap = layoutSec != null && layoutSec.getBoolean("indestructible", mode == DungeonMode.ADMIN_CAVE);
            double bossArenaRadius = layoutSec == null ? 12.0 : layoutSec.getDouble("boss-arena-radius", 12.0);

            if (mode == DungeonMode.ADMIN_CAVE) {
                waveCount = Math.max(waveCount, sectionCount);
            }

            DefaultEntry fallback = defaultEntry(type);
            ConfigurationSection entry = d.getConfigurationSection("entry");
            double entryX = entry != null ? entry.getDouble("x", fallback.x()) : fallback.x();
            double entryY = entry != null ? entry.getDouble("y", fallback.y()) : fallback.y();
            double entryZ = entry != null ? entry.getDouble("z", fallback.z()) : fallback.z();
            float entryYaw = entry != null ? (float) entry.getDouble("yaw", fallback.yaw()) : fallback.yaw();
            float entryPitch = entry != null ? (float) entry.getDouble("pitch", fallback.pitch()) : fallback.pitch();

            definitions.put(id, new DungeonDefinition(
                id, d.getString("display-name", id), type, mode, d.getString("world", "world"),
                minPlayers, maxPlayers, keyRequired, waveCount, waveScaling, bossType, bossCount,
                sessionRadius, portalTtlSeconds, permanentPortal, randomRiftEnabled,
                entryX, entryY, entryZ, entryYaw, entryPitch,
                parseEncounterMobs(d, type),
                mapPresetId, mapBiome, sectionCount, indestructibleMap, bossArenaRadius, bossPhases, blueprintId
            ));

            if (blueprintManager != null && !blueprintManager.hasBlueprint(blueprintId)) {
                plugin.getLogger().warning("Dungeon '" + id + "' references unknown blueprint '" + blueprintId + "'.");
            }
        }
        if (definitions.isEmpty()) registerDefault();
    }

    private DungeonType parseType(String raw) {
        try {
            return DungeonType.valueOf(raw.toUpperCase(Locale.ROOT));
        } catch (Exception ignored) {
            return DungeonType.CONTESTED;
        }
    }

    private EntityType parseEntityType(String raw, EntityType fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        try {
            EntityType entityType = EntityType.valueOf(raw.toUpperCase(Locale.ROOT));
            if (entityType.getEntityClass() != null && LivingEntity.class.isAssignableFrom(entityType.getEntityClass())) {
                return entityType;
            }
        } catch (Exception ignored) {
        }
        return fallback;
    }

    private void registerDefault() {
        putDefault("dungeon_contested_1", "The Hollow Crypt", DungeonType.CONTESTED, DungeonMode.KEY_INSTANCE);
        putDefault("dungeon_dangerous_1", "Ironwood Fortress", DungeonType.DANGEROUS, DungeonMode.KEY_INSTANCE);
        putDefault("dungeon_black_1", "Abyss of Shadows", DungeonType.BLACK, DungeonMode.KEY_INSTANCE);
        putDefault("dungeon_corrupted_1", "The Corrupted Spire", DungeonType.CORRUPTED, DungeonMode.KEY_INSTANCE);
        putDefault("rift_safe_rookie", "Rift: Broken Catacombs", DungeonType.CONTESTED, DungeonMode.WORLD_RIFT);
        putDefault("rift_contested_mid", "Rift: Ironmouth Den", DungeonType.DANGEROUS, DungeonMode.WORLD_RIFT);
        putDefault("rift_danger_high", "Rift: Ashen Bastion", DungeonType.BLACK, DungeonMode.WORLD_RIFT);
        putDefault("rift_black_epic", "Rift: Veil of Ruin", DungeonType.CORRUPTED, DungeonMode.WORLD_RIFT);
        putDefault("city_tower_1", "Torre de la Ciudad", DungeonType.DANGEROUS, DungeonMode.CITY_TOWER);
    }

    private void putDefault(String id, String displayName, DungeonType type, DungeonMode mode) {
        DefaultEntry entry = defaultEntry(type);
        int waves = mode == DungeonMode.CITY_TOWER ? 5 : (mode == DungeonMode.KEY_INSTANCE ? 2 : 3);
        definitions.put(id, new DungeonDefinition(
            id, displayName, type, mode, "world",
            type.minPlayers, type.maxPlayers, mode == DungeonMode.KEY_INSTANCE,
            waves, 0.20, defaultBoss(type), 1,
            80.0, 1200, mode != DungeonMode.WORLD_RIFT, mode == DungeonMode.WORLD_RIFT,
            entry.x(), entry.y(), entry.z(), entry.yaw(), entry.pitch(),
            defaultEncounter(type)
        ));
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
        ConfigurationSection encounterSection = dungeonSection.getConfigurationSection("encounter");
        if (encounterSection == null) return defaultEncounter(type);
        List<DungeonMobSpawn> spawns = new ArrayList<>();
        for (Map<?, ?> row : encounterSection.getMapList("mobs")) {
            Object typeObj = row.get("type");
            Object countObj = row.get("count");
            if (typeObj == null || countObj == null) continue;
            try {
                EntityType entityType = EntityType.valueOf(String.valueOf(typeObj).toUpperCase(Locale.ROOT));
                int count = Integer.parseInt(String.valueOf(countObj));
                if (entityType.getEntityClass() == null || !LivingEntity.class.isAssignableFrom(entityType.getEntityClass())) continue;
                if (count <= 0) continue;
                spawns.add(new DungeonMobSpawn(entityType, count));
            } catch (Exception ignored) {
            }
        }
        return spawns.isEmpty() ? defaultEncounter(type) : List.copyOf(spawns);
    }

    private List<DungeonMobSpawn> defaultEncounter(DungeonType type) {
        return switch (type) {
            case CONTESTED -> List.of(new DungeonMobSpawn(EntityType.HUSK, 6), new DungeonMobSpawn(EntityType.SPIDER, 3));
            case DANGEROUS -> List.of(new DungeonMobSpawn(EntityType.HUSK, 8), new DungeonMobSpawn(EntityType.CAVE_SPIDER, 6), new DungeonMobSpawn(EntityType.PILLAGER, 4));
            case BLACK -> List.of(new DungeonMobSpawn(EntityType.WITHER_SKELETON, 8), new DungeonMobSpawn(EntityType.BLAZE, 6), new DungeonMobSpawn(EntityType.VINDICATOR, 4));
            case CORRUPTED -> List.of(new DungeonMobSpawn(EntityType.WITHER_SKELETON, 10), new DungeonMobSpawn(EntityType.BLAZE, 8), new DungeonMobSpawn(EntityType.EVOKER, 3));
        };
    }

    private EntityType defaultBoss(DungeonType type) {
        return switch (type) {
            case CONTESTED -> EntityType.ZOMBIE;
            case DANGEROUS -> EntityType.PIGLIN_BRUTE;
            case BLACK -> EntityType.WITHER_SKELETON;
            case CORRUPTED -> EntityType.WARDEN;
        };
    }

    private boolean isAlbionOpenTier(DungeonType type) {
        return type == DungeonType.CONTESTED || type == DungeonType.DANGEROUS;
    }

    private PartyRange computeEffectivePartyRange(DungeonDefinition def) {
        int min = Math.max(1, def.getMinPlayers());
        int max = Math.max(min, def.getMaxPlayers());
        if (def.getMode() == DungeonMode.KEY_INSTANCE || def.getMode() == DungeonMode.WORLD_RIFT) {
            int cap = isAlbionOpenTier(def.getType()) ? 2 : 4;
            min = Math.min(min, cap);
            max = Math.min(max, cap);
            if (max < 1) max = 1;
            if (min > max) min = max;
            return new PartyRange(min, max, "ALBION_TIER_CAP");
        }
        return new PartyRange(min, max, "CONFIG");
    }

    public PartyRange getEffectivePartyRange(DungeonDefinition def) {
        return def == null ? new PartyRange(1, 1, "MISSING") : computeEffectivePartyRange(def);
    }

    public PartyRange getEffectivePartyRange(String dungeonId) {
        return getEffectivePartyRange(definitions.get(dungeonId));
    }

    public DungeonDefinition getDefinition(String id) { return definitions.get(id); }
    public Collection<DungeonDefinition> getAllDefinitions() { return Collections.unmodifiableCollection(definitions.values()); }
    public List<DungeonDefinition> getDefinitionsByType(DungeonType type) {
        return definitions.values().stream().filter(d -> d.getType() == type).collect(Collectors.toList());
    }
    public List<DungeonDefinition> getDefinitionsByMode(DungeonMode mode) {
        return definitions.values().stream().filter(d -> d.getMode() == mode).collect(Collectors.toList());
    }

    public DungeonSession getSessionOf(UUID playerUuid) {
        UUID sid = playerSession.get(playerUuid);
        return sid == null ? null : activeSessions.get(sid);
    }

    public DungeonSession getSessionOfSessionId(UUID sessionId) {
        return activeSessions.get(sessionId);
    }

    public boolean isInDungeon(UUID playerUuid) { return playerSession.containsKey(playerUuid); }
    public boolean isPartyIntegrationEnabled() { return partyManager != null; }

    public List<Player> resolvePartyMembers(Player initiator) {
        if (partyManager == null) return List.of(initiator);
        List<Player> onlineMembers = new ArrayList<>();
        for (UUID memberId : partyManager.getPartyMembers(initiator.getUniqueId())) {
            Player online = Bukkit.getPlayer(memberId);
            if (online != null && online.isOnline()) onlineMembers.add(online);
        }
        if (onlineMembers.stream().noneMatch(player -> player.getUniqueId().equals(initiator.getUniqueId()))) {
            onlineMembers.add(initiator);
        }
        return onlineMembers;
    }

    public enum StartResult {
        OK,
        DUNGEON_NOT_FOUND,
        WORLD_NOT_FOUND,
        ALREADY_IN_DUNGEON,
        NOT_ENOUGH_PLAYERS,
        TOO_MANY_PLAYERS,
        NO_KEY,
        INSTANCE_UNAVAILABLE
    }

    public StartResult startSession(Player initiator, String dungeonId, List<Player> party) {
        return startSession(initiator, dungeonId, party, false);
    }

    public StartResult startSession(Player initiator, String dungeonId, List<Player> party, boolean bypassKeyRequirement) {
        DungeonDefinition def = definitions.get(dungeonId);
        if (def == null) return StartResult.DUNGEON_NOT_FOUND;
        World world = Bukkit.getWorld(def.getWorldName());
        if (world == null) return StartResult.WORLD_NOT_FOUND;
        PartyRange range = computeEffectivePartyRange(def);
        if (party.size() < range.minPlayers()) return StartResult.NOT_ENOUGH_PLAYERS;
        if (party.size() > range.maxPlayers()) return StartResult.TOO_MANY_PLAYERS;
        for (Player member : party) if (isInDungeon(member.getUniqueId())) return StartResult.ALREADY_IN_DUNGEON;
        if (def.getMode() == DungeonMode.KEY_INSTANCE
            && def.isKeyRequired()
            && !bypassKeyRequirement
            && !consumeKey(initiator, dungeonId)) {
            return StartResult.NO_KEY;
        }

        Location entry = resolveEntryLocation(def, world);
        List<UUID> uuids = party.stream().map(Player::getUniqueId).toList();
        DungeonSession session = new DungeonSession(def, initiator.getUniqueId(), entry, uuids);
        for (Player member : party) session.setReturnLocation(member.getUniqueId(), member.getLocation());

        if (def.getMode().isPortalDriven()) {
            if (instanceManager == null) {
                plugin.getLogger().warning("Instance engine unavailable for dungeon '" + dungeonId + "'.");
                return StartResult.INSTANCE_UNAVAILABLE;
            }
            Location instanceEntry = instanceManager.prepareSessionArena(session);
            if (instanceEntry == null || instanceEntry.getWorld() == null) {
                plugin.getLogger().warning("Failed to reserve instance arena for dungeon '" + dungeonId + "'.");
                return StartResult.INSTANCE_UNAVAILABLE;
            }
            session.setSessionAnchor(instanceEntry);
        } else if (instanceManager != null) {
            Location instanceEntry = instanceManager.prepareSessionArena(session);
            if (instanceEntry != null && instanceEntry.getWorld() != null) {
                session.setSessionAnchor(instanceEntry);
            }
        }

        activeSessions.put(session.getSessionId(), session);
        uuids.forEach(uuid -> playerSession.put(uuid, session.getSessionId()));
        for (Player member : party) {
            disableMinimapForDungeon(member);
        }
        teleportPartyToDungeon(session, party);
        spawnEncounterWave(session, party);
        return StartResult.OK;
    }

    public void completeSession(UUID sessionId) {
        DungeonSession session = activeSessions.get(sessionId);
        if (session == null || session.isCompleted()) return;
        session.markCompleted();
        if (session.getDef().getMode() == DungeonMode.CITY_TOWER) {
            payoutTower(session, true);
            return;
        }
        rewardBossArmor(session);
        tokenManager.rewardClear(session);
        fireClearProgress(session);
        teleportPlayersToReturn(session);
        closeSession(sessionId);
    }

    public void forceTowerExit(UUID sessionId) {
        DungeonSession session = activeSessions.get(sessionId);
        if (session == null || session.isCompleted()) return;
        payoutTower(session, false);
    }

    public void failTowerSession(UUID sessionId, String reason) {
        DungeonSession session = activeSessions.get(sessionId);
        if (session == null || session.isCompleted()) return;
        session.clearPending();
        for (UUID playerUuid : new LinkedHashSet<>(session.getPlayers())) {
            Player online = Bukkit.getPlayer(playerUuid);
            if (online != null) {
                applyDurabilityPenalty(online, 0.25);
                online.sendMessage("§cTower failed: " + reason + " §7(rewards lost).");
            }
        }
        teleportPlayersToReturn(session);
        closeSession(sessionId);
    }

    private void payoutTower(DungeonSession session, boolean completed) {
        tokenManager.payoutPending(session.getPlayers(), session.snapshotPendingWcoin(), session.snapshotPendingTokens(), completed ? "tower_complete" : "tower_exit");
        session.clearPending();
        if (completed) fireClearProgress(session);
        teleportPlayersToReturn(session);
        closeSession(session.getSessionId());
    }

    private void fireClearProgress(DungeonSession session) {
        for (UUID playerUuid : session.getPlayers()) {
            IntegrationBus.fireQuestProgress(playerUuid, "COMPLETE_DUNGEON", session.getDef().getId(), 1);
            IntegrationBus.fireDailyObjectiveIncrement(playerUuid, "DUNGEON", 1);
        }
    }

    public void removePlayerFromSession(UUID playerUuid) {
        UUID sid = playerSession.remove(playerUuid);
        if (sid == null) return;
        DungeonSession session = activeSessions.get(sid);
        if (session == null) return;
        session.removePlayer(playerUuid);
        Player online = Bukkit.getPlayer(playerUuid);
        if (online != null) {
            restoreMinimapAfterDungeon(online);
        }
        if (!session.isEmpty()) return;
        if (session.getDef().getMode() == DungeonMode.CITY_TOWER) failTowerSession(sid, "all players left");
        else closeSession(sid);
    }

    public void handleEncounterMobDeath(LivingEntity entity) {
        UUID sessionId = encounterMobSession.remove(entity.getUniqueId());
        if (sessionId == null) return;
        DungeonSession session = activeSessions.get(sessionId);
        if (session == null || session.isCompleted()) return;
        session.removeEncounterMob(entity.getUniqueId());
        int remaining = session.getRemainingEncounterMobs();
        if (remaining > 0) {
            if (remaining <= 3 || remaining % 5 == 0) notifySession(session, "§7Dungeon mobs remaining: §c" + remaining);
            return;
        }
        if (session.getRemainingEncounterMobs() == 0) {
            advanceSessionAfterEncounterClear(session);
            return;
        }

        // Defensive fallback, should already be handled above.
        advanceSessionAfterEncounterClear(session);
    }

    private void advanceSessionAfterEncounterClear(DungeonSession session) {
        if (!session.isBossSpawned()) {
            if (session.getCurrentWave() >= session.getDef().getWaveCount()) {
                spawnFinalBoss(session);
                return;
            }
            if (session.getDef().getMode() == DungeonMode.CITY_TOWER) {
                awardTowerCheckpoint(session, false);
                session.setWaitingTowerDecision(true);
                notifyTowerDecision(session);
                openTowerDecisionGui(session);
                return;
            }
            if (session.getDef().getMode() == DungeonMode.ADMIN_CAVE) {
                session.nextSection();
                session.nextWave();
                notifySession(session, "§6Section " + session.getCurrentSection() + "/" + session.getDef().getSectionCount() + " unlocked.");
            } else {
                session.nextWave();
            }
            spawnEncounterWave(session, onlinePlayers(session.getPlayers()));
            return;
        }

        if (session.getDef().getMode() == DungeonMode.ADMIN_CAVE && session.getBossPhase() < session.getDef().getBossPhases()) {
            session.nextBossPhase();
            notifySession(session, "§5Boss phase " + session.getBossPhase() + "/" + session.getDef().getBossPhases() + "!");
            spawnFinalBoss(session);
            return;
        }

        if (session.getDef().getMode() == DungeonMode.CITY_TOWER) awardTowerCheckpoint(session, true);
        notifySession(session, "§aDungeon boss defeated!");
        completeSession(session.getSessionId());
    }

    public boolean decideTower(UUID leaderUuid, boolean continueRun) {
        DungeonSession session = getSessionOf(leaderUuid);
        if (session == null || session.isCompleted() || session.getDef().getMode() != DungeonMode.CITY_TOWER) return false;
        if (!leaderUuid.equals(session.getLeader()) || !session.isWaitingTowerDecision()) return false;
        session.setWaitingTowerDecision(false);
        if (!continueRun) {
            payoutTower(session, false);
            return true;
        }
        session.nextWave();
        notifySession(session, "§bTower continues -> Floor " + session.getCurrentWave() + "/" + session.getDef().getWaveCount());
        if (instanceManager != null) {
            instanceManager.advanceTowerFloor(session);
        }
        spawnEncounterWave(session, onlinePlayers(session.getPlayers()));
        return true;
    }

    public boolean isTowerDecisionPendingForLeader(UUID playerUuid) {
        DungeonSession session = getSessionOf(playerUuid);
        if (session == null || session.isCompleted()) return false;
        if (session.getDef().getMode() != DungeonMode.CITY_TOWER) return false;
        return session.isWaitingTowerDecision() && playerUuid.equals(session.getLeader());
    }

    public void tickActiveSessions() {
        List<UUID> toClose = new ArrayList<>();
        for (DungeonSession session : activeSessions.values()) {
            if (session.isCompleted() || !session.getDef().getMode().isPortalDriven()) continue;
            Location anchor = session.getSessionAnchor();
            if (anchor == null || anchor.getWorld() == null) continue;
            double maxDistanceSq = session.getDef().getSessionRadius() * session.getDef().getSessionRadius();
            for (UUID playerUuid : new ArrayList<>(session.getPlayers())) {
                Player online = Bukkit.getPlayer(playerUuid);
                if (online == null || !online.isOnline()) {
                    removePlayerFromSession(playerUuid);
                    continue;
                }
                if (!online.getWorld().getUID().equals(anchor.getWorld().getUID()) || online.getLocation().distanceSquared(anchor) > maxDistanceSq) {
                    Location back = session.getReturnLocation(playerUuid);
                    if (back != null && back.getWorld() != null) online.teleport(back);
                    removePlayerFromSession(playerUuid);
                    online.sendMessage("§7You left the dungeon area.");
                }
            }
            sanitizeSessionMobs(session);
            if (session.isEmpty()) toClose.add(session.getSessionId());
        }
        for (UUID sid : toClose) {
            DungeonSession session = activeSessions.get(sid);
            if (session == null) continue;
            if (session.getDef().getMode() == DungeonMode.CITY_TOWER) failTowerSession(sid, "party left tower");
            else closeSession(sid);
        }
    }

    private void sanitizeSessionMobs(DungeonSession session) {
        Location anchor = session.getSessionAnchor();
        if (anchor == null || anchor.getWorld() == null) {
            return;
        }
        boolean removedTracked = false;
        double allowedDistanceSq = Math.pow(Math.max(20.0, session.getDef().getSessionRadius() * 1.35), 2.0);
        double allowedYDelta = 42.0;

        for (UUID mobId : new ArrayList<>(session.getEncounterMobs())) {
            Entity entity = Bukkit.getEntity(mobId);
            if (!(entity instanceof LivingEntity living) || !living.isValid() || living.isDead()) {
                encounterMobSession.remove(mobId);
                session.removeEncounterMob(mobId);
                removedTracked = true;
                continue;
            }
            if (!living.getWorld().getUID().equals(anchor.getWorld().getUID())) {
                living.remove();
                encounterMobSession.remove(mobId);
                session.removeEncounterMob(mobId);
                removedTracked = true;
                continue;
            }
            if (living.getLocation().distanceSquared(anchor) > allowedDistanceSq
                || Math.abs(living.getLocation().getY() - anchor.getY()) > allowedYDelta) {
                living.remove();
                encounterMobSession.remove(mobId);
                session.removeEncounterMob(mobId);
                removedTracked = true;
            }
        }

        double nearbyRadius = Math.max(16.0, session.getDef().getSessionRadius() + 8.0);
        for (Entity entity : new ArrayList<>(anchor.getWorld().getNearbyEntities(anchor, nearbyRadius, allowedYDelta, nearbyRadius))) {
            if (!(entity instanceof LivingEntity living) || !living.isValid() || living.isDead()) {
                continue;
            }
            if (!hasDungeonTag(entity)) {
                continue;
            }
            UUID entityId = entity.getUniqueId();
            UUID mappedSession = encounterMobSession.get(entityId);
            if (mappedSession != null && !mappedSession.equals(session.getSessionId())) {
                continue;
            }
            if (session.getEncounterMobs().contains(entityId)) {
                continue;
            }
            living.remove();
            encounterMobSession.remove(entityId);
        }

        if (removedTracked && session.getRemainingEncounterMobs() <= 0 && !session.isCompleted()) {
            advanceSessionAfterEncounterClear(session);
        }
    }

    private boolean hasDungeonTag(Entity entity) {
        return entity.getScoreboardTags().contains(TAG_DUNGEON_MOB)
            || entity.getScoreboardTags().contains(TAG_DUNGEON_BOSS);
    }

    public boolean isTrackedDungeonMob(UUID entityId) { return encounterMobSession.containsKey(entityId); }

    public boolean isBuildLocked(UUID playerUuid) {
        DungeonSession session = getSessionOf(playerUuid);
        if (session == null || session.isCompleted()) return false;
        return session.getDef().getMode() == DungeonMode.ADMIN_CAVE && session.getDef().isIndestructibleMap();
    }

    public boolean isIndestructibleDungeonLocation(Location location) {
        if (location == null || location.getWorld() == null) return false;
        for (DungeonSession session : activeSessions.values()) {
            if (session == null || session.isCompleted()) continue;
            DungeonDefinition def = session.getDef();
            if (def.getMode() != DungeonMode.ADMIN_CAVE || !def.isIndestructibleMap()) continue;
            Location anchor = session.getSessionAnchor();
            if (anchor == null || anchor.getWorld() == null) continue;
            if (!anchor.getWorld().getUID().equals(location.getWorld().getUID())) continue;
            double radius = def.getSessionRadius();
            if (anchor.distanceSquared(location) <= radius * radius) return true;
        }
        return false;
    }

    public String randomDungeonIdForTier(DungeonType type) {
        List<DungeonDefinition> defs = getDefinitionsByType(type).stream()
            .filter(def -> def.getMode() == DungeonMode.KEY_INSTANCE)
            .toList();
        if (defs.isEmpty()) defs = getDefinitionsByType(type);
        if (defs.isEmpty()) return null;
        return defs.get(ThreadLocalRandom.current().nextInt(defs.size())).getId();
    }

    public boolean hasKey(Player player, String dungeonId) { return findKeySlot(player, dungeonId) >= 0; }

    public int adminCleanupSessions() {
        int closed = 0;
        for (UUID sessionId : new ArrayList<>(activeSessions.keySet())) {
            DungeonSession session = activeSessions.get(sessionId);
            if (session == null) {
                continue;
            }
            session.clearPending();
            teleportPlayersToReturn(session);
            closeSession(sessionId);
            closed++;
        }
        return closed;
    }

    public int adminPurgeTaggedDungeonMobs() {
        Set<UUID> removedIds = new LinkedHashSet<>();
        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : new ArrayList<>(world.getEntities())) {
                if (!(entity instanceof LivingEntity living)) {
                    continue;
                }
                if (!hasDungeonTag(living)) {
                    continue;
                }
                removedIds.add(living.getUniqueId());
                living.remove();
            }
        }
        for (UUID removedId : removedIds) {
            encounterMobSession.remove(removedId);
        }
        for (DungeonSession session : activeSessions.values()) {
            for (UUID removedId : removedIds) {
                session.removeEncounterMob(removedId);
            }
        }
        return removedIds.size();
    }

    private void closeSession(UUID sessionId) {
        DungeonSession session = activeSessions.remove(sessionId);
        if (session == null) return;
        for (UUID mobId : new ArrayList<>(session.getEncounterMobs())) {
            encounterMobSession.remove(mobId);
            var entity = Bukkit.getEntity(mobId);
            if (entity instanceof LivingEntity living && !living.isDead()) living.remove();
            session.removeEncounterMob(mobId);
        }
        session.getPlayers().forEach(playerSession::remove);
        if (instanceManager != null) {
            instanceManager.releaseSession(sessionId);
        }
    }

    private void teleportPartyToDungeon(DungeonSession session, List<Player> party) {
        Location entry = session.getSessionAnchor();
        if (entry == null || entry.getWorld() == null) return;
        if (!entry.getChunk().isLoaded()) entry.getChunk().load();
        preloadChunksAround(entry, 1);
        for (int i = 0; i < party.size(); i++) {
            Player member = party.get(i);
            double angle = (Math.PI * 2.0 * i) / Math.max(1, party.size());
            double radius = party.size() <= 1 ? 0.0 : 1.5;
            member.teleport(entry.clone().add(Math.cos(angle) * radius, 0.0, Math.sin(angle) * radius));
        }
    }

    private void preloadChunksAround(Location center, int radius) {
        if (center == null || center.getWorld() == null) return;
        World world = center.getWorld();
        int baseChunkX = center.getBlockX() >> 4;
        int baseChunkZ = center.getBlockZ() >> 4;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                world.getChunkAt(baseChunkX + dx, baseChunkZ + dz);
            }
        }
    }

    private void spawnEncounterWave(DungeonSession session, List<Player> party) {
        List<DungeonMobSpawn> encounter = session.getDef().getEncounterMobs();
        if (encounter.isEmpty()) {
            notifySession(session, "§cNo encounter configured.");
            return;
        }
        int wave = Math.max(1, session.getCurrentWave());
        double multiplier = 1.0 + (wave - 1) * session.getDef().getWaveScalingPercent();
        Location center = session.getSessionAnchor();
        if (center == null || center.getWorld() == null) {
            World fallbackWorld = Bukkit.getWorld(session.getDef().getWorldName());
            if (fallbackWorld == null) return;
            center = resolveEntryLocation(session.getDef(), fallbackWorld);
            session.setSessionAnchor(center);
        }
        World world = center.getWorld();
        if (world == null) return;
        int stage = session.getDef().getMode() == DungeonMode.ADMIN_CAVE
            ? Math.min(session.getCurrentSection(), session.getDef().getSectionCount())
            : wave;
        for (DungeonMobSpawn spawn : encounter) {
            int scaledCount = Math.max(1, (int) Math.ceil(spawn.count() * multiplier));
            for (int i = 0; i < scaledCount; i++) {
                try {
                    LivingEntity mob = (LivingEntity) world.spawnEntity(randomSpawnLocation(world, center), spawn.type());
                    tuneMobForWave(mob, wave, false);
                    mob.setCustomName("§c[Dungeon W" + wave + " L" + wave + "] §f" + toDisplayName(spawn.type()));
                    if (session.getDef().getMode() == DungeonMode.ADMIN_CAVE) {
                        mob.setCustomName("\u00A7c[Dungeon S" + stage + " L" + wave + "] \u00A7f" + toDisplayName(spawn.type()));
                    }
                    mob.setCustomNameVisible(true);
                    mob.setRemoveWhenFarAway(false);
                    mob.getScoreboardTags().add(TAG_DUNGEON_MOB);
                    session.addEncounterMob(mob.getUniqueId());
                    encounterMobSession.put(mob.getUniqueId(), session.getSessionId());
                } catch (Exception ignored) {
                }
            }
        }
        if (session.getDef().getMode() == DungeonMode.ADMIN_CAVE) {
            notifySession(session, "\u00A76Section " + stage + "/" + session.getDef().getSectionCount()
                + " \u00A77(" + session.getRemainingEncounterMobs() + " mobs)");
            return;
        }
        notifySession(session, "§6Wave " + wave + "/" + session.getDef().getWaveCount() + " §7(" + session.getRemainingEncounterMobs() + " mobs)");
    }

    private void spawnFinalBoss(DungeonSession session) {
        Location center = session.getSessionAnchor();
        if (center == null || center.getWorld() == null) {
            World fallbackWorld = Bukkit.getWorld(session.getDef().getWorldName());
            if (fallbackWorld == null) return;
            center = resolveEntryLocation(session.getDef(), fallbackWorld);
            session.setSessionAnchor(center);
        }
        World world = center.getWorld();
        if (world == null) return;
        int spawned = 0;
        int floor = Math.max(1, session.getCurrentWave());
        int bossPhase = session.getDef().getMode() == DungeonMode.ADMIN_CAVE ? Math.max(1, session.getBossPhase()) : 1;
        int effectiveLevel = floor + Math.max(0, bossPhase - 1) * 2;
        for (int i = 0; i < session.getDef().getBossCount(); i++) {
            try {
                LivingEntity boss = (LivingEntity) world.spawnEntity(
                    randomSpawnLocation(world, center, session.getDef().getBossArenaRadius()),
                    session.getDef().getBossType()
                );
                tuneMobForWave(boss, effectiveLevel, true);
                boss.setCustomName("§5[Dungeon Boss L" + floor + "] §f" + toDisplayName(session.getDef().getBossType()));
                boss.setCustomName("\u00A75[Dungeon Boss L" + effectiveLevel + "] \u00A7f" + toDisplayName(session.getDef().getBossType()));
                if (session.getDef().getMode() == DungeonMode.ADMIN_CAVE) {
                    scaleAttribute(boss, Attribute.SCALE, 1.20 + ((bossPhase - 1) * 0.35), false);
                    boss.setCustomName("\u00A75[Boss Phase " + bossPhase + "/" + session.getDef().getBossPhases()
                        + " L" + effectiveLevel + "] \u00A7f" + toDisplayName(session.getDef().getBossType()));
                }
                boss.setCustomNameVisible(true);
                boss.setRemoveWhenFarAway(false);
                boss.getScoreboardTags().add(TAG_DUNGEON_BOSS);
                session.addEncounterMob(boss.getUniqueId());
                encounterMobSession.put(boss.getUniqueId(), session.getSessionId());
                spawned++;
            } catch (Exception ignored) {
            }
        }
        if (spawned <= 0) completeSession(session.getSessionId());
        else {
            session.markBossSpawned();
            notifySession(session, "§5Final boss spawned!");
        }
    }

    private void awardTowerCheckpoint(DungeonSession session, boolean bossCheckpoint) {
        int floor = Math.max(1, session.getCurrentWave());
        int basePerFloor = Math.max(20, session.getDef().getType().baseWcoin / Math.max(1, session.getDef().getWaveCount()));
        double floorMultiplier = 1.0 + ((floor - 1) * 0.40);
        int waveWcoin = (int) Math.ceil(basePerFloor * floorMultiplier);
        if (bossCheckpoint) waveWcoin = (int) Math.ceil(waveWcoin * 2.0);
        for (UUID uuid : session.getPlayers()) session.addPendingReward(uuid, waveWcoin, 0);
        notifySession(session, "§aTower stash +" + waveWcoin + " WCOIN §7(floor " + floor + ")");
    }

    private void notifyTowerDecision(DungeonSession session) {
        for (UUID playerUuid : session.getPlayers()) {
            Player online = Bukkit.getPlayer(playerUuid);
            if (online == null) continue;
            if (online.getUniqueId().equals(session.getLeader())) online.sendMessage("§6Floor cleared. §e/dungeon continue §7or §c/dungeon exit");
            else online.sendMessage("§6Floor cleared. Waiting for leader decision...");
        }
    }

    private void openTowerDecisionGui(DungeonSession session) {
        Player leader = Bukkit.getPlayer(session.getLeader());
        if (leader == null || !leader.isOnline()) return;
        org.bukkit.inventory.Inventory inv = Bukkit.createInventory(null, 9, "Tower Decision");
        org.bukkit.inventory.ItemStack continueItem = new org.bukkit.inventory.ItemStack(Material.LIME_WOOL, 1);
        org.bukkit.inventory.meta.ItemMeta continueMeta = continueItem.getItemMeta();
        if (continueMeta != null) {
            continueMeta.setDisplayName("§aContinue Floor");
            continueMeta.setLore(List.of("§7Push to next round", "§7with higher difficulty."));
            continueItem.setItemMeta(continueMeta);
        }

        org.bukkit.inventory.ItemStack exitItem = new org.bukkit.inventory.ItemStack(Material.RED_WOOL, 1);
        org.bukkit.inventory.meta.ItemMeta exitMeta = exitItem.getItemMeta();
        if (exitMeta != null) {
            exitMeta.setDisplayName("§cExit and Cash Out");
            exitMeta.setLore(List.of("§7Leave tower now and", "§7claim current stash."));
            exitItem.setItemMeta(exitMeta);
        }

        inv.setItem(3, continueItem);
        inv.setItem(5, exitItem);
        leader.openInventory(inv);
    }

    private void notifySession(DungeonSession session, String message) {
        for (UUID playerUuid : session.getPlayers()) {
            Player p = Bukkit.getPlayer(playerUuid);
            if (p != null) p.sendMessage(message);
        }
    }

    private List<Player> onlinePlayers(Set<UUID> uuids) {
        List<Player> out = new ArrayList<>();
        for (UUID id : uuids) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline()) out.add(p);
        }
        return out;
    }

    private Location randomSpawnLocation(World world, Location center) {
        return randomSpawnLocation(world, center, 10.0);
    }

    private Location randomSpawnLocation(World world, Location center, double radiusCap) {
        int anchorY = center.getBlockY();
        int minY = Math.max(world.getMinHeight() + 1, anchorY - 28);
        int maxY = Math.min(world.getMaxHeight() - 2, anchorY + 28);
        double maxRadius = Math.max(3.0, radiusCap);
        double minRadius = Math.min(4.0, maxRadius);

        for (int attempt = 0; attempt < 30; attempt++) {
            double angle = ThreadLocalRandom.current().nextDouble(0.0, Math.PI * 2.0);
            double radius = ThreadLocalRandom.current().nextDouble(minRadius, maxRadius);
            int x = (int) Math.floor(center.getX() + Math.cos(angle) * radius);
            int z = (int) Math.floor(center.getZ() + Math.sin(angle) * radius);
            Location safe = findSafeSpawnNearAnchorY(world, x, z, anchorY, minY, maxY, center.getYaw(), center.getPitch());
            if (safe != null) {
                return safe;
            }
        }

        int centerX = center.getBlockX();
        int centerZ = center.getBlockZ();
        for (int ring = 0; ring <= 6; ring++) {
            for (int x = centerX - ring; x <= centerX + ring; x++) {
                for (int z = centerZ - ring; z <= centerZ + ring; z++) {
                    if (Math.max(Math.abs(x - centerX), Math.abs(z - centerZ)) != ring) {
                        continue;
                    }
                    Location safe = findSafeSpawnNearAnchorY(world, x, z, anchorY, minY, maxY, center.getYaw(), center.getPitch());
                    if (safe != null) {
                        return safe;
                    }
                }
            }
        }

        return center.clone();
    }

    private Location findSafeSpawnNearAnchorY(
        World world,
        int x,
        int z,
        int anchorY,
        int minY,
        int maxY,
        float yaw,
        float pitch
    ) {
        int downRange = Math.max(0, anchorY - minY);
        int upRange = Math.max(0, maxY - anchorY);
        int sweep = Math.max(downRange, upRange);

        for (int offset = 0; offset <= sweep; offset++) {
            int yDown = anchorY - offset;
            if (yDown >= minY) {
                Block floor = world.getBlockAt(x, yDown, z);
                Block feet = world.getBlockAt(x, yDown + 1, z);
                Block head = world.getBlockAt(x, yDown + 2, z);
                if (isSafeSpawnFloor(floor) && isSafeSpawnAir(feet) && isSafeSpawnAir(head)) {
                    return new Location(world, x + 0.5, yDown + 1.0, z + 0.5, yaw, pitch);
                }
            }

            if (offset == 0) {
                continue;
            }

            int yUp = anchorY + offset;
            if (yUp <= maxY) {
                Block floor = world.getBlockAt(x, yUp, z);
                Block feet = world.getBlockAt(x, yUp + 1, z);
                Block head = world.getBlockAt(x, yUp + 2, z);
                if (isSafeSpawnFloor(floor) && isSafeSpawnAir(feet) && isSafeSpawnAir(head)) {
                    return new Location(world, x + 0.5, yUp + 1.0, z + 0.5, yaw, pitch);
                }
            }
        }
        return null;
    }

    private boolean isSafeSpawnFloor(Block block) {
        Material type = block.getType();
        if (!type.isSolid()) {
            return false;
        }
        return !block.isLiquid();
    }

    private boolean isSafeSpawnAir(Block block) {
        if (block.isLiquid()) {
            return false;
        }
        Material type = block.getType();
        return type.isAir() || block.isPassable();
    }

    private Location resolveEntryLocation(DungeonDefinition def, World world) {
        Location configured = def.createEntryLocation(world);
        int minSafeY = world.getMinHeight() + 1;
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
            online.teleport(returnLocation);
            restoreMinimapAfterDungeon(online);
        }
    }

    private void disableMinimapForDungeon(Player player) {
        if (!vanillaMinimapsPresent || player == null) return;
        if (minimapTemporarilyDisabled.contains(player.getUniqueId())) return;
        boolean ok = Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "minimap disable " + player.getName());
        if (ok) {
            minimapTemporarilyDisabled.add(player.getUniqueId());
        }
    }

    private void restoreMinimapAfterDungeon(Player player) {
        if (!vanillaMinimapsPresent || player == null) return;
        if (!minimapTemporarilyDisabled.remove(player.getUniqueId())) return;
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "minimap enable " + player.getName());
    }

    private void rewardBossArmor(DungeonSession session) {
        if (session.getDef().getMode() == DungeonMode.CITY_TOWER) return;
        for (UUID uuid : session.getPlayers()) {
            ItemStack reward = rollBossArmorPiece(session.getDef().getType());
            Player player = Bukkit.getPlayer(uuid);
            if (player == null) continue;
            Map<Integer, ItemStack> leftovers = player.getInventory().addItem(reward);
            leftovers.values().forEach(item -> player.getWorld().dropItemNaturally(player.getLocation(), item));
            player.sendMessage("§dBoss reward: §f" + reward.getType().name());
        }
    }

    private void tuneMobForWave(LivingEntity mob, int wave, boolean boss) {
        int normalizedWave = Math.max(1, wave);
        double healthMultiplier = (boss ? 2.25 : 1.00) + ((normalizedWave - 1) * (boss ? 0.32 : 0.18));
        double damageMultiplier = (boss ? 1.60 : 1.00) + ((normalizedWave - 1) * (boss ? 0.22 : 0.12));
        double speedMultiplier = (boss ? 1.10 : 1.00) + ((normalizedWave - 1) * 0.03);
        scaleAttribute(mob, Attribute.MAX_HEALTH, healthMultiplier, true);
        scaleAttribute(mob, Attribute.ATTACK_DAMAGE, damageMultiplier, false);
        scaleAttribute(mob, Attribute.MOVEMENT_SPEED, speedMultiplier, false);
    }

    private void scaleAttribute(LivingEntity mob, Attribute attribute, double multiplier, boolean refillHealth) {
        AttributeInstance instance = mob.getAttribute(attribute);
        if (instance == null) return;
        double base = instance.getBaseValue();
        if (base <= 0.0) return;
        double scaled = Math.max(0.1, base * multiplier);
        instance.setBaseValue(scaled);
        if (refillHealth) mob.setHealth(Math.min(scaled, mob.getMaxHealth()));
    }

    private ItemStack rollBossArmorPiece(DungeonType type) {
        Material[] pool = switch (type) {
            case CONTESTED -> new Material[]{Material.LEATHER_HELMET, Material.LEATHER_CHESTPLATE, Material.LEATHER_LEGGINGS, Material.LEATHER_BOOTS};
            case DANGEROUS -> new Material[]{Material.IRON_HELMET, Material.IRON_CHESTPLATE, Material.IRON_LEGGINGS, Material.IRON_BOOTS};
            case BLACK -> new Material[]{Material.DIAMOND_HELMET, Material.DIAMOND_CHESTPLATE, Material.DIAMOND_LEGGINGS, Material.DIAMOND_BOOTS};
            case CORRUPTED -> new Material[]{Material.NETHERITE_HELMET, Material.NETHERITE_CHESTPLATE, Material.NETHERITE_LEGGINGS, Material.NETHERITE_BOOTS};
        };
        return new ItemStack(pool[ThreadLocalRandom.current().nextInt(pool.length)], 1);
    }

    private void applyDurabilityPenalty(Player player, double ratio) {
        PlayerInventory inventory = player.getInventory();
        ItemStack[] armor = inventory.getArmorContents();
        boolean changed = false;
        for (int i = 0; i < armor.length; i++) {
            ItemStack piece = armor[i];
            if (piece == null || piece.getType().isAir()) continue;
            if (!(piece.getItemMeta() instanceof Damageable damageable)) continue;
            short max = piece.getType().getMaxDurability();
            if (max <= 0) continue;
            int newDamage = damageable.getDamage() + Math.max(1, (int) Math.ceil(max * ratio));
            if (newDamage >= max) armor[i] = null;
            else {
                damageable.setDamage(newDamage);
                piece.setItemMeta(damageable);
            }
            changed = true;
        }
        if (changed) {
            inventory.setArmorContents(armor);
            player.updateInventory();
        }
    }

    private boolean consumeKey(Player player, String dungeonId) {
        int slot = findKeySlot(player, dungeonId);
        if (slot < 0) return false;
        var inv = player.getInventory();
        var item = inv.getItem(slot);
        if (item == null) return false;
        item.setAmount(item.getAmount() - 1);
        if (item.getAmount() <= 0) inv.setItem(slot, null);
        return true;
    }

    private int findKeySlot(Player player, String dungeonId) {
        var inv = player.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            var item = inv.getItem(i);
            if (DungeonKey.isKey(item) && dungeonId.equals(DungeonKey.getDungeonId(item))) return i;
        }
        return -1;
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
}
