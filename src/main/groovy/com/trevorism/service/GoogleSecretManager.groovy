package com.trevorism.service

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import groovy.transform.TypeChecked
import jakarta.inject.Singleton

import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.time.Duration

@Singleton
@TypeChecked
class GoogleSecretManager {

    static final String METADATA_TOKEN_URL =
            "http://metadata.google.internal/computeMetadata/v1/instance/service-accounts/default/token"
    static final String SECRET_MANAGER_HOST = "https://secretmanager.googleapis.com/v1"
    static final Duration TIMEOUT = Duration.ofSeconds(10)

    private static final ObjectMapper MAPPER = new ObjectMapper()

    String read(String resource) {
        String answer = fetch("${SECRET_MANAGER_HOST}/${resource}:access",
                ["Authorization": "Bearer ${accessToken()}".toString()], "the secret ${resource}")
        String encoded = field(answer, "payload", "data")
        if (!encoded) {
            throw new IllegalStateException("Secret Manager returned no payload for ${resource}")
        }
        return new String(Base64.decoder.decode(encoded), StandardCharsets.UTF_8).trim()
    }

    protected String accessToken() {
        String token = field(fetch(METADATA_TOKEN_URL, ["Metadata-Flavor": "Google"],
                "an access token from the instance metadata server"), "access_token")
        if (!token) {
            throw new IllegalStateException("The metadata server returned no access token")
        }
        return token
    }

    private static String field(String json, String... path) {
        JsonNode node
        try {
            node = MAPPER.readTree(json)
        } catch (Exception e) {
            throw new IllegalStateException("Google answered with something that is not JSON: ${e.message}", e)
        }
        for (String step : path) {
            node = node?.get(step)
        }
        return node?.isTextual() ? node.textValue() : null
    }

    protected String fetch(String url, Map<String, String> headers, String what) {
        HttpResponse<String> response
        try {
            HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(url)).timeout(TIMEOUT).GET()
            headers.each { String name, String value -> request.header(name, value) }
            response = client().send(request.build(), HttpResponse.BodyHandlers.ofString())
        } catch (Exception e) {
            throw new IllegalStateException("Could not read ${what}: ${e.message}; outside Google Cloud there is " +
                    "no metadata server, so set docket.github.token to run docket there", e)
        }
        if (response.statusCode() >= 300) {
            throw new IllegalStateException(
                    "Could not read ${what}: the server answered ${response.statusCode()}; " +
                            "check that this service's account has roles/secretmanager.secretAccessor")
        }
        return response.body()
    }

    protected HttpClient client() {
        return HttpClient.newBuilder().connectTimeout(TIMEOUT).build()
    }
}
