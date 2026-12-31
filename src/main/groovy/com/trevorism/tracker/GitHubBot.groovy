package com.trevorism.tracker

import com.fasterxml.jackson.databind.JsonNode
import com.trevorism.model.ContributionReference
import com.trevorism.service.GoogleSecretManager
import groovy.transform.TypeChecked
import io.micronaut.context.annotation.Value
import jakarta.inject.Inject
import jakarta.inject.Singleton

@Singleton
@TypeChecked
class GitHubBot {

    static final String CONVERSATION_QUERY = '''
        query($owner: String!, $name: String!, $number: Int!) {
          repository(owner: $owner, name: $name) {
            pullRequest(number: $number) {
              id
              locked
              comments(last: 100) { nodes { url viewerDidAuthor } }
            }
          }
        }'''

    static final String ADD_COMMENT = '''
        mutation($subject: ID!, $body: String!) {
          addComment(input: {subjectId: $subject, body: $body}) { commentEdge { node { url } } }
        }'''

    static class Conversation {
        String subjectId
        boolean locked
        String earlierComment
    }

    private final GitHubGraphQl graphQl

    @Inject
    GitHubBot(@Value('${docket.github.graphql-url}') String url,
              @Value('${docket.github.bot-token:}') String configuredToken,
              @Value('${docket.github.bot-token-secret}') String tokenSecret,
              GoogleSecretManager secrets) {
        this(new GitHubGraphQl(url, configuredToken, tokenSecret, secrets))
    }

    GitHubBot(GitHubGraphQl graphQl) {
        this.graphQl = graphQl
    }

    Conversation conversation(ContributionReference pull) {
        JsonNode found = graphQl.query(CONVERSATION_QUERY, [owner: pull.owner, name: pull.name, number: pull.number])
                .path("repository").path("pullRequest")
        if (!found.path("id").isTextual()) {
            throw new IllegalStateException("GitHub no longer shows ${pull} to docket's bot")
        }
        String earlier = null
        for (JsonNode comment : found.path("comments").path("nodes")) {
            if (comment.path("viewerDidAuthor").asBoolean(false)) {
                earlier = comment.path("url").asText(null)
            }
        }
        return new Conversation(subjectId: found.path("id").asText(), locked: found.path("locked").asBoolean(false),
                earlierComment: earlier)
    }

    String comment(Conversation conversation, String body) {
        JsonNode url = graphQl.query(ADD_COMMENT, [subject: conversation.subjectId, body: body])
                .path("addComment").path("commentEdge").path("node").path("url")
        if (!url.isTextual()) {
            throw new IllegalStateException("GitHub did not say where docket's bot comment went")
        }
        return url.asText()
    }
}
