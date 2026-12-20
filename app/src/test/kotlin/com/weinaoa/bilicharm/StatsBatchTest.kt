// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

object StatsBatchTest {
    @JvmStatic fun main(args: Array<String>) {
        val first = StatsBatch("a".repeat(36), 1, 15502, 14132)
        check(first.delta(null) == first)
        check(first.delta(first) == first.copy(responses = 0, input = 0, output = 0))
        val next = first.copy(responses = 3, input = 17502, output = 15700)
        check(next.delta(first) == first.copy(responses = 2, input = 2000, output = 1568))
        check(first.delta(next) == null)
        check(first.copy(input = 30001).delta(null) == null)
        check(first.copy(output = 17000).delta(null) == null)
        check(next.copy(input = 15503).delta(first) == null)
        check(first.delta(next.copy(id = "b".repeat(36))) == first)
    }
}
