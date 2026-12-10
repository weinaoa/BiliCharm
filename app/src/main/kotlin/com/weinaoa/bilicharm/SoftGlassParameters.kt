/* SPDX-License-Identifier: GPL-3.0-only */
package com.weinaoa.bilicharm

import com.weinaoa.bilicharm.hypermodifier.model.AdvancedMaterialFineTuning
import com.weinaoa.bilicharm.hypermodifier.runtime.NavigationBarGeometry
import com.weinaoa.bilicharm.hypermodifier.runtime.NavigationBarGeometryParameters
import com.weinaoa.bilicharm.hypermodifier.runtime.NavigationGlassParameters

/** Storage envelope only. Upstream owns every material/geometry value and normalization rule. */
internal data class SoftGlassParameters(
    val navigation: NavigationGlassParameters = NavigationGlassParameters.Default,
    val lift: Float = 2f,
    val geometry: NavigationBarGeometryParameters = NavigationBarGeometryParameters.Default,
) {
    fun normalized() = copy(navigation=navigation.normalized(),
        lift=if(lift.isFinite()) lift.coerceIn(0f,48f) else 2f,geometry=geometry.normalized())
    fun encode(): String {
        val value=normalized()
        return "3|${value.lift}|${value.navigation.encode()}|${value.geometry.encode()}"
    }
    fun geometryFor(key: String): NavigationBarGeometry =
        (if(geometry.syncAll) geometry.global else geometry.targets[key] ?: NavigationBarGeometry()).normalized()

    companion object {
        const val KEY="HOME_GLASS_PARAMETERS"
        val Default=SoftGlassParameters()
        private var cachedRaw: String?=null
        private var cached=Default
        @Synchronized fun from(config: Config): SoftGlassParameters {
            val raw=config.s(KEY)
            if(raw!=cachedRaw) { cached=decode(raw);cachedRaw=raw }
            return cached
        }
        fun decode(raw: String): SoftGlassParameters {
            if(raw.isBlank()) return Default
            val parts=raw.split('|',limit=4)
            if(parts.firstOrNull()=="3") {
                if(parts.size!=4) return Default
                return SoftGlassParameters(NavigationGlassParameters.decode(parts[2]),
                    parts[1].toFloatOrNull() ?: 2f,NavigationBarGeometryParameters.decode(parts[3])).normalized()
            }
            return migrateLegacy(raw)
        }
        // Historical 0.15.28-0.15.37 encoding, used only to preserve saved settings.
        // It must not silently inherit future constructor defaults from upstream.
        private fun migrateLegacy(raw: String): SoftGlassParameters {
            val p=raw.split('|')
            if(!((p[0]=="1" && p.size==26) || (p[0]=="2" && p.size==27))) return Default
            val historical=floatArrayOf(84f,2f,1.096648f,.095f,0f,1f,.75f,.4f,1f,.9f,
                .97709495f,.12f,1f,18f,18f,.6f,1f,.9f,.98826814f,.21994415f,.5f,.46f,.08f,1f,.5f,.75f)
            fun number(i: Int)=p.getOrNull(i+1)?.toFloatOrNull()?.takeIf { it.isFinite() } ?: historical[i]
            val tuning=AdvancedMaterialFineTuning(saturationMultiplier=number(2),noiseCoefficient=number(3),
                brightness=number(4),contrast=number(5),navigationTintAlpha=number(6),
                glassBlurRadiusMultiplier=number(7),glassNoiseMultiplier=number(8),glassTintAlphaMultiplier=number(9),
                glassTintLightGray=number(10),glassTintDarkGray=number(11),refractionEnabled=number(12)>=.5f,
                refractionHeightDp=number(13),refractionAmountDp=number(14),refractionDepthEffect=number(15),
                chromaticAberrationDp=number(16),edgeHighlightAlpha=number(17),edgeHighlightGray=number(18),
                darkHighlightMultiplier=number(19),fallbackEdgeWidthDp=number(20),fallbackLightAlpha=number(21),
                fallbackDarkAlpha=number(22),postRefractionBlurEnabled=number(23)>=.5f,
                postRefractionBlurRadiusDp=number(24),topBarTintAlpha=number(25))
            return SoftGlassParameters(NavigationGlassParameters(number(0),tuning),number(1)).normalized()
        }
    }
}
