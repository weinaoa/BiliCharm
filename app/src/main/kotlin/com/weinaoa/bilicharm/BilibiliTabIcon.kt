/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter

/** Retain the host's shared drawable canvas, including each state's own optical margins. */
@Composable
internal fun BilibiliTabIcon(
    selected: Boolean,
    selectedIcon: Painter,
    unselectedIcon: Painter,
    tint: Color,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    AnimatedContent(
        targetState = selected,
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
        transitionSpec = { fadeIn().togetherWith(fadeOut()) },
        label = "bilibili_tab_icon",
    ) { isSelected ->
        Icon(
            painter = if (isSelected) selectedIcon else unselectedIcon,
            contentDescription = contentDescription,
            modifier = Modifier.fillMaxSize(),
            tint = tint,
        )
    }
}
