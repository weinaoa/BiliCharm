/* SPDX-License-Identifier: GPL-3.0-only
 * AritxOnly/HyperModifier @ 5cd969a5eb1b0746b672bb508973693a67d21faa; package relocation only.
 */
package com.weinaoa.bilicharm.hypermodifier.ui.material.glass

/** Three Gaussian sigmas plus the lens displacement and final softening kernel, in pixels. */
internal fun glassEffectPadding(
    radiusX: Float,
    radiusY: Float,
    postRadius: Float,
    displacement: Float,
    dispersion: Float,
): Float = maxOf(radiusX, radiusY, 0f) * 3f +
    displacement.coerceAtLeast(0f) + dispersion.coerceAtLeast(0f) +
    postRadius.coerceAtLeast(0f) * 3f

