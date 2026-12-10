/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** Match the default tabs' main outline (about 9.3% of the canvas) and optical extent. */
internal val FloatingPublishIcon: ImageVector by lazy {
    ImageVector.Builder("FloatingPublish",26.dp,26.dp,24f,24f).apply {
        path(fill=null,stroke=SolidColor(Color.Black),strokeLineWidth=2.25f,strokeLineCap=StrokeCap.Round) {
            moveTo(12f,1.925f)
            lineTo(12f,22.075f)
            moveTo(1.925f,12f)
            lineTo(22.075f,12f)
        }
    }.build()
}
