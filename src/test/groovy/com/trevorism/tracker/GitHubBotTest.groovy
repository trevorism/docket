package com.trevorism.tracker

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.trevorism.model.ContributionReference
import org.junit.jupiter.api.Test

import static org.junit.jupiter.api.Assertions.assertEquals
import static org.junit.jupiter.api.Assertions.assertFalse
import static org.junit.jupiter.api.Assertions.assertNull
import static org.junit.jupiter.api.Assertions.assertThrows
import static org.junit.jupiter.api.Assertions.assertTrue

class GitHubBotTest {

    static final ObjectMapper MAPPER = new ObjectMapper()
    static final ContributionReference PULL = ContributionReference.parse("github:Trevorism/Attest/pull/57")
    static final String BOT_COMMENT = "https://github.com/trevorism/attest/pull/57#issuecomment-2"

    static class ScriptedGraphQl extends GitHubGraphQl {
        final List<Map> answers
        final List<String> documents = []
        final List<Map<String, ?>> variables = []

        ScriptedGraphQl(Map... answers) {
            super("https://graphql.invalid", "bot-token", "unused", null)
            this.answers = answers.toList()
        }

        @Override
        JsonNode query(String document, Map<String, ?> variables) {
            documents << document
            this.variables << variables
            return MAPPER.valueToTree(answers.remove(0))
        }
    }

    static Map pull(Map extras = [:]) {
        return [repository: [pullRequest: [id: "PR_kwDO57", locked: false, comments: [nodes: []]] + extras]]
    }

    static Map comment(String url, boolean byTheBot) {
        return [url: url, viewerDidAuthor: byTheBot]
    }

    @Test
    void theConversationIsLookedUpByThePullRequestItself() {
        ScriptedGraphQl graphQl = new ScriptedGraphQl(pull())

        GitHubBot.Conversation conversation = new GitHubBot(graphQl).conversation(PULL)

        assertEquals("PR_kwDO57", conversation.subjectId)
        assertFalse(conversation.locked)
        assertNull(conversation.earlierComment)
        assertEquals([owner: "trevorism", name: "attest", number: 57], graphQl.variables[0])
    }

    @Test
    void anEarlierCommentByTheBotIsFoundAmongOthers() {
        GitHubBot.Conversation conversation = new GitHubBot(new ScriptedGraphQl(pull(comments: [nodes: [
                comment("https://github.com/trevorism/attest/pull/57#issuecomment-1", false),
                comment(BOT_COMMENT, true),
                comment("https://github.com/trevorism/attest/pull/57#issuecomment-3", false)]]))).conversation(PULL)

        assertEquals(BOT_COMMENT, conversation.earlierComment)
    }

    @Test
    void aLockedConversationSaysSo() {
        assertTrue(new GitHubBot(new ScriptedGraphQl(pull(locked: true))).conversation(PULL).locked)
    }

    @Test
    void aPullRequestTheBotCannotSeeIsAnUpstreamFailure() {
        IllegalStateException thrown = assertThrows(IllegalStateException) {
            new GitHubBot(new ScriptedGraphQl([repository: null])).conversation(PULL)
        }
        assertTrue(thrown.message.contains(PULL.canonical), thrown.message)
    }

    @Test
    void aCommentIsAddedToTheConversationAndItsAddressHandedBack() {
        ScriptedGraphQl graphQl = new ScriptedGraphQl([addComment: [commentEdge: [node: [url: BOT_COMMENT]]]])

        String url = new GitHubBot(graphQl).comment(new GitHubBot.Conversation(subjectId: "PR_kwDO57"), "the body")

        assertEquals(BOT_COMMENT, url)
        assertTrue(graphQl.documents[0].contains("addComment"))
        assertEquals([subject: "PR_kwDO57", body: "the body"], graphQl.variables[0])
    }

    @Test
    void aCommentGitHubDoesNotPlaceIsAFailure() {
        assertThrows(IllegalStateException) {
            new GitHubBot(new ScriptedGraphQl([addComment: null])).comment(new GitHubBot.Conversation(subjectId: "PR_kwDO57"), "x")
        }
    }
}
