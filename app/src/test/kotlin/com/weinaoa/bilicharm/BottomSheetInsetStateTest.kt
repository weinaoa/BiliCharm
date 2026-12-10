/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

object BottomSheetInsetStateTest {
    @JvmStatic fun main(args: Array<String>) {
        for (native in listOf(-2, 0, 16, 183)) {
            val state = BottomSheetInsetState()
            check(!state.captured && state.restore(native) == native)
            var actual = native
            for (inset in listOf(0, 48, 48, 32, 0, -8, 24)) {
                actual = state.apply(actual, inset)
                check(actual == native + maxOf(0, inset))
                check(state.captured && state.restore(actual) == native)
            }
            val external = actual + 9
            check(state.restore(external) == external)
            check(state.apply(external, 10) == external + 10)
            check(state.restore(external + 10) == external)
        }
    }
}
