package com.trevorism.model

import groovy.transform.TypeChecked

@TypeChecked
class LockedBounty {

    String txHash
    int outputIndex
    BigInteger lovelace
    long deadline
    long openedAt
    boolean expired

    boolean canPayFor(long resolvedAt, long now) {
        return !expired && deadline > now && openedAt <= resolvedAt
    }
}
