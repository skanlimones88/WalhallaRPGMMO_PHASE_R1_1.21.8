package walhalla.mmo.core.api;

import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.List;
import java.util.Optional;

/**
 * Thin abstraction over SkillEngine that external plugins can depend on.
 *
 * <p>Implemented by {@code walhalla.mmo.skills.SkillEngine}. Injected into
 * external skill executors registered via {@link SkillRegistrationApi}.</p>
 *
 * <p>Method signatures mirror the SkillEngine utility methods exactly so that
 * any SkillEngine instance satisfies this interface at zero overhead.</p>
 */
public interface SkillContext {

    /**
     * Returns the living entity the player is looking at, up to {@code maxDist} blocks away.
     * Uses raycast first, then a fallback cone search.
     */
    Optional<LivingEntity> getTargetEntity(Player player, double maxDist);

    /**
     * Returns all living entities (excluding the player) within {@code radius} blocks.
     */
    List<LivingEntity> getEntitiesInRadius(Player player, double radius);

    /**
     * Deals skill damage from {@code attacker} to {@code target}.
     * Routes through WalhallaCombat's CombatService when available.
     */
    void dealDamage(Player attacker, LivingEntity target, double baseDamage);

    /**
     * Applies a named status effect to {@code target}.
     * @param effectName StatusEffect enum name (e.g. "BLEED", "WEAKNESS", "BURN")
     * @param stacks     stack count / intensity
     */
    void applyStatus(LivingEntity target, String effectName, int stacks);

    /**
     * Launches the player in their look direction with the given force.
     * A small Y component is always added to avoid a ground-stuck dash.
     */
    void dash(Player player, double force);

    /**
     * Returns the current level (1-10) of a skill for the given player.
     * Returns 1 if the player has no level data yet.
     *
     * @param skillId the skill's unique id (e.g. "sword_estocada")
     */
    int getSkillLevel(Player player, String skillId);

    /** The owning plugin, usable for scheduling tasks. */
    Plugin getPlugin();
}
