package com.trevorism.model

import org.junit.jupiter.api.Test

import static org.junit.jupiter.api.Assertions.assertEquals
import static org.junit.jupiter.api.Assertions.assertThrows
import static org.junit.jupiter.api.Assertions.assertTrue

class ItemReferenceTest {

    @Test
    void theShortFormNamesProviderRepositoryAndIssue() {
        ItemReference item = ItemReference.parse("github:trevorism/attest#42")

        assertEquals("github", item.provider)
        assertEquals("trevorism", item.owner)
        assertEquals("attest", item.name)
        assertEquals("42", item.key)
        assertEquals("github:trevorism/attest", item.tracker)
        assertEquals("github:trevorism/attest#42", item.canonical)
    }

    @Test
    void anIssueUrlMeansTheSameItemAsItsShortForm() {
        assertEquals(ItemReference.parse("github:trevorism/attest#42"),
                ItemReference.parse("https://github.com/trevorism/attest/issues/42"))
        assertEquals("github:trevorism/attest#42",
                ItemReference.parse("https://github.com/trevorism/attest/issues/42/").canonical)
    }

    @Test
    void caseAndSurroundingSpaceDoNotMakeADifferentItem() {
        assertEquals("github:trevorism/attest#42", ItemReference.parse("  GitHub:Trevorism/Attest#42 ").canonical)
    }

    @Test
    void repositoryNamesKeepTheirDotsDashesAndUnderscores() {
        assertEquals("github:my-org/web_app.v2#7", ItemReference.parse("github:my-org/web_app.v2#7").canonical)
    }

    @Test
    void aJiraIssueIsNamedBySiteAndKey() {
        ItemReference item = ItemReference.parse("jira:Trevorism.Atlassian.net/dock-123")

        assertEquals("jira", item.provider)
        assertEquals("trevorism.atlassian.net", item.owner)
        assertEquals("DOCK", item.name)
        assertEquals("DOCK-123", item.key)
        assertEquals("jira:trevorism.atlassian.net/DOCK", item.tracker)
        assertEquals("jira:trevorism.atlassian.net/DOCK-123", item.canonical)
    }

    @Test
    void aPullRequestUrlIsNotAWorkItem() {
        assertRefused("https://github.com/trevorism/attest/pull/57")
    }

    @Test
    void referencesThatCouldEscapeTheirRepositoryAreRefused() {
        assertRefused("github:trevorism/..#1")
        assertRefused("github:trevorism/.#1")
        assertRefused("github:trevorism/attest/extra#1")
        assertRefused("github:../attest#1")
    }

    @Test
    void numbersMustBePositiveAndFitAnInteger() {
        assertRefused("github:trevorism/attest#0")
        assertRefused("github:trevorism/attest#-1")
        assertRefused("github:trevorism/attest#1234567890")
        assertEquals("123456789", ItemReference.parse("github:trevorism/attest#123456789").key)
    }

    @Test
    void anythingElseIsRefusedWithTheFormsThatWork() {
        IllegalArgumentException thrown = assertThrows(IllegalArgumentException) {
            ItemReference.parse("gitlab:trevorism/attest#42")
        }
        assertTrue(thrown.message.contains("github:owner/repo#42"), thrown.message)
        assertTrue(thrown.message.contains("jira:site/KEY-123"), thrown.message)
    }

    @Test
    void aMissingReferenceSaysOneIsRequired() {
        IllegalArgumentException thrown = assertThrows(IllegalArgumentException) { ItemReference.parse("  ") }
        assertTrue(thrown.message.contains("required"), thrown.message)
        assertThrows(IllegalArgumentException) { ItemReference.parse(null) }
    }

    private static void assertRefused(String raw) {
        assertThrows(IllegalArgumentException, { ItemReference.parse(raw) }, raw)
    }
}
