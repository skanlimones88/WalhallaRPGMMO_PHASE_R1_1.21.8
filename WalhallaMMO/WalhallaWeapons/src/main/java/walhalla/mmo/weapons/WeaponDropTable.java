package walhalla.mmo.weapons;

import org.bukkit.entity.EntityType;

import java.util.*;

/**
 * Defines which custom weapons can drop from which mob types.
 * Weight-based random selection.
 */
public class WeaponDropTable {

    public record DropEntry(String weaponId, int weight) {}

    /** Base drop chance (per entity death). */
    public static final double BASE_CHANCE = 0.04; // 4%

    private final Map<EntityType, List<DropEntry>> table = new EnumMap<>(EntityType.class);
    private final Random rng = new Random();

    public WeaponDropTable() {
        buildTable();
    }

    private void add(EntityType type, String weaponId, int weight) {
        table.computeIfAbsent(type, k -> new ArrayList<>()).add(new DropEntry(weaponId, weight));
    }

    private void buildTable() {
        // Common drops — overworld hostiles
        add(EntityType.ZOMBIE,        "iron_longsword",  60);
        add(EntityType.ZOMBIE,        "steel_blade",     30);
        add(EntityType.ZOMBIE,        "iron_hatchet",    10);

        add(EntityType.SKELETON,      "hunters_bow",     60);
        add(EntityType.SKELETON,      "recurve_bow",     30);
        add(EntityType.SKELETON,      "iron_longsword",  10);

        add(EntityType.SPIDER,        "iron_longsword",  50);
        add(EntityType.SPIDER,        "iron_hatchet",    50);

        // Uncommon drops — stronger mobs
        add(EntityType.HUSK,          "steel_blade",     70);
        add(EntityType.HUSK,          "war_cleaver",     30);

        add(EntityType.STRAY,         "recurve_bow",     70);
        add(EntityType.STRAY,         "hunters_bow",     30);

        add(EntityType.DROWNED,       "iron_longsword",  40);
        add(EntityType.DROWNED,       "steel_blade",     40);
        add(EntityType.DROWNED,       "recurve_bow",     20);

        // Rare drops — nether / end
        add(EntityType.BLAZE,         "channeling_rod",  60);
        add(EntityType.BLAZE,         "apprentice_staff",40);

        add(EntityType.WITHER_SKELETON,"executioner_axe", 50);
        add(EntityType.WITHER_SKELETON,"war_cleaver",     50);

        add(EntityType.PIGLIN_BRUTE,  "war_cleaver",     60);
        add(EntityType.PIGLIN_BRUTE,  "stone_maul",      40);

        add(EntityType.ENDERMAN,      "arcane_focus",    50);
        add(EntityType.ENDERMAN,      "channeling_rod",  50);

        add(EntityType.PHANTOM,       "shadowshot",      60);
        add(EntityType.PHANTOM,       "recurve_bow",     40);

        // Epic drops — elite/boss-tier
        add(EntityType.ELDER_GUARDIAN,"soul_reaper",     40);
        add(EntityType.ELDER_GUARDIAN,"phantom_crossbow",40);
        add(EntityType.ELDER_GUARDIAN,"void_scepter",    20);

        add(EntityType.RAVAGER,       "berserker_cleaver",50);
        add(EntityType.RAVAGER,       "stonecrusher",    30);
        add(EntityType.RAVAGER,       "guardian_bulwark",20);
    }

    /**
     * Roll for a weapon drop from an entity death.
     * @return weapon id to drop, or null if no drop this time.
     */
    public String roll(EntityType type) {
        List<DropEntry> entries = table.get(type);
        if (entries == null || entries.isEmpty()) return null;
        if (rng.nextDouble() > BASE_CHANCE) return null;

        int totalWeight = entries.stream().mapToInt(e -> e.weight()).sum();
        int roll = rng.nextInt(totalWeight);
        int cumulative = 0;
        for (DropEntry entry : entries) {
            cumulative += entry.weight();
            if (roll < cumulative) return entry.weaponId();
        }
        return entries.get(entries.size() - 1).weaponId();
    }

    public Map<EntityType, List<DropEntry>> getTable() {
        return Collections.unmodifiableMap(table);
    }
}
