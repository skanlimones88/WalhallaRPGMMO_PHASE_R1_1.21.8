package walhalla.mmo.combat.api;

import org.bukkit.Material;
import java.util.EnumSet;
import java.util.Set;

/**
 * Physical IPS damage types. Each triggers a different status effect on hit.
 */
public enum DamageType {

    BLUDGEONING("Bludgeoning", StatusEffect.STAGGER),   // hammers and heavy weapons
    PIERCING("Piercing", StatusEffect.WEAKNESS),         // bows, crossbows
    SLASHING("Slashing", StatusEffect.BLEED),            // swords, axes
    MAGIC("Magic", null);                                // staves — no IPS status

    private static final Set<Material> SWORD_MATS = EnumSet.of(
        Material.WOODEN_SWORD, Material.STONE_SWORD, Material.IRON_SWORD,
        Material.GOLDEN_SWORD, Material.DIAMOND_SWORD, Material.NETHERITE_SWORD
    );
    private static final Set<Material> AXE_MATS = EnumSet.of(
        Material.WOODEN_AXE, Material.STONE_AXE, Material.IRON_AXE,
        Material.GOLDEN_AXE, Material.DIAMOND_AXE, Material.NETHERITE_AXE
    );
    private static final Set<Material> BOW_MATS = EnumSet.of(Material.BOW, Material.CROSSBOW);
    private static final Set<Material> HAMMER_MATS = EnumSet.of(Material.MACE);
    private static final Set<Material> STAFF_MATS = EnumSet.of(Material.BLAZE_ROD);
    private static volatile boolean treatStickAsMagic = true;

    private final String displayName;
    private final StatusEffect onHitStatus;  // null = no guaranteed status, just base effect

    DamageType(String displayName, StatusEffect onHitStatus) {
        this.displayName = displayName;
        this.onHitStatus = onHitStatus;
    }

    public String getDisplayName() { return displayName; }
    /** Status effect this damage type can apply on hit. May be null for MAGIC. */
    public StatusEffect getOnHitStatus() { return onHitStatus; }

    public static void setTreatStickAsMagic(boolean value) {
        treatStickAsMagic = value;
    }

    /** Infer damage type from weapon material. Returns SLASHING as default for unknown melee. */
    public static DamageType fromMaterial(Material mat) {
        if (mat == null) return BLUDGEONING; // fist
        if (SWORD_MATS.contains(mat)) return SLASHING;
        if (AXE_MATS.contains(mat)) return SLASHING;
        if (BOW_MATS.contains(mat)) return PIERCING;
        if (HAMMER_MATS.contains(mat)) return BLUDGEONING;
        if (mat == Material.STICK) return treatStickAsMagic ? MAGIC : SLASHING;
        if (STAFF_MATS.contains(mat)) return MAGIC;
        return SLASHING;
    }
}
