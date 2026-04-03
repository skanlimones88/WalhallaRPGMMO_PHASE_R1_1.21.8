package walhalla.mmo.core.integration;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import walhalla.mmo.core.api.events.QuestProgressEvent;
import walhalla.mmo.core.api.events.WalhallaDailyProgressEvent;
import walhalla.mmo.core.api.events.WalhallaMobKillEvent;
import walhalla.mmo.core.api.events.WalhallaQuestObjectiveProgressEvent;

/**
 * Captures integration flow volume for diagnostics.
 */
public class IntegrationMetricsListener implements Listener {

    private final IntegrationMetrics metrics;

    public IntegrationMetricsListener(IntegrationMetrics metrics) {
        this.metrics = metrics;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMobKill(WalhallaMobKillEvent ignored) {
        metrics.markMobKill();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuestProgress(QuestProgressEvent ignored) {
        metrics.markQuestProgressEvent();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuestObjectivePulse(WalhallaQuestObjectiveProgressEvent ignored) {
        metrics.markQuestObjectivePulse();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDailyPulse(WalhallaDailyProgressEvent ignored) {
        metrics.markDailyProgressPulse();
    }
}
