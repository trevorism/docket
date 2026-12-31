package com.trevorism.tracker

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import com.trevorism.service.GoogleSecretManager
import org.junit.jupiter.api.Test

import java.nio.charset.StandardCharsets

import static org.junit.jupiter.api.Assertions.assertEquals
import static org.junit.jupiter.api.Assertions.assertThrows
import static org.junit.jupiter.api.Assertions.assertTrue

class GitHubGraphQlTest {

    static final ObjectMapper MAPPER = new ObjectMapper()
    static final String SECRET = "projects/trevorism-keys/secrets/docket-github-token/versions/latest"

    static class CountingSecrets extends GoogleSecretManager {
        final List<String> tokens
        int reads = 0

        CountingSecrets(String... tokens) {
            this.tokens = tokens.toList()
        }

        @Override
        String read(String resource) {
            assertEquals(SECRET, resource)
            return tokens[Math.min(reads++, tokens.size() - 1)]
        }
    }

    static class CannedGraphQl extends GitHubGraphQl {
        final String answer
        final List<String> requests = []
        final List<String> tokens = []

        CannedGraphQl(String answer, String configuredToken = "configured", GoogleSecretManager secrets = null) {
            super("https://graphql.invalid", configuredToken, SECRET, secrets)
            this.answer = answer
        }

        @Override
        protected String post(String request, String token) {
            requests << request
            tokens << token
            return answer
        }
    }

    static class RecordedExchange {
        Map<String, String> headers = [:]
        String body
    }

    static HttpServer answering(List<Integer> statuses, String body, List<RecordedExchange> exchanges) {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { HttpExchange exchange ->
            RecordedExchange recorded = new RecordedExchange(body: exchange.requestBody.text)
            exchange.requestHeaders.each { String name, List<String> values -> recorded.headers[name.toLowerCase()] = values[0] }
            exchanges << recorded
            int status = statuses[Math.min(exchanges.size() - 1, statuses.size() - 1)]
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8)
            exchange.sendResponseHeaders(status, bytes.length)
            exchange.responseBody.withStream { OutputStream out -> out.write(bytes) }
        }
        server.start()
        return server
    }

    static String urlOf(HttpServer server) {
        return "http://127.0.0.1:${server.address.port}/graphql"
    }

    @Test
    void theDataOfAnAnswerIsHandedBack() {
        JsonNode data = new CannedGraphQl('{"data":{"repository":{"isPrivate":false}}}').query("{ q }", [:])

        assertEquals(false, data.path("repository").path("isPrivate").asBoolean(true))
    }

    @Test
    void notFoundErrorsLeaveTheirNullsForTheCallerToExplain() {
        JsonNode data = new CannedGraphQl('{"data":{"repository":null},"errors":[{"type":"NOT_FOUND",' +
                '"path":["repository"],"message":"Could not resolve to a Repository with the name \'x/y\'."}]}')
                .query("{ q }", [:])

        assertTrue(data.path("repository").isNull())
    }

    @Test
    void anyOtherErrorFailsTheQueryAndQuotesGitHub() {
        IllegalStateException thrown = assertThrows(IllegalStateException) {
            new CannedGraphQl('{"data":null,"errors":[{"type":"NOT_FOUND","message":"gone"},' +
                    '{"type":"RATE_LIMITED","message":"API rate limit exceeded"}]}').query("{ q }", [:])
        }
        assertTrue(thrown.message.contains("API rate limit exceeded"), thrown.message)
    }

    @Test
    void anAnswerWithoutDataIsAFailure() {
        assertThrows(IllegalStateException) { new CannedGraphQl('{"message":"Bad credentials"}').query("{ q }", [:]) }
        assertThrows(IllegalStateException) { new CannedGraphQl('').query("{ q }", [:]) }
    }

    @Test
    void anAnswerThatIsNotJsonIsAFailure() {
        IllegalStateException thrown = assertThrows(IllegalStateException) {
            new CannedGraphQl('<html>unicorn</html>').query("{ q }", [:])
        }
        assertTrue(thrown.message.contains("not JSON"), thrown.message)
    }

    @Test
    void theRequestCarriesTheDocumentAndItsVariables() {
        CannedGraphQl graphQl = new CannedGraphQl('{"data":{}}')
        graphQl.query('query($n: Int!) { x }', [owner: "trevorism", number: 42])

        JsonNode request = MAPPER.readTree(graphQl.requests[0])
        assertEquals('query($n: Int!) { x }', request.path("query").asText())
        assertEquals("trevorism", request.path("variables").path("owner").asText())
        assertEquals(42, request.path("variables").path("number").asInt())
    }

    @Test
    void aConfiguredTokenIsUsedWithoutAskingSecretManager() {
        CountingSecrets secrets = new CountingSecrets("from-the-secret")
        CannedGraphQl graphQl = new CannedGraphQl('{"data":{}}', "configured", secrets)
        graphQl.query("{ q }", [:])

        assertEquals(["configured"], graphQl.tokens)
        assertEquals(0, secrets.reads)
    }

    @Test
    void withoutAConfiguredTokenTheSecretIsReadOnceAndKept() {
        CountingSecrets secrets = new CountingSecrets("from-the-secret")
        CannedGraphQl graphQl = new CannedGraphQl('{"data":{}}', "", secrets)
        graphQl.query("{ q }", [:])
        graphQl.query("{ q }", [:])

        assertEquals(["from-the-secret", "from-the-secret"], graphQl.tokens)
        assertEquals(1, secrets.reads)
    }

    @Test
    void theTokenTravelsAsABearerCredentialAlongsideAUserAgent() {
        List<RecordedExchange> exchanges = []
        HttpServer server = answering([200], '{"data":{"ok":true}}', exchanges)
        try {
            JsonNode data = new GitHubGraphQl(urlOf(server), "t0ken", SECRET, null).query("{ ok }", [:])

            assertTrue(data.path("ok").asBoolean())
            assertEquals("bearer t0ken", exchanges[0].headers["authorization"])
            assertEquals("trevorism-docket", exchanges[0].headers["user-agent"])
            assertEquals("{ ok }", MAPPER.readTree(exchanges[0].body).path("query").asText())
        } finally {
            server.stop(0)
        }
    }

    @Test
    void aRefusedTokenIsForgottenSoTheNextQueryRereadsTheSecret() {
        List<RecordedExchange> exchanges = []
        HttpServer server = answering([401, 200], '{"data":{}}', exchanges)
        CountingSecrets secrets = new CountingSecrets("revoked", "rotated")
        try {
            GitHubGraphQl graphQl = new GitHubGraphQl(urlOf(server), "", SECRET, secrets)
            IllegalStateException thrown = assertThrows(IllegalStateException) { graphQl.query("{ q }", [:]) }
            assertTrue(thrown.message.contains("401"), thrown.message)
            assertTrue(thrown.message.contains(SECRET), "a refusal names which token to replace: ${thrown.message}")
            assertTrue(!thrown.message.contains("revoked"), "the token must never appear in an error")

            graphQl.query("{ q }", [:])

            assertEquals(2, secrets.reads)
            assertEquals("bearer rotated", exchanges[1].headers["authorization"])
        } finally {
            server.stop(0)
        }
    }

    @Test
    void aRefusedConfiguredTokenIsCalledThat() {
        HttpServer server = answering([401], '{"message":"Bad credentials"}', [])
        try {
            IllegalStateException thrown = assertThrows(IllegalStateException) {
                new GitHubGraphQl(urlOf(server), "t0ken", SECRET, null).query("{ q }", [:])
            }
            assertTrue(thrown.message.contains("configured token"), thrown.message)
            assertTrue(!thrown.message.contains("t0ken"), "the token must never appear in an error")
        } finally {
            server.stop(0)
        }
    }

    @Test
    void aFailedAnswerQuotesGitHubsExplanation() {
        HttpServer server = answering([403], '{"message":"You have exceeded a secondary rate limit"}', [])
        try {
            IllegalStateException thrown = assertThrows(IllegalStateException) {
                new GitHubGraphQl(urlOf(server), "t0ken", SECRET, null).query("{ q }", [:])
            }
            assertTrue(thrown.message.contains("403"), thrown.message)
            assertTrue(thrown.message.contains("secondary rate limit"), thrown.message)
        } finally {
            server.stop(0)
        }
    }

    @Test
    void aLongFailureIsQuotedOnlyInPart() {
        HttpServer server = answering([502], "x" * 5000, [])
        try {
            IllegalStateException thrown = assertThrows(IllegalStateException) {
                new GitHubGraphQl(urlOf(server), "t0ken", SECRET, null).query("{ q }", [:])
            }
            assertTrue(thrown.message.length() < GitHubGraphQl.QUOTED_ANSWER_LIMIT + 100, "${thrown.message.length()}")
        } finally {
            server.stop(0)
        }
    }

    @Test
    void anUnreachableGitHubSaysSo() {
        IllegalStateException thrown = assertThrows(IllegalStateException) {
            new GitHubGraphQl("http://127.0.0.1:1/graphql", "t0ken", SECRET, null).query("{ q }", [:])
        }
        assertTrue(thrown.message.contains("Could not reach GitHub"), thrown.message)
    }
}
