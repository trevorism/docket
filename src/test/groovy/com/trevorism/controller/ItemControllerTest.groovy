package com.trevorism.controller

import com.trevorism.model.ItemDescription
import com.trevorism.model.RegisterRequest
import com.trevorism.model.Resolution
import com.trevorism.service.Docket
import org.junit.jupiter.api.Test

import static org.junit.jupiter.api.Assertions.assertEquals
import static org.junit.jupiter.api.Assertions.assertNull

class ItemControllerTest {

    static class RecordingDocket extends Docket {
        final List<String> calls = []

        RecordingDocket() {
            super([], [], null)
        }

        @Override
        ItemDescription describe(String ref) {
            calls << "describe ${ref}".toString()
            return new ItemDescription(ref: ref)
        }

        @Override
        ItemDescription register(String ref) {
            calls << "register ${ref}".toString()
            return new ItemDescription(ref: ref, id: "1")
        }

        @Override
        ItemDescription describeRegistered(String id) {
            calls << "describeRegistered ${id}".toString()
            return id == "1" ? new ItemDescription(id: id) : null
        }

        @Override
        Resolution resolution(String id) {
            calls << "resolution ${id}".toString()
            return id == "1" ? new Resolution(itemId: id) : null
        }
    }

    RecordingDocket docket = new RecordingDocket()
    ItemController controller = new ItemController(docket)

    @Test
    void describingPassesTheReferenceThrough() {
        assertEquals("github:trevorism/attest#42", controller.describe("github:trevorism/attest#42").ref)
        assertEquals(["describe github:trevorism/attest#42"], docket.calls)
    }

    @Test
    void registeringPassesTheRequestedReferenceThrough() {
        assertEquals("1", controller.register(new RegisterRequest(ref: "github:trevorism/attest#42")).id)
        assertEquals(["register github:trevorism/attest#42"], docket.calls)
    }

    @Test
    void registeringWithoutABodyLetsDocketExplainWhatIsMissing() {
        controller.register(null)

        assertEquals(["register null"], docket.calls)
    }

    @Test
    void anUnknownIdComesBackEmptySoTheRouteAnswers404() {
        assertEquals("1", controller.item("1").id)
        assertNull(controller.item("2"))
        assertEquals("1", controller.resolution("1").itemId)
        assertNull(controller.resolution("2"))
    }
}
