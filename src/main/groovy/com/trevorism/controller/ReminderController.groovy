package com.trevorism.controller

import com.trevorism.model.Reminder
import com.trevorism.model.ReminderRequest
import com.trevorism.secure.Permissions
import com.trevorism.secure.Roles
import com.trevorism.secure.Secure
import com.trevorism.service.Reminders
import io.micronaut.http.MediaType
import io.micronaut.http.annotation.Body
import io.micronaut.http.annotation.Controller
import io.micronaut.http.annotation.Post
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag

@Controller("/api/item")
class ReminderController {

    private final Reminders reminders

    ReminderController(Reminders reminders) {
        this.reminders = reminders
    }

    @Tag(name = "Item Operations")
    @Operation(summary = "Ask the author of the contribution that resolved an item, in one comment ever, to post the payout " +
            "line a waiting bounty needs **Secure")
    @Secure(value = Roles.USER, permissions = Permissions.EXECUTE)
    @Post(value = "/{id}/reminder", produces = MediaType.APPLICATION_JSON, consumes = MediaType.APPLICATION_JSON)
    Reminder remind(String id, @Body ReminderRequest request) {
        return reminders.remind(id, request?.network)
    }
}
