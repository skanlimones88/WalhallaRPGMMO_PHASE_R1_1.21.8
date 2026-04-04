package walhalla.mmo.spells.model;

/**
 * Immutable descriptor for a spell in the registry.
 * Used by WalhallaMenu to display spell information.
 * Actual casting is handled by WalhallaSkills (keybind skills) or SpellScrolls.
 */
public final class SpellDefinition {

    public final String id;
    public final String displayName;
    public final String description;
    public final SpellSchool school;
    /** Mana cost (0 = free). */
    public final int manaCost;
    /** Cooldown in ticks. */
    public final int cooldownTicks;
    /** Minimum affinity tier to unlock. */
    public final int minAffinityTier;
    /** Whether this spell can be put on a scroll. */
    public final boolean scrollable;

    public SpellDefinition(String id, String displayName, String description,
                           SpellSchool school, int manaCost, int cooldownTicks,
                           int minAffinityTier, boolean scrollable) {
        this.id             = id;
        this.displayName    = displayName;
        this.description    = description;
        this.school         = school;
        this.manaCost       = manaCost;
        this.cooldownTicks  = cooldownTicks;
        this.minAffinityTier = minAffinityTier;
        this.scrollable     = scrollable;
    }

    public String formatForMenu() {
        return school.color + displayName + " §8[" + school.name() + "] §7— " + description
            + (manaCost > 0 ? " §b(" + manaCost + " MP)" : "");
    }
}
