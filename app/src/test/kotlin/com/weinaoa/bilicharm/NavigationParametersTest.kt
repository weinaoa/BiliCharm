/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.snapshots.SnapshotStateObserver
import com.weinaoa.bilicharm.hypermodifier.model.AdvancedMaterialFineTuning
import com.weinaoa.bilicharm.hypermodifier.runtime.*
import com.weinaoa.bilicharm.hypermodifier.ui.material.glass.DeadlinerGlassRecipes
import com.weinaoa.bilicharm.hypermodifier.ui.navigation.MiuixFloatingTabBarGeometry
import com.weinaoa.bilicharm.hypermodifier.ui.theme.createAdvancedMaterialSpec

/** Exercises real upstream codecs, material recipes and observable per-toolbar geometry. */
object NavigationParametersTest {
    @JvmStatic fun main(args: Array<String>) {
        with(LargeScreenDevicePolicy) {
            check(detectMode(null, null) == PHONE)
            check(detectMode(" UMI ", "MI 10") == PHONE)
            check(detectMode("P_I-PA", "Redmi K70") == TABLET)
            check(detectMode("LHA-SA", "Xiaomi Pad 6") == FOLDABLE)
            check(detectMode("unknown", "Redmi Mix Flip") == FOLDABLE)
            check(detectMode("unknown", "Xiaomi Pad 7") == TABLET)
            check(resolveMode(AUTO, FOLDABLE) == FOLDABLE)
            check(resolveMode(PHONE, TABLET) == PHONE)
            check(resolveMode(-1, TABLET) == TABLET)
            check(resolveMode(AUTO, 7) == AUTO)
        }

        val tuning=AdvancedMaterialFineTuning(saturationMultiplier=1.23f,noiseCoefficient=.17f,
            brightness=.12f,contrast=.87f,topBarTintAlpha=.31f,navigationTintAlpha=.52f,
            dialogBackgroundAlpha=.71f,dialogBlurRadiusDp=91f,bottomSheetBackgroundAlpha=.79f,bottomSheetBlurRadiusDp=113f,
            glassBlurRadiusMultiplier=.63f,glassNoiseMultiplier=1.7f,glassTintAlphaMultiplier=1.21f,
            glassTintLightGray=.81f,glassTintDarkGray=.24f,refractionEnabled=false,refractionHeightDp=23f,
            refractionAmountDp=27f,refractionDepthEffect=.37f,chromaticAberrationDp=2.7f,
            edgeHighlightAlpha=.67f,edgeHighlightGray=.72f,darkHighlightMultiplier=1.3f,
            fallbackEdgeWidthDp=1.4f,fallbackLightAlpha=.29f,fallbackDarkAlpha=.21f,
            postRefractionBlurEnabled=false,postRefractionBlurRadiusDp=1.6f).normalized()
        val nav=NavigationGlassParameters(127f,tuning)
        val dimensions=NavigationBarGeometryParameters(selectedTarget=NavigationBarGeometryTargets.DYNAMIC,
            global=NavigationBarGeometry(13f,475f,72f),targets=mapOf(
                NavigationBarGeometryTargets.HOME to NavigationBarGeometry(7f,355f,56f),
                NavigationBarGeometryTargets.VIDEO to NavigationBarGeometry(23f,265f,64f),
                NavigationBarGeometryTargets.DYNAMIC to NavigationBarGeometry(41f,425f,78f)))
        val stored=SoftGlassParameters(nav,17f,dimensions)
        val restored=SoftGlassParameters.decode(stored.encode())
        check(restored==stored)
        check(restored.toNavigationSettings().toSoftGlassParameters()==stored)
        check(NavigationGlassParameters.decode(restored.toNavigationSettings().navigationGlassParameters)==nav)
        val material=createAdvancedMaterialSpec(true,restored.navigation.blurRadius,restored.navigation.fineTuning)
        check(material.blurRadius==127f && material.fineTuning==tuning)
        check(material.navigationTintAlpha==.52f && material.topBarTintAlpha==.31f)
        check(material.blurBrightness==.12f && material.blurContrast==.87f && material.noiseCoefficient==.17f)
        val recipe=DeadlinerGlassRecipes.floatingNavigation(material.fineTuning)
        check(recipe.blur.radiusMultiplier==.63f && recipe.blur.noiseMultiplier==1.7f && recipe.blur.tintAlphaMultiplier==1.21f)
        check(!recipe.refraction.enabled && recipe.refraction.height.value==23f && recipe.refraction.amount.value==27f)
        check(recipe.refraction.depthEffect==.37f && recipe.refraction.chromaticAberration.value==2.7f)
        check(recipe.edgeOptics.highlightAlpha==.67f && recipe.edgeOptics.highlightGray==.72f)
        check(recipe.edgeOptics.darkHighlightMultiplier==1.3f && recipe.edgeOptics.fallbackWidth.value==1.4f)
        check(recipe.edgeOptics.fallbackLightAlpha==.29f && recipe.edgeOptics.fallbackDarkAlpha==.21f)
        check(!recipe.layering.postRefractionBlurEnabled && recipe.layering.postRefractionBlurRadius.value==1.6f)

        // Fixed-width and weighted host panes must leave transparent gaps to content.
        check(NavigationHostMetrics.touchInterval(500,40,300,false)==(120 to 420))
        check(NavigationHostMetrics.touchInterval(500,40,300,true)==(80 to 380))
        check(NavigationHostMetrics.touchInterval(240,40,600,false)==(40 to 240))
        check(NavigationHostMetrics.touchInterval(500,0,300,false)==(100 to 400))
        check(NavigationHostMetrics.touchInterval(60,160,300,false)==(60 to 60))
        check(NavigationHostMetrics.touchInterval(60,160,300,true)==(0 to 0))

        NavigationBarGeometryBridge.applyRaw(dimensions.encode())
        for(target in NavigationBarGeometryTargets.all) {
            val saved=stored.geometryFor(target.key)
            val composed=MiuixFloatingTabBarGeometry.resolve(target.key)
            check(composed.leftMarginDp==saved.leftMarginDp)
            check(composed.maximumWidthDp==saved.maximumWidthDp && composed.heightDp==saved.heightDp)
        }
        var invalidations=0
        val observer=SnapshotStateObserver { it() }
        observer.start()
        observer.observeReads("video",{ _: String -> invalidations++ }) {
            MiuixFloatingTabBarGeometry.resolve(NavigationBarGeometryTargets.VIDEO)
        }
        val changed=dimensions.copy(targets=dimensions.targets+
            (NavigationBarGeometryTargets.VIDEO to NavigationBarGeometry(30f,280f,70f)))
        NavigationBarGeometryBridge.applyRaw(changed.encode());Snapshot.sendApplyNotifications()
        check(invalidations>0)
        check(MiuixFloatingTabBarGeometry.resolve(NavigationBarGeometryTargets.VIDEO).heightDp==70f)
        val synchronized=dimensions.copy(syncAll=true)
        NavigationBarGeometryBridge.applyRaw(synchronized.encode())
        NavigationBarGeometryTargets.all.forEach { target ->
            check(MiuixFloatingTabBarGeometry.resolve(target.key).heightDp==72f)
            check(MiuixFloatingTabBarGeometry.resolve(target.key).maximumWidthDp==475f)
        }
        NavigationBarGeometryBridge.applyRaw("")
        NavigationBarGeometryTargets.all.forEach { check(MiuixFloatingTabBarGeometry.resolve(it.key).heightDp==null) }
        observer.stop();observer.clear()
        println("Navigation parameters: complete upstream round-trip, optical recipe, independent/synchronized geometry and Compose invalidation passed")
    }
}
