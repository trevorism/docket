package com.trevorism.service

import com.trevorism.model.NudgeOutcome
import org.junit.jupiter.api.Test

import static org.junit.jupiter.api.Assertions.assertEquals
import static org.junit.jupiter.api.Assertions.assertThrows
import static org.junit.jupiter.api.Assertions.assertTrue

class GitHubWebhookTest {

    static class RecordingNudges extends Nudges {
        final List<List<String>> nudged = []

        RecordingNudges() {
            super(null, null, 0L)
        }

        @Override
        NudgeOutcome nudge(String tracker, String cause) {
            nudged << [tracker, cause]
            return new NudgeOutcome(tracker: tracker, sent: true, outcome: "nudged")
        }
    }

    static final String CLAIM = "Closes #42\\n\\npayout: addr_test1qqt490qlx0s8259e4yk2d9rxnv5qgmkq4nrz6n48tlljhuq90y0vqkxpry20pkv2sd7rw26ezkde85jswcahr2k0zpdq3u2ehc"

    RecordingNudges nudges = new RecordingNudges()
    GitHubWebhook webhook = new GitHubWebhook(nudges)

    static String delivery(String action, String extras = "") {
        return """{"action":"${action}","repository":{"full_name":"Trevorism/Attest"}${extras}}"""
    }

    @Test
    void aPingIsAnsweredWithoutReadingOrLookingUpAnything() {
        assertEquals("pong", webhook.deliver("ping", "not even json").outcome)
        assertTrue(nudges.nudged.isEmpty())
    }

    @Test
    void aClosedIssueNudgesTheTrackerOfItsRepository() {
        NudgeOutcome outcome = webhook.deliver("issues", delivery("closed"))

        assertEquals([["github:trevorism/attest", "github:issues.closed"]], nudges.nudged)
        assertTrue(outcome.sent)
    }

    @Test
    void aReopenedIssueNudgesToo() {
        webhook.deliver("issues", delivery("reopened"))

        assertEquals([["github:trevorism/attest", "github:issues.reopened"]], nudges.nudged)
    }

    @Test
    void aNewIssueCannotHaveResolvedAnything() {
        NudgeOutcome outcome = webhook.deliver("issues", delivery("opened"))

        assertTrue(nudges.nudged.isEmpty())
        assertEquals("github:trevorism/attest", outcome.tracker)
        assertTrue(outcome.outcome.contains("issues.opened"), outcome.outcome)
    }

    @Test
    void aMergedPullRequestNudges() {
        webhook.deliver("pull_request", delivery("closed", ',"pull_request":{"merged":true}'))

        assertEquals([["github:trevorism/attest", "github:pull_request.merged"]], nudges.nudged)
    }

    @Test
    void aPullRequestClosedWithoutMergingDoesNot() {
        webhook.deliver("pull_request", delivery("closed", ',"pull_request":{"merged":false}'))

        assertTrue(nudges.nudged.isEmpty())
    }

    @Test
    void aClaimPostedOnAPullRequestNudges() {
        webhook.deliver("issue_comment",
                delivery("created", ""","issue":{"pull_request":{}},"comment":{"body":"${CLAIM}"}"""))

        assertEquals([["github:trevorism/attest", "github:claim.posted"]], nudges.nudged)
    }

    @Test
    void aClaimItsAuthorCorrectedNudgesToo() {
        webhook.deliver("issue_comment",
                delivery("edited", ""","issue":{"pull_request":{}},"comment":{"body":"${CLAIM}"}"""))

        assertEquals([["github:trevorism/attest", "github:claim.posted"]], nudges.nudged)
    }

    @Test
    void commentsThatCannotBeClaimsDoNotNudge() {
        webhook.deliver("issue_comment", delivery("created", ',"issue":{"pull_request":{}},"comment":{"body":"LGTM"}'))
        webhook.deliver("issue_comment", delivery("created", ""","issue":{},"comment":{"body":"${CLAIM}"}"""))
        webhook.deliver("issue_comment",
                delivery("deleted", ""","issue":{"pull_request":{}},"comment":{"body":"${CLAIM}"}"""))

        assertTrue(nudges.nudged.isEmpty())
    }

    @Test
    void aDescriptionEditedToNameAPayoutAddressNudges() {
        webhook.deliver("pull_request", delivery("edited", ""","pull_request":{"merged":true,"body":"${CLAIM}"}"""))

        assertEquals([["github:trevorism/attest", "github:claim.posted"]], nudges.nudged)
    }

    @Test
    void openingAPullRequestOrEditingOneWithoutAPayoutAddressDoesNotNudge() {
        webhook.deliver("pull_request", delivery("opened", ""","pull_request":{"merged":false,"body":"${CLAIM}"}"""))
        webhook.deliver("pull_request", delivery("edited", ',"pull_request":{"merged":true,"body":"Closes #42"}'))

        assertTrue(nudges.nudged.isEmpty())
    }

    @Test
    void anEventDocketDoesNotFollowIsIgnored() {
        webhook.deliver("star", delivery("created"))

        assertTrue(nudges.nudged.isEmpty())
    }

    @Test
    void aFormEncodedDeliveryIsRefusedWithTheSettingThatFixesIt() {
        IllegalArgumentException thrown = assertThrows(IllegalArgumentException) {
            webhook.deliver("issues", "payload=%7B%22action%22%3A%22closed%22%7D")
        }
        assertTrue(thrown.message.contains("application/json"), thrown.message)
    }

    @Test
    void aDeliveryThatIsNotAnObjectIsRefused() {
        assertThrows(IllegalArgumentException) { webhook.deliver("issues", "[1,2]") }
        assertThrows(IllegalArgumentException) { webhook.deliver("issues", "") }
    }

    @Test
    void aDeliveryWithoutARepositoryIsRefused() {
        assertThrows(IllegalArgumentException) { webhook.deliver("issues", '{"action":"closed"}') }
    }

    @Test
    void aRepositoryNameThatCouldNotBeATrackerIsRefused() {
        ["../../etc", "trevorism/..", "trevorism", "a/b/c"].each { String name ->
            assertThrows(IllegalArgumentException, {
                webhook.deliver("issues", """{"action":"closed","repository":{"full_name":"${name}"}}""")
            }, name)
        }
        assertTrue(nudges.nudged.isEmpty())
    }
}
