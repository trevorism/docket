package com.trevorism.model

import io.micronaut.core.annotation.Introspected
import io.swagger.v3.oas.annotations.media.Schema

@Introspected
@Schema(description = "A work item to put on the docket")
class RegisterRequest {

    @Schema(description = "A provider-qualified reference or a GitHub issue URL", example = "github:trevorism/attest#42")
    String ref
}
