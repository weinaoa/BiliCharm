/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm

import android.app.Notification
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.os.Build

internal object MediaIslandHook {
    private const val VIDEO_URL = "com.weinaoa.bilicharm.VIDEO_SHARE_URL"
    val xiaomi = listOf("Xiaomi", "Redmi", "POCO").any { it.equals(Build.MANUFACTURER, true) }

    fun installVideo(dex: HostDex, enabled: () -> Boolean) {
        if (!xiaomi) return
        val (build, session, platformSession) = MediaNotificationLocator.resolve(dex)
        val recent = if (dex.known895) {
            installLegacyMetadata(dex, enabled)
            null
        } else bindVideoIdentity(dex, enabled)

        HookRuntime.hookMethod(build, object : MethodHook() {
            override fun afterHookedMethod(p: MethodHookParam) {
                if (p.hasThrowable() || !enabled()) return
                val notification = p.result as? Notification ?: return
                val compat = session.get(p.thisObject) ?: return
                val media = platformSession.invoke(compat) as? MediaSession ?: return
                val data = media.controller.metadata ?: return
                addShare(notification, data.getString(MediaMetadata.METADATA_KEY_TITLE),
                    data.getString(MediaMetadata.METADATA_KEY_ARTIST),
                    data.getString(VIDEO_URL) ?: recent?.lookup(data.getString(MediaMetadata.METADATA_KEY_MEDIA_ID)))
            }
        })
        android.util.Log.i("BiliCharm", "MEDIA_ISLAND_VIDEO_READY")
    }

    private fun installLegacyMetadata(dex: HostDex, enabled: () -> Boolean) {
        val loader = dex.loader
        val producer = dex.method("video metadata builder") {
            searchPackages("com.bilibili.playerbizcommon.features.background")
            matcher { paramTypes(); returnType("android.support.v4.media.MediaMetadataCompat")
                usingStrings(MediaMetadata.METADATA_KEY_MEDIA_ID, MediaMetadata.METADATA_KEY_ARTIST, "getMetadata duration: ") }
        }
        val metadata = producer.getMethodInstance(loader)
        val snapshot = producer.invokes.distinctBy { it.descriptor }.single {
            it.className == producer.className && it.paramCount == 0 && it.returnTypeName == "tv.danmaku.bili.ui.player.data.VideoData"
        }.getMethodInstance(loader).apply { isAccessible = true }
        val aid = Reflector.findField(snapshot.returnType, "avid")
        val page = Reflector.findField(snapshot.returnType, "page")
        val builder = loader.loadClass(metadata.returnType.name + "\$Builder")
        val copy = builder.getConstructor(metadata.returnType)
        val put = builder.getMethod("putString", String::class.java, String::class.java)
        val finish = builder.getMethod("build")
        val getString = metadata.returnType.getMethod("getString", String::class.java)
        HookRuntime.hookMethod(metadata, object : MethodHook() {
            override fun afterHookedMethod(p: MethodHookParam) {
                if (p.hasThrowable() || !enabled()) return
                val original = p.result ?: return
                // Virtual dispatch selects the playlist or detail player's current VideoData.
                val item = snapshot.invoke(p.thisObject) ?: return
                val mediaId = getString.invoke(original, MediaMetadata.METADATA_KEY_MEDIA_ID) as? String
                val url = MediaIslandShare.videoUrl(aid.getLong(item), page.getInt(item), mediaId) ?: return
                val enriched = copy.newInstance(original)
                put.invoke(enriched, VIDEO_URL, url)
                p.result = finish.invoke(enriched)
            }
        })
    }

    private fun bindVideoIdentity(dex: HostDex, enabled: () -> Boolean): VideoIdentities {
        val update = dex.method("video session metadata") {
            matcher {
                paramTypes("android.support.v4.media.session.MediaSessionCompat")
                returnType("void")
                usingStrings(MediaMetadata.METADATA_KEY_MEDIA_ID, MediaMetadata.METADATA_KEY_ARTIST,
                    "getMetadata duration: ")
            }
        }
        val snapshot = update.invokes.distinctBy { it.descriptor }.single {
            it.paramCount == 0 && it.returnTypeName == "tv.danmaku.bili.ui.player.data.VideoData"
        }.getMethodInstance(dex.loader).apply { isAccessible = true }
        val source = update.invokes.distinctBy { it.descriptor }.single {
            it.className == update.className && it.paramCount == 0 && it.returnTypeName == snapshot.declaringClass.name
        }.getMethodInstance(dex.loader).apply { isAccessible = true }
        val aid = Reflector.findField(snapshot.returnType, "avid")
        val page = Reflector.findField(snapshot.returnType, "page")
        val recent = VideoIdentities()
        HookRuntime.hookMethod(update.getMethodInstance(dex.loader), object : MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                if (!enabled() || param.hasThrowable()) return
                val producer = source.invoke(param.thisObject) ?: return
                val item = snapshot.invoke(producer) ?: return
                recent.record(aid.getLong(item), page.getInt(item))
            }
        })
        return recent
    }

    // The session can publish after the source update returns. Match its observed
    // media ID against real host snapshots, dropping ambiguous concatenations.
    private class VideoIdentities {
        private val urls = LinkedHashMap<String, String?>()

        @Synchronized fun record(aid: Long, page: Int) {
            val id = "$aid$page"
            val url = MediaIslandShare.pageUrl(aid, page) ?: return
            val match = if (urls.containsKey(id) && urls[id] != url) null else url
            urls.remove(id)
            urls[id] = match
            if (urls.size > 16) urls.remove(urls.keys.first())
        }

        @Synchronized fun lookup(id: String?): String? = urls[id]
    }

    class LiveRoomIdentity(loader: ClassLoader) {
        private val service = loader.loadClass("com.bilibili.bililive.room.roomplayer.background.LiveBackgroundService")
        private val params = loader.loadClass("com.bilibili.bililive.blps.playerwrapper.context.PlayerParams")
        private val callbackField = service.declaredFields.single { field ->
            field.type.declaredFields.any { it.type == params } ||
                (field.type.isInterface && field.type.declaredMethods.any { method ->
                    method.parameterCount == 0 && method.returnType.name == "tv.danmaku.bili.ui.player.data.VideoData"
                })
        }.apply { isAccessible = true }
        private val business = Reflector.findField(params, "playerMediaBusinessInfo")
        private val room = business.type.getMethod("getRoomId")

        fun url(owner: Any): String? {
            if (!service.isInstance(owner)) return null
            val callback = callbackField.get(owner) ?: return null
            val field = generateSequence<Class<*>>(callback.javaClass) { it.superclass }
                .flatMap { it.declaredFields.asSequence() }.singleOrNull { it.type == params } ?: return null
            field.isAccessible = true
            val player = field.get(callback) ?: return null
            val info = business.get(player) ?: return null
            return MediaIslandShare.roomUrl(room.invoke(info) as? Long ?: return null)
        }
    }

    fun addShare(notification: Notification, title: String?, content: String?, url: String?) {
        val extras = notification.extras
        val payload = MediaIslandShare.payload(extras.getString(MediaIslandShare.EXTRA), title, content, url)
        if (payload != null) {
            extras.putString(MediaIslandShare.EXTRA, payload)
            FeatureProbe.ISLAND.applied()
        }
    }
}
