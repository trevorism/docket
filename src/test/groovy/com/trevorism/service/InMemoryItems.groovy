package com.trevorism.service

import com.trevorism.data.Repository
import com.trevorism.data.model.filtering.ComplexFilter
import com.trevorism.data.model.filtering.SimpleFilter
import com.trevorism.data.model.paging.PageRequest
import com.trevorism.data.model.sorting.ComplexSort
import com.trevorism.data.model.sorting.Sort
import com.trevorism.model.DocketItem

class InMemoryItems implements Repository<DocketItem> {

    final Map<String, DocketItem> stored = [:]
    final List<SimpleFilter> filters = []
    int creations = 0
    int updates = 0

    void plant(DocketItem item) {
        stored[item.id] = item
    }

    @Override
    List<DocketItem> filter(SimpleFilter filter) {
        filters << filter
        return stored.values().findAll { DocketItem item -> item[filter.field] == filter.value }.collect { copy(it) }
    }

    @Override
    DocketItem create(DocketItem item) {
        creations++
        stored[item.id] = copy(item)
        return copy(item)
    }

    @Override
    DocketItem get(String id) {
        throw new UnsupportedOperationException("the real client throws for a missing id, so docket filters instead")
    }

    @Override
    List<DocketItem> all() {
        return stored.values().collect { copy(it) }
    }

    @Override
    List<DocketItem> list() {
        return all()
    }

    @Override
    DocketItem update(String id, DocketItem item) {
        updates++
        stored[id] = copy(item)
        return copy(item)
    }

    @Override
    DocketItem delete(String id) {
        return stored.remove(id)
    }

    @Override
    void ping() {
    }

    @Override
    List<DocketItem> filter(ComplexFilter filter) {
        throw new UnsupportedOperationException()
    }

    @Override
    List<DocketItem> page(PageRequest page) {
        throw new UnsupportedOperationException()
    }

    @Override
    List<DocketItem> sort(ComplexSort sort) {
        throw new UnsupportedOperationException()
    }

    @Override
    List<DocketItem> sort(Sort sort) {
        throw new UnsupportedOperationException()
    }

    private static DocketItem copy(DocketItem item) {
        return new DocketItem(id: item.id, ref: item.ref, tracker: item.tracker, provider: item.provider,
                dateRegistered: item.dateRegistered, remindedContribution: item.remindedContribution,
                dateReminded: item.dateReminded)
    }
}
