// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

internal object RecommendationHistory {
    const val KEY = "HOME_RECOMMENDATION_HISTORY"

    // The reducer compares List.size with this limit before slicing. No storage
    // is allocated from it. Preserve explicit no-history decisions.
    fun limit(original: Int, config: Config): Int =
        if (original > 0 && config.b(KEY)) Int.MAX_VALUE else original
}
