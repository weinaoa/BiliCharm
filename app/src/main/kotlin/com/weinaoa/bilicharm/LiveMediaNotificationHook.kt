/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.app.Notification
import android.app.Service
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import java.lang.reflect.Field
import java.lang.reflect.Modifier
import java.util.function.Supplier

// Older builders have a single service reference. On 9.10 two fields have
// that type, but only one supplies the context used by the notification.
internal fun liveServiceField(helper: Class<*>, service: Class<*>, reads: () -> Set<Field>): Field {
    val fields = helper.declaredFields.filter { it.type == service && !Modifier.isStatic(it.modifiers) }
    val candidates = if (fields.size > 1) fields.intersect(reads()) else fields
    return candidates.singleOrNull()?.apply { isAccessible = true }
        ?: throw NoSuchFieldException("live notification service: ${fields.size} declared, ${candidates.size} matched")
}

/** Keep the host session, transport callbacks and notification ID. */
class LiveMediaNotificationHook(private val settings: Supplier<Config>) {
    internal fun install(dex: HostDex) {
        val loader = dex.loader
        val data = loader.loadClass("com.bilibili.bililive.room.roomplayer.background.LiveNotificationData")
        val stateMethod = dex.method("live playback state") {
            searchPackages("com.bilibili.bililive")
            matcher {
                paramTypes("int")
                returnType("void")
                usingStrings("MediaSession error: ", "LiveBackgroundPlayerService")
            }
        }.getMethodInstance(loader)
        val service = stateMethod.declaringClass
        require(Service::class.java.isAssignableFrom(service))
        val builder = dex.method("live notification builder") {
            matcher {
                paramTypes(data, Bitmap::class.java)
                returnType(Notification::class.java)
                usingStrings("buildNotificationWithDate")
            }
        }
        val buildMethod = builder.getMethodInstance(loader)
        val helper = buildMethod.declaringClass
        val ownerField = liveServiceField(helper, service) {
            builder.usingFields.filter {
                it.usingType.isRead() && it.field.className == helper.name && it.field.typeName == service.name
            }.mapTo(mutableSetOf()) { it.field.getFieldInstance(loader) }
        }
        val sessionField = service.declaredFields.single {
            it.type.name == "android.support.v4.media.session.MediaSessionCompat"
        }.apply { isAccessible = true }
        val actions = LiveNotificationActions(helper, service, dex)
        val identity = runCatching { MediaIslandHook.LiveRoomIdentity(loader) }
            .onFailure { HookRuntime.log("[BiliCharm] LIVE_ISLAND_IDENTITY_UNAVAILABLE: " + it.javaClass.simpleName) }
            .getOrNull()
        fun session(owner: Any): MediaSession? {
            val compat = sessionField.get(owner) ?: return null
            return Reflector.callMethod(compat, "getMediaSession") as? MediaSession
        }
        HookRuntime.hookMethod(stateMethod, object : MethodHook() {
            override fun afterHookedMethod(p: MethodHookParam) {
                if (p.hasThrowable() || !settings.get().b("LIVE_MEDIA_NOTIFICATION")) return
                val media = session(p.thisObject!!) ?: return
                val state = p.args[0] as Int
                // A live stream has no seekable duration or previous/next track.
                media.setPlaybackState(PlaybackState.Builder()
                    .setState(state, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 0f)
                    .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
                        PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP).build())
            }
        })
        HookRuntime.hookMethod(buildMethod, object : MethodHook() {
            override fun afterHookedMethod(p: MethodHookParam) {
                if (p.hasThrowable() || !settings.get().b("LIVE_MEDIA_NOTIFICATION")) return
                val old = p.result as? Notification ?: return
                val owner = ownerField.get(p.thisObject) as? Service ?: return
                val media = session(owner) ?: return
                val info = p.args[0] ?: return
                fun label(name: String) = Reflector.callMethod(info, name) as? String
                val playing = media.controller.playbackState?.state == PlaybackState.STATE_PLAYING
                val stop = actions.get(owner, p.thisObject, "stop") ?: return
                val toggle = actions.get(owner, p.thisObject, if (playing) "pause" else "play") ?: return
                val metadata = media.controller.metadata
                val hostTitle = label("getTitle").orEmpty()
                val title = if (hostTitle.startsWith("哔哩哔哩") && hostTitle.contains("正在直播"))
                    label("getSubTitle") ?: hostTitle else hostTitle
                val artist = label("getUpName").orEmpty()
                if (metadata != null && (metadata.containsKey(MediaMetadata.METADATA_KEY_DURATION) ||
                        metadata.getString(MediaMetadata.METADATA_KEY_TITLE) != title ||
                        metadata.getString(MediaMetadata.METADATA_KEY_ARTIST) != artist)) {
                    // SystemUI reads the session metadata, ahead of Notification.contentTitle.
                    // Omit duration entirely for a live stream, as PiliPlus does for live MediaItem.
                    val clean = MediaMetadata.Builder()
                    for (key in arrayOf(MediaMetadata.METADATA_KEY_MEDIA_ID, MediaMetadata.METADATA_KEY_MEDIA_URI,
                        MediaMetadata.METADATA_KEY_ALBUM, MediaMetadata.METADATA_KEY_ART_URI,
                        MediaMetadata.METADATA_KEY_ALBUM_ART_URI, MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)) {
                        metadata.getString(key)?.let { clean.putString(key, it) }
                    }
                    for (key in arrayOf(MediaMetadata.METADATA_KEY_ART, MediaMetadata.METADATA_KEY_ALBUM_ART,
                        MediaMetadata.METADATA_KEY_DISPLAY_ICON)) {
                        metadata.getBitmap(key)?.takeUnless { it.isRecycled }?.let { clean.putBitmap(key, it) }
                    }
                    clean.putString(MediaMetadata.METADATA_KEY_TITLE, title)
                        .putString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE, title)
                        .putString(MediaMetadata.METADATA_KEY_ARTIST, artist)
                        .putString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE, artist)
                    media.setMetadata(clean.build())
                }
                media.setSessionActivity(old.contentIntent)
                val art = (p.args[1] as? Bitmap)?.takeUnless { it.isRecycled }
                    ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                val notification = Notification.Builder(owner, old.channelId)
                    .setSmallIcon(old.smallIcon)
                    .setContentTitle(title)
                    .setContentText(artist)
                    .setSubText("正在直播")
                    .setLargeIcon(art)
                    .setContentIntent(old.contentIntent)
                    .setDeleteIntent(stop)
                    .setVisibility(Notification.VISIBILITY_PUBLIC)
                    .setOnlyAlertOnce(true)
                    .setShowWhen(false)
                    .setCategory(Notification.CATEGORY_TRANSPORT)
                    .setOngoing(playing)
                    .addAction(if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                        if (playing) "暂停" else "播放", toggle)
                    .addAction(android.R.drawable.ic_menu_close_clear_cancel, "停止", stop)
                    .setStyle(Notification.MediaStyle().setMediaSession(media.sessionToken)
                        .setShowActionsInCompactView(0))
                    .build()
                p.result = notification
                FeatureProbe.MEDIA.applied()
                old.extras.getString(MediaIslandShare.EXTRA)?.let { notification.extras.putString(MediaIslandShare.EXTRA, it) }
                if (MediaIslandHook.xiaomi && settings.get().b(MediaIslandShare.SETTING)) {
                    // A changed room adapter should only disable sharing for this notification.
                    val roomUrl = try {
                        identity?.url(owner)
                    } catch (_: ReflectiveOperationException) {
                        null
                    }
                    MediaIslandHook.addShare(notification, title, artist, roomUrl)
                }
                HookRuntime.log("[BiliCharm] LIVE_MEDIA_STYLE state=${media.controller.playbackState?.state}")
            }
        })
        HookRuntime.log("[BiliCharm] LIVE_MEDIA_READY native session + MediaStyle")
    }
}
