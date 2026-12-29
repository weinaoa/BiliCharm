/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

object SettingsPagesTest {
    @JvmStatic fun main(args: Array<String>) {
        check(SettingsPageBottomInsets.resolve(edge = true, navigation = 24, keyboard = 0) == SettingsPageBottomInsets(0, 24))
        check(SettingsPageBottomInsets.resolve(edge = false, navigation = 24, keyboard = 0) == SettingsPageBottomInsets(24, 0))
        for (edge in listOf(false, true)) {
            check(SettingsPageBottomInsets.resolve(edge, navigation = 24, keyboard = 300) == SettingsPageBottomInsets(300, 0))
            check(SettingsPageBottomInsets.resolve(edge, navigation = 0, keyboard = 0) == SettingsPageBottomInsets(0, 0))
        }
        val pages = SettingsPages.allPages()
        val fpsKey = DanmakuFps.KEY
        val legacyFps = SettingsStore.decode("""{"ENABLED":true}""", Config()).config
        check(legacyFps.b("ENABLED") && legacyFps.s(fpsKey) == "default")
        check(Config().s(fpsKey) == "default" && !FeatureProbe.VIDEO_FPS.enabled(legacyFps))
        check(SettingsSearch.find("弹幕帧率").any { it.field.key == fpsKey && it.page == "弹幕合并" })
        check(SettingsSearch.choices(fpsKey) == listOf("默认", "30", "60"))
        for (mode in DanmakuFps.options.keys) {
            val config = SettingsStore.decode(SettingsStore.encode(Config().with(fpsKey, mode)), Config()).config
            check(DanmakuFps.target(config) == mode.toFloatOrNull())
            check(!config.b("ENABLED") && config.s(fpsKey) == mode)
            check(FeatureProbe.LIVE_FPS.enabled(config) == (mode != "default"))
            check(FeatureProbe.VIDEO_FPS.enabled(config) == (mode != "default"))
        }
        check(runCatching { Config().with(fpsKey, "90") }.isFailure)
        val masterKey = LiveComponent.ENABLED
        val items = LiveComponent.ITEMS
        check("直播间组件隐藏" !in pages)
        val fix = "LIVE_DANMAKU_BUTTON_FIX"
        val sync = "LIVE_FULLSCREEN_BUTTON_SYNC"
        val marquee = LiveNameFit.MARQUEE
        check(SettingsPages.groups("直播").single { masterKey in it.keys }.keys == listOf(marquee, sync, fix, masterKey, items))
        check(SettingsSearch.find("昵称滚动").any { it.field.key == marquee && it.page == "直播" })
        check(!LiveNameFit.needed(Config()))
        val scrolling = SettingsStore.decode(SettingsStore.encode(Config().with(marquee, true)), Config()).config
        check(LiveNameFit.needed(scrolling) && !scrolling.b(masterKey) && FeatureProbe.ANCHOR_MARQUEE.enabled(scrolling))
        check(!Config().b(sync))
        check(SettingsSearch.find("隐藏全屏按钮").any { it.field.key == sync && it.page == "直播" })
        check(SettingsSearch.find("隐藏全屏按钮").any { it.field.key == items && it.page == "直播" })
        val previous = SettingsStore.decode("""{"$masterKey":true,"$items":"FANS","$sync":true}""", Config()).config
        check(!previous.b(marquee) && LiveNameFit.needed(previous))
        check(!LiveNameFit.needed(previous.with(masterKey, false)))
        check(!LiveComponent.FULLSCREEN.hidden(previous) && FeatureProbe.FULLSCREEN_BUTTON.enabled(previous))
        for (follow in listOf(false, true)) {
            val chosen = previous.with(sync, follow).with(items, "FANS,FULLSCREEN")
            val restored = SettingsStore.decode(SettingsStore.encode(chosen), Config()).config
            check(restored.b(sync) == follow && LiveComponent.FANS.hidden(restored))
            check(FeatureProbe.HIDE_FULLSCREEN.enabled(restored) && !FeatureProbe.FULLSCREEN_BUTTON.enabled(restored))
            for (released in listOf(restored.with(masterKey, false), restored.with(items, "FANS"))) {
                check(!FeatureProbe.HIDE_FULLSCREEN.enabled(released))
                check(FeatureProbe.FULLSCREEN_BUTTON.enabled(released) == follow)
            }
        }
        check(!Config().b(fix))
        check(SettingsSearch.find("弹幕按钮错位").any { it.field.key == fix && it.page == "直播" })
        val legacyLive = SettingsStore.decode("""{"LIVE_DISABLE_MORE_DRAWER":true}""", Config()).config
        check(!legacyLive.b(fix) && legacyLive.b("LIVE_DISABLE_MORE_DRAWER"))
        val fixed = SettingsStore.decode(SettingsStore.encode(legacyLive.with(fix, true)), Config()).config
        check(FeatureProbe.DANMAKU_BUTTON.enabled(fixed) && !fixed.b(masterKey))
        check(!FeatureProbe.FULLSCREEN_BUTTON.enabled(fixed))
        for (align in listOf(false, true)) for (follow in listOf(false, true)) {
            val live = legacyLive.with(fix, align).with(sync, follow)
            val saved = SettingsStore.decode(SettingsStore.encode(live), Config()).config
            check(FeatureProbe.FULLSCREEN_BUTTON.enabled(saved) == follow)
            check(FeatureProbe.DANMAKU_BUTTON.enabled(saved) == align)
            check(!saved.b(masterKey) && saved.b("LIVE_DISABLE_MORE_DRAWER"))
        }
        check(SettingsSearch.choices(items) == LiveComponent.entries.map { it.label })
        check(Config.FIELDS.none { it.key == "LIVE_HIDE_GAME_CARD" })
        for (query in listOf("游戏推广卡片", "全部右侧推广", "领电池", "右侧推广卡片")) {
            check(SettingsSearch.find(query).any { it.field.key == items && it.page == "直播" })
        }
        for (game in listOf(false, true)) for (all in listOf(false, true)) {
            val json = """{"LIVE_HIDE_GAME_CARD":$game,"LIVE_HIDE_PROMOTION":$all}"""
            val imported = SettingsStore.decode(json, Config())
            check(imported.skipped.isEmpty() && LiveComponent.PROMOTION.hidden(imported.config) == (game || all))
            val saved = SettingsStore.encode(imported.config.with(masterKey, false))
            val restored = SettingsStore.decode(saved, Config()).config
            check("LIVE_HIDE_GAME_CARD" !in saved && !restored.b(masterKey))
            check(restored.liveComponents == imported.config.liveComponents)
        }
        val legacy = SettingsStore.decode("""{"LIVE_HIDE_GAME_CARD":true,"LIVE_HIDE_LIKE":true}""", Config()).config
        check(legacy.liveComponents == setOf(LiveComponent.PROMOTION, LiveComponent.LIKE))
        check(legacy.b(masterKey))
        val arrow = LiveComponent.CHAT_TOGGLE
        fun migrateArrow(json: String, base: Config = Config()): Config {
            val result = SettingsStore.decode(json, base)
            check(result.skipped.isEmpty())
            val saved = SettingsStore.encode(result.config)
            check("LIVE_HIDE_CHAT_TOGGLE" !in saved)
            return SettingsStore.decode(saved, Config()).config
        }
        check(arrow.hidden(migrateArrow("""{"LIVE_HIDE_CHAT_TOGGLE":true}""")))
        check(!migrateArrow("""{"LIVE_HIDE_CHAT_TOGGLE":false}""").b(masterKey))
        check(arrow.hidden(migrateArrow("""{"$items":"","$masterKey":false,"LIVE_HIDE_CHAT_TOGGLE":true}""")))
        for (enabled in listOf(false, true)) {
            val merged = migrateArrow("""{"$items":"MORE","$masterKey":$enabled,"LIVE_HIDE_CHAT_TOGGLE":true}""")
            check(merged.liveComponents == setOf(arrow, LiveComponent.MORE))
            check(FeatureProbe.CHAT.enabled(merged) == enabled && LiveComponent.MORE.hidden(merged) == enabled)
            check(!arrow.hidden(merged.with(masterKey, false)))
            check(migrateArrow("""{"$items":"MORE","$masterKey":$enabled,"LIVE_HIDE_CHAT_TOGGLE":false}""")
                .liveComponents == setOf(LiveComponent.MORE))
        }
        val parked = Config().with(items, "MORE")
        check(!migrateArrow("""{"LIVE_HIDE_CHAT_TOGGLE":false}""", parked).b(masterKey))
        check(runCatching { migrateArrow("""{"$items":"","LIVE_HIDE_CHAT_TOGGLE":"true"}""") }.isFailure)
        check(runCatching { SettingsStore.decode("""{"LIVE_HIDE_GAME_CARD":"true"}""", Config()) }.isFailure)
        check(SettingsSearch.find("大家正在点赞").any { it.field.key == items })
        fun command(type: Int) = """{"cmd":"DM_INTERACTION","data":{"type":$type,"status":4}}"""
        check(LiveLikePrompt.isLikeCommand(command(106)))
        for (type in listOf(102, 103, 104, 105, 107)) check(!LiveLikePrompt.isLikeCommand(command(type)))
        check(!LiveLikePrompt.isLikeCommand("""{"cmd":"OTHER","data":{"type":106,"text":"DM_INTERACTION"}}"""))
        check(!LiveLikePrompt.isLikeCommand("""{"cmd":"DM_INTERACTION","data":{"type":106.5}}"""))
        check(!LiveLikePrompt.isLikeCommand("""{"cmd":"DM_INTERACTION","data":"""))
        val snapshot = """{"data":{"dm_combo":{"type":106},"room_info":{"room_id":123}}}"""
        val filtered = org.json.JSONObject(checkNotNull(LiveLikePrompt.withoutInitialLike(snapshot))).getJSONObject("data")
        check(!filtered.has("dm_combo") && filtered.getJSONObject("room_info").getInt("room_id") == 123)
        check(LiveLikePrompt.withoutInitialLike(snapshot.replace("106", "104")) == null)
        check(LiveLikePrompt.withoutInitialLike("dm_combo") == null)
        val guard = """{"item":{"dynamicStickerEnum":1,"tickerName":"任意文案"}}"""
        val gift = """{"item":{"dynamicStickerEnum":3,"giftID":456}}"""
        fun stickers(list: String) = """{"DYNAMIC_STICKERS":{"dynamic_stickers":[$list],"gift_menu":{"id":42}}}"""
        val mixed = org.json.JSONObject(checkNotNull(LiveGuardSticker.filter(stickers("$guard,$gift,$guard"))))
            .getJSONObject("DYNAMIC_STICKERS")
        check(mixed.getJSONObject("gift_menu").getInt("id") == 42)
        check(mixed.getJSONArray("dynamic_stickers").length() == 1)
        check(mixed.getJSONArray("dynamic_stickers").getJSONObject(0).getJSONObject("item").getInt("giftID") == 456)
        check(LiveGuardSticker.filter(stickers(guard))?.contains("\"dynamic_stickers\":[]") == true)
        check(LiveGuardSticker.filter(stickers("$gift,{},null")) == null)
        check(LiveGuardSticker.filter("invalid") == null)
        for (query in listOf("朋友圈", "全站第", "颜值人气", "大航海贴纸", "心愿单", "全站播报", "跨房送礼", "跑马灯"))
            check(SettingsSearch.find(query).any { it.field.key == items })
        val broadcast = LiveComponent.GIFT_BROADCAST
        check(!broadcast.hidden(previous))
        val banners = previous.with(items, "BANNER,GIFT_BROADCAST")
        val savedBanners = SettingsStore.decode(SettingsStore.encode(banners), Config()).config
        check(broadcast.hidden(savedBanners) && LiveComponent.BANNER.hidden(savedBanners))
        check(!broadcast.hidden(savedBanners.with(masterKey, false)))
        check(!LiveComponent.EFFECT.hidden(savedBanners) && !LiveComponent.GIFT.hidden(savedBanners))
        val old = Config(mapOf("LIVE_MEDAL" to true, "LIVE_DISABLE_MORE_DRAWER" to true))
        check(!old.b(masterKey) && old.liveComponents.isEmpty())
        for (item in LiveComponent.entries) {
            val draft = old.with(items, item.name)
            check(!item.hidden(draft))
            val selected = draft.with(masterKey, true)
            check(LiveComponent.entries.filter { it.hidden(selected) } == listOf(item))
            check(selected.b("LIVE_MEDAL") && selected.b("LIVE_DISABLE_MORE_DRAWER"))
            check(FeatureProbe.entries.single { it.component == item }.enabled(selected))
        }
        check(SettingsSearch.find("直播间组件隐藏").any { it.field.key == masterKey && it.page == "直播" })
        check(LiveComponent.header(1, "first-line-online-rank-entry") == LiveComponent.AUDIENCE)
        check(LiveComponent.header(1, "first-line-follow-button") == null)
        check(LiveComponent.header(1, "first-line-anchor-card-entry") == null)
        check(LiveComponent.header(2, "second-line-popular-rank-entry") == LiveComponent.POPULAR)
        check(LiveComponent.header(2, "second-line-hot-rank-entry") == LiveComponent.HOT)
        check(LiveComponent.header(2, "second-line-more-live-entry") == LiveComponent.MORE)
        check(LiveComponent.header(2, "second-line-more-game-together-entry") == LiveComponent.COMPANION)
        check(LiveComponent.header(2, "second-line-multiview-more-button") == null)
        check(SettingsSearch.find("更多陪玩").any { it.field.key == items })
        check(LiveComponent.header(2, "third-line-gift-star-entry") == null)
        check(LiveComponent.header(3, "third-line-operation-banner-3809") == LiveComponent.BANNER)
        check(LiveComponent.header(3, "third-line-gift-star-entry") == LiveComponent.PLANET)
        check(LiveComponent.header(3, "third-line-wishlist-entry") == LiveComponent.WISHLIST)
        check(LiveComponent.header(2, "third-line-wishlist-entry") == null)
        check(LiveComponent.header(3, "third-line-wishlist-entry-other") == null)
        check(LiveComponent.header(3, null) == null)
        check(pages.distinct() == pages)
        check(SettingsPages.categories.map { it.group }.distinct() == listOf("外观", "系统", "优化", "模块"))
        check(SettingsPages.categories.filter { it.group == "外观" }.map { it.title } == listOf("悬浮控件", "顶栏底栏", "我的"))
        val upgraded = Config(mutableMapOf("HOME_GLASS_BOTTOM_BAR" to true))
        check(!Config().b("HOME_GLASS_TOP_BAR") && !upgraded.b("HOME_GLASS_TOP_BAR"))
        check(!Config().with("HOME_GLASS_TOP_BAR", true).b("HOME_GLASS_BOTTOM_BAR"))
        check(SettingsPages.path("悬浮控件") == "外观 › 悬浮控件")
        check(SettingsPages.requiredMaster("悬浮控件") == null)
        val options = listOf("HOME_GLASS_ICON_STYLE", "HOME_GLASS_CUSTOM_ITEMS", "HOME_GLASS_ITEMS", "HOME_GLASS_ACTION")
        check(SettingsPages.groups("悬浮控件").first().keys ==
            listOf("HOME_GLASS_TOP_BAR", "HOME_GLASS_BOTTOM_BAR") +
            listOf("VIDEO_GLASS_TOP_BAR", "VIDEO_GLASS_BOTTOM_BAR", "DYNAMIC_GLASS_BOTTOM_BAR", BackToTop.KEY))
        val advancedPage = "主界面底栏高级设置"
        val (link, topLink) = SettingsPages.groups("悬浮控件").first().links
        check(link.page == advancedPage && link.title == advancedPage && link.enabledBy == "HOME_GLASS_BOTTOM_BAR")
        check(SettingsPages.requiredMaster(advancedPage) == link.enabledBy)
        check(SettingsPages.groups(advancedPage).flatMap { it.keys } == options)
        check(SettingsPages.path(advancedPage) == "外观 › 悬浮控件 › 主界面底栏高级设置")
        val custom = upgraded.with("HOME_GLASS_CUSTOM_ITEMS", true)
        val disabled = custom.with("HOME_GLASS_BOTTOM_BAR", false)
        for (key in options) {
            check(SettingsSearch.entries().single { it.field.key == key }.page == advancedPage)
            check(SettingsPages.floatingTabDisabled(disabled, key))
            check(!SettingsPages.floatingTabDisabled(custom, key))
        }
        check(SettingsPages.floatingTabDisabled(upgraded, "HOME_GLASS_ITEMS"))
        for (config in listOf(custom, disabled)) {
            check(BottomBarPolicy.showLabels(config))
            check(!BottomBarPolicy.showLabels(config.with("HOME_GLASS_DISPLAY", "icons")))
        }
        check(SettingsPages.links("悬浮控件") == listOf(link, topLink))
        check(upgraded.s("HOME_GLASS_DISPLAY") == "both")
        check(upgraded.with("HOME_GLASS_DISPLAY", "icons").s("HOME_GLASS_DISPLAY") == "icons")
        check(runCatching { upgraded.with("HOME_GLASS_DISPLAY", "invalid") }.isFailure)
        check("search" in BottomBarPolicy.actionKeys() && "search" !in BottomBarPolicy.KEYS)
        val floating = SettingsPages.groups("悬浮控件")
        check(floating.map { it.title } == listOf("悬浮控件", "外观设置"))
        check(floating.first().visibleFields.last().label == "回顶按钮")
        check(topLink.title == "回顶按钮高级设置" && topLink.page == topLink.title && topLink.enabledBy == BackToTop.KEY)
        check(SettingsPages.path(topLink.page) == "外观 › 悬浮控件 › 回顶按钮高级设置")
        check(SettingsPages.requiredMaster(topLink.page) == BackToTop.KEY)
        check(SettingsPages.groups(topLink.page).single().keys == listOf(BackToTop.X, BackToTop.Y))
        check(SettingsSearch.find("水平位置").first().page == topLink.page)
        check(SettingsSearch.find("垂直位置").first().page == topLink.page)
        check(!upgraded.b(BackToTop.KEY) && !Config().b(BackToTop.KEY))
        check(upgraded.n(BackToTop.X) == 50 && upgraded.n(BackToTop.Y) == 0)
        val top = Config().with(BackToTop.KEY, true).with(BackToTop.X, 0).with(BackToTop.Y, 100)
        check(!top.b("HOME_GLASS_BOTTOM_BAR") && SettingsStore.decode(SettingsStore.encode(top), Config()).config.values == top.values)
        check(SettingsSearch.find("返回顶部").any { it.field.key == BackToTop.KEY })
        check(SettingsSearch.find("刚在看").any { it.field.key == BackToTop.KEY })
        check(runCatching { top.with(BackToTop.X, 101) }.isFailure)
        check(runCatching { top.with(BackToTop.Y, -1) }.isFailure)
        check(floating[1].visibleFields.first().label == "强调颜色")
        check(floating[1].keys == listOf("HOME_GLASS_COLOR_MODE",
            "HOME_FLOATING_GLASS_EFFECTS", SoftGlassParameters.KEY))
        check(SettingsPages.groups("顶栏底栏").take(2).flatMap { it.keys } == listOf(TopBackground.KEY, "HOME_GLASS_DISPLAY"))
        for (position in listOf(0f, .5f, 1f)) {
            check(TopBackground.erase(TopBackground.ALL, position) == 255)
            check(TopBackground.erase(TopBackground.OFF, position) == 0)
        }
        check(TopBackground.erase(TopBackground.PARTIAL, 0f) == 0)
        check(TopBackground.erase(TopBackground.PARTIAL, .5f) == 128)
        check(TopBackground.erase(TopBackground.PARTIAL, 1f) == 255)
        check(Config().s(TopBackground.KEY) == "off" && upgraded.s(TopBackground.KEY) == "off")
        for (mode in listOf("all", "partial")) {
            val selected = upgraded.with(TopBackground.KEY, mode)
            check(selected.s(TopBackground.KEY) == mode && !selected.b("HOME_GLASS_TOP_BAR"))
        }
        check(runCatching { upgraded.with(TopBackground.KEY, "invalid") }.isFailure)
        check(SettingsPages.categories.filter { it.group == "系统" }.map { it.title } == listOf("系统栏", "媒体通知"))
        check(SettingsPages.categories.filter { it.group == "优化" }.map { it.title } == listOf("视频", "直播", "弹幕", "评论区"))
        check(SettingsPages.categories.single { it.page == "顶栏底栏" }.summary == "顶栏背景 • 显示模式 • 滑动收起")
        fun depth(page: String): Int = if (page == "home") 1 else SettingsPages.parent(page)?.let { depth(it) + 1 } ?: 2
        check(pages.all { depth(it) <= 3 }) { "Feature parameters must not create fourth-level pages" }
        val controls = pages.flatMap { page -> SettingsPages.groups(page).flatMap { it.keys } }
        val allFields = pages.flatMap { SettingsPages.groups(it) }.flatMap { it.fields }
        check(allFields.size == allFields.distinctBy { it.key }.size)
        check(allFields.toSet() == Config.FIELDS.toSet())
        val internal = allFields.filter { it.visibility == Config.Visibility.INTERNAL }
        check(internal.associate { it.key to SettingsPages.pageFor(it) } == mapOf(
            "PLAYER_LONG_PRESS_SPEED" to "视频播放", "HOME_GLASS_COLOR" to "悬浮控件"))
        for (field in internal) {
            check(!SettingsPages.visible(field, true, field.key))
            check(SettingsSearch.entries().none { it.field.key == field.key })
        }
        check(Config(Config().values).values == Config().values)
        val fields = Config.FIELDS - internal.toSet()
        val schema = fields.map { it.key }
        check(controls.distinct() == controls && controls.toSet() == schema.toSet())
        fields.forEach { field ->
            val page = SettingsPages.pageFor(field)
            check(page in pages)
            check(SettingsSearch.entries().single { it.field.key == field.key }.page == page)
            check(SettingsPages.groups(page).sumOf { it.keys.count { key -> key == field.key } } == 1)
        }
        val features = mapOf(
            "LIVE_MEDAL" to "粉丝勋章设置", "ENABLED" to "弹幕合并设置", CommentFilter.ENABLED to "评论过滤设置")
        for ((master, destination) in features) {
            val parent = SettingsPages.pageFor(Config.FIELDS.single { it.key == master })
            val card = SettingsPages.groups(parent).single { master in it.keys }
            check(card.links.single().let { it.page == destination && it.title == card.title + "具体设置" })
            check(SettingsPages.parent(destination) == parent && depth(destination) == 3)
            check(SettingsPages.links(destination).isEmpty())
            check(SettingsPages.requiredMaster(destination) == master)
        }
        val playback = SettingsPages.groups("视频播放").single { it.title == "倍速" }
        check(playback.links.isEmpty() && "长按倍速设置" !in pages)
        check(playback.keys == listOf("PLAYER_TRIPLE_SPEED_MENU", "PLAYER_LONG_PRESS_SPEED_VALUE", "PLAYER_LONG_PRESS_SPEED_LOCK", "PLAYER_SPEED_TIP"))
        val interactions = SettingsPages.groups("视频播放").single { it.title == "视频交互" }
        check(interactions.keys == listOf("FULLSCREEN_GESTURE", "FULLSCREEN_GESTURE_REVERSE", "STORY_DISABLE_LONG_PRESS_MENU"))
        check(SettingsPages.groups("媒体通知").single().keys == listOf("LIVE_MEDIA_NOTIFICATION", MediaIslandShare.SETTING))
        for ((query, key) in listOf("系统媒体通知" to "LIVE_MEDIA_NOTIFICATION", "超级岛拖拽分享" to MediaIslandShare.SETTING)) {
            val entry = SettingsSearch.find(query).first()
            check(entry.field.key == key && entry.category == "系统 › 媒体通知")
        }
        check(SettingsPages.path("导航栏适配说明") == "系统 › 系统栏 › 导航栏适配说明")
        for ((page, master, parameter) in listOf(
            Triple("顶栏底栏", "HOME_CUSTOM_BOTTOM_BAR", "HOME_BOTTOM_ITEMS"),
            Triple("视频播放", "FULLSCREEN_GESTURE", "FULLSCREEN_GESTURE_REVERSE")
        )) {
            val card = SettingsPages.groups(page).single { master in it.keys }
            check(parameter in card.keys && card.links.isEmpty())
            check(SettingsSearch.entries().single { it.field.key == parameter }.page == page)
        }
        check("原生底栏设置" !in pages && "全屏手势设置" !in pages)
        check(SettingsPages.pageFor(Config.FIELDS.single { it.key == "APP_THEME" }) == "home")
        check(SettingsPages.pageFor(Config.FIELDS.single { it.key == "DANMAKU_AIRBORNE" }) == "弹幕合并")
        check(SettingsSearch.find("空降返航").any { it.field.key == "DANMAKU_AIRBORNE" })
        check(SettingsPages.pageFor(Config.FIELDS.single { it.key == "REPORT_STATS" }) == "弹幕合并设置")
        check(SettingsPages.path("弹幕合并设置") == "优化 › 弹幕 › 弹幕合并设置")
        check(SettingsPages.path("评论过滤设置") == "优化 › 评论区 › 评论过滤设置")
        check(SettingsPages.path("运行诊断") == "模块 › 运行诊断")
        check(SettingsPages.groups("运行诊断").isEmpty())
        for (key in listOf("ADVANCED_USER", "REPORT_STATS", "REPORT_DETAILS", "THRESHOLD"))
            check(SettingsPages.visible(Config.FIELDS.single { it.key == key }, false, null))
        val advanced = Config.FIELDS.single { it.key == "MAX_DIST" }
        check(!SettingsPages.visible(advanced, false, null))
        check(SettingsPages.visible(advanced, true, null) && SettingsPages.visible(advanced, false, "MAX_DIST"))
        check(SettingsSearch.find("我的 列表").single().page == "我的")
        check(SettingsSearch.find("长按播放倍数").first().page == "视频播放")
        val draft = SettingsDraft(Config())
        draft.edit("HOME_GLASS_BOTTOM_BAR", true)
        draft.edit("HOME_GLASS_ICON_STYLE", "bilibili_default")
        pages.forEach { SettingsPages.groups(it) }
        check(draft.dirty() && !draft.committed().b("HOME_GLASS_BOTTOM_BAR"))
        draft.discard()
        check(!draft.dirty() && draft.current().values == Config().values)
        println("User layout: all ${schema.size} fields unique, feature switch/detail cards, three-level depth, prerequisites, search and drafts verified")
    }
}
