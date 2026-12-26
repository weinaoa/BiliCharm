/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import com.weinaoa.bilicharm.hypermodifier.runtime.ModuleSettings

/** Publish host settings; the imported runtime owns material state, refresh and observers. */
internal object SoftGlassRuntime {
    fun update(config: Config) {
        if (config.b(BackToTop.KEY) || config.b("VIDEO_GLASS_TOP_BAR") || config.b("VIDEO_GLASS_BOTTOM_BAR") ||
            config.b("DYNAMIC_GLASS_BOTTOM_BAR") || config.b("HOME_GLASS_BOTTOM_BAR") || config.b("HOME_GLASS_TOP_BAR")) {
            ModuleSettings.publish(SoftGlassParameters.from(config))
        }
    }
}
