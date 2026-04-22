package walhalla.mmo.core.integration;

import org.bukkit.Bukkit;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import walhalla.mmo.core.api.events.DailyObjectiveIncrementEvent;
import walhalla.mmo.core.api.events.GloriaAwardEvent;
import walhalla.mmo.core.api.events.GuildContributionEvent;
import walhalla.mmo.core.api.events.QuestProgressEvent;
import walhalla.mmo.core.api.events.WalhallaMobKillEvent;
import walhalla.mmo.core.api.player.Branch;

import java.util.UUID;

/**
 * Central event bridge for cross-module integration.
 *
 * <p>Modules should prefer listening to IntegrationBus events instead of
 * hard-linking directly to other plugin internals.
 */
public final class IntegrationBus {

    private IntegrationBus() {}

    /**
     * Publish a mob-kill integration event and return the post-listener state.
     * {@code wcraftReward} seeds the WCRAFT loop for combat-branch players.
     */
    public static WalhallaMobKillEvent fireMobKill(Player killer, LivingEntity victim,
                                                   String weaponKey, Branch branch,
                                                   long branchXpReward, long wcoinReward,
                                                   long wcraftReward) {
        WalhallaMobKillEvent event = new WalhallaMobKillEvent(
            killer, victim, weaponKey, branch, branchXpReward, wcoinReward, wcraftReward
        );
        Bukkit.getPluginManager().callEvent(event);
        return event;
    }

    /** Backward-compatible overload — wcraftReward defaults to 0. */
    public static WalhallaMobKillEvent fireMobKill(Player killer, LivingEntity victim,
                                                   String weaponKey, Branch branch,
                                                   long branchXpReward, long wcoinReward) {
        return fireMobKill(killer, victim, weaponKey, branch, branchXpReward, wcoinReward, 0L);
    }

    /**
     * Publish quest progress through a shared integration path.
     */
    public static QuestProgressEvent fireQuestProgress(UUID playerUuid, String typeName,
                                                       String targetId, int amount) {
        QuestProgressEvent event = new QuestProgressEvent(playerUuid, typeName, targetId, amount);
        Bukkit.getPluginManager().callEvent(event);
        return event;
    }

    /**
     * Publish a daily-objective increment through a shared integration path.
     */
    public static DailyObjectiveIncrementEvent fireDailyObjectiveIncrement(UUID playerUuid,
                                                                           String objectiveType,
                                                                           int amount) {
        DailyObjectiveIncrementEvent event =
            new DailyObjectiveIncrementEvent(playerUuid, objectiveType, amount);
        Bukkit.getPluginManager().callEvent(event);
        return event;
    }

    /**
     * Publish a gloria-award signal through the shared integration path.
     */
    public static GloriaAwardEvent fireGloriaAward(UUID playerUuid, long amount, String reason) {
        GloriaAwardEvent event = new GloriaAwardEvent(playerUuid, amount, reason);
        Bukkit.getPluginManager().callEvent(event);
        return event;
    }

    /**
     * Publish a guild-contribution signal so WalhallaGuilds can award GEXP to the member's guild.
     * Must be called from the main thread.
     */
    public static GuildContributionEvent fireGuildContribution(UUID contributorUuid, String kind) {
        GuildContributionEvent event = new GuildContributionEvent(contributorUuid, kind);
        Bukkit.getPluginManager().callEvent(event);
        return event;
    }
}