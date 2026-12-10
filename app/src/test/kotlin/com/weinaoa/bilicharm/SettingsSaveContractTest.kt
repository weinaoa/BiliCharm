/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

object SettingsSaveContractTest {
    @JvmStatic fun main(args: Array<String>) {
        check(SettingsSaveContract.allowed("tv.danmaku.bili", SettingsSaveContract.ACTION))
        for (caller in listOf(null, "android", "com.example.other", "tv.danmaku.bili.attacker"))
            check(!SettingsSaveContract.allowed(caller, SettingsSaveContract.ACTION))
        check(!SettingsSaveContract.allowed("tv.danmaku.bili", null))
        check(!SettingsSaveContract.allowed("tv.danmaku.bili", "wrong.action"))
        check(SettingsSaveContract.digest("hello") == "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824")
        val json = "{\"APP_LANGUAGE\":\"繁體中文\",\"value\":\"\\n\"}"
        check(SettingsSaveContract.digest(json).length == 64)
        check(SettingsSaveContract.digest(json) != SettingsSaveContract.digest(json + " "))
        check(SettingsSaveContract.nextRevision(100, 50) == 101L)
        check(SettingsSaveContract.nextRevision(100, 200) == 200L)
        check(!SettingsSaveContract.useRemote(0, 0, false)) // Keep legacy host settings when neither side has an acknowledgement.
        check(SettingsSaveContract.useRemote(0, 200, false)) // Recover a stale cache after a confirmed module save.
        check(!SettingsSaveContract.useRemote(200, 100, false))
        check(SettingsSaveContract.useRemote(200, 200, false)) // Repair data inconsistent with its acknowledged revision.
        check(!SettingsSaveContract.useRemote(0, 200, true)) // Never overwrite an unsynchronized host edit.
        check(SettingsSaveContract.cacheWriter("tv.danmaku.bili"))
        for (process in listOf(null, "", "tv.danmaku.bili:web", "tv.danmaku.bili:ijkservice", "tv.danmaku.bili:download"))
            check(!SettingsSaveContract.cacheWriter(process))
        println("Foreground save: trusted caller/action and exact UTF-8 acknowledgement digest verified")
    }
}
