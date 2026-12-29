package com.trevorism.service

import com.trevorism.event.EventClient
import com.trevorism.model.DocketItem
import com.trevorism.model.NudgeOutcome
import com.trevorism.model.WorkResolvedEvent
import groovy.transform.TypeChecked
import io.micronaut.context.annotation.Value
import jakarta.inject.Singleton
import org.slf4j.Logger
import org.slf4j.LoggerFactory

import java.util.concurrent.ConcurrentHashMap

@Singleton
@TypeChecked
class Nudges {

    static final String TOPIC = "workResolved"
    static final int MAX_REMEMBERED_TRACKERS = 1000

    private static final Logger log = LoggerFactory.getLogger(Nudges)

    private final ItemRegistry registry
    private final EventClient<WorkResolvedEvent> events
    private final long intervalMillis
    private final ConcurrentHashMap<String, Long> lastNudged = new ConcurrentHashMap<>()

    Nudges(ItemRegistry registry, EventClient<WorkResolvedEvent> events,
           @Value('${docket.nudge-interval-millis:30000}') long intervalMillis) {
        this.registry = registry
        this.events = events
        this.intervalMillis = intervalMillis
    }

    NudgeOutcome nudge(String tracker, String cause) {
        long now = now()
        if (!admitted(tracker, now)) {
            return NudgeOutcome.quiet(tracker, "this tracker was nudged less than ${intervalMillis.intdiv(1000)}s ago")
        }
        List<String> itemIds = registry.onTracker(tracker).collect { DocketItem item -> item.id }
        if (!itemIds) {
            return NudgeOutcome.quiet(tracker, "nothing on this tracker is on the docket")
        }
        NudgeOutcome outcome = new NudgeOutcome(tracker: tracker, itemIds: itemIds)
        try {
            events.sendEvent(TOPIC, new WorkResolvedEvent(tracker: tracker, itemIds: itemIds, cause: cause, date: new Date(now)))
            outcome.sent = true
            outcome.outcome = "asked attest to look at ${itemIds.size()} item(s) again".toString()
        } catch (Exception e) {
            log.warn("Could not send {} for {}: {}", TOPIC, tracker, e.message)
            outcome.outcome = "could not reach the event bus, so the hourly reconciliation will catch this up"
        }
        return outcome
    }

    protected long now() {
        return System.currentTimeMillis()
    }

    private boolean admitted(String tracker, long now) {
        if (lastNudged.size() >= MAX_REMEMBERED_TRACKERS) {
            lastNudged.entrySet().removeIf { Map.Entry<String, Long> entry -> now - entry.value >= intervalMillis }
            if (lastNudged.size() >= MAX_REMEMBERED_TRACKERS) {
                lastNudged.clear()
            }
        }
        Long previous = lastNudged.putIfAbsent(tracker, now)
        if (previous == null) {
            return true
        }
        return now - previous >= intervalMillis && lastNudged.replace(tracker, previous, now)
    }
}
