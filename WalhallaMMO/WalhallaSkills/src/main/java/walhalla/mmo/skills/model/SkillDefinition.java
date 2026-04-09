package walhalla.mmo.skills.model;

import org.bukkit.entity.Player;
import walhalla.mmo.skills.SkillEngine;

import java.util.function.BiConsumer;

/**
 * Immutable definition of an active skill.
 * Skills are functional — execution logic is a BiConsumer lambda.
 */
public final class SkillDefinition {

    public final String id;
    public final String displayName;
    public final String description;
    public final SkillSlot slot;
    /** Cooldown in ticks. */
    public final int cooldownTicks;
    /**
     * Cast time in ticks (0 = instant execution).
     * While casting, movement or incoming damage cancels the skill.
     */
    public final int castTimeTicks;
    /**
     * Optional subrama this skill belongs to, or null for base skills.
     * If set, only players with this subrama can use this skill.
     */
    public final String subrama;
    /** Execution logic. */
    public final BiConsumer<Player, SkillEngine> executor;

    /**
     * Convenience constructor for instant-cast skills (castTimeTicks = 0).
     * Preserves backward compatibility with existing SkillRegistry registrations.
     */
    public SkillDefinition(String id, String displayName, String description,
                           SkillSlot slot, int cooldownTicks,
                           String subrama,
                           BiConsumer<Player, SkillEngine> executor) {
        this(id, displayName, description, slot, cooldownTicks, 0, subrama, executor);
    }

    /** Full constructor — use for skills that require a cast time. */
    public SkillDefinition(String id, String displayName, String description,
                           SkillSlot slot, int cooldownTicks, int castTimeTicks,
                           String subrama,
                           BiConsumer<Player, SkillEngine> executor) {
        this.id            = id;
        this.displayName   = displayName;
        this.description   = description;
        this.slot          = slot;
        this.cooldownTicks = cooldownTicks;
        this.castTimeTicks = castTimeTicks;
        this.subrama       = subrama;
        this.executor      = executor;
    }
}
