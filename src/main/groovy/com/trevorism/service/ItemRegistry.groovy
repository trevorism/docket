package com.trevorism.service

import com.trevorism.data.Repository
import com.trevorism.data.model.filtering.FilterConstants
import com.trevorism.data.model.filtering.SimpleFilter
import com.trevorism.model.DocketItem
import com.trevorism.model.ItemReference
import groovy.transform.TypeChecked
import jakarta.inject.Singleton
import org.slf4j.Logger
import org.slf4j.LoggerFactory

import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.regex.Pattern

@Singleton
@TypeChecked
class ItemRegistry {

    private static final Logger log = LoggerFactory.getLogger(ItemRegistry)
    private static final Pattern ITEM_ID = ~/^[1-9][0-9]{0,18}$/

    private final Repository<DocketItem> repository

    ItemRegistry(Repository<DocketItem> repository) {
        this.repository = repository
    }

    static String idOf(ItemReference item) {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(item.canonical.getBytes(StandardCharsets.UTF_8))
        return Long.toString(Math.max(ByteBuffer.wrap(digest).getLong() & Long.MAX_VALUE, 1L))
    }

    DocketItem find(ItemReference item) {
        return byId(idOf(item))
    }

    DocketItem get(String id) {
        return byId(checked(id))
    }

    DocketItem register(ItemReference item) {
        DocketItem existing = find(item)
        if (existing) {
            return existing
        }
        return repository.create(new DocketItem(id: idOf(item), ref: item.canonical, tracker: item.tracker,
                provider: item.provider, dateRegistered: new Date()))
    }

    DocketItem remindedAbout(DocketItem item, String contribution) {
        DocketItem reminded = new DocketItem(id: item.id, ref: item.ref, tracker: item.tracker, provider: item.provider,
                dateRegistered: item.dateRegistered, remindedContribution: contribution, dateReminded: new Date())
        return repository.update(item.id, reminded)
    }

    List<DocketItem> onTracker(String tracker) {
        return repository.filter(new SimpleFilter("tracker", FilterConstants.OPERATOR_EQUAL, tracker))
                .findAll { DocketItem item -> item.tracker == tracker && genuine(item) }
    }

    private DocketItem byId(String id) {
        DocketItem item = repository.filter(new SimpleFilter("id", FilterConstants.OPERATOR_EQUAL, id))
                .find { DocketItem candidate -> candidate.id == id }
        return item && genuine(item) ? item : null
    }

    private static String checked(String id) {
        boolean wellFormed = id ==~ ITEM_ID
        if (wellFormed) {
            try {
                Long.parseLong(id)
            } catch (NumberFormatException ignored) {
                wellFormed = false
            }
        }
        if (!wellFormed) {
            throw new IllegalArgumentException("'${id}' is not a docket item id")
        }
        return id
    }

    private static boolean genuine(DocketItem item) {
        try {
            if (idOf(ItemReference.parse(item.ref)) == item.id) {
                return true
            }
        } catch (IllegalArgumentException ignored) {
        }
        log.warn("Ignoring docket item {}: its id is not the one its ref {} hashes to", item.id, item.ref)
        return false
    }
}
