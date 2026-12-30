package com.trevorism.service

import com.trevorism.model.ClaimComment
import com.trevorism.model.Contribution
import com.trevorism.model.ContributionReference
import com.trevorism.model.ItemDescription
import com.trevorism.model.ItemReference
import com.trevorism.model.Resolution
import com.trevorism.model.TrackedResolution
import com.trevorism.tracker.ContributionAdapter
import com.trevorism.tracker.TrackerAdapter
import org.junit.jupiter.api.Test

import static org.junit.jupiter.api.Assertions.assertEquals
import static org.junit.jupiter.api.Assertions.assertFalse
import static org.junit.jupiter.api.Assertions.assertNull
import static org.junit.jupiter.api.Assertions.assertThrows
import static org.junit.jupiter.api.Assertions.assertTrue

class DocketTest {

    static final String REF = "github:trevorism/attest#42"
    static final ContributionReference PULL = ContributionReference.parse("github:trevorism/attest/pull/57")
    static final long RESOLVED_AT = 1798471006000L

    static class StubTracker implements TrackerAdapter {
        String state = "open"
        String optedOutBecause
        TrackedResolution tracked = TrackedResolution.unresolved("the issue is still open")
        final List<ItemReference> asked = []

        @Override
        String getProvider() {
            return ItemReference.GITHUB
        }

        @Override
        ItemDescription describe(ItemReference item) {
            asked << item
            return new ItemDescription(ref: item.canonical, tracker: item.tracker, title: "Deploys flake", state: state,
                    optedOut: optedOutBecause != null, optedOutBecause: optedOutBecause)
        }

        @Override
        TrackedResolution resolution(ItemReference item) {
            asked << item
            return tracked
        }
    }

    static class StubContributions implements ContributionAdapter {
        Contribution answer
        final List<ContributionReference> asked = []

        @Override
        String getProvider() {
            return ItemReference.GITHUB
        }

        @Override
        Contribution contribution(ContributionReference contribution) {
            asked << contribution
            return answer
        }
    }

    InMemoryItems items = new InMemoryItems()
    StubTracker tracker = new StubTracker()
    StubContributions contributions = new StubContributions()
    Docket docket = new Docket([tracker], [contributions], new ItemRegistry(items))

    static Contribution mergedBy(String author, List<ClaimComment> claims = []) {
        return new Contribution(ref: PULL.canonical, url: "https://github.com/trevorism/attest/pull/57", accepted: true,
                author: author, authorLogin: "octocat", claims: claims)
    }

    @Test
    void anUnregisteredItemIsDescribedWithoutAnId() {
        ItemDescription description = docket.describe(REF)

        assertEquals(REF, description.ref)
        assertNull(description.id)
    }

    @Test
    void aRegisteredItemIsDescribedWithTheIdItsFeedIsNamedBy() {
        String id = docket.register(REF).id

        assertEquals(id, docket.describe("https://github.com/trevorism/attest/issues/42").id)
    }

    @Test
    void registeringAnOpenItemPutsItOnTheDocketUnderItsDerivedId() {
        ItemDescription registered = docket.register(REF)

        assertEquals(ItemRegistry.idOf(ItemReference.parse(REF)), registered.id)
        assertEquals(REF, items.stored[registered.id].ref)
    }

    @Test
    void registeringIsIdempotent() {
        assertEquals(docket.register(REF).id, docket.register(REF).id)
        assertEquals(1, items.creations)
    }

    @Test
    void anItemWhoseMaintainersOptedOutCannotBeRegistered() {
        tracker.optedOutBecause = "the issue is labelled no-bounty"

        IllegalArgumentException thrown = assertThrows(IllegalArgumentException) { docket.register(REF) }
        assertTrue(thrown.message.contains("labelled no-bounty"), thrown.message)
        assertTrue(items.stored.isEmpty())
    }

    @Test
    void aClosedItemCannotBeRegisteredBecauseNoBountyLockedNowCouldPay() {
        tracker.state = "closed"

        IllegalArgumentException thrown = assertThrows(IllegalArgumentException) { docket.register(REF) }
        assertTrue(thrown.message.contains("already closed"), thrown.message)
        assertTrue(items.stored.isEmpty())
    }

    @Test
    void aTrackerDocketCannotReadYetIsNamedInTheRefusal() {
        IllegalArgumentException thrown = assertThrows(IllegalArgumentException) {
            docket.register("jira:trevorism.atlassian.net/DOCK-1")
        }
        assertTrue(thrown.message.contains("cannot read jira trackers yet"), thrown.message)
    }

    @Test
    void aMalformedReferenceIsRefusedBeforeAnyTrackerIsAsked() {
        assertThrows(IllegalArgumentException) { docket.describe("trevorism/attest#42") }
        assertTrue(tracker.asked.isEmpty())
    }

    @Test
    void anUnknownIdHasNeitherDescriptionNorResolution() {
        String unknown = ItemRegistry.idOf(ItemReference.parse(REF))

        assertNull(docket.describeRegistered(unknown))
        assertNull(docket.resolution(unknown))
        assertTrue(tracker.asked.isEmpty())
    }

    @Test
    void aRegisteredItemIsDescribedFromItsTracker() {
        String id = docket.register(REF).id

        ItemDescription description = docket.describeRegistered(id)

        assertEquals(id, description.id)
        assertEquals("Deploys flake", description.title)
    }

    @Test
    void anUnresolvedItemSaysWhy() {
        String id = docket.register(REF).id

        Resolution resolution = docket.resolution(id)

        assertEquals(id, resolution.itemId)
        assertEquals(REF, resolution.ref)
        assertFalse(resolution.resolved)
        assertEquals("the issue is still open", resolution.unresolvedBecause)
        assertNull(resolution.resolvedAt)
        assertNull(resolution.contribution)
        assertTrue(contributions.asked.isEmpty())
    }

    @Test
    void aResolvedItemNamesItsContributionItsClaimsAndTheMomentItResolved() {
        String id = docket.register(REF).id
        tracker.tracked = TrackedResolution.resolvedBy(PULL, RESOLVED_AT)
        ClaimComment claim = new ClaimComment(body: "payout: addr_test1qqt490qlx0s8259e4yk2d9rxnv5qgmkq4nrz6n48tlljhuq90y0vqkxpry20pkv2sd7rw26ezkde85jswcahr2k0zpdq3u2ehc",
                author: "github:583231")
        contributions.answer = mergedBy("github:583231", [claim])

        Resolution resolution = docket.resolution(id)

        assertTrue(resolution.resolved)
        assertEquals(RESOLVED_AT, resolution.resolvedAt)
        assertNull(resolution.unresolvedBecause)
        assertEquals("github:583231", resolution.contribution.author)
        assertEquals([claim], resolution.contribution.claims)
        assertEquals([PULL], contributions.asked)
    }

    @Test
    void aContributionThatWasNeverAcceptedDoesNotResolveTheItem() {
        String id = docket.register(REF).id
        tracker.tracked = TrackedResolution.resolvedBy(PULL, RESOLVED_AT)
        contributions.answer = mergedBy("github:583231")
        contributions.answer.accepted = false

        Resolution resolution = docket.resolution(id)

        assertFalse(resolution.resolved)
        assertNull(resolution.resolvedAt)
        assertTrue(resolution.unresolvedBecause.contains("never accepted"), resolution.unresolvedBecause)
        assertEquals(PULL.canonical, resolution.contribution.ref)
    }

    @Test
    void theResolutionIsReadForTheReferenceTheIdWasRegisteredUnder() {
        String id = docket.register("https://github.com/Trevorism/Attest/issues/42").id
        tracker.asked.clear()

        docket.resolution(id)

        assertEquals([ItemReference.parse(REF)], tracker.asked)
    }

    @Test
    void aContributionOnAProviderDocketCannotReadIsAnUpstreamFailure() {
        Docket withoutContributions = new Docket([tracker], [], new ItemRegistry(items))
        String id = withoutContributions.register(REF).id
        tracker.tracked = TrackedResolution.resolvedBy(PULL, RESOLVED_AT)

        assertThrows(IllegalStateException) { withoutContributions.resolution(id) }
    }
}
