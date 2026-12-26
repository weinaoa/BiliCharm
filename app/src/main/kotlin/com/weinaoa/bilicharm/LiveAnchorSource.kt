// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.view.View
import java.lang.reflect.Modifier

/** Read the P1 response held by this pager item's player, never the activity's last room. */
internal class LiveAnchorSource(dex: HostDex) {
    private val room = "com.bilibili.bililive.room.ui.roomv3"
    private val vm = dex.loader.loadClass("$room.player.LiveRoomPlayerViewModel")
    private val player = dex.loader.loadClass("$room.player.container.LiveRoomPlayerContainerView")
    private val model = player.fieldOfType(vm.name)
    private val anchorId = vm.getMethod("getAnchorId")

    // 8.95 exposes the room store through an interface. Later players hold its implementation.
    private val data = buildList<FieldRef> {
        dex.each { reader ->
            reader.findMethod("live room store constructors") {
                searchPackages("$room.base.roomdatastore")
                matcher { name("<init>") }
            }.forEach { constructor ->
                constructor.usingFields.filter { it.usingType.isWrite() }.map { it.field }.filterTo(this) {
                    it.className == constructor.className && it.typeName == "$room.base.roomdatastore.LiveRoomDataStore"
                }
            }
        }
    }.distinctBy { it.descriptor }.single().getFieldInstance(dex.loader).apply { isAccessible = true }
    private val link = anchorId.declaringClass.declaredFields.filterNot { Modifier.isStatic(it.modifiers) }
        .flatMap { context ->
            context.type.declaredFields.filter {
                !Modifier.isStatic(it.modifiers) && it.type.name.startsWith("$room.base.roomdatastore.") &&
                    it.type.isAssignableFrom(data.declaringClass)
            }.map { store -> context to store }
        }.single()
    private val info = data.type.fieldOfType("com.bilibili.bililive.videoliveplayer.net.beans.gateway.roominfo.BiliLiveRoomInfo")
    private val anchor = info.type.getDeclaredField("anchorInfo").apply { isAccessible = true }
    private val base = anchor.type.getDeclaredField("baseInfo").apply { isAccessible = true }
    private val roomId = vm.getMethod("getRoomId")
    private val essential = info.type.getDeclaredField("essentialInfo").apply { isAccessible = true }
    private val roomNumber = essential.type.getDeclaredField("roomId").apply { isAccessible = true }
    private val shortNumber = essential.type.getDeclaredField("shortId").apply { isAccessible = true }
    private val owner = essential.type.getDeclaredField("uid").apply { isAccessible = true }
    private val name = base.type.getDeclaredField("uName").apply { isAccessible = true }

    private fun Class<*>.fieldOfType(typeName: String) = declaredFields.single {
        !Modifier.isStatic(it.modifiers) && it.type.name == typeName
    }.apply { isAccessible = true }

    fun read(view: View): String? {
        if (!player.isInstance(view)) return null
        val current = model.get(view) ?: return null
        val id = (anchorId.invoke(current) as? Number)?.toLong() ?: return null
        if (id <= 0) return null
        var value: Any = current
        for (field in path) {
            if (!field.declaringClass.isInstance(value)) return null
            value = field.get(value) ?: return null
        }
        // baseInfo.uid can be absent even when the host has a complete nickname.
        val identity = essential.get(value) ?: return null
        val number = (roomId.invoke(current) as? Number)?.toLong() ?: return null
        if (id != owner.getLong(identity) || number <= 0 ||
            (number != roomNumber.getLong(identity) && number != shortNumber.getLong(identity))) return null
        val author = anchor.get(value) ?: return null
        return name.get(base.get(author) ?: return null) as? String
    }

    private val path = arrayOf(link.first, link.second, data, info).onEach { it.isAccessible = true }
}
