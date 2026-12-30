package com.trevorism.tracker

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.MissingNode
import com.trevorism.model.ClaimComment
import com.trevorism.model.Contribution
import com.trevorism.model.ContributionReference
import com.trevorism.model.ItemDescription
import com.trevorism.model.ItemReference
import com.trevorism.model.TrackedResolution
import groovy.transform.TypeChecked
import jakarta.inject.Singleton

import java.time.Instant
import java.util.regex.Pattern

@Singleton
@TypeChecked
class GitHubAdapter implements TrackerAdapter, ContributionAdapter {

    static final String OPT_OUT_FILE = ".github/trevorism-bounties.yml"
    static final String OPT_OUT_LABEL = "no-bounty"
    private static final Pattern PAYOUT_MENTION = ~/(?im)\bpayout\b[^\n]*\baddr(?:_test)?1/
    private static final Pattern BOUNTIES_CLOSED = ~/(?im)^\s*bounties\s*:\s*["']?closed["']?\s*(?:#.*)?$/

    static final String ISSUE_QUERY = '''
        query($owner: String!, $name: String!, $number: Int!) {
          repository(owner: $owner, name: $name) {
            isPrivate
            optOut: object(expression: "HEAD:.github/trevorism-bounties.yml") { ... on Blob { text } }
            issue(number: $number) {
              title
              url
              state
              labels(first: 100) { nodes { name } }
              timelineItems(itemTypes: [CLOSED_EVENT], last: 1) {
                nodes {
                  ... on ClosedEvent {
                    createdAt
                    closer {
                      __typename
                      ... on PullRequest { number merged repository { nameWithOwner } }
                      ... on Commit {
                        repository { nameWithOwner }
                        associatedPullRequests(first: 5) { nodes { number merged repository { nameWithOwner } } }
                      }
                    }
                  }
                }
              }
            }
          }
        }'''

    static final String PULL_QUERY = '''
        query($owner: String!, $name: String!, $number: Int!) {
          repository(owner: $owner, name: $name) {
            isPrivate
            pullRequest(number: $number) {
              url
              merged
              body
              createdAt
              lastEditedAt
              author { __typename login ... on User { databaseId } }
              userContentEdits(first: 50) { totalCount nodes { deletedAt editor { __typename login ... on User { databaseId } } } }
              comments(last: 100) {
                nodes {
                  url
                  body
                  createdAt
                  lastEditedAt
                  author { __typename login ... on User { databaseId } }
                  userContentEdits(first: 50) { totalCount nodes { deletedAt editor { __typename login ... on User { databaseId } } } }
                }
              }
            }
          }
        }'''

    private final GitHubGraphQl graphQl

    GitHubAdapter(GitHubGraphQl graphQl) {
        this.graphQl = graphQl
    }

    @Override
    String getProvider() {
        return ItemReference.GITHUB
    }

    @Override
    ItemDescription describe(ItemReference item) {
        JsonNode repository = issueRepository(item)
        JsonNode issue = repository.path("issue")
        String optedOutBecause = optOut(repository, issue)
        return new ItemDescription(ref: item.canonical, tracker: item.tracker, title: issue.path("title").asText(),
                url: issue.path("url").asText(), state: issue.path("state").asText().toLowerCase(),
                optedOut: optedOutBecause != null, optedOutBecause: optedOutBecause)
    }

    @Override
    TrackedResolution resolution(ItemReference item) {
        JsonNode issue = issueRepository(item).path("issue")
        if (issue.path("state").asText() != "CLOSED") {
            return TrackedResolution.unresolved("the issue is still open")
        }
        JsonNode closing = last(issue.path("timelineItems").path("nodes"))
        JsonNode closer = closing.path("closer")
        String closedBy = closer.path("__typename").asText("")
        switch (closedBy) {
            case "PullRequest":
                if (!closer.path("merged").asBoolean(false)) {
                    return TrackedResolution.unresolved("the pull request that closed the issue was never merged")
                }
                return resolvedBy(closer, closing)
            case "Commit":
                List<JsonNode> merged = mergedPullsIntroducing(closer)
                if (merged.size() != 1) {
                    return TrackedResolution.unresolved(merged ?
                            "the commit that closed the issue came in through more than one merged pull request" :
                            "the commit that closed the issue came in through no merged pull request")
                }
                return resolvedBy(merged[0], closing)
            case "":
                return TrackedResolution.unresolved("the issue was closed by hand, not by merging a pull request")
            default:
                return TrackedResolution.unresolved("the issue was closed by a ${closedBy}, not by merging a pull request".toString())
        }
    }

    @Override
    Contribution contribution(ContributionReference contribution) {
        JsonNode repository = publicRepository(graphQl.query(PULL_QUERY,
                [owner: contribution.owner, name: contribution.name, number: contribution.number]),
                contribution.owner, contribution.name)
        JsonNode pull = repository.path("pullRequest")
        if (!pull.isObject()) {
            throw new IllegalArgumentException("${contribution.owner}/${contribution.name} has no pull request #${contribution.number}")
        }
        JsonNode author = pull.path("author")
        return new Contribution(ref: contribution.canonical, url: pull.path("url").asText(),
                accepted: pull.path("merged").asBoolean(false), author: identity(author),
                authorLogin: author.path("login").asText(null), claims: claims(pull))
    }

    private JsonNode issueRepository(ItemReference item) {
        JsonNode repository = publicRepository(graphQl.query(ISSUE_QUERY,
                [owner: item.owner, name: item.name, number: Integer.parseInt(item.key)]), item.owner, item.name)
        if (!repository.path("issue").isObject()) {
            throw new IllegalArgumentException("${item.owner}/${item.name} has no issue #${item.key}; " +
                    "pull requests are contributions, not work items")
        }
        return repository
    }

    private static JsonNode publicRepository(JsonNode data, String owner, String name) {
        JsonNode repository = data.path("repository")
        if (!repository.isObject()) {
            throw new IllegalArgumentException("GitHub has no public repository ${owner}/${name}")
        }
        if (repository.path("isPrivate").asBoolean(false)) {
            throw new IllegalArgumentException("${owner}/${name} is private, and docket only takes work from public trackers")
        }
        return repository
    }

    private static List<JsonNode> mergedPullsIntroducing(JsonNode commit) {
        String home = commit.path("repository").path("nameWithOwner").asText("")
        List<JsonNode> merged = []
        for (JsonNode pull : commit.path("associatedPullRequests").path("nodes")) {
            if (home && pull.path("merged").asBoolean(false) &&
                    pull.path("repository").path("nameWithOwner").asText("").equalsIgnoreCase(home)) {
                merged << pull
            }
        }
        return merged
    }

    private static TrackedResolution resolvedBy(JsonNode pull, JsonNode closing) {
        ContributionReference contribution = ContributionReference.githubPull(
                pull.path("repository").path("nameWithOwner").asText(), pull.path("number").asInt())
        return TrackedResolution.resolvedBy(contribution, Instant.parse(closing.path("createdAt").asText()).toEpochMilli())
    }

    private static String optOut(JsonNode repository, JsonNode issue) {
        if (BOUNTIES_CLOSED.matcher(repository.path("optOut").path("text").asText("")).find()) {
            return "${OPT_OUT_FILE} says bounties: closed".toString()
        }
        for (JsonNode label : issue.path("labels").path("nodes")) {
            if (label.path("name").asText().equalsIgnoreCase(OPT_OUT_LABEL)) {
                return "the issue is labelled ${OPT_OUT_LABEL}".toString()
            }
        }
        return null
    }

    static boolean mentionsPayout(String body) {
        return PAYOUT_MENTION.matcher(body ?: "").find()
    }

    private static List<ClaimComment> claims(JsonNode pull) {
        List<ClaimComment> claims = []
        if (mentionsPayout(pull.path("body").asText(""))) {
            claims << claimIn(pull, pull.path("url").asText())
        }
        for (JsonNode comment : pull.path("comments").path("nodes")) {
            if (mentionsPayout(comment.path("body").asText(""))) {
                claims << claimIn(comment, comment.path("url").asText())
            }
        }
        return claims
    }

    private static ClaimComment claimIn(JsonNode content, String url) {
        String author = identity(content.path("author"))
        return new ClaimComment(url: url, body: content.path("body").asText(""), author: author,
                createdAt: Instant.parse(content.path("createdAt").asText()).toEpochMilli(),
                editedByOthers: editedByOthers(content, author))
    }

    private static boolean editedByOthers(JsonNode content, String author) {
        JsonNode lastEditedAt = content.path("lastEditedAt")
        if (lastEditedAt.isNull()) {
            return false
        }
        JsonNode edits = content.path("userContentEdits")
        JsonNode revisions = edits.path("nodes")
        if (lastEditedAt.isMissingNode() || author == null || !revisions.isArray() || revisions.size() == 0 ||
                edits.path("totalCount").asInt(Integer.MAX_VALUE) > revisions.size()) {
            return true
        }
        for (JsonNode revision : revisions) {
            if (!revision.path("deletedAt").isNull() || identity(revision.path("editor")) != author) {
                return true
            }
        }
        return false
    }

    private static String identity(JsonNode author) {
        if (author.path("__typename").asText() != "User" || !author.path("databaseId").canConvertToLong()) {
            return null
        }
        return "${ItemReference.GITHUB}:${author.path('databaseId').asLong()}".toString()
    }

    private static JsonNode last(JsonNode nodes) {
        return nodes.size() > 0 ? nodes.get(nodes.size() - 1) : MissingNode.instance
    }
}
