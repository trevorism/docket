package com.trevorism.tracker

import com.trevorism.model.Contribution
import com.trevorism.model.ContributionReference

interface ContributionAdapter {

    String getProvider()

    Contribution contribution(ContributionReference contribution)
}
