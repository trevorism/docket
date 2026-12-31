package com.trevorism.model

import io.micronaut.core.annotation.Introspected
import io.swagger.v3.oas.annotations.media.Schema

@Introspected
@Schema(description = "Whether docket reminded the author of a resolving contribution to claim the bounty waiting on it")
class Reminder {

    String itemId
    @Schema(description = "The contribution whose author the reminder is for", example = "github:trevorism/attest/pull/57")
    String contribution
    @Schema(description = "Whether docket posted the reminder on this call")
    boolean posted
    @Schema(description = "The reminder comment, once there is one")
    String commentUrl
    @Schema(description = "Why docket did not post, when it did not")
    String skippedBecause

    static Reminder skipped(String itemId, String contribution, String because) {
        return new Reminder(itemId: itemId, contribution: contribution, skippedBecause: because)
    }
}
