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
     * Optional subrama this skill belongs to, or null for base skills.
     * If set, only players with this subrama can use this skill.
     */
    public final String subrama;
    /** Execution logic. */
    public final BiConsumer<Player, SkillEngine> executor;

    public SkillDefinition(String id, String displayName, String description,
                           SkillSlot slot, int cooldownTicks,
                           String subrama,
                           BiConsumer<Player, SkillEngine> executor) {
        this.id           = id;
        this.displayName  = displayName;
        this.description  = description;
        this.slot         = slot;
        this.cooldownTicks = cooldownTicks;
        this.subrama      = subrama;
        this.executor     = executor;
    }
}
