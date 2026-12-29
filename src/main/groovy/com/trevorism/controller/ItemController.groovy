package com.trevorism.controller

import com.trevorism.model.ItemDescription
import com.trevorism.model.RegisterRequest
import com.trevorism.model.Resolution
import com.trevorism.secure.Permissions
import com.trevorism.secure.Roles
import com.trevorism.secure.Secure
import com.trevorism.service.Docket
import io.micronaut.http.MediaType
import io.micronaut.http.annotation.Body
import io.micronaut.http.annotation.Controller
import io.micronaut.http.annotation.Get
import io.micronaut.http.annotation.Post
import io.micronaut.http.annotation.QueryValue
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag

@Controller("/api/item")
class ItemController {

    private final Docket docket

    ItemController(Docket docket) {
        this.docket = docket
    }

    @Tag(name = "Item Operations")
    @Operation(summary = "A work item as its tracker shows it now, whether it takes bounties, and its docket id once it has one")
    @Get(produces = MediaType.APPLICATION_JSON)
    ItemDescription describe(@QueryValue String ref) {
        return docket.describe(ref)
    }

    @Tag(name = "Item Operations")
    @Operation(summary = "Put an open work item on the docket so bounties can be locked against it; its feed is work:<id> **Secure")
    @Secure(value = Roles.USER, permissions = Permissions.CREATE)
    @Post(produces = MediaType.APPLICATION_JSON, consumes = MediaType.APPLICATION_JSON)
    ItemDescription register(@Body RegisterRequest request) {
        return docket.register(request?.ref)
    }

    @Tag(name = "Item Operations")
    @Operation(summary = "A registered work item as its tracker shows it now")
    @Get(value = "/{id}", produces = MediaType.APPLICATION_JSON)
    ItemDescription item(String id) {
        return docket.describeRegistered(id)
    }

    @Tag(name = "Item Operations")
    @Operation(summary = "Whether a registered work item has resolved, by which contribution, and the payout claims posted on it")
    @Get(value = "/{id}/resolution", produces = MediaType.APPLICATION_JSON)
    Resolution resolution(String id) {
        return docket.resolution(id)
    }
}
