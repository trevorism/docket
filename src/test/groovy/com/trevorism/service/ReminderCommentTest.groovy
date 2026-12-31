package com.trevorism.service

import com.trevorism.model.ItemReference
import com.trevorism.model.LockedBounty
import com.trevorism.tracker.GitHubAdapter
import org.junit.jupiter.api.Test

import java.time.Instant

import static org.junit.jupiter.api.Assertions.assertEquals
import static org.junit.jupiter.api.Assertions.assertFalse
import static org.junit.jupiter.api.Assertions.assertTrue

class ReminderCommentTest {

    static final ItemReference ITEM = ItemReference.parse("github:trevorism/docket#6")
    static final String ESCROW = "https://escrow.trade.trevorism.com"
    static final String TX = "4f90bac2ba2548f53d0f944627e6739eaa7488352b4f3407c83e91a736bc0a53"

    static LockedBounty bounty(long lovelace, String deadline, int outputIndex = 0) {
        return new LockedBounty(txHash: TX, outputIndex: outputIndex, lovelace: BigInteger.valueOf(lovelace),
                deadline: Instant.parse(deadline).toEpochMilli())
    }

    @Test
    void oneBountyIsNamedWithItsItemRewardDeadlineAndPage() {
        String text = ReminderComment.compose(ITEM, "preprod", [bounty(100000000, "2027-01-30T00:00:00Z")], ESCROW)

        assertTrue(text.contains("resolved trevorism/docket#6, which has a bounty of 100 ADA locked for it on Cardano preprod"), text)
        assertTrue(text.contains("| [4f90bac2#0](${ESCROW}/#/bounty/${TX}/0) | 100 ADA | 2027-01-30 00:00 UTC |"), text)
    }

    @Test
    void theLineToPostStandsAloneInACodeBlock() {
        String text = ReminderComment.compose(ITEM, "preprod", [bounty(100000000, "2027-01-30T00:00:00Z")], ESCROW)

        assertTrue(text.contains("```\npayout: <your Cardano address>\n```"), text)
    }

    @Test
    void theAddressPrefixMatchesTheNetwork() {
        assertTrue(ReminderComment.compose(ITEM, "preprod", [bounty(1000000, "2027-01-30T00:00:00Z")], ESCROW)
                .contains("A preprod address starts with `addr_test1`."))
        assertTrue(ReminderComment.compose(ITEM, "mainnet", [bounty(1000000, "2027-01-30T00:00:00Z")], ESCROW)
                .contains("A mainnet address starts with `addr1`."))
    }

    @Test
    void severalBountiesAreTotalledAndListedSoonestFirst() {
        String text = ReminderComment.compose(ITEM, "preprod", [bounty(1500000, "2027-03-01T12:30:00Z", 1),
                                                               bounty(100000000, "2027-01-30T00:00:00Z", 0)], ESCROW)

        assertTrue(text.contains("which has 2 bounties totalling 101.5 ADA locked"), text)
        assertTrue(text.indexOf("2027-01-30 00:00 UTC") < text.indexOf("2027-03-01 12:30 UTC"), text)
        assertTrue(text.contains("| 1.5 ADA | 2027-03-01 12:30 UTC |"), text)
    }

    @Test
    void theReminderIsNeverMistakenForAClaim() {
        for (String network : ["preprod", "mainnet"]) {
            String text = ReminderComment.compose(ITEM, network, [bounty(100000000, "2027-01-30T00:00:00Z")], ESCROW)
            assertFalse(GitHubAdapter.mentionsPayout(text), text)
        }
    }

    @Test
    void theReminderMentionsNobody() {
        String text = ReminderComment.compose(ITEM, "preprod", [bounty(100000000, "2027-01-30T00:00:00Z")], ESCROW)

        assertFalse((text =~ /(?m)(^|\s)@[A-Za-z0-9]/).find(), text)
    }

    @Test
    void lovelaceReadsAsAda() {
        assertEquals("100", ReminderComment.ada(100000000G))
        assertEquals("1.5", ReminderComment.ada(1500000G))
        assertEquals("0.000001", ReminderComment.ada(1G))
    }
}
