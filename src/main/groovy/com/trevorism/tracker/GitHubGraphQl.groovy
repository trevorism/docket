package com.trevorism.tracker

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.trevorism.service.GoogleSecretManager
import groovy.transform.TypeChecked
import io.micronaut.context.annotation.Value
import jakarta.inject.Singleton

import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

@Singleton
@TypeChecked
class GitHubGraphQl {

    static final Duration TIMEOUT = Duration.ofSeconds(15)
    static final int QUOTED_ANSWER_LIMIT = 300

    private static final ObjectMapper MAPPER = new ObjectMapper()

    private final String url
    private final String configuredToken
    private final String tokenSecret
    private final GoogleSecretManager secrets
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(TIMEOUT).build()
    private volatile String heldToken

    GitHubGraphQl(@Value('${docket.github.graphql-url}') String url,
                  @Value('${docket.github.token:}') String configuredToken,
                  @Value('${docket.github.token-secret}') String tokenSecret,
                  GoogleSecretManager secrets) {
        this.url = url
        this.configuredToken = configuredToken
        this.tokenSecret = tokenSecret
        this.secrets = secrets
    }

    JsonNode query(String document, Map<String, ?> variables) {
        JsonNode answer = parse(post(MAPPER.writeValueAsString([query: document, variables: variables]), token()))
        List<String> refusals = []
        for (JsonNode error : answer.path("errors")) {
            if (error.path("type").asText() != "NOT_FOUND") {
                refusals << error.path("message").asText("an unexplained error")
            }
        }
        if (refusals) {
            throw new IllegalStateException("GitHub could not answer: ${refusals.join('; ')}")
        }
        JsonNode data = answer.path("data")
        if (!data.isObject()) {
            throw new IllegalStateException("GitHub answered without any data")
        }
        return data
    }

    protected String post(String request, String token) {
        HttpResponse<String> response
        try {
            response = client.send(HttpRequest.newBuilder(URI.create(url)).timeout(TIMEOUT)
                    .header("Authorization", "bearer ${token}".toString())
                    .header("Content-Type", "application/json")
                    .header("User-Agent", "trevorism-docket")
                    .POST(HttpRequest.BodyPublishers.ofString(request))
                    .build(), HttpResponse.BodyHandlers.ofString())
        } catch (Exception e) {
            throw new IllegalStateException("Could not reach GitHub: ${e.message}", e)
        }
        int status = response.statusCode()
        if (status == 401) {
            heldToken = null
            throw new IllegalStateException("GitHub refused ${tokenSource()} (401); replace it with a valid one")
        }
        if (status >= 300) {
            throw new IllegalStateException("GitHub answered ${status}: ${quoted(response.body())}")
        }
        return response.body()
    }

    private String token() {
        if (configuredToken) {
            return configuredToken
        }
        String token = heldToken
        if (!token) {
            token = secrets.read(tokenSecret)
            heldToken = token
        }
        return token
    }

    private String tokenSource() {
        return configuredToken ? "the configured token" : "the token in ${tokenSecret}".toString()
    }

    private static JsonNode parse(String answer) {
        try {
            return MAPPER.readTree(answer)
        } catch (Exception e) {
            throw new IllegalStateException("GitHub answered with something that is not JSON: ${e.message}", e)
        }
    }

    private static String quoted(String answer) {
        String text = answer ?: ""
        return text.length() > QUOTED_ANSWER_LIMIT ? "${text.substring(0, QUOTED_ANSWER_LIMIT)}..." : text
    }
}
