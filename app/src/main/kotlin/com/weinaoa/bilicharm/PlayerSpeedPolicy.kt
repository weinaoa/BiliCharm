/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

internal object PlayerSpeedPolicy {
    const val EXTRA_SPEED = 3f
    private val choices = (150..500 step 50).toList()

    enum class StoryMenuAction { NATIVE, BLOCK, SPEED }

    fun storyMenuAction(config: Config, matchingHold: Boolean) = when {
        !config.b("STORY_DISABLE_LONG_PRESS_MENU") -> StoryMenuAction.NATIVE
        matchingHold && config.b("PLAYER_LONG_PRESS_SPEED_LOCK") -> StoryMenuAction.SPEED
        else -> StoryMenuAction.BLOCK
    }

    fun longPressSpeed(config: Config): Int? =
        if (config.b("PLAYER_LONG_PRESS_SPEED")) config.n("PLAYER_LONG_PRESS_SPEED_VALUE") else null

    fun longPressChoices(current: Int?): List<Int?> =
        listOf(null) + (choices + listOfNotNull(current)).distinct().sorted()

    fun longPressLabel(speed: Int?): String =
        if (speed == null) "跟随 B 站默认" else label(speed / 100f) + " 倍"

    // Keep both stored keys compatible with existing backups and playback hooks.
    fun withLongPressSpeed(config: Config, speed: Int?): Config = Config(LinkedHashMap(config.values).apply {
        put("PLAYER_LONG_PRESS_SPEED", speed != null)
        if (speed != null) put("PLAYER_LONG_PRESS_SPEED_VALUE", speed)
    })

    fun label(speed: Float): String {
        if (!speed.isFinite()) return speed.toString()
        val scaled = BigDecimal(speed.toString()).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros()
        return scaled.setScale(maxOf(1, scaled.scale())).toPlainString()
    }

    /** Return the native insertion point, preserving item order and existing selection indices. */
    fun extraPosition(speeds: List<Float>): Int? {
        if (speeds.isEmpty() || speeds.any { !it.isFinite() || it <= 0 || abs(it - EXTRA_SPEED) < .001f }) return null
        val descending = speeds.first() > speeds.last()
        val before = speeds.indexOfFirst { if (descending) it < EXTRA_SPEED else it > EXTRA_SPEED }
        return if (before < 0) speeds.size else before
    }

    fun menu(speeds: FloatArray): FloatArray {
        val position = extraPosition(speeds.asList()) ?: return speeds
        return FloatArray(speeds.size + 1).also { result ->
            speeds.copyInto(result, endIndex = position)
            result[position] = EXTRA_SPEED
            speeds.copyInto(result, position + 1, position)
        }
    }

    fun isPlaybackTip(text: CharSequence): Boolean {
        val suffix = "倍速播放中"
        if (!text.endsWith(suffix)) return false
        val end = text.length - suffix.length
        if (end == 0) return true
        val prefix = text.subSequence(0, end).trimEnd { it == ' ' || it in '\t'..'\r' }
        return prefix.isNotEmpty() && prefix.all { it in '0'..'9' || it == '.' }
    }

    fun tip(speed: Float?): String? = speed?.takeIf { it.isFinite() && it > 0f }?.let { label(it) + " 倍速播放中" }
}
