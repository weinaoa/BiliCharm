/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

object ModuleUpdatePolicyTest {
    @JvmStatic fun main(args: Array<String>) {
        check(ModuleUpdatePolicy.newer("v0.18.1", "0.18.0"))
        check(ModuleUpdatePolicy.newer("1.0.0", "0.99.99"))
        check(!ModuleUpdatePolicy.newer("v1.0.0", "1.0.0-c146851-r10"))
        check(ModuleUpdatePolicy.newer("v1.0.1", "1.0.0-c146851-r10"))
        check(!ModuleUpdatePolicy.newer("0.18.0", "0.18.0"))
        check(!ModuleUpdatePolicy.newer("v0.17.9", "0.18.0"))
        check(!ModuleUpdatePolicy.newer("latest", "0.18.0"))
        check(!ModuleUpdatePolicy.newer("99999999999999.0.0", "0.18.0"))
        check(ModuleUpdatePolicy.release("v0.18.1", "https://github.com/weinaoa/BiliCharm/releases/tag/v0.18.1") != null)
        check(ModuleUpdatePolicy.release("v0.18.1", "https://github.com/weinaoa/bilicharm/releases/tag/v0.18.1") != null)
        check(ModuleUpdatePolicy.release("v0.18.1", "https://github.com/weinaoa/bilitool/releases/tag/v0.18.1") == null)
        val release = ModuleUpdatePolicy.Release("v0.18.1", "https://github.com/weinaoa/BiliCharm/releases/tag/v0.18.1")
        check(ModuleUpdatePolicy.notice(release, "0.18.0", "") == ModuleUpdatePolicy.Notice.NEW)
        check(ModuleUpdatePolicy.notice(release, "0.18.0", "v0.18.1") == ModuleUpdatePolicy.Notice.IGNORED)
        check(ModuleUpdatePolicy.notice(release.copy(tag = "v0.18.2"), "0.18.0", "v0.18.1") == ModuleUpdatePolicy.Notice.NEW)
        check(ModuleUpdatePolicy.notice(release, "0.18.2", "v0.18.1") == ModuleUpdatePolicy.Notice.CURRENT)
        for (url in listOf("http://github.com/weinaoa/BiliCharm/releases/tag/v0.18.1",
            "https://github.com.evil.test/weinaoa/BiliCharm/releases/tag/v0.18.1",
            "https://github.com/other/repo/releases/tag/v0.18.1", "https://user@github.com/weinaoa/BiliCharm/releases/tag/v0.18.1"))
            check(ModuleUpdatePolicy.release("v0.18.1", url) == null)
        check(ModuleUpdatePolicy.release("invalid", "https://github.com/weinaoa/BiliCharm/releases/tag/invalid") == null)
        val legacy = Config(mutableMapOf("APP_THEME" to "dark", "PLAYER_LONG_PRESS_SPEED_VALUE" to 350))
        check(legacy.s("APP_LANGUAGE") == "zh-CN" && !legacy.b("HIDE_LAUNCHER_ICON") && legacy.s("IGNORED_UPDATE").isEmpty())
        check(legacy.s("APP_THEME") == "dark" && legacy.n("PLAYER_LONG_PRESS_SPEED_VALUE") == 350)
        check(legacy.with("IGNORED_UPDATE", "v0.18.1").s("IGNORED_UPDATE") == "v0.18.1")
        println("Release policy: semantic numeric ordering, invalid data / external URLs rejected, module-option migration passed")
    }
}
