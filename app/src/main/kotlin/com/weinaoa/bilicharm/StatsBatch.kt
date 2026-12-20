// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

/** Cumulative counts for one unacknowledged batch. A lost reply can be retried
 * even if another report has arrived in the meantime. No comment text is queued. */
internal data class StatsBatch(val id: String, val responses: Long, val input: Long, val output: Long) {
    fun delta(previous: StatsBatch?): StatsBatch? {
        if (id.length != 36 || responses !in 1..Int.MAX_VALUE.toLong() ||
            input !in 0..responses * 30000L || output !in 0..input) return null
        if (previous == null || previous.id != id) return this
        if (this == previous) return copy(responses = 0, input = 0, output = 0)
        return copy(responses = responses - previous.responses, input = input - previous.input,
            output = output - previous.output).delta(null)
    }
}
