/* SPDX-License-Identifier: GPL-3.0-only
 * Kotlin port of AritxOnly/HyperModifier @ c733d97fc29b0e6f46a3675dce571381c0f7aa4e.
 */
package com.weinaoa.bilicharm.hypermodifier.runtime

import android.os.Build
import java.util.Locale

/** Selects a layout based on immutable device identity and an optional override. */
object LargeScreenDevicePolicy {
    const val AUTO = 0
    const val PHONE = 1
    const val FOLDABLE = 2
    const val TABLET = 3

    private val tabletCodes = setOf("cappu", "clover", "pipa", "liuqin", "yudi", "sheng", "uke", "muyu", "piano")
    private val foldableCodes = setOf("lhasa", "cetus", "zizhan", "babylon", "goku", "ruyi")
    private val separators = Regex("[\\s_-]")
    private val hardwareMode = detectMode(Build.DEVICE, Build.MODEL)

    @JvmStatic fun isLargeScreenDevice(): Boolean = currentMode() != PHONE

    @JvmStatic fun isLargeScreenDevice(device: String?, model: String?): Boolean =
        detectMode(device, model) != PHONE

    @JvmStatic fun detectedMode(): Int = hardwareMode

    @JvmStatic fun effectiveMode(override: Int): Int = resolveMode(override, hardwareMode)

    @JvmStatic fun currentMode(): Int = effectiveMode(ModuleSettings.deviceModeOverride)

    @JvmStatic fun resolveMode(override: Int, detectedMode: Int): Int {
        val requested = normalizeOverride(override)
        return if (requested == AUTO) normalizeOverride(detectedMode) else requested
    }

    @JvmStatic fun usesLargeScreenLayout(override: Int): Boolean = effectiveMode(override) != PHONE

    @JvmStatic fun normalizeOverride(override: Int): Int = if (override in AUTO..TABLET) override else AUTO

    @JvmStatic fun detectMode(device: String?, model: String?): Int {
        val code = normalize(device)
        if (code in foldableCodes) return FOLDABLE
        if (code in tabletCodes) return TABLET

        val name = normalize(model)
        val xiaomi = name.startsWith("xiaomi") || name.startsWith("redmi")
        return when {
            "mixfold" in name || "mixflip" in name || (xiaomi && ("fold" in name || "flip" in name)) -> FOLDABLE
            name.startsWith("xiaomipad") || name.startsWith("redmipad") ||
                name.startsWith("mipad") || "tablet" in name -> TABLET
            else -> PHONE
        }
    }

    private fun normalize(value: String?): String = value.orEmpty().lowercase(Locale.ROOT).replace(separators, "")
}
