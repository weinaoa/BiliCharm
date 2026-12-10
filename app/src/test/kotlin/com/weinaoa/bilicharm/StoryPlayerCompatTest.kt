// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

object StoryPlayerCompatTest {
    private class PlaybackContext

    private class EdgeViewport {
        private val H = PlaybackContext()
        var applied = emptyList<Int>()
            private set

        private fun p3(crop: Int, left: Int, top: Int, right: Int, bottom: Int) {
            applied = listOf(crop, left, top, right, bottom)
        }
    }

    private class TopViewport {
        private val H = true
        private val G = PlaybackContext()
        var applied = emptyList<Int>()
            private set

        private fun a1(crop: Int, top: Int) {
            applied = listOf(crop, top)
        }
    }

    @Suppress("UNUSED_PARAMETER")
    private class IncorrectContext {
        private val G = "not a context"
        private fun a1(crop: Int, top: Int) {}
    }

    private class IncorrectResult {
        private val G = PlaybackContext()
        private fun a1(crop: Int, top: Int) = crop + top
    }

    @Suppress("UNUSED_PARAMETER")
    private class IncorrectParameters {
        private val G = PlaybackContext()
        private fun a1(crop: Int, left: Int, top: Int) {}
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val topViewport = TopViewport()
        val edgesViewport = EdgeViewport()
        verify(topViewport, "a1", listOf(9, 32), 1, topViewport::applied)
        verify(edgesViewport, "p3", listOf(9, 2, 32, 4, 7), 2, edgesViewport::applied)
        listOf(IncorrectContext::class.java, IncorrectResult::class.java, IncorrectParameters::class.java).forEach { type ->
            val method = type.declaredMethods.single { it.name == "a1" }
            val error = runCatching { StoryPlayerCompat.resolve(method, PlaybackContext::class.java) }.exceptionOrNull()
            check(error is NoSuchMethodException)
        }
    }

    private fun verify(player: Any, method: String, native: List<Int>, topPosition: Int, applied: () -> List<Int>) {
        val viewport = player.javaClass.declaredMethods.single { it.name == method }
        val target = StoryPlayerCompat.resolve(viewport, PlaybackContext::class.java)
        check(target.topIndex == topPosition && target.context.get(player) is PlaybackContext)

        val parameters = Array<Any?>(native.size) { native[it] }
        val status = native[topPosition]
        val edited = checkNotNull(target.withoutSystemTop(parameters, status))
        check(parameters.toList() == native)
        check(edited.toList() == native.mapIndexed { index, value -> if (index == topPosition) 0 else value })
        for (other in intArrayOf(0, status - 1, status + 1)) {
            check(target.withoutSystemTop(parameters, other) == null)
        }
        check(target.withoutSystemTop(parameters.copyOf(parameters.size - 1), status) == null)
        target.viewport.invoke(player, *edited)
        check(applied() == edited.toList())
        target.viewport.invoke(player, *parameters)
        check(applied() == native)
    }
}
