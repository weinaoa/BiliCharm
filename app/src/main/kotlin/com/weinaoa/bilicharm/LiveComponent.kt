// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

internal enum class LiveComponent(val section: String, val label: String, val help: String) {
    FANS("直播间顶部", "粉丝团入口", "隐藏主播旁的爱心和等级"),
    VOYAGE("直播间顶部", "大航海入口", "隐藏主播旁的船锚"),
    AUDIENCE("直播间顶部", "高能榜", "隐藏右上角的观众头像和人数"),
    HOT("直播间顶部", "热门榜", "隐藏热门榜及全站排名"),
    POPULAR("直播间顶部", "人气榜", "隐藏人气榜及分区排名"),
    MEDAL("直播间顶部", "点亮勋章入口", "隐藏模块添加的入口，保留粉丝勋章设置"),
    MORE("直播间顶部", "更多直播入口", "隐藏文字入口，滑动手势仍由直播交互设置控制"),
    COMPANION("直播间顶部", "更多帮玩入口", "隐藏更多帮玩或更多陪玩入口"),
    PLANET("直播间顶部", "礼物星球", "隐藏礼物任务进度卡片"),
    WISHLIST("直播间顶部", "心愿单", "隐藏右上角与礼物星球轮播的心愿进度卡片"),
    BANNER("直播间顶部", "活动轮播", "隐藏顶部轮播的活动图片"),
    GIFT_BROADCAST("直播间顶部", "全站礼物播报", "隐藏其他直播间的送礼滚动横幅，保留本房间的礼物消息"),
    FULLSCREEN("直播播放器", "全屏按钮", "始终隐藏右下角的图标，仍可点击原位置全屏。优先于随弹幕显隐设置"),
    GUARD_STICKER("直播聊天区", "大航海贴纸", "隐藏画面中的“朋友圈”等大航海贴纸，保留主播旁的船锚"),
    EFFECT("直播聊天区", "进场横幅", "隐藏聊天区上方的进场动画"),
    JOIN("直播聊天区", "进场消息", "隐藏“进入直播间”提示，保留普通聊天"),
    LIKE("直播聊天区", "点赞提示条", "隐藏“大家正在点赞”和“点赞 +1”按钮"),
    PROMOTION("直播聊天区", "右侧推广卡片", "隐藏聊天区右侧的游戏、赛事等推广卡片"),
    CHAT_TOGGLE("直播聊天区", "平板弹幕区箭头", "仅平板横屏生效，隐藏后仍可点击原位置展开或收起弹幕区"),
    PANEL("直播间底部", "互动入口", "隐藏游戏手柄等外置互动按钮"),
    QUICK_GIFT("直播间底部", "快捷送礼", "隐藏人气票等快捷礼物按钮"),
    GIFT("直播间底部", "礼物入口", "隐藏打开礼物面板的按钮");

    fun hidden(config: Config) = config.b(ENABLED) && this in config.liveComponents
    fun applied() = FeatureProbe.entries.first { it.component == this }.applied()

    companion object {
        const val ENABLED = "LIVE_HIDE_COMPONENTS"
        const val ITEMS = "LIVE_COMPONENT_ITEMS"

        fun encode(selected: Set<LiveComponent>) =
            entries.filter { it in selected }.joinToString(",") { it.name }

        fun parse(value: String): Set<LiveComponent> =
            if (value.isEmpty()) emptySet() else value.split(',').mapTo(linkedSetOf(), ::valueOf)

        fun header(row: Int, label: String?): LiveComponent? = when (row) {
            1 -> when (label) {
                "first-line-fans-club-button" -> FANS
                "first-line-big-voyage-button" -> VOYAGE
                "first-line-online-rank-entry" -> AUDIENCE
                else -> null
            }
            2 -> when (label) {
                "second-line-hot-rank-entry" -> HOT
                "second-line-popular-rank-entry" -> POPULAR
                "second-line-more-live-entry" -> MORE
                "second-line-more-game-together-entry" -> COMPANION
                else -> null
            }
            3 -> when {
                label == "third-line-gift-star-entry" -> PLANET
                label == "third-line-wishlist-entry" -> WISHLIST
                label?.startsWith("third-line-operation-banner-") == true -> BANNER
                else -> null
            }
            else -> null
        }
    }
}
