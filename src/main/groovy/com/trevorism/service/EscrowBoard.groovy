package com.trevorism.service

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.trevorism.model.LockedBounty
import groovy.transform.TypeChecked
import io.micronaut.context.annotation.Value
import jakarta.inject.Singleton

import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.regex.Pattern

@Singleton
@TypeChecked
class EscrowBoard {

    static final Duration TIMEOUT = Duration.ofSeconds(30)
    static final String REQUIRED_OUTCOME = "resolved"

    private static final Pattern NETWORK = ~/^[a-z]{1,20}$/
    private static final ObjectMapper MAPPER = new ObjectMapper()

    private final String url
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(TIMEOUT).build()

    EscrowBoard(@Value('${docket.escrow-url}') String url) {
        this.url = url
    }

    static String checkedNetwork(String network) {
        if (!NETWORK.matcher(network ?: "").matches()) {
            throw new IllegalArgumentException("'${network}' is not a Cardano network name such as preprod")
        }
        return network
    }

    String getUrl() {
        return url
    }

    List<LockedBounty> lockedOn(String itemId, String network) {
        JsonNode open = parse(fetch("${url}/api/bounty?network=${checkedNetwork(network)}".toString()))
        if (!open.isArray()) {
            throw new IllegalStateException("escrow answered with something that is not a list of bounties")
        }
        String feed = "work:${itemId}".toString()
        List<LockedBounty> locked = []
        for (JsonNode bounty : open) {
            if (bounty.path("feedName").asText() == feed && bounty.path("required").asText() == REQUIRED_OUTCOME) {
                locked << new LockedBounty(txHash: bounty.path("utxo").path("txHash").asText(),
                        outputIndex: bounty.path("utxo").path("outputIndex").asInt(),
                        lovelace: new BigInteger(bounty.path("lovelace").asText("0")),
                        deadline: bounty.path("deadline").asLong(), openedAt: bounty.path("openedAt").asLong(),
                        expired: bounty.path("expired").asBoolean(false))
            }
        }
        return locked
    }

    protected String fetch(String address) {
        HttpResponse<String> response
        try {
            response = client.send(HttpRequest.newBuilder(URI.create(address)).timeout(TIMEOUT)
                    .header("Accept", "application/json").GET().build(), HttpResponse.BodyHandlers.ofString())
        } catch (Exception e) {
            throw new IllegalStateException("Could not reach escrow: ${e.message}", e)
        }
        if (response.statusCode() >= 300) {
            throw new IllegalStateException("escrow answered ${response.statusCode()} when asked for its bounties")
        }
        return response.body()
    }

    private static JsonNode parse(String answer) {
        try {
            return MAPPER.readTree(answer ?: "")
        } catch (Exception e) {
            throw new IllegalStateException("escrow answered with something that is not JSON: ${e.message}", e)
        }
    }
}
