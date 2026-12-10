/* SPDX-License-Identifier: GPL-3.0-or-later
 * Narrow adapter for the imported navigation settings page; no system-hook settings are exposed.
 */
package com.weinaoa.bilicharm.hypermodifier.runtime

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.weinaoa.bilicharm.SoftGlassParameters

internal data class ModifierSettings(val navigationGlassParameters: String,val hyperGlassifyHiddenNavigationLift: Float,
    val navigationBarGeometry: String="")
internal object ModuleDefaultValues { const val HYPER_GLASSIFY_HIDDEN_NAVIGATION_LIFT=2f }

// Unchanged SettingsScrollPage excerpt from SystemFeatureSettingsPages.kt at the pinned commit.
@Composable internal fun SettingsScrollPage(
    padding: PaddingValues,
    onScroll: (Float) -> Unit,
    scrollState: ScrollState = rememberScrollState(),
    content: @Composable () -> Unit,
) {
    val progress by remember(scrollState) { derivedStateOf { (scrollState.value / 32f).coerceIn(0f, 1f) } }
    LaunchedEffect(progress) { onScroll(progress) }
    Column(Modifier.fillMaxSize().verticalScroll(scrollState).padding(padding).padding(horizontal = 16.dp).padding(bottom = 82.dp)) { content() }
}

internal fun SoftGlassParameters.toNavigationSettings(): ModifierSettings {
    return ModifierSettings(navigation.encode(),lift,geometry.encode())
}
internal fun ModifierSettings.toSoftGlassParameters(): SoftGlassParameters {
    return SoftGlassParameters(NavigationGlassParameters.decode(navigationGlassParameters),
        hyperGlassifyHiddenNavigationLift,NavigationBarGeometryParameters.decode(navigationBarGeometry)).normalized()
}
