/* SPDX-License-Identifier: GPL-3.0-only
 * AritxOnly/HyperModifier @ 5cd969a5eb1b0746b672bb508973693a67d21faa; package relocation only.
 */
package com.weinaoa.bilicharm.hypermodifier.model

enum class AdvancedMaterialLevel(
    val key: String,
    val blurRadius: Float,
    val blurSaturation: Float,
) {
    CrystalClear("crystal_clear", 16f, 1.05f),
    Light("light", 34f, 1.02f),
    Soft("soft", 52f, 1.00f),
    Hazy("hazy", 72f, 0.98f),
    Deep("deep", 92f, 0.95f);

    companion object {
        fun fromKey(value: String?): AdvancedMaterialLevel = entries.firstOrNull { it.key == value } ?: Soft
    }
}

