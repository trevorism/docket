package com.trevorism.model

import io.micronaut.core.annotation.Introspected
import io.swagger.v3.oas.annotations.media.Schema

@Introspected
@Schema(description = "The contribution that resolved a work item, and the payout claims posted on it")
class Contribution {

    @Schema(description = "Provider-qualified reference", example = "github:trevorism/attest/pull/57")
    String ref
    String url
    @Schema(description = "Whether the maintainers accepted it; on GitHub, whether it was merged")
    boolean accepted
    @Schema(description = "Its author by immutable account id, or null when no person authored it",
            example = "github:583231")
    String author
    @Schema(description = "The author's current display name; never used to identify them")
    String authorLogin
    @Schema(description = "Its description and comments, oldest first, wherever they mention a payout address; attest decides which "
            + "claim is valid")
    List<ClaimComment> claims = []
}
