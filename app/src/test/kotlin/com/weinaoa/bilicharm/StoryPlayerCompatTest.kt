// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

object StoryPlayerCompatTest {
    private class PlaybackContext

    private class Cover {
        var applied = -1
        fun padding(value: Int) { applied = value }
    }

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
        // The 36dp live footer and the 61dp reserved by the media frame differ.
        for ((top, height, bottom) in listOf(Triple(1484, 688, 2340), Triple(1292, 880, 2340),
                Triple(1668, 756, 2600))) {
            val scale = StoryPlayerCompat.shadeScale(top, height, bottom)
            check(kotlin.math.abs(top + height * scale - bottom) < 0.01f)
        }
        check(StoryPlayerCompat.shadeScale(1652, 688, 2340) == 1f)
        check(StoryPlayerCompat.shadeScale(1652, 688, 2200) == 1f)
        check(StoryPlayerCompat.shadeScale(0, 0, 2340) == 1f)

        check(StoryPlayerCompat.liveOffset(-324, 168, 2340, 2340) == -408)
        check(StoryPlayerCompat.liveOffset(-100, 121, 1920, 1920) == -160)
        check(StoryPlayerCompat.liveOffset(0, 168, 2340, 2340) == 0)
        check(StoryPlayerCompat.liveOffset(12, 168, 2340, 2340) == 12)
        check(StoryPlayerCompat.liveOffset(-324, 168, 2172, 2340) == -324)
        check(StoryPlayerCompat.liveOffset(-324, 0, 2340, 2340) == -324)
        check(StoryPlayerCompat.liveOffset(-324, 168, 0, 0) == -324)

        val topViewport = TopViewport()
        val edgesViewport = EdgeViewport()
        verify(topViewport, "a1", listOf(9, 32), 1, topViewport::applied)
        verify(edgesViewport, "p3", listOf(9, 2, 32, 4, 7), 2, edgesViewport::applied)
        val cover = Cover()
        val setter = Cover::class.java.getDeclaredMethod("padding", Int::class.javaPrimitiveType)
        val padding = StoryPlayerCompat.cover(setter, Cover::class.java)
        val original = arrayOf<Any?>(90)
        val adjusted = checkNotNull(padding.withoutSystemTop(original, 90))
        padding.method.invoke(cover, *adjusted)
        check(cover.applied == 0 && original.single() == 90)
        check(padding.withoutSystemTop(arrayOf(89), 90) == null)
        check(padding.withoutSystemTop(arrayOf(0), 0) == null)
        check(padding.withoutSystemTop(arrayOf(90, 0), 90) == null)
        check(runCatching { StoryPlayerCompat.cover(setter, PlaybackContext::class.java) }.isFailure)
        check(runCatching { StoryPlayerCompat.cover(Cover::class.java.getDeclaredMethod("getApplied"), Cover::class.java) }.isFailure)
        listOf(IncorrectContext::class.java, IncorrectResult::class.java, IncorrectParameters::class.java).forEach { type ->
            val method = type.declaredMethods.single { it.name == "a1" }
            val error = runCatching { StoryPlayerCompat.resolve(method, PlaybackContext::class.java) }.exceptionOrNull()
            check(error is NoSuchMethodException)
        }
    }

    private fun verify(player: Any, method: String, native: List<Int>, topPosition: Int, applied: () -> List<Int>) {
        val viewport = player.javaClass.declaredMethods.single { it.name == method }
        val binding = StoryPlayerCompat.resolve(viewport, PlaybackContext::class.java)
        val target = binding.viewport
        check(target.topIndex == topPosition && binding.context.get(player) is PlaybackContext)

        val parameters = Array<Any?>(native.size) { native[it] }
        val status = native[topPosition]
        val edited = checkNotNull(target.withoutSystemTop(parameters, status))
        check(parameters.toList() == native)
        check(edited.toList() == native.mapIndexed { index, value -> if (index == topPosition) 0 else value })
        for (other in intArrayOf(0, status - 1, status + 1)) {
            check(target.withoutSystemTop(parameters, other) == null)
        }
        check(target.withoutSystemTop(parameters.copyOf(parameters.size - 1), status) == null)
        target.method.invoke(player, *edited)
        check(applied() == edited.toList())
        target.method.invoke(player, *parameters)
        check(applied() == native)
    }
}
