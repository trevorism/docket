package com.trevorism.model

import io.micronaut.core.annotation.Introspected
import io.swagger.v3.oas.annotations.media.Schema

@Introspected
@Schema(description = "Which network's bounties to remind about")
class ReminderRequest {

    @Schema(description = "The Cardano network the bounties are locked on", example = "preprod")
    String network
}
