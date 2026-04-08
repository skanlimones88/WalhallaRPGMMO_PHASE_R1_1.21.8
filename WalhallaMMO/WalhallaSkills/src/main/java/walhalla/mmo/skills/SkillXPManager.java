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
 * XP thresholds (cumulative) are generated up to level 50.
 * This keeps progression meaningful across the full mid/late game
 * instead of exhausting the tree around level 15.
 */
public class SkillXPManager {

    public static final int   MAX_LEVEL   = 50;
    public static final int   XP_PER_CAST = 10;

    static final int[] THRESHOLDS = buildThresholds(MAX_LEVEL);

    private static int[] buildThresholds(int maxLevel) {
        int[] thresholds = new int[maxLevel];
        thresholds[0] = 0;
        int cumulative = 0;
        for (int level = 2; level <= maxLevel; level++) {
            int stepXp = 80 + (level * 35) + (level * level * 2);
            cumulative += stepXp;
            thresholds[level - 1] = cumulative;
        }
        return thresholds;
    }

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
                if (newLevel == 30 || newLevel == 40 || newLevel == 50) {
                    player.sendMessage("§d[Skill Mastery] §f" + shortName + " alcanzó §eNivel " + newLevel
                        + "§f. Se desbloqueó una mejora de maestría.");
                }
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
