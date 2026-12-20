/* SPDX-License-Identifier: GPL-3.0-or-later
 * Uses the pinned HyperModifier material pipeline; only the preview layout is local.
 */
package com.weinaoa.bilicharm

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.weinaoa.bilicharm.hypermodifier.runtime.*
import com.weinaoa.bilicharm.hypermodifier.ui.material.glass.*
import com.weinaoa.bilicharm.hypermodifier.ui.theme.createAdvancedMaterialSpec
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop

@Composable internal fun GlassParameterPreview(parameters: SoftGlassParameters, dark: Boolean, language: String) {
    val backdrop = rememberLayerBackdrop()
    val material = createAdvancedMaterialSpec(true, parameters.navigation.blurRadius,
        parameters.navigation.fineTuning, useOfficialMiuixGlass = false)
    val geometry = parameters.geometry.activeGeometry()
    BoxWithConstraints(Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp))) {
        Image(painterResource(R.drawable.navigation_glass_preview), null,
            Modifier.fillMaxSize().layerBackdrop(backdrop), contentScale = ContentScale.Crop)
        val available = (maxWidth - 32.dp - geometry.leftMarginDp.dp).coerceAtLeast(80.dp)
        val width = if (geometry.maximumWidthDp > 0f) minOf(available, geometry.maximumWidthDp.dp) else available
        val shape = RoundedCornerShape(50)
        Row(Modifier.align(Alignment.BottomCenter)
            .padding(start = geometry.leftMarginDp.dp, bottom = (16f + parameters.lift).dp)
            .width(width).height((geometry.heightDp.takeIf { it > 0f } ?: 54f).dp)
            .clip(shape).deadlinerGlassMaterial(advancedMaterial = material, backdrop = backdrop, shape = shape,
                tint = material.fineTuning.softGlassTintColor(dark).copy(alpha = material.navigationTintAlpha),
                isDark = dark, recipe = DeadlinerGlassRecipes.floatingNavigation(material.fineTuning)),
            horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            listOf("首页", "关注", "我的").forEach { Text(SettingsText.text(it, language), color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.labelLarge) }
        }
    }
}
