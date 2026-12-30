/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import com.weinaoa.bilicharm.hypermodifier.runtime.*

object SoftGlassTest {
    private fun homeHeaderLayers() {
        // Bilibili 9.10 on MuMu: both skin images are GONE, their rows are measured.
        check(HomeHeaderLayer.resolve(1, false, 1080, 204, 0, 0) == HomeHeaderLayer.PLAIN)
        check(HomeHeaderLayer.resolve(1, false, 1080, 108, 0, 0) == HomeHeaderLayer.PLAIN)
        check(HomeHeaderLayer.resolve(0, false, 1080, 108, 0, 0) == HomeHeaderLayer.PLAIN)
        check(HomeHeaderLayer.resolve(1, false, 1080, 132, 1080, 108) == HomeHeaderLayer.PLAIN)
        check(HomeHeaderLayer.resolve(1, true, 1080, 204, 1080, 204) == HomeHeaderLayer.ARTWORK)
        check(HomeHeaderLayer.resolve(1, true, 1080, 132, 1080, 108) == HomeHeaderLayer.ARTWORK)
        check(HomeHeaderLayer.resolve(1, true, 1080, 108, 0, 0) == HomeHeaderLayer.WAIT)
        check(HomeHeaderLayer.resolve(1, false, 1080, 0, 0, 0) == HomeHeaderLayer.WAIT)
        check(HomeHeaderLayer.resolve(1, true, 1080, 108, 540, 108) == HomeHeaderLayer.UNSUPPORTED)
        check(HomeHeaderLayer.resolve(2, false, 1080, 108, 0, 0) == HomeHeaderLayer.UNSUPPORTED)
    }

    @JvmStatic fun main(args: Array<String>) {
        homeHeaderLayers()
        val defaults=SoftGlassParameters.Default
        check(SoftGlassParameters.decode("")==defaults)
        check(SoftGlassParameters.decode(defaults.encode())==defaults)
        check(SoftGlassParameters.decode("2|1|2")==defaults)
        check(SoftGlassParameters.decode("3|broken")==defaults)
        val legacy="1|84|0|1.096648|0.095|0|1|0.75|0.4|1|0.9|0.97709495|0.12|1|18|18|0.6|1|0.9|0.98826814|0.21994415|0.5|0.46|0.08|1|0.5"
        val migrated=SoftGlassParameters.decode(legacy)
        check(migrated.lift==0f && migrated.navigation==NavigationGlassParameters.Default)
        check(migrated.encode().startsWith("3|"))
        val second=legacy.replaceFirst("1|","2|")+"|0.3"
        check(SoftGlassParameters.decode(second).navigation.fineTuning.topBarTintAlpha==.3f)
        check(SoftGlassParameters.decode(second).navigation.fineTuning.navigationTintAlpha==.75f)
        check(SoftGlassParameters.decode(legacy.replace("|84|","|NaN|")).navigation.blurRadius==84f)

        val geometry=NavigationBarGeometryParameters(syncAll=false,
            selectedTarget=NavigationBarGeometryTargets.VIDEO,
            targets=mapOf(NavigationBarGeometryTargets.VIDEO to NavigationBarGeometry(24f,300f,64f)))
        val custom=defaults.copy(lift=48f,geometry=geometry)
        check(SoftGlassParameters.decode(custom.encode())==custom)
        check(custom.toNavigationSettings().toSoftGlassParameters()==custom)
        val draft=SettingsDraft(Config())
        draft.edit("HOME_HIDE_BOTTOM_BAR",true)
        draft.savedField(SoftGlassParameters.KEY,custom.encode())
        check(draft.dirty())
        check(!draft.committed().b("HOME_HIDE_BOTTOM_BAR"))
        check(draft.current().b("HOME_HIDE_BOTTOM_BAR"))
        check(SoftGlassParameters.from(draft.committed())==custom)
        draft.discard()
        check(!draft.current().b("HOME_HIDE_BOTTOM_BAR"))
        check(SoftGlassParameters.from(draft.current())==custom)
        check(Config().s("HOME_GLASS_ICON_STYLE")=="hypermodifier")
        BottomBarPolicy.validate(Config().with("HOME_GLASS_ICON_STYLE","bilibili"))
        val defaultIcons=Config().with("HOME_GLASS_ICON_STYLE","bilibili_default")
        BottomBarPolicy.validate(defaultIcons)
        check(Config(defaultIcons.values.toMutableMap()).s("HOME_GLASS_ICON_STYLE")=="bilibili_default")
        check(runCatching { BottomBarPolicy.validate(Config().with("HOME_GLASS_ICON_STYLE","invented")) }.isFailure)
        println("Soft glass: v1/v2 migration, complete upstream storage, three target geometry and settings persistence passed")
    }
}
