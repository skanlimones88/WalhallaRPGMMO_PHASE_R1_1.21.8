package walhalla.mmo.skills.model;

/** 4 active skill slots. Trigger keybinds match CONCEPT_UPGRADE_v2. */
public enum SkillSlot {
    /** Q (PlayerDropItemEvent) */
    SLOT_1(0),
    /** F not sneaking (PlayerSwapHandItemsEvent) */
    SLOT_2(1),
    /** Sneak + Right-click (PlayerInteractEvent) */
    SLOT_3(2),
    /** F while sneaking — ultimate */
    SLOT_4(3);

    /** Minimum affinity tier required to use this slot. */
    public final int minAffinityTier;

    SkillSlot(int minAffinityTier) { this.minAffinityTier = minAffinityTier; }
}
