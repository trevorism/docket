package com.trevorism.tracker

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.trevorism.model.ClaimComment
import com.trevorism.model.Contribution
import com.trevorism.model.ContributionReference
import com.trevorism.model.ItemDescription
import com.trevorism.model.ItemReference
import com.trevorism.model.TrackedResolution
import org.junit.jupiter.api.Test

import java.time.Instant

import static org.junit.jupiter.api.Assertions.assertEquals
import static org.junit.jupiter.api.Assertions.assertFalse
import static org.junit.jupiter.api.Assertions.assertNull
import static org.junit.jupiter.api.Assertions.assertThrows
import static org.junit.jupiter.api.Assertions.assertTrue

class GitHubAdapterTest {

    static final ObjectMapper MAPPER = new ObjectMapper()
    static final ItemReference ITEM = ItemReference.parse("github:trevorism/attest#42")
    static final ContributionReference PULL = ContributionReference.parse("github:trevorism/attest/pull/57")
    static final String CLOSED_AT = "2026-12-28T15:36:46Z"
    static final String OPENED_AT = "2026-12-27T09:00:00Z"
    static final String PAYEE = "addr_test1qqt490qlx0s8259e4yk2d9rxnv5qgmkq4nrz6n48tlljhuq90y0vqkxpry20pkv2sd7rw26ezkde85jswcahr2k0zpdq3u2ehc"
    static final String PAYOUT_LINE = "payout: " + PAYEE
    static final Map OCTOCAT = [__typename: "User", login: "octocat", databaseId: 583231]
    static final Map MALLORY = [__typename: "User", login: "mallory", databaseId: 7]
    static final Map NO_EDITS = [totalCount: 0, nodes: []]

    static class ScriptedGraphQl extends GitHubGraphQl {
        final List<Map> answers
        final List<String> documents = []
        final List<Map<String, ?>> variables = []

        ScriptedGraphQl(Map... answers) {
            super("https://graphql.invalid", "test-token", "unused", null)
            this.answers = answers.toList()
        }

        @Override
        JsonNode query(String document, Map<String, ?> variables) {
            documents << document
            this.variables << variables
            return MAPPER.valueToTree(answers.remove(0))
        }
    }

    static Map repository(Map issue, Map extras = [:]) {
        return [repository: [isPrivate: false, optOut: null, issue: issue] + extras]
    }

    static Map issue(Map extras = [:]) {
        return [title: "Deploys flake", url: "https://github.com/trevorism/attest/issues/42", state: "OPEN",
                labels: [nodes: []], timelineItems: [nodes: []]] + extras
    }

    static Map closedBy(Map closer) {
        return issue(state: "CLOSED", timelineItems: [nodes: [[createdAt: CLOSED_AT, closer: closer]]])
    }

    static Map mergedPull(String nameWithOwner = "trevorism/attest", int number = 57) {
        return [__typename: "PullRequest", number: number, merged: true, repository: [nameWithOwner: nameWithOwner]]
    }

    static Map commit(List<Map> associatedPulls) {
        return [__typename: "Commit", repository: [nameWithOwner: "trevorism/attest"],
                associatedPullRequests: [nodes: associatedPulls]]
    }

    static Map pullRef(int number, boolean merged, String nameWithOwner = "trevorism/attest") {
        return [number: number, merged: merged, repository: [nameWithOwner: nameWithOwner]]
    }

    static Map pull(Map extras = [:]) {
        return [repository: [isPrivate: false, pullRequest: [url: "https://github.com/trevorism/attest/pull/57",
                merged: true, body: "Closes #42", createdAt: OPENED_AT, lastEditedAt: null, author: OCTOCAT,
                userContentEdits: NO_EDITS, comments: [nodes: []]] + extras]]
    }

    static Map comment(String body, Map extras = [:]) {
        return [url: "https://github.com/trevorism/attest/pull/57#issuecomment-1", body: body, createdAt: CLOSED_AT,
                lastEditedAt: null, author: OCTOCAT, userContentEdits: NO_EDITS] + extras
    }

    static Map editedBy(Map... editors) {
        return [lastEditedAt: "2026-12-28T16:00:00Z", userContentEdits: [totalCount: editors.length,
                nodes: editors.collect { Map editor -> [deletedAt: null, editor: editor] }]]
    }

    static ClaimComment onlyClaim(Map answer) {
        List<ClaimComment> claims = answering(answer).contribution(PULL).claims
        assertEquals(1, claims.size())
        return claims[0]
    }

    static GitHubAdapter answering(Map... answers) {
        return new GitHubAdapter(new ScriptedGraphQl(answers))
    }

    @Test
    void anOpenIssueIsDescribedAsItsTrackerShowsIt() {
        ItemDescription description = answering(repository(issue())).describe(ITEM)

        assertEquals("github:trevorism/attest#42", description.ref)
        assertEquals("github:trevorism/attest", description.tracker)
        assertEquals("Deploys flake", description.title)
        assertEquals("https://github.com/trevorism/attest/issues/42", description.url)
        assertEquals("open", description.state)
        assertFalse(description.optedOut)
        assertNull(description.optedOutBecause)
        assertNull(description.id)
    }

    @Test
    void theIssueIsAskedForByOwnerNameAndNumber() {
        ScriptedGraphQl graphQl = new ScriptedGraphQl(repository(issue()))
        new GitHubAdapter(graphQl).describe(ITEM)

        assertEquals([owner: "trevorism", name: "attest", number: 42], graphQl.variables[0])
        assertTrue(graphQl.documents[0].contains("HEAD:${GitHubAdapter.OPT_OUT_FILE}"), graphQl.documents[0])
    }

    @Test
    void aCommittedBountiesClosedFileOptsTheWholeProjectOut() {
        ItemDescription description = answering(repository(issue(), [optOut: [text: "bounties: closed\n"]])).describe(ITEM)

        assertTrue(description.optedOut)
        assertTrue(description.optedOutBecause.contains(GitHubAdapter.OPT_OUT_FILE), description.optedOutBecause)
    }

    @Test
    void quotesIndentationAndTrailingCommentsStillOptOut() {
        String file = "# maintainers' choice\n  bounties : 'closed'   # not for us\nother: value\n"

        assertTrue(answering(repository(issue(), [optOut: [text: file]])).describe(ITEM).optedOut)
    }

    @Test
    void aFileThatDoesNotSayClosedLeavesTheProjectOpen() {
        String file = "bounties: open\n# bounties: closed\nnobounties: closed\nbounties: closed-ish\n"

        assertFalse(answering(repository(issue(), [optOut: [text: file]])).describe(ITEM).optedOut)
    }

    @Test
    void aNoBountyLabelOptsTheItemOutWhateverItsCase() {
        ItemDescription description = answering(repository(issue(labels: [nodes: [[name: "bug"], [name: "No-Bounty"]]])))
                .describe(ITEM)

        assertTrue(description.optedOut)
        assertTrue(description.optedOutBecause.contains(GitHubAdapter.OPT_OUT_LABEL), description.optedOutBecause)
    }

    @Test
    void aPrivateRepositoryIsRefused() {
        IllegalArgumentException thrown = assertThrows(IllegalArgumentException) {
            answering(repository(issue(), [isPrivate: true])).describe(ITEM)
        }
        assertTrue(thrown.message.contains("private"), thrown.message)
    }

    @Test
    void aMissingRepositoryIsRefusedByName() {
        IllegalArgumentException thrown = assertThrows(IllegalArgumentException) {
            answering([repository: null]).describe(ITEM)
        }
        assertTrue(thrown.message.contains("trevorism/attest"), thrown.message)
    }

    @Test
    void aPullRequestNumberIsNotAWorkItem() {
        IllegalArgumentException thrown = assertThrows(IllegalArgumentException) {
            answering(repository(null)).describe(ITEM)
        }
        assertTrue(thrown.message.contains("pull requests are contributions"), thrown.message)
    }

    @Test
    void anOpenIssueIsUnresolved() {
        TrackedResolution resolution = answering(repository(issue())).resolution(ITEM)

        assertFalse(resolution.resolved)
        assertTrue(resolution.unresolvedBecause.contains("still open"), resolution.unresolvedBecause)
    }

    @Test
    void anIssueClosedByAMergedPullRequestResolvesTheMomentItClosed() {
        TrackedResolution resolution = answering(repository(closedBy(mergedPull()))).resolution(ITEM)

        assertTrue(resolution.resolved)
        assertEquals(Instant.parse(CLOSED_AT).toEpochMilli(), resolution.resolvedAt)
        assertEquals(PULL, resolution.contribution)
    }

    @Test
    void aPullRequestInAnotherRepositoryIsNamedByItsOwnRepository() {
        TrackedResolution resolution = answering(repository(closedBy(mergedPull("Someone/Fork", 9)))).resolution(ITEM)

        assertEquals("github:someone/fork/pull/9", resolution.contribution.canonical)
    }

    @Test
    void anIssueClosedByHandIsUnresolved() {
        TrackedResolution resolution = answering(repository(closedBy(null))).resolution(ITEM)

        assertFalse(resolution.resolved)
        assertTrue(resolution.unresolvedBecause.contains("by hand"), resolution.unresolvedBecause)
    }

    @Test
    void anIssueClosedBySquashMergingAPullRequestResolvesToThatPullRequest() {
        TrackedResolution resolution = answering(repository(closedBy(commit([pullRef(18, true)])))).resolution(ITEM)

        assertTrue(resolution.resolved)
        assertEquals("github:trevorism/attest/pull/18", resolution.contribution.canonical)
        assertEquals(Instant.parse(CLOSED_AT).toEpochMilli(), resolution.resolvedAt)
    }

    @Test
    void aCommitPushedStraightToTheDefaultBranchResolvesNothing() {
        TrackedResolution resolution = answering(repository(closedBy(commit([])))).resolution(ITEM)

        assertFalse(resolution.resolved)
        assertTrue(resolution.unresolvedBecause.contains("no merged pull request"), resolution.unresolvedBecause)
    }

    @Test
    void aCommitIntroducedBySeveralMergedPullRequestsIsTooAmbiguousToPay() {
        TrackedResolution resolution = answering(repository(closedBy(commit([pullRef(18, true), pullRef(19, true)]))))
                .resolution(ITEM)

        assertFalse(resolution.resolved)
        assertTrue(resolution.unresolvedBecause.contains("more than one"), resolution.unresolvedBecause)
    }

    @Test
    void onlyMergedPullRequestsInTheCommitsOwnRepositoryCount() {
        Map closer = commit([pullRef(3, true, "mallory/attest"), pullRef(19, false), pullRef(18, true, "Trevorism/Attest")])

        assertEquals("github:trevorism/attest/pull/18",
                answering(repository(closedBy(closer))).resolution(ITEM).contribution.canonical)
    }

    @Test
    void aMergedPullRequestInAForkDoesNotCountForTheCommit() {
        assertFalse(answering(repository(closedBy(commit([pullRef(3, true, "mallory/attest")])))).resolution(ITEM).resolved)
    }

    @Test
    void anIssueClosedFromAProjectIsUnresolved() {
        TrackedResolution resolution = answering(repository(closedBy([__typename: "ProjectV2"]))).resolution(ITEM)

        assertFalse(resolution.resolved)
        assertTrue(resolution.unresolvedBecause.contains("ProjectV2"), resolution.unresolvedBecause)
    }

    @Test
    void aCloserThatWasNeverMergedDoesNotResolveTheIssue() {
        TrackedResolution resolution = answering(repository(closedBy(mergedPull() + [merged: false]))).resolution(ITEM)

        assertFalse(resolution.resolved)
        assertTrue(resolution.unresolvedBecause.contains("never merged"), resolution.unresolvedBecause)
    }

    @Test
    void theMostRecentClosingDecides() {
        Map mergedThenClosedByHand = issue(state: "CLOSED", timelineItems: [nodes: [
                [createdAt: "2026-12-01T00:00:00Z", closer: mergedPull()], [createdAt: CLOSED_AT, closer: null]]])

        assertFalse(answering(repository(mergedThenClosedByHand)).resolution(ITEM).resolved)
    }

    @Test
    void aMergedPullRequestIsAcceptedAndItsAuthorNamedByImmutableId() {
        Contribution contribution = answering(pull()).contribution(PULL)

        assertEquals("github:trevorism/attest/pull/57", contribution.ref)
        assertEquals("https://github.com/trevorism/attest/pull/57", contribution.url)
        assertTrue(contribution.accepted)
        assertEquals("github:583231", contribution.author)
        assertEquals("octocat", contribution.authorLogin)
    }

    @Test
    void thePullRequestIsAskedForInItsOwnRepository() {
        ScriptedGraphQl graphQl = new ScriptedGraphQl(pull())
        new GitHubAdapter(graphQl).contribution(ContributionReference.parse("github:someone/fork/pull/9"))

        assertEquals([owner: "someone", name: "fork", number: 9], graphQl.variables[0])
    }

    @Test
    void anUnmergedPullRequestIsNotAccepted() {
        assertFalse(answering(pull(merged: false)).contribution(PULL).accepted)
    }

    @Test
    void aBotHasNoIdentityToPayTo() {
        Contribution contribution = answering(pull(author: [__typename: "Bot", login: "dependabot", databaseId: 49699333]))
                .contribution(PULL)

        assertNull(contribution.author)
        assertEquals("dependabot", contribution.authorLogin)
    }

    @Test
    void aDeletedAccountHasNoIdentityEither() {
        Contribution contribution = answering(pull(author: null)).contribution(PULL)

        assertNull(contribution.author)
        assertNull(contribution.authorLogin)
    }

    @Test
    void onlyCommentsThatMentionAPayoutAddressAreHandedOnOldestFirst() {
        Map answer = pull(comments: [nodes: [
                comment("Thanks, merging!"),
                comment("What payout does this carry?"),
                comment("Tested by sending to " + PAYEE),
                comment(PAYOUT_LINE, [url: "https://github.com/trevorism/attest/pull/57#issuecomment-2"]),
                comment("Bounty payout: `" + PAYEE + "`", [createdAt: "2026-12-29T00:00:00Z",
                        url: "https://github.com/trevorism/attest/pull/57#issuecomment-3"])]])

        Contribution contribution = answering(answer).contribution(PULL)

        assertEquals(2, contribution.claims.size())
        assertEquals("https://github.com/trevorism/attest/pull/57#issuecomment-2", contribution.claims[0].url)
        assertEquals(PAYOUT_LINE, contribution.claims[0].body)
        assertEquals("github:583231", contribution.claims[0].author)
        assertEquals(Instant.parse(CLOSED_AT).toEpochMilli(), contribution.claims[0].createdAt)
        assertEquals(Instant.parse("2026-12-29T00:00:00Z").toEpochMilli(), contribution.claims[1].createdAt)
    }

    @Test
    void theDescriptionIsAClaimDatedFromWhenThePullRequestOpenedSoAnyCommentOutranksIt() {
        Map answer = pull(body: "Closes #42\n\n" + PAYOUT_LINE, comments: [nodes: [comment(PAYOUT_LINE)]])

        List<ClaimComment> claims = answering(answer).contribution(PULL).claims

        assertEquals(2, claims.size())
        assertEquals("https://github.com/trevorism/attest/pull/57", claims[0].url)
        assertEquals("Closes #42\n\n" + PAYOUT_LINE, claims[0].body)
        assertEquals("github:583231", claims[0].author)
        assertEquals(Instant.parse(OPENED_AT).toEpochMilli(), claims[0].createdAt)
        assertTrue(claims[0].createdAt < claims[1].createdAt)
    }

    @Test
    void aDescriptionWithoutAPayoutAddressIsNoClaim() {
        assertTrue(answering(pull(body: "Closes #42; payout to follow")).contribution(PULL).claims.isEmpty())
        assertTrue(answering(pull(body: null)).contribution(PULL).claims.isEmpty())
    }

    @Test
    void aClaimNobodyEditedIsUntouched() {
        assertFalse(onlyClaim(pull(comments: [nodes: [comment(PAYOUT_LINE)]])).editedByOthers)
    }

    @Test
    void aClaimOnlyItsAuthorEditedStillCounts() {
        assertFalse(onlyClaim(pull(comments: [nodes: [comment(PAYOUT_LINE, editedBy(OCTOCAT, OCTOCAT))]]))
                .editedByOthers)
        assertFalse(onlyClaim(pull([body: PAYOUT_LINE] + editedBy(OCTOCAT, OCTOCAT, OCTOCAT))).editedByOthers)
    }

    @Test
    void aClaimAnyoneElseEditedIsMarkedSoAttestCanRefuseIt() {
        assertTrue(onlyClaim(pull(comments: [nodes: [comment(PAYOUT_LINE, editedBy(OCTOCAT, MALLORY))]]))
                .editedByOthers)
        assertTrue(onlyClaim(pull([body: PAYOUT_LINE] + editedBy(MALLORY, OCTOCAT))).editedByOthers)
    }

    @Test
    void anEditByADeletedAccountOrABotCountsAsSomeoneElses() {
        assertTrue(onlyClaim(pull([body: PAYOUT_LINE] + editedBy(OCTOCAT, null))).editedByOthers)
        assertTrue(onlyClaim(pull([body: PAYOUT_LINE] +
                editedBy(OCTOCAT, [__typename: "Bot", login: "coderabbitai", databaseId: 583231]))).editedByOthers)
    }

    @Test
    void aRevisionDeletedFromTheHistoryHidesWhoWroteItSoTheClaimCountsAsEditedByOthers() {
        Map history = editedBy(OCTOCAT, OCTOCAT)
        history.userContentEdits.nodes[0].deletedAt = "2026-12-28T17:00:00Z"

        assertTrue(onlyClaim(pull(comments: [nodes: [comment(PAYOUT_LINE, history)]])).editedByOthers)
    }

    @Test
    void anEditHistoryLongerThanDocketReadsCountsAsEditedByOthers() {
        Map history = editedBy(OCTOCAT)
        history.userContentEdits.totalCount = 51

        assertTrue(onlyClaim(pull(comments: [nodes: [comment(PAYOUT_LINE, history)]])).editedByOthers)
    }

    @Test
    void aClaimWhoseEditHistoryIsUnknownCountsAsEditedByOthers() {
        Map noTimestamp = comment(PAYOUT_LINE)
        noTimestamp.remove("lastEditedAt")
        Map noHistory = comment(PAYOUT_LINE, editedBy(OCTOCAT))
        noHistory.remove("userContentEdits")
        Map emptyHistory = comment(PAYOUT_LINE, [lastEditedAt: "2026-12-28T16:00:00Z", userContentEdits: NO_EDITS])

        [noTimestamp, noHistory, emptyHistory].each { Map unknown ->
            assertTrue(onlyClaim(pull(comments: [nodes: [unknown]])).editedByOthers)
        }
    }

    @Test
    void aClaimByAnotherAccountKeepsThatAccountsIdentity() {
        ClaimComment claim = onlyClaim(pull(comments: [nodes: [comment(PAYOUT_LINE, [author: MALLORY])]]))

        assertEquals("github:7", claim.author)
        assertFalse(claim.editedByOthers)
    }

    @Test
    void anEditedClaimWithNoIdentifiableAuthorCountsAsEditedByOthers() {
        assertTrue(onlyClaim(pull([body: PAYOUT_LINE, author: null] + editedBy(OCTOCAT))).editedByOthers)
    }

    @Test
    void aPayoutMentionNeedsTheWordPayoutAndAnAddressOnOneLine() {
        assertTrue(GitHubAdapter.mentionsPayout(PAYOUT_LINE))
        assertTrue(GitHubAdapter.mentionsPayout("**Bounty payout:** `" + PAYEE + "`"))
        assertTrue(GitHubAdapter.mentionsPayout("Closes #42\r\nPAYOUT: addr1qx2fxv2umyhttkxyxp8x0dlpdt3k6cwng5pxj3jhsydzer3n0d3vllmyqwsx5wktcd8cc3sq835lu7drv2xwl2wywfgse35a3x"))
        assertFalse(GitHubAdapter.mentionsPayout("payout\n" + PAYEE))
        assertFalse(GitHubAdapter.mentionsPayout("payouts are handled elsewhere"))
        assertFalse(GitHubAdapter.mentionsPayout(PAYEE))
        assertFalse(GitHubAdapter.mentionsPayout(null))
    }

    @Test
    void aMissingPullRequestIsRefused() {
        IllegalArgumentException thrown = assertThrows(IllegalArgumentException) {
            answering([repository: [isPrivate: false, pullRequest: null]]).contribution(PULL)
        }
        assertTrue(thrown.message.contains("no pull request #57"), thrown.message)
    }

    @Test
    void aPullRequestInAPrivateRepositoryIsRefused() {
        assertThrows(IllegalArgumentException) {
            answering([repository: [isPrivate: true, pullRequest: [merged: true]]]).contribution(PULL)
        }
    }
}
