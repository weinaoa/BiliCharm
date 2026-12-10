/* SPDX-License-Identifier: GPL-3.0-only
 * AritxOnly/HyperModifier @ 5cd969a5eb1b0746b672bb508973693a67d21faa; package relocation only.
 */
package com.weinaoa.bilicharm.hypermodifier.ui.navigation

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

