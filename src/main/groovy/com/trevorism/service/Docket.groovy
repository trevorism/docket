package com.trevorism.service

import com.trevorism.model.Contribution
import com.trevorism.model.ContributionReference
import com.trevorism.model.DocketItem
import com.trevorism.model.ItemDescription
import com.trevorism.model.ItemReference
import com.trevorism.model.Resolution
import com.trevorism.model.TrackedResolution
import com.trevorism.tracker.ContributionAdapter
import com.trevorism.tracker.TrackerAdapter
import groovy.transform.TypeChecked
import jakarta.inject.Singleton

@Singleton
@TypeChecked
class Docket {

    private final Map<String, TrackerAdapter> trackers = [:]
    private final Map<String, ContributionAdapter> contributions = [:]
    private final ItemRegistry registry

    Docket(List<TrackerAdapter> trackers, List<ContributionAdapter> contributions, ItemRegistry registry) {
        trackers.each { TrackerAdapter adapter -> this.trackers[adapter.provider] = adapter }
        contributions.each { ContributionAdapter adapter -> this.contributions[adapter.provider] = adapter }
        this.registry = registry
    }

    ItemDescription describe(String ref) {
        ItemReference item = ItemReference.parse(ref)
        ItemDescription description = trackerFor(item).describe(item)
        description.id = registry.find(item)?.id
        return description
    }

    ItemDescription register(String ref) {
        ItemReference item = ItemReference.parse(ref)
        ItemDescription description = trackerFor(item).describe(item)
        if (description.optedOut) {
            throw new IllegalArgumentException("${item} does not take bounties: ${description.optedOutBecause}")
        }
        if (description.state != "open") {
            throw new IllegalArgumentException("${item} is already ${description.state}, so a bounty locked now could never pay")
        }
        description.id = registry.register(item).id
        return description
    }

    ItemDescription describeRegistered(String id) {
        DocketItem registered = registry.get(id)
        return registered ? describeItem(registered) : null
    }

    ItemDescription describeItem(DocketItem registered) {
        ItemReference item = ItemReference.parse(registered.ref)
        ItemDescription description = trackerFor(item).describe(item)
        description.id = registered.id
        return description
    }

    Resolution resolution(String id) {
        DocketItem registered = registry.get(id)
        return registered ? resolutionOf(registered) : null
    }

    Resolution resolutionOf(DocketItem registered) {
        ItemReference item = ItemReference.parse(registered.ref)
        Resolution resolution = new Resolution(itemId: registered.id, ref: item.canonical)
        TrackedResolution tracked = trackerFor(item).resolution(item)
        if (!tracked.resolved) {
            resolution.unresolvedBecause = tracked.unresolvedBecause
            return resolution
        }
        Contribution contribution = contributionFor(tracked.contribution).contribution(tracked.contribution)
        resolution.contribution = contribution
        if (!contribution.accepted) {
            resolution.unresolvedBecause = "${contribution.ref} closed the item but was never accepted".toString()
            return resolution
        }
        resolution.resolved = true
        resolution.resolvedAt = tracked.resolvedAt
        return resolution
    }

    private TrackerAdapter trackerFor(ItemReference item) {
        TrackerAdapter adapter = trackers[item.provider]
        if (!adapter) {
            throw new IllegalArgumentException("docket cannot read ${item.provider} trackers yet")
        }
        return adapter
    }

    private ContributionAdapter contributionFor(ContributionReference contribution) {
        ContributionAdapter adapter = contributions[contribution.provider]
        if (!adapter) {
            throw new IllegalStateException(
                    "docket cannot read ${contribution.provider} contributions yet, so cannot say who resolved the item")
        }
        return adapter
    }
}
