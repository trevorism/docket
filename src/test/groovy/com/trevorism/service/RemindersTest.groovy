package com.trevorism.service

import com.trevorism.model.ContributionReference
import com.trevorism.model.DocketItem
import com.trevorism.model.ItemReference
import com.trevorism.model.LockedBounty
import com.trevorism.model.Reminder
import com.trevorism.model.TrackedResolution
import com.trevorism.tracker.GitHubBot
import com.trevorism.tracker.GitHubGraphQl
import org.junit.jupiter.api.Test

import static com.trevorism.service.DocketTest.PULL
import static com.trevorism.service.DocketTest.REF
import static com.trevorism.service.DocketTest.RESOLVED_AT
import static com.trevorism.service.DocketTest.mergedBy
import static org.junit.jupiter.api.Assertions.assertEquals
import static org.junit.jupiter.api.Assertions.assertFalse
import static org.junit.jupiter.api.Assertions.assertNull
import static org.junit.jupiter.api.Assertions.assertThrows
import static org.junit.jupiter.api.Assertions.assertTrue

class RemindersTest {

    static final long DAY = 86400000L
    static final long NOW = RESOLVED_AT + DAY
    static final String COMMENT = "https://github.com/trevorism/attest/pull/57#issuecomment-9"
    static final String TX = "4f90bac2ba2548f53d0f944627e6739eaa7488352b4f3407c83e91a736bc0a53"

    static class StubBoard extends EscrowBoard {
        List<LockedBounty> locked = []
        final List<List<String>> asked = []

        StubBoard() {
            super("https://escrow.invalid")
        }

        @Override
        List<LockedBounty> lockedOn(String itemId, String network) {
            asked << [itemId, network]
            return locked
        }
    }

    static class StubBot extends GitHubBot {
        GitHubBot.Conversation conversation = new GitHubBot.Conversation(subjectId: "PR_kwDO57")
        RuntimeException refusal
        Closure whileCommenting = {}
        final List<ContributionReference> looked = []
        final List<String> bodies = []

        StubBot() {
            super((GitHubGraphQl) null)
        }

        @Override
        GitHubBot.Conversation conversation(ContributionReference pull) {
            looked << pull
            return conversation
        }

        @Override
        String comment(GitHubBot.Conversation conversation, String body) {
            whileCommenting.call()
            if (refusal) {
                throw refusal
            }
            bodies << body
            return COMMENT
        }
    }

    static class UnwritableItems extends InMemoryItems {
        @Override
        DocketItem update(String id, DocketItem item) {
            throw new IllegalStateException("datastore is down")
        }
    }

    InMemoryItems items = new InMemoryItems()
    DocketTest.StubTracker tracker = new DocketTest.StubTracker(state: "closed", tracked: TrackedResolution.resolvedBy(PULL, RESOLVED_AT))
    DocketTest.StubContributions contributions = new DocketTest.StubContributions(answer: mergedBy("github:583231"))
    StubBoard board = new StubBoard(locked: [payable()])
    StubBot bot = new StubBot()
    Reminders reminders = remindersOver(items)
    String id = new ItemRegistry(items).register(ItemReference.parse(REF)).id

    Reminders remindersOver(InMemoryItems store) {
        ItemRegistry registry = new ItemRegistry(store)
        return new Reminders(registry, new Docket([tracker], [contributions], registry), board, bot) {
            @Override
            protected long now() {
                return NOW
            }
        }
    }

    static LockedBounty payable(Map overrides = [:]) {
        return new LockedBounty([txHash: TX, outputIndex: 0, lovelace: 100000000G, deadline: NOW + 30 * DAY,
                                 openedAt: RESOLVED_AT - DAY, expired: false] + overrides)
    }

    @Test
    void theAuthorIsRemindedOnceInACommentAboutTheBountyWaiting() {
        Reminder reminder = reminders.remind(id, "preprod")

        assertTrue(reminder.posted)
        assertEquals(COMMENT, reminder.commentUrl)
        assertEquals(PULL.canonical, reminder.contribution)
        assertNull(reminder.skippedBecause)
        assertEquals([PULL], bot.looked)
        assertEquals([[id, "preprod"]], board.asked)
        assertTrue(bot.bodies[0].contains("resolved trevorism/attest#42, which has a bounty of 100 ADA"), bot.bodies[0])
        assertTrue(bot.bodies[0].contains("https://escrow.invalid/#/bounty/${TX}/0"), bot.bodies[0])
        assertEquals(PULL.canonical, items.stored[id].remindedContribution)
    }

    @Test
    void aSecondAskIsAnsweredFromTheRecordWithoutAskingGitHubOrEscrow() {
        reminders.remind(id, "preprod")

        Reminder again = reminders.remind(id, "preprod")

        assertFalse(again.posted)
        assertEquals("its author was already reminded", again.skippedBecause)
        assertEquals(1, bot.looked.size())
        assertEquals(1, board.asked.size())
        assertEquals(1, bot.bodies.size())
    }

    @Test
    void aCommentTheBotAlreadyPostedCountsAndIsRecorded() {
        bot.conversation.earlierComment = COMMENT

        Reminder reminder = reminders.remind(id, "preprod")

        assertFalse(reminder.posted)
        assertEquals(COMMENT, reminder.commentUrl)
        assertEquals("its author was already reminded", reminder.skippedBecause)
        assertTrue(bot.bodies.isEmpty())
        assertTrue(board.asked.isEmpty())
        assertEquals(PULL.canonical, items.stored[id].remindedContribution)
    }

    @Test
    void anItemResolvedAgainByAnotherContributionIsRemindedAbout() {
        items.stored[id].remindedContribution = "github:trevorism/attest/pull/12"

        assertTrue(reminders.remind(id, "preprod").posted)
        assertEquals(PULL.canonical, items.stored[id].remindedContribution)
    }

    @Test
    void anUnregisteredItemIsNotFound() {
        assertNull(reminders.remind("42", "preprod"))
    }

    @Test
    void aMalformedNetworkIsRefusedBeforeAnythingIsAsked() {
        assertThrows(IllegalArgumentException) { reminders.remind(id, "preprod&network=mainnet") }
        assertTrue(tracker.asked.isEmpty())
    }

    @Test
    void anUnresolvedItemIsNotRemindedAbout() {
        tracker.tracked = TrackedResolution.unresolved("the issue is still open")

        Reminder reminder = reminders.remind(id, "preprod")

        assertFalse(reminder.posted)
        assertEquals("github:trevorism/attest#42 has not resolved: the issue is still open", reminder.skippedBecause)
        assertTrue(bot.looked.isEmpty())
    }

    @Test
    void aContributionNoPersonAuthoredIsNotRemindedAbout() {
        contributions.answer = mergedBy(null)

        Reminder reminder = reminders.remind(id, "preprod")

        assertTrue(reminder.skippedBecause.contains("nobody can claim"), reminder.skippedBecause)
        assertTrue(bot.looked.isEmpty())
    }

    @Test
    void anItemWhoseProjectRefusesBountiesIsNotRemindedAbout() {
        tracker.optedOutBecause = "the issue is labelled no-bounty"

        Reminder reminder = reminders.remind(id, "preprod")

        assertTrue(reminder.skippedBecause.contains("does not take bounties: the issue is labelled no-bounty"), reminder.skippedBecause)
        assertTrue(bot.looked.isEmpty())
    }

    @Test
    void aLockedConversationIsLeftAloneAndNothingIsRecorded() {
        bot.conversation.locked = true

        Reminder reminder = reminders.remind(id, "preprod")

        assertTrue(reminder.skippedBecause.contains("is locked"), reminder.skippedBecause)
        assertTrue(bot.bodies.isEmpty())
        assertNull(items.stored[id].remindedContribution)
    }

    @Test
    void onlyBountiesThatCanStillPayAreRemindedAbout() {
        board.locked = [payable(expired: true), payable(deadline: NOW), payable(openedAt: RESOLVED_AT + 1)]

        Reminder reminder = reminders.remind(id, "preprod")

        assertEquals("no bounty on preprod can still pay for github:trevorism/attest#42", reminder.skippedBecause)
        assertTrue(bot.bodies.isEmpty())
        assertNull(items.stored[id].remindedContribution)
    }

    @Test
    void theCommentNamesOnlyTheBountiesThatCanPay() {
        board.locked = [payable(lovelace: 7000000G, outputIndex: 1), payable(lovelace: 5000000G, outputIndex: 2, expired: true)]

        reminders.remind(id, "preprod")

        assertTrue(bot.bodies[0].contains("a bounty of 7 ADA"), bot.bodies[0])
        assertFalse(bot.bodies[0].contains("/${TX}/2)"), bot.bodies[0])
    }

    @Test
    void aBountyOpenedTheMomentTheItemResolvedCanPay() {
        board.locked = [payable(openedAt: RESOLVED_AT)]

        assertTrue(reminders.remind(id, "preprod").posted)
    }

    @Test
    void aReminderPostedButNotRecordedStillCountsAsPosted() {
        UnwritableItems unwritable = new UnwritableItems()
        unwritable.plant(items.stored[id])

        Reminder reminder = remindersOver(unwritable).remind(id, "preprod")

        assertTrue(reminder.posted)
        assertEquals(COMMENT, reminder.commentUrl)
    }

    @Test
    void aSecondAskWhileTheFirstIsPostingDoesNotPostTwice() {
        Reminder overlapping = null
        bot.whileCommenting = { overlapping = reminders.remind(id, "preprod") }

        Reminder first = reminders.remind(id, "preprod")

        assertTrue(first.posted)
        assertFalse(overlapping.posted)
        assertEquals("a reminder about this item is already being posted", overlapping.skippedBecause)
        assertEquals(1, bot.bodies.size())
    }

    @Test
    void aCommentGitHubRefusesFailsTheAskAndLeavesItOpenToRetry() {
        bot.refusal = new IllegalStateException("GitHub could not answer: locked")

        assertThrows(IllegalStateException) { reminders.remind(id, "preprod") }
        assertNull(items.stored[id].remindedContribution)

        bot.refusal = null
        assertTrue(reminders.remind(id, "preprod").posted)
    }
}
