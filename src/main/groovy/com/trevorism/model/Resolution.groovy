package com.trevorism.model

import io.micronaut.core.annotation.Introspected
import io.swagger.v3.oas.annotations.media.Schema

@Introspected
@Schema(description = "Whether a work item has been resolved, and by which contribution")
class Resolution {

    @Schema(description = "Registry id; the item's feed is work:<itemId>")
    String itemId
    String ref
    boolean resolved
    @Schema(description = "When the item resolved, in epoch milliseconds; a bounty locked later cannot pay on it")
    Long resolvedAt
    @Schema(description = "Why the item does not count as resolved, when it does not")
    String unresolvedBecause
    @Schema(description = "The contribution that closed the item, whether or not it counts")
    Contribution contribution
}
