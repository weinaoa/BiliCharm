/* SPDX-License-Identifier: GPL-3.0-only
 * AritxOnly/HyperModifier @ c733d97fc29b0e6f46a3675dce571381c0f7aa4e; package relocation only.
 */
package com.weinaoa.bilicharm.hypermodifier.runtime.adaptive

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import com.weinaoa.bilicharm.hypermodifier.ui.material.glass.SoftGlassShadowTokens
import com.weinaoa.bilicharm.hypermodifier.ui.material.glass.softGlassShadow
import com.weinaoa.bilicharm.hypermodifier.ui.material.glass.softGlassShadowTokens

internal fun floatingNavigationShadowTokens(isDark: Boolean): SoftGlassShadowTokens =
    softGlassShadowTokens(isDark)

@Composable
internal fun Modifier.floatingNavigationShadow(
    shape: Shape,
    isDark: Boolean,
): Modifier {
    return softGlassShadow(
        shape = shape,
        isDark = isDark,
    )
}
