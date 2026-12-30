package com.trevorism.service

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.trevorism.model.ItemReference
import com.trevorism.model.NudgeOutcome
import com.trevorism.tracker.GitHubAdapter
import groovy.transform.TypeChecked
import jakarta.inject.Singleton

import java.util.regex.Matcher
import java.util.regex.Pattern

@Singleton
@TypeChecked
class GitHubWebhook {

    private static final ObjectMapper MAPPER = new ObjectMapper()
    private static final Pattern FULL_NAME = ~/(?i)^([a-z0-9][a-z0-9-]{0,38})\/([a-z0-9._-]{1,100})$/

    private final Nudges nudges

    GitHubWebhook(Nudges nudges) {
        this.nudges = nudges
    }

    NudgeOutcome deliver(String event, String payload) {
        if (event == "ping") {
            return NudgeOutcome.quiet(null, "pong")
        }
        JsonNode delivery = parse(payload)
        String tracker = trackerOf(delivery)
        String action = delivery.path("action").asText("")
        String cause = causeOf(event, action, delivery)
        if (!cause) {
            return NudgeOutcome.quiet(tracker, "${event}.${action} cannot change whether anything resolved or who claimed it")
        }
        return nudges.nudge(tracker, cause)
    }

    static String causeOf(String event, String action, JsonNode delivery) {
        switch (event) {
            case "issues":
                return action in ["closed", "reopened"] ? "github:issues.${action}".toString() : null
            case "pull_request":
                if (action == "closed") {
                    return delivery.path("pull_request").path("merged").asBoolean(false) ? "github:pull_request.merged" : null
                }
                return action == "edited" && GitHubAdapter.mentionsPayout(delivery.path("pull_request").path("body").asText("")) ?
                        "github:claim.posted" : null
            case "issue_comment":
                return action in ["created", "edited"] && delivery.path("issue").has("pull_request") &&
                        GitHubAdapter.mentionsPayout(delivery.path("comment").path("body").asText("")) ?
                        "github:claim.posted" : null
            default:
                return null
        }
    }

    private static String trackerOf(JsonNode delivery) {
        String fullName = delivery.path("repository").path("full_name").asText("")
        Matcher repository = FULL_NAME.matcher(fullName)
        if (!repository.matches() || repository.group(2) in [".", ".."]) {
            throw new IllegalArgumentException("The delivery names no repository docket could track: '${fullName}'")
        }
        return "${ItemReference.GITHUB}:${fullName.toLowerCase()}".toString()
    }

    private static JsonNode parse(String payload) {
        JsonNode delivery
        try {
            delivery = MAPPER.readTree(payload ?: "")
        } catch (Exception e) {
            throw new IllegalArgumentException("The delivery is not JSON; set the webhook's content type to application/json")
        }
        if (!delivery?.isObject()) {
            throw new IllegalArgumentException("The delivery is not a JSON object; set the webhook's content type to application/json")
        }
        return delivery
    }
}
