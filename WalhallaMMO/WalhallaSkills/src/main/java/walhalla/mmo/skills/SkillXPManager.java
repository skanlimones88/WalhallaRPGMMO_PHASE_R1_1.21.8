package walhalla.mmo.skills;

import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import walhalla.mmo.core.api.WalhallaAPI;
import walhalla.mmo.core.api.player.PlayerProfile;
import walhalla.mmo.skills.api.SkillLevelUpEvent;

/**
 * Manages per-skill XP and level progression.
 *
 * XP thresholds (cumulative from 0) for 10 levels — adapted from AuraSkills:
 *   Level 1  →      0 XP
 *   Level 2  →    100 XP
 *   Level 3  →    250 XP
 *   Level 4  →    500 XP
 *   Level 5  →    900 XP
 *   Level 6  →  1 400 XP
 *   Level 7  →  2 100 XP
 *   Level 8  →  3 000 XP
 *   Level 9  →  4 200 XP
 *   Level 10 →  6 000 XP  (max)
 *
 * ~40 min of active use per skill to max out (cooldowns prevent spam).
 */
public class SkillXPManager {

    public static final int   MAX_LEVEL   = 10;
    public static final int   XP_PER_CAST = 10;

    static final int[] THRESHOLDS = {0, 100, 250, 500, 900, 1_400, 2_100, 3_000, 4_200, 6_000};

    // ── Core API ─────────────────────────────────────────────────────────────

    /**
     * Grants {@code amount} XP to {@code skillId} for {@code player}.
     * Fires {@link SkillLevelUpEvent} and notifies the player on level-up.
     */
    public void addXP(Player player, String skillId, int amount) {
        PlayerProfile profile = WalhallaAPI.get().getPlayerData().get(player);
        if (profile == null) return;

        int oldLevel = getLevel(profile, skillId);
        profile.addSkillXP(skillId, amount);  // sets dirty = true automatically
        int newLevel = getLevel(profile, skillId);

        if (newLevel > oldLevel) {
            SkillLevelUpEvent event = new SkillLevelUpEvent(player, skillId, newLevel);
            Bukkit.getPluginManager().callEvent(event);
            if (!event.isCancelled()) {
                String shortName = skillId.contains("_") ? skillId.substring(skillId.indexOf('_') + 1) : skillId;
                player.sendTitle(
                    "§6✦ ¡Skill subido!",
                    "§e" + shortName + " §8→ §6Nivel " + newLevel,
                    10, 40, 10
                );
                player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1.2f);
            }
        }
    }

    /**
     * Returns the current level (1–10) of {@code skillId} for the given profile.
     * Mirrors AuraSkills' ability-level formula: iterate thresholds while xp >= threshold[i].
     */
    public int getLevel(PlayerProfile profile, String skillId) {
        int xp = profile.getSkillXP(skillId);
        int level = 1;
        for (int i = 1; i < THRESHOLDS.length; i++) {
            if (xp >= THRESHOLDS[i]) level = i + 1;
            else break;
        }
        return level;
    }

    /** XP still needed to reach the next level (0 if already at max). */
    public int getXPToNextLevel(PlayerProfile profile, String skillId) {
        int level = getLevel(profile, skillId);
        if (level >= MAX_LEVEL) return 0;
        return THRESHOLDS[level] - profile.getSkillXP(skillId);
    }

    public boolean isMaxLevel(PlayerProfile profile, String skillId) {
        return getLevel(profile, skillId) >= MAX_LEVEL;
    }
}
