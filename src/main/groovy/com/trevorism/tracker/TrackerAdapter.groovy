package com.trevorism.tracker

import com.trevorism.model.ItemDescription
import com.trevorism.model.ItemReference
import com.trevorism.model.TrackedResolution

interface TrackerAdapter {

    String getProvider()

    ItemDescription describe(ItemReference item)

    TrackedResolution resolution(ItemReference item)
}
