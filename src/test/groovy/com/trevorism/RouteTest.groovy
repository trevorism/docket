package com.trevorism

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import io.micronaut.context.ApplicationContext
import io.micronaut.runtime.server.EmbeddedServer
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse

import static org.junit.jupiter.api.Assertions.assertEquals
import static org.junit.jupiter.api.Assertions.assertTrue

class RouteTest {

    static final ObjectMapper MAPPER = new ObjectMapper()
    static EmbeddedServer server
    static HttpClient client = HttpClient.newHttpClient()

    @BeforeAll
    static void start() {
        server = ApplicationContext.run(EmbeddedServer, ["micronaut.server.http-to-https-redirect": false,
                                                         "docket.github.token"                    : "never-used"])
    }

    @AfterAll
    static void stop() {
        server?.close()
    }

    static HttpResponse<String> send(HttpRequest.Builder request) {
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString())
    }

    static HttpRequest.Builder to(String path) {
        return HttpRequest.newBuilder(URI.create("${server.URL}${path}"))
    }

    @Test
    void aMalformedReferenceIsABadRequestThatSaysWhatWouldWork() {
        HttpResponse<String> response = send(to("/api/item?ref=trevorism%2Fattest%2342").GET())

        assertEquals(400, response.statusCode(), response.body())
        assertTrue(MAPPER.readTree(response.body()).path("message").asText().contains("github:owner/repo#42"), response.body())
    }

    @Test
    void somethingThatIsNotAnIdIsABadRequest() {
        HttpResponse<String> response = send(to("/api/item/not-an-id/resolution").GET())

        assertEquals(400, response.statusCode(), response.body())
    }

    @Test
    void registeringWithoutATokenIsRefused() {
        HttpResponse<String> response = send(to("/api/item").header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString('{"ref":"github:trevorism/attest#42"}')))

        assertTrue(response.statusCode() in [401, 403], "${response.statusCode()}: ${response.body()}")
    }

    @Test
    void askingForAReminderWithoutATokenIsRefused() {
        HttpResponse<String> response = send(to("/api/item/917267905328938830/reminder").header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString('{"network":"preprod"}')))

        assertTrue(response.statusCode() in [401, 403], "${response.statusCode()}: ${response.body()}")
    }

    @Test
    void aGitHubPingIsAnsweredWithoutAToken() {
        HttpResponse<String> response = send(to("/api/webhook/github").header("Content-Type", "application/json")
                .header("X-GitHub-Event", "ping").POST(HttpRequest.BodyPublishers.ofString('{"zen":"Keep it logically awesome."}')))

        assertEquals(200, response.statusCode(), response.body())
        JsonNode outcome = MAPPER.readTree(response.body())
        assertEquals("pong", outcome.path("outcome").asText())
        assertEquals(false, outcome.path("sent").asBoolean(true))
    }

    @Test
    void aDeliveryWithoutItsEventHeaderIsABadRequest() {
        HttpResponse<String> response = send(to("/api/webhook/github").header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString('{}')))

        assertEquals(400, response.statusCode(), response.body())
    }

    @Test
    void anIrrelevantDeliveryIsAcknowledgedWithoutLookingAnythingUp() {
        HttpResponse<String> response = send(to("/api/webhook/github").header("Content-Type", "application/json")
                .header("X-GitHub-Event", "issues")
                .POST(HttpRequest.BodyPublishers.ofString('{"action":"labeled","repository":{"full_name":"trevorism/attest"}}')))

        assertEquals(200, response.statusCode(), response.body())
        assertEquals("github:trevorism/attest", MAPPER.readTree(response.body()).path("tracker").asText())
    }
}
