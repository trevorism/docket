package com.trevorism.tracker

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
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
                merged: true, author: [__typename: "User", login: "octocat", databaseId: 583231],
                comments: [nodes: []]] + extras]]
    }

    static Map comment(String body, Map extras = [:]) {
        return [url: "https://github.com/trevorism/attest/pull/57#issuecomment-1", body: body, createdAt: CLOSED_AT,
                lastEditedAt: null, author: [__typename: "User", login: "octocat", databaseId: 583231]] + extras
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
    void onlyCommentsThatLookLikeClaimsAreHandedOnOldestFirst() {
        Map answer = pull(comments: [nodes: [
                comment("Thanks, merging!"),
                comment("trevorism-bounty-claim/v1\ncontribution: github:trevorism/attest/pull/57",
                        [url: "https://github.com/trevorism/attest/pull/57#issuecomment-2"]),
                comment("trevorism-bounty-claim/v1\nnewer", [createdAt: "2026-12-29T00:00:00Z",
                        url: "https://github.com/trevorism/attest/pull/57#issuecomment-3"])]])

        Contribution contribution = answering(answer).contribution(PULL)

        assertEquals(2, contribution.claims.size())
        assertEquals("https://github.com/trevorism/attest/pull/57#issuecomment-2", contribution.claims[0].url)
        assertTrue(contribution.claims[0].body.startsWith("trevorism-bounty-claim/v1\ncontribution:"))
        assertEquals("github:583231", contribution.claims[0].author)
        assertEquals(Instant.parse(CLOSED_AT).toEpochMilli(), contribution.claims[0].createdAt)
        assertEquals(Instant.parse("2026-12-29T00:00:00Z").toEpochMilli(), contribution.claims[1].createdAt)
    }

    @Test
    void anEditedClaimIsMarkedSoAttestCanRefuseIt() {
        Map answer = pull(comments: [nodes: [
                comment("trevorism-bounty-claim/v1 untouched"),
                comment("trevorism-bounty-claim/v1 edited", [lastEditedAt: "2026-12-28T16:00:00Z"])]])

        Contribution contribution = answering(answer).contribution(PULL)

        assertFalse(contribution.claims[0].edited)
        assertTrue(contribution.claims[1].edited)
    }

    @Test
    void aClaimWhoseEditHistoryIsUnknownCountsAsEdited() {
        Map unknown = comment("trevorism-bounty-claim/v1")
        unknown.remove("lastEditedAt")

        assertTrue(answering(pull(comments: [nodes: [unknown]])).contribution(PULL).claims[0].edited)
    }

    @Test
    void aClaimByAnotherAccountKeepsThatAccountsIdentity() {
        Map answer = pull(comments: [nodes: [
                comment("trevorism-bounty-claim/v1", [author: [__typename: "User", login: "mallory", databaseId: 7]])]])

        assertEquals("github:7", answering(answer).contribution(PULL).claims[0].author)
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
