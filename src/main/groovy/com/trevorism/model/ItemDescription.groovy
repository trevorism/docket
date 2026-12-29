package com.trevorism.model

import io.micronaut.core.annotation.Introspected
import io.swagger.v3.oas.annotations.media.Schema

@Introspected
@Schema(description = "A work item as its tracker shows it now")
class ItemDescription {

    @Schema(description = "Registry id, once a bounty has been locked against the item; its feed is work:<id>")
    String id
    @Schema(description = "Canonical, provider-qualified reference", example = "github:trevorism/attest#42")
    String ref
    @Schema(description = "The tracker the item belongs to", example = "github:trevorism/attest")
    String tracker
    String title
    String url
    @Schema(description = "open or closed, as the tracker reports it")
    String state
    @Schema(description = "Whether the project or the item refuses bounties")
    boolean optedOut
    @Schema(description = "How the maintainers opted out, when they have")
    String optedOutBecause
}
