package walhalla.mmo.skills.model;

import org.bukkit.entity.Player;
import walhalla.mmo.skills.SkillEngine;

import java.util.function.BiConsumer;

/**
 * Immutable definition of an active skill.
 * Skills are functional — execution logic is a BiConsumer lambda.
 *
 * <h3>Mana Abilities (SLOT_4)</h3>
 * <p>SLOT_4 is the "ultimate tier". Set {@code manaCost > 0} to gate the
 * skill behind mana. For STAFF ultimates this creates the Mage Identity:
 * powerful moves that require conserving mana between fights. Warrior and
 * Hunter SLOT_4 skills keep {@code manaCost = 0} — gated only by their long
 * cooldown.</p>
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
     * Mana cost to activate this skill (0 = free).
     * Consumed from the player's mana pool before execution.
     * Typically only non-zero for SLOT_4 (ultimate) skills.
     */
    public final int manaCost;
    /**
     * Optional subrama this skill belongs to, or null for base skills.
     * If set, only players with this subrama can use this skill.
     */
    public final String subrama;
    /** Execution logic. */
    public final BiConsumer<Player, SkillEngine> executor;

    /**
     * Convenience constructor — instant cast, no mana cost.
     * Preserves backward compatibility with existing SkillRegistry registrations.
     */
    public SkillDefinition(String id, String displayName, String description,
                           SkillSlot slot, int cooldownTicks,
                           String subrama,
                           BiConsumer<Player, SkillEngine> executor) {
        this(id, displayName, description, slot, cooldownTicks, 0, 0, subrama, executor);
    }

    /** Constructor with cast time, no mana cost (for skills that have a charge-up). */
    public SkillDefinition(String id, String displayName, String description,
                           SkillSlot slot, int cooldownTicks, int castTimeTicks,
                           String subrama,
                           BiConsumer<Player, SkillEngine> executor) {
        this(id, displayName, description, slot, cooldownTicks, castTimeTicks, 0, subrama, executor);
    }

    /**
     * Full constructor — cast time + mana cost.
     * Use for SLOT_4 Mana Abilities: {@code castTimeTicks = 0, manaCost = X}.
     */
    public SkillDefinition(String id, String displayName, String description,
                           SkillSlot slot, int cooldownTicks, int castTimeTicks, int manaCost,
                           String subrama,
                           BiConsumer<Player, SkillEngine> executor) {
        this.id            = id;
        this.displayName   = displayName;
        this.description   = description;
        this.slot          = slot;
        this.cooldownTicks = cooldownTicks;
        this.castTimeTicks = castTimeTicks;
        this.manaCost      = manaCost;
        this.subrama       = subrama;
        this.executor      = executor;
    }
}
