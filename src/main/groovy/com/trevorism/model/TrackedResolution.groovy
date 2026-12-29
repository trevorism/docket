package com.trevorism.model

import groovy.transform.TypeChecked

@TypeChecked
class TrackedResolution {

    final boolean resolved
    final long resolvedAt
    final ContributionReference contribution
    final String unresolvedBecause

    private TrackedResolution(boolean resolved, long resolvedAt, ContributionReference contribution,
                              String unresolvedBecause) {
        this.resolved = resolved
        this.resolvedAt = resolvedAt
        this.contribution = contribution
        this.unresolvedBecause = unresolvedBecause
    }

    static TrackedResolution resolvedBy(ContributionReference contribution, long resolvedAt) {
        return new TrackedResolution(true, resolvedAt, contribution, null)
    }

    static TrackedResolution unresolved(String because) {
        return new TrackedResolution(false, 0L, null, because)
    }
}
