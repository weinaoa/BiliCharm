/* SPDX-License-Identifier: GPL-3.0-only
 * AritxOnly/HyperModifier @ c733d97fc29b0e6f46a3675dce571381c0f7aa4e; package relocation only.
 */
package com.weinaoa.bilicharm.hypermodifier.runtime

import com.weinaoa.bilicharm.hypermodifier.ui.navigation.FloatingNavigationGeometryOverride
import com.weinaoa.bilicharm.hypermodifier.ui.navigation.FloatingNavigationGeometryState
import com.weinaoa.bilicharm.hypermodifier.ui.navigation.MiuixFloatingTabBarGeometry

internal object NavigationBarGeometryBridge {
    @JvmStatic
    fun applyRaw(raw: String?) {
        val value = NavigationBarGeometryParameters.decode(raw.orEmpty())
        MiuixFloatingTabBarGeometry.update(
            FloatingNavigationGeometryState(
                syncAll = value.syncAll,
                global = value.global.toComposeOverride(),
                targets = value.targets.mapValues { (_, geometry) ->
                    geometry.toComposeOverride()
                },
            ),
        )
    }
}

private fun NavigationBarGeometry.toComposeOverride() = FloatingNavigationGeometryOverride(
    leftMarginDp = leftMarginDp,
    maximumWidthDp = maximumWidthDp.takeIf { it > 0f },
    heightDp = heightDp.takeIf { it > 0f },
)
