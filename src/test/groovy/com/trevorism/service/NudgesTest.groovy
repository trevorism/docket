package com.trevorism.service

import com.trevorism.event.EventClient
import com.trevorism.model.ItemReference
import com.trevorism.model.NudgeOutcome
import com.trevorism.model.WorkResolvedEvent
import org.junit.jupiter.api.Test

import static org.junit.jupiter.api.Assertions.assertEquals
import static org.junit.jupiter.api.Assertions.assertFalse
import static org.junit.jupiter.api.Assertions.assertTrue

class NudgesTest {

    static final String ATTEST = "github:trevorism/attest"
    static final String ESCROW = "github:trevorism/escrow"
    static final long INTERVAL = 30000L

    static class RecordingEvents implements EventClient<WorkResolvedEvent> {
        final List<String> topics = []
        final List<WorkResolvedEvent> events = []
        boolean failing

        @Override
        String sendEvent(String topic, WorkResolvedEvent event) {
            if (failing) {
                throw new RuntimeException("Error sending event to topic: ${topic}")
            }
            topics << topic
            events << event
            return "{}"
        }
    }

    static class ClockedNudges extends Nudges {
        long time = 1798471006000L

        ClockedNudges(ItemRegistry registry, EventClient<WorkResolvedEvent> events) {
            super(registry, events, INTERVAL)
        }

        @Override
        protected long now() {
            return time
        }
    }

    InMemoryItems items = new InMemoryItems()
    ItemRegistry registry = new ItemRegistry(items)
    RecordingEvents events = new RecordingEvents()
    ClockedNudges nudges = new ClockedNudges(registry, events)

    private String register(String ref) {
        return registry.register(ItemReference.parse(ref)).id
    }

    private int lookupsOf(String tracker) {
        return items.filters.count { it.field == "tracker" && it.value == tracker } as int
    }

    @Test
    void aTrackerWithItemsOnTheDocketAsksAttestToLookAtThemAgain() {
        String first = register("github:trevorism/attest#42")
        String second = register("github:trevorism/attest#43")
        register("github:trevorism/escrow#1")

        NudgeOutcome outcome = nudges.nudge(ATTEST, "github:issues.closed")

        assertTrue(outcome.sent)
        assertEquals([first, second] as Set, outcome.itemIds as Set)
        assertEquals([Nudges.TOPIC], events.topics)
        assertEquals(ATTEST, events.events[0].tracker)
        assertEquals([first, second] as Set, events.events[0].itemIds as Set)
        assertEquals("github:issues.closed", events.events[0].cause)
        assertEquals(nudges.time, events.events[0].date.time)
    }

    @Test
    void aTrackerWithNothingOnTheDocketSendsNothing() {
        NudgeOutcome outcome = nudges.nudge(ATTEST, "github:issues.closed")

        assertFalse(outcome.sent)
        assertTrue(outcome.outcome.contains("nothing on this tracker"), outcome.outcome)
        assertTrue(events.events.isEmpty())
    }

    @Test
    void aSecondNudgeWithinTheIntervalIsDroppedBeforeTheDatastoreIsAsked() {
        register("github:trevorism/attest#42")
        nudges.nudge(ATTEST, "github:issues.closed")
        nudges.time += INTERVAL - 1

        NudgeOutcome outcome = nudges.nudge(ATTEST, "github:pull_request.merged")

        assertFalse(outcome.sent)
        assertTrue(outcome.outcome.contains("less than 30s ago"), outcome.outcome)
        assertEquals(1, events.events.size())
        assertEquals(1, lookupsOf(ATTEST))
    }

    @Test
    void aNudgeOnceTheIntervalHasPassedGoesOutAgain() {
        register("github:trevorism/attest#42")
        nudges.nudge(ATTEST, "github:issues.closed")
        nudges.time += INTERVAL

        assertTrue(nudges.nudge(ATTEST, "github:claim.posted").sent)
        assertEquals(2, events.events.size())
    }

    @Test
    void trackersAreThrottledIndependently() {
        register("github:trevorism/attest#42")
        register("github:trevorism/escrow#1")

        assertTrue(nudges.nudge(ATTEST, "github:issues.closed").sent)
        assertTrue(nudges.nudge(ESCROW, "github:issues.closed").sent)
    }

    @Test
    void anEventBusFailureIsReportedRatherThanThrown() {
        register("github:trevorism/attest#42")
        events.failing = true

        NudgeOutcome outcome = nudges.nudge(ATTEST, "github:issues.closed")

        assertFalse(outcome.sent)
        assertEquals(1, outcome.itemIds.size())
        assertTrue(outcome.outcome.contains("hourly reconciliation"), outcome.outcome)
    }

    @Test
    void aFloodOfInventedTrackersCannotGrowTheThrottleWithoutBound() {
        nudges.nudge(ATTEST, "github:issues.closed")
        (1..Nudges.MAX_REMEMBERED_TRACKERS).each { int n -> nudges.nudge("github:flood/repo-${n}", "github:issues.closed") }

        nudges.nudge(ATTEST, "github:issues.closed")

        assertEquals(2, lookupsOf(ATTEST), "the throttle forgot everything once it was full, so attest was looked up again")
    }
}
