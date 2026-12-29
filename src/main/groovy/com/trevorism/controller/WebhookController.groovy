package com.trevorism.controller

import com.trevorism.model.NudgeOutcome
import com.trevorism.service.GitHubWebhook
import io.micronaut.http.MediaType
import io.micronaut.http.annotation.Body
import io.micronaut.http.annotation.Controller
import io.micronaut.http.annotation.Header
import io.micronaut.http.annotation.Post
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag

@Controller("/api/webhook")
class WebhookController {

    private final GitHubWebhook webhooks

    WebhookController(GitHubWebhook webhooks) {
        this.webhooks = webhooks
    }

    @Tag(name = "Webhook Operations")
    @Operation(summary = "Where maintainers of a public repository may point a GitHub webhook (content type application/json; "
            + "issues, pull requests and issue comments). Open on purpose: a delivery is only a hint to look again, so a "
            + "forged one costs a lookup and can never resolve anything")
    @Post(value = "/github", consumes = MediaType.APPLICATION_JSON, produces = MediaType.APPLICATION_JSON)
    NudgeOutcome github(@Header("X-GitHub-Event") String event, @Body String payload) {
        return webhooks.deliver(event, payload)
    }
}
