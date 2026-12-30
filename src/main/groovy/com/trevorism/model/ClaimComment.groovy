package com.trevorism.model

import io.micronaut.core.annotation.Introspected
import io.swagger.v3.oas.annotations.media.Schema

@Introspected
@Schema(description = "A contribution's description, or a comment on it, that mentions a payout address; attest decides "
        + "whether it is a payout claim")
class ClaimComment {

    String url
    String body
    @Schema(description = "Its author by immutable account id, or null when no person wrote it")
    String author
    @Schema(description = "When it was posted, in epoch milliseconds; a description counts from when its contribution was "
            + "opened, so any comment outranks it")
    long createdAt
    @Schema(description = "Whether anyone but its author has changed it, or its edit history cannot show otherwise; such a "
            + "claim is never honoured")
    boolean editedByOthers
}
