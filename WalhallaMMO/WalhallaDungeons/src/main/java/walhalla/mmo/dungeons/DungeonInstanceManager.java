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
import com.sk89q.worldedit.regions.CuboidRegion;
import com.sk89q.worldedit.session.ClipboardHolder;
import com.sk89q.worldedit.world.block.BlockTypes;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import walhalla.mmo.dungeons.model.DungeonBlueprint;
import walhalla.mmo.dungeons.model.DungeonDefinition;
import walhalla.mmo.dungeons.model.DungeonMode;
import walhalla.mmo.dungeons.model.DungeonSession;

import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Runtime visual instance engine:
 * - allocates isolated slots in a dedicated world
 * - pastes blueprint schematics per session
 * - clears slots when runs end
 */
public class DungeonInstanceManager {

    private static final class SlotReservation {
        private final int slotIndex;
        private final Location anchor;
        private final int minX;
        private final int maxX;
        private final int minY;
        private final int maxY;
        private final int minZ;
        private final int maxZ;

        private SlotReservation(int slotIndex, Location anchor, int minX, int maxX, int minY, int maxY, int minZ, int maxZ) {
            this.slotIndex = slotIndex;
            this.anchor = anchor.clone();
            this.minX = minX;
            this.maxX = maxX;
            this.minY = minY;
            this.maxY = maxY;
            this.minZ = minZ;
            this.maxZ = maxZ;
        }
    }

    private final JavaPlugin plugin;
    private final DungeonBlueprintManager blueprintManager;
    private final Map<UUID, SlotReservation> activeReservations = new ConcurrentHashMap<>();
    private final Set<Integer> occupiedSlots = ConcurrentHashMap.newKeySet();

    private boolean enabled;
    private boolean clearOnClose;
    private boolean ignoreAirWhenPasting;
    private String instanceWorldName;
    private int baseX;
    private int baseY;
    private int baseZ;
    private int slotSize;
    private int slotsPerRow;
    private int maxSlots;
    private int floorMinOffset;
    private int floorMaxOffset;
    private final Map<Integer, String> towerFloorBlueprints = new ConcurrentHashMap<>();

    public DungeonInstanceManager(JavaPlugin plugin, DungeonBlueprintManager blueprintManager) {
        this.plugin = plugin;
        this.blueprintManager = blueprintManager;
    }

    public void reload() {
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("instances");
        if (section == null) {
            enabled = false;
            plugin.getLogger().warning("Dungeon visual instances disabled: missing config section 'instances'.");
            return;
        }
        enabled = section.getBoolean("enabled", true);
        clearOnClose = section.getBoolean("clear-on-close", true);
        ignoreAirWhenPasting = section.getBoolean("paste-ignore-air", false);
        instanceWorldName = section.getString("world", "walhalla_dungeons_instances");
        baseX = section.getInt("base-x", 7000);
        baseY = section.getInt("base-y", 70);
        baseZ = section.getInt("base-z", 7000);
        slotSize = Math.max(64, section.getInt("slot-size", 128));
        slotsPerRow = Math.max(1, section.getInt("slots-per-row", 8));
        maxSlots = Math.max(1, section.getInt("max-slots", 32));
        floorMinOffset = Math.max(4, section.getInt("floor-min-offset", 8));
        floorMaxOffset = Math.max(floorMinOffset + 16, section.getInt("floor-max-offset", 80));

        towerFloorBlueprints.clear();
        ConfigurationSection floors = section.getConfigurationSection("tower-floor-blueprints");
        if (floors != null) {
            for (String key : floors.getKeys(false)) {
                try {
                    int floor = Integer.parseInt(key);
                    String blueprintId = floors.getString(key, "").trim().toLowerCase(Locale.ROOT);
                    if (!blueprintId.isBlank()) {
                        towerFloorBlueprints.put(floor, blueprintId);
                    }
                } catch (NumberFormatException ignored) {
                }
            }
        }

        ensureInstanceWorldLoaded();
    }

    public Location prepareSessionArena(DungeonSession session) {
        if (!enabled || session == null || session.getDef() == null) {
            return null;
        }
        DungeonDefinition def = session.getDef();
        if (!def.getMode().isPortalDriven()) {
            return null;
        }

        World world = ensureInstanceWorldLoaded();
        if (world == null) {
            return null;
        }

        int slotIndex = reserveFreeSlot();
        if (slotIndex < 0) {
            plugin.getLogger().warning("No free dungeon instance slots available (max=" + maxSlots + ").");
            return null;
        }

        SlotReservation reservation = buildReservation(world, slotIndex);
        activeReservations.put(session.getSessionId(), reservation);

        if (!clearSlot(reservation)) {
            releaseSession(session.getSessionId());
            return null;
        }

        DungeonBlueprint blueprint = resolveBlueprintForSession(session);
        boolean pasted = pasteBlueprintIfAvailable(blueprint, reservation.anchor);
        if (!pasted) {
            createFallbackPad(reservation.anchor, Math.max(8, Math.min(32, (int) Math.ceil(def.getSessionRadius() / 2.5))));
        }
        return reservation.anchor.clone().add(0.5, 1.0, 0.5);
    }

    public void advanceTowerFloor(DungeonSession session) {
        if (!enabled || session == null || session.getDef().getMode() != DungeonMode.CITY_TOWER) {
            return;
        }
        SlotReservation reservation = activeReservations.get(session.getSessionId());
        if (reservation == null) {
            return;
        }
        clearSlot(reservation);
        DungeonBlueprint floorBlueprint = resolveTowerBlueprint(session.getCurrentWave(), session.getDef().getBlueprintId());
        boolean pasted = pasteBlueprintIfAvailable(floorBlueprint, reservation.anchor);
        if (!pasted) {
            createFallbackPad(reservation.anchor, 14);
        }
    }

    public void releaseSession(UUID sessionId) {
        if (sessionId == null) {
            return;
        }
        SlotReservation reservation = activeReservations.remove(sessionId);
        if (reservation == null) {
            return;
        }
        occupiedSlots.remove(reservation.slotIndex);
        if (clearOnClose) {
            clearSlot(reservation);
        }
    }

    public String debugStatus() {
        return "enabled=" + enabled
            + ", world=" + instanceWorldName
            + ", active=" + activeReservations.size()
            + ", occupied=" + occupiedSlots.size()
            + ", maxSlots=" + maxSlots;
    }

    private DungeonBlueprint resolveBlueprintForSession(DungeonSession session) {
        DungeonDefinition def = session.getDef();
        if (def.getMode() == DungeonMode.CITY_TOWER) {
            return resolveTowerBlueprint(1, def.getBlueprintId());
        }
        DungeonBlueprint byId = blueprintManager.get(def.getBlueprintId());
        if (byId != null) {
            return byId;
        }
        return blueprintManager.get(def.getMapPresetId());
    }

    private DungeonBlueprint resolveTowerBlueprint(int floor, String fallbackBlueprintId) {
        String explicit = towerFloorBlueprints.get(floor);
        if (explicit != null) {
            DungeonBlueprint mapped = blueprintManager.get(explicit);
            if (mapped != null) {
                return mapped;
            }
        }
        String auto = String.format(Locale.ROOT, "v3_tower_floor_%02d", floor);
        DungeonBlueprint autoMatch = blueprintManager.get(auto);
        if (autoMatch != null) {
            return autoMatch;
        }
        DungeonBlueprint fallback = blueprintManager.get(fallbackBlueprintId);
        if (fallback != null) {
            return fallback;
        }
        return blueprintManager.get("default");
    }

    private int reserveFreeSlot() {
        for (int slot = 0; slot < maxSlots; slot++) {
            if (occupiedSlots.add(slot)) {
                return slot;
            }
        }
        return -1;
    }

    private SlotReservation buildReservation(World world, int slotIndex) {
        int row = slotIndex / slotsPerRow;
        int col = slotIndex % slotsPerRow;
        int slotOriginX = baseX + (col * slotSize);
        int slotOriginZ = baseZ + (row * slotSize);
        int minX = slotOriginX;
        int maxX = slotOriginX + slotSize - 1;
        int minZ = slotOriginZ;
        int maxZ = slotOriginZ + slotSize - 1;
        int minY = Math.max(world.getMinHeight() + 1, baseY - floorMinOffset);
        int maxY = Math.min(world.getMaxHeight() - 1, baseY + floorMaxOffset);
        Location anchor = new Location(
            world,
            slotOriginX + (slotSize / 2.0),
            baseY,
            slotOriginZ + (slotSize / 2.0),
            180.0f,
            0.0f
        );
        return new SlotReservation(slotIndex, anchor, minX, maxX, minY, maxY, minZ, maxZ);
    }

    private boolean pasteBlueprintIfAvailable(DungeonBlueprint blueprint, Location anchor) {
        if (blueprint == null || blueprint.schematicPath().isBlank()) {
            return false;
        }
        File file = blueprintManager.resolveBlueprintSchematicFile(blueprint.schematicPath());
        if (!file.exists()) {
            plugin.getLogger().warning("Blueprint schematic not found: " + file.getAbsolutePath());
            return false;
        }
        ClipboardFormat format = ClipboardFormats.findByFile(file);
        if (format == null) {
            plugin.getLogger().warning("Unsupported schematic format: " + file.getName());
            return false;
        }

        try (ClipboardReader reader = format.getReader(new FileInputStream(file))) {
            Clipboard clipboard = reader.read();
            try (EditSession editSession = WorldEdit.getInstance().newEditSession(BukkitAdapter.adapt(anchor.getWorld()))) {
                Operation operation = new ClipboardHolder(clipboard)
                    .createPaste(editSession)
                    .to(BlockVector3.at(anchor.getBlockX(), anchor.getBlockY(), anchor.getBlockZ()))
                    .ignoreAirBlocks(ignoreAirWhenPasting)
                    .build();
                Operations.complete(operation);
            }
            plugin.getLogger().info("Pasted dungeon blueprint '" + blueprint.id() + "' at "
                + anchor.getBlockX() + "," + anchor.getBlockY() + "," + anchor.getBlockZ());
            return true;
        } catch (Exception ex) {
            plugin.getLogger().warning("Failed to paste blueprint '" + blueprint.id() + "': " + ex.getMessage());
            return false;
        }
    }

    private boolean clearSlot(SlotReservation reservation) {
        try (EditSession editSession = WorldEdit.getInstance().newEditSession(BukkitAdapter.adapt(reservation.anchor.getWorld()))) {
            CuboidRegion region = new CuboidRegion(
                BlockVector3.at(reservation.minX, reservation.minY, reservation.minZ),
                BlockVector3.at(reservation.maxX, reservation.maxY, reservation.maxZ)
            );
            editSession.setBlocks(region, BlockTypes.AIR.getDefaultState());
            return true;
        } catch (Exception ex) {
            plugin.getLogger().warning("Failed to clear instance slot " + reservation.slotIndex + ": " + ex.getMessage());
            return false;
        }
    }

    private void createFallbackPad(Location anchor, int radius) {
        World world = anchor.getWorld();
        if (world == null) {
            return;
        }
        int y = anchor.getBlockY() - 1;
        int centerX = anchor.getBlockX();
        int centerZ = anchor.getBlockZ();
        for (int x = centerX - radius; x <= centerX + radius; x++) {
            for (int z = centerZ - radius; z <= centerZ + radius; z++) {
                int dx = x - centerX;
                int dz = z - centerZ;
                if ((dx * dx) + (dz * dz) > radius * radius) {
                    continue;
                }
                world.getBlockAt(x, y, z).setType(Material.STONE_BRICKS, false);
                world.getBlockAt(x, y + 1, z).setType(Material.AIR, false);
                world.getBlockAt(x, y + 2, z).setType(Material.AIR, false);
            }
        }
    }

    private World ensureInstanceWorldLoaded() {
        if (!enabled) {
            return null;
        }
        World world = Bukkit.getWorld(instanceWorldName);
        if (world != null) {
            return world;
        }
        WorldCreator creator = new WorldCreator(instanceWorldName);
        creator.generateStructures(false);
        world = Bukkit.createWorld(creator);
        if (world == null) {
            plugin.getLogger().warning("Could not load instance world '" + instanceWorldName + "'.");
        }
        return world;
    }
}
