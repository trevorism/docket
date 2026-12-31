package com.trevorism.service

import com.trevorism.model.DocketItem
import com.trevorism.model.ItemReference
import org.junit.jupiter.api.Test

import static org.junit.jupiter.api.Assertions.assertEquals
import static org.junit.jupiter.api.Assertions.assertNotEquals
import static org.junit.jupiter.api.Assertions.assertNotNull
import static org.junit.jupiter.api.Assertions.assertNull
import static org.junit.jupiter.api.Assertions.assertThrows
import static org.junit.jupiter.api.Assertions.assertTrue

class ItemRegistryTest {

    static final ItemReference ATTEST_42 = ItemReference.parse("github:trevorism/attest#42")
    static final ItemReference ATTEST_43 = ItemReference.parse("github:trevorism/attest#43")
    static final ItemReference ESCROW_1 = ItemReference.parse("github:trevorism/escrow#1")

    InMemoryItems items = new InMemoryItems()
    ItemRegistry registry = new ItemRegistry(items)

    @Test
    void theIdIsPinnedBecauseFeedsOnChainAreNamedByIt() {
        assertEquals("917267905328938830", ItemRegistry.idOf(ATTEST_42))
    }

    @Test
    void everyWayOfWritingAnItemGivesItTheSameId() {
        assertEquals(ItemRegistry.idOf(ATTEST_42),
                ItemRegistry.idOf(ItemReference.parse("https://github.com/Trevorism/Attest/issues/42")))
    }

    @Test
    void differentItemsGetDifferentIds() {
        assertNotEquals(ItemRegistry.idOf(ATTEST_42), ItemRegistry.idOf(ATTEST_43))
        assertNotEquals(ItemRegistry.idOf(ATTEST_42), ItemRegistry.idOf(ESCROW_1))
    }

    @Test
    void anIdFitsInAFeedNameUnderTheThirtyTwoByteAssetNameLimit() {
        (1..200).each { int number ->
            String id = ItemRegistry.idOf(ItemReference.parse("github:some-organisation/some-repository#${number}"))
            assertTrue(id ==~ /[1-9][0-9]{0,18}/, id)
            assertTrue("work:${id}".getBytes("UTF-8").length <= 32, id)
        }
    }

    @Test
    void registeringStoresTheItemUnderTheIdItsReferenceHashesTo() {
        DocketItem registered = registry.register(ATTEST_42)

        DocketItem stored = items.stored[ItemRegistry.idOf(ATTEST_42)]
        assertEquals(registered.id, stored.id)
        assertEquals("github:trevorism/attest#42", stored.ref)
        assertEquals("github:trevorism/attest", stored.tracker)
        assertEquals("github", stored.provider)
        assertNotNull(stored.dateRegistered)
    }

    @Test
    void registeringTwiceStoresOnce() {
        String first = registry.register(ATTEST_42).id
        String second = registry.register(ATTEST_42).id

        assertEquals(first, second)
        assertEquals(1, items.creations)
    }

    @Test
    void anUnregisteredItemIsNotFound() {
        assertNull(registry.find(ATTEST_42))
        assertNull(registry.get(ItemRegistry.idOf(ATTEST_42)))
    }

    @Test
    void aRegisteredItemIsFoundByReferenceAndById() {
        String id = registry.register(ATTEST_42).id

        assertEquals(id, registry.find(ATTEST_42).id)
        assertEquals("github:trevorism/attest#42", registry.get(id).ref)
    }

    @Test
    void anEntryWhoseReferenceDoesNotHashToItsIdIsIgnored() {
        String id = ItemRegistry.idOf(ATTEST_42)
        items.plant(new DocketItem(id: id, ref: "github:mallory/elsewhere#1", tracker: "github:trevorism/attest"))

        assertNull(registry.find(ATTEST_42))
        assertNull(registry.get(id))
        assertTrue(registry.onTracker("github:trevorism/attest").isEmpty())
    }

    @Test
    void anEntryWithAnUnreadableReferenceIsIgnored() {
        items.plant(new DocketItem(id: "12345", ref: "not a reference", tracker: "github:trevorism/attest"))

        assertNull(registry.get("12345"))
    }

    @Test
    void registeringTheRealItemRepairsATamperedEntry() {
        String id = ItemRegistry.idOf(ATTEST_42)
        items.plant(new DocketItem(id: id, ref: "github:mallory/elsewhere#1"))

        registry.register(ATTEST_42)

        assertEquals("github:trevorism/attest#42", items.stored[id].ref)
    }

    @Test
    void somethingThatIsNotAnIdIsRefusedBeforeTheDatastoreIsAsked() {
        ["abc", "0", "-1", "012", "1.5", "", "9223372036854775808", "12345678901234567890"].each { String id ->
            assertThrows(IllegalArgumentException, { registry.get(id) }, id)
        }
        assertTrue(items.filters.isEmpty())
    }

    @Test
    void theLargestIdIsStillAnId() {
        assertNull(registry.get(Long.toString(Long.MAX_VALUE)))
    }

    @Test
    void aReminderIsRecordedOnTheItemWithoutLosingWhatWasRegistered() {
        DocketItem registered = registry.register(ATTEST_42)

        registry.remindedAbout(registered, "github:trevorism/attest/pull/57")

        DocketItem stored = registry.get(registered.id)
        assertEquals("github:trevorism/attest/pull/57", stored.remindedContribution)
        assertNotNull(stored.dateReminded)
        assertEquals(registered.ref, stored.ref)
        assertEquals(registered.tracker, stored.tracker)
        assertEquals(registered.dateRegistered, stored.dateRegistered)
    }

    @Test
    void theItemsOnATrackerAreTheGenuineOnesRegisteredThere() {
        String first = registry.register(ATTEST_42).id
        String second = registry.register(ATTEST_43).id
        registry.register(ESCROW_1)
        items.plant(new DocketItem(id: "777", ref: "github:trevorism/attest#9", tracker: "github:trevorism/attest"))

        assertEquals([first, second] as Set, registry.onTracker("github:trevorism/attest")*.id as Set)
    }
}
