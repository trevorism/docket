package com.trevorism.model

import org.junit.jupiter.api.Test

import static org.junit.jupiter.api.Assertions.assertEquals
import static org.junit.jupiter.api.Assertions.assertThrows

class ContributionReferenceTest {

    @Test
    void aPullRequestIsNamedByItsRepositoryAndNumber() {
        ContributionReference pull = ContributionReference.parse("github:Trevorism/Attest/pull/57")

        assertEquals("trevorism", pull.owner)
        assertEquals("attest", pull.name)
        assertEquals(57, pull.number)
        assertEquals("github:trevorism/attest/pull/57", pull.canonical)
    }

    @Test
    void githubsNameWithOwnerBecomesTheSameReference() {
        assertEquals(ContributionReference.parse("github:trevorism/attest/pull/57"),
                ContributionReference.githubPull("Trevorism/attest", 57))
    }

    @Test
    void aNameWithOwnerThatIsNotOwnerSlashNameIsGitHubMisbehaving() {
        assertThrows(IllegalStateException) { ContributionReference.githubPull("attest", 57) }
    }

    @Test
    void anIssueIsNotAContribution() {
        assertThrows(IllegalArgumentException) { ContributionReference.parse("github:trevorism/attest#57") }
    }
}
