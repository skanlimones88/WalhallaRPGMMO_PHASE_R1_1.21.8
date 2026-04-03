package walhalla.mmo.core.integration;

import java.time.Instant;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;

/**
 * Runtime counters for integration event flow observability.
 */
public class IntegrationMetrics {

    private final LongAdder mobKills = new LongAdder();
    private final LongAdder questProgressEvents = new LongAdder();
    private final LongAdder questObjectivePulses = new LongAdder();
    private final LongAdder dailyProgressPulses = new LongAdder();
    private final AtomicLong lastEventEpochMs = new AtomicLong(0L);

    public void markMobKill() {
        mobKills.increment();
        touch();
    }

    public void markQuestProgressEvent() {
        questProgressEvents.increment();
        touch();
    }

    public void markQuestObjectivePulse() {
        questObjectivePulses.increment();
        touch();
    }

    public void markDailyProgressPulse() {
        dailyProgressPulses.increment();
        touch();
    }

    public long mobKills() {
        return mobKills.sum();
    }

    public long questProgressEvents() {
        return questProgressEvents.sum();
    }

    public long questObjectivePulses() {
        return questObjectivePulses.sum();
    }

    public long dailyProgressPulses() {
        return dailyProgressPulses.sum();
    }

    public Instant lastEventAt() {
        long value = lastEventEpochMs.get();
        return value <= 0 ? null : Instant.ofEpochMilli(value);
    }

    private void touch() {
        lastEventEpochMs.set(System.currentTimeMillis());
    }
}
