package walhalla.mmo.core.api;

import org.bukkit.entity.Player;

import java.util.function.BiConsumer;

/**
 * Public API for registering custom skills into WalhallaSkills.
 *
 * <p>Registered by {@code WalhallaSkillsPlugin} on enable and exposed via
 * {@link WalhallaAPI#getSkillApi()}.</p>
 *
 * <p>External plugins call this to add skills without depending on the
 * {@code WalhallaSkills} module directly — they only need {@code WalhallaCore}.</p>
 *
 * <h3>Slot mapping</h3>
 * <ul>
 *   <li>0 — Q key (PlayerDropItemEvent)</li>
 *   <li>1 — F key, not sneaking (PlayerSwapHandItemsEvent)</li>
 *   <li>2 — Sneak + Right-click (PlayerInteractEvent)</li>
 *   <li>3 — F while sneaking — ultimate</li>
 * </ul>
 *
 * <h3>Usage example</h3>
 * <pre>{@code
 * WalhallaAPI.get().getSkillApi().register(
 *     "SWORD", 0,
 *     "my_plugin_slice", "Gran Tajo", "Deals heavy damage in a wide arc.",
 *     100, null,
 *     (player, ctx) -> {
 *         int lvl = ctx.getSkillLevel(player, "my_plugin_slice");
 *         double dmg = 10.0 + 1.0 * (lvl - 1);
 *         ctx.getEntitiesInRadius(player, 4).forEach(t -> ctx.dealDamage(player, t, dmg));
 *     }
 * );
 * }</pre>
 */
public interface SkillRegistrationApi {

    /**
     * Register a custom active skill.
     *
     * @param weaponKey    path key: SWORD / AXE / HAMMER / BOW / STAFF
     * @param slot         slot index 0-3 (see class javadoc for mapping)
     * @param id           unique skill id (must be globally unique)
     * @param displayName  display name shown in menus
     * @param description  one-line description
     * @param cooldownTicks cooldown duration in ticks
     * @param subrama      subrama id this skill belongs to, or {@code null} for all
     * @param executor     skill execution logic; receives the casting player and a
     *                     {@link SkillContext} for engine utilities
     */
    void register(String weaponKey, int slot, String id, String displayName,
                  String description, int cooldownTicks, String subrama,
                  BiConsumer<Player, SkillContext> executor);
}
