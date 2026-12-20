// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

object FeatureDiagnosticsTest {
    @JvmStatic fun main(args: Array<String>) {
        val defaults = Config()
        val probes = FeatureProbe.entries
        check(probes.all { it.snapshot(defaults, 35).state == CheckState.OFF })
        check(probes.map { it.title }.distinct().size == probes.size)
        check(SettingsSearch.find("功能检测").any { it.page == "功能检测" && it.navigation })
        check(SettingsPages.path("功能检测") == "模块 › 运行诊断 › 功能检测")
        val video = FeatureProbe.LOCK
        val config = defaults.with(video.key, true).with(FeatureProbe.HOME_TOP.key, true)
            .with(FeatureProbe.HOME_BOTTOM.key, true)
        fun FeatureProbe.result() = snapshot(config, 35)
        check(video.result().state == CheckState.LOADING)
        FeatureAdapter.finished = true
        check(video.result().state == CheckState.ABSENT)
        val adapter = video.adapter
        adapter.install {
            check(FeatureAdapter.current() == adapter)
            val nested = FeatureAdapter.STORY
            val cause = IllegalStateException("private")
            check(runCatching { nested.install { throw cause } }.exceptionOrNull() === cause)
            check(FeatureAdapter.current() == adapter)
            adapter.attached.incrementAndGet()
        }
        check(FeatureAdapter.current() == null)
        check(FeatureProbe.STORY.result().state == CheckState.FAILED)
        check(video.result().state == CheckState.READY)
        adapter.callbacks.incrementAndGet()
        check(video.result().state == CheckState.CALLED)
        video.speedResult(true, false)
        video.speedResult(true, true)
        check(video.result().state == CheckState.VERIFIED)
        check("锁定 1 · 恢复 1" in video.result().detail)
        adapter.failure("挂载失败", IllegalArgumentException("private"))
        check(video.result().state == CheckState.PARTIAL)
        video.speedResult(false, false)
        check(video.result().state == CheckState.ERROR)
        check(video.snapshot(defaults, 35).detail.isEmpty())
        FeatureAdapter.HOME.install(observer = true) {}
        FeatureAdapter.HOME.callbacks.incrementAndGet()
        FeatureProbe.HOME_TOP.applied()
        check(FeatureProbe.HOME_TOP.snapshot(config, 32).state == CheckState.UNSUPPORTED)
        check(FeatureProbe.HOME_TOP.result().state == CheckState.APPLIED)
        check(FeatureProbe.HOME_BOTTOM.result().state == CheckState.READY)
        val report = FeatureReport("test", probes.map { it.result() })
        check(report.enabled == 4 && report.issues == 2 && report.executed == 1)
        check("private" !in report.copyText())
        check(probes.all { it.title in report.copyText() })
        println("Feature checks: ${probes.size} probes, shared adapters, nested setup, outcomes and sanitized report passed")
    }
}
