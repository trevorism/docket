package com.trevorism.model

import io.micronaut.core.annotation.Introspected
import io.swagger.v3.oas.annotations.media.Schema

@Introspected
@Schema(description = "What a tracker's webhook delivery led docket to do")
class NudgeOutcome {

    @Schema(description = "The tracker the delivery came from, when it named one", example = "github:trevorism/attest")
    String tracker
    @Schema(description = "Registered items on that tracker that attest was asked to look at again")
    List<String> itemIds = []
    @Schema(description = "Whether a workResolved event went out")
    boolean sent
    String outcome

    static NudgeOutcome quiet(String tracker, String outcome) {
        return new NudgeOutcome(tracker: tracker, outcome: outcome)
    }
}
