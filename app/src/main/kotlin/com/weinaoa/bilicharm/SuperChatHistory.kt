// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

internal data class SuperChatMedal(val name: String, val level: Int, val start: Int, val end: Int, val text: Int)

internal data class SuperChat(
    val id: Long, val sender: String, val message: String, val price: Int,
    val sent: Long, val expires: Long, val face: String? = null, val guard: Int = 0,
    val translation: String? = null, val medal: SuperChatMedal? = null
) {
    fun activeAt(seconds: Long) = expires > seconds
    fun colorsAt(seconds: Long): SuperChatTier.Colors {
        val tier = SuperChatTier.forPrice(price)
        // Missing end times are not evidence that the host expired the message.
        return if (expires > 0 && !activeAt(seconds)) tier.expired else tier.live
    }
}

/** Paired header and body colors of the six LAPLACE Chat preview tiers. */
internal enum class SuperChatTier(header: Int, body: Int) {
    BLUE(0xffb3d8ff.toInt(), 0xff006fe6.toInt()),
    GREEN(0xffbdf0d2.toInt(), 0xff1db45c.toInt()),
    GOLD(0xffffe9bc.toInt(), 0xffeb9c00.toInt()),
    ORANGE(0xffffd9ba.toInt(), 0xffde6502.toInt()),
    RED(0xfffac0cb.toInt(), 0xffe9163c.toInt()),
    CRIMSON(0xfff7abb9.toInt(), 0xffa30f2a.toInt());

    data class Colors(val header: Int, val body: Int, val text: Int)

    val live = Colors(header, body, 0xffffffff.toInt())
    // Reuse the tier's pastel tint for the body and a lighter shade for the header.
    val expired = Colors(lighten(header), header, 0xff252833.toInt())

    private fun lighten(color: Int): Int {
        fun channel(shift: Int) = (((color ushr shift and 255) + 255) / 2) shl shift
        return 0xff000000.toInt() or channel(16) or channel(8) or channel(0)
    }

    companion object {
        fun forPrice(yuan: Int) = when {
            yuan >= 2000 -> CRIMSON
            yuan >= 1000 -> RED
            yuan >= 500 -> ORANGE
            yuan >= 100 -> GOLD
            yuan >= 50 -> GREEN
            else -> BLUE
        }
    }
}

/** Main thread only. Display expiry changes the card, never the history. */
internal class SuperChatHistory {
    private class Room {
        val items = mutableMapOf<Long, SuperChat>()
        val unread = mutableSetOf<Long>()
        val removed = linkedSetOf<Long>()
    }

    private val rooms = LinkedHashMap<Long, Room>(8, 0.75f, true)
    private val newest = compareByDescending<SuperChat> { it.sent }.thenByDescending { it.id }

    private fun stateFor(room: Long): Room {
        val state = rooms.getOrPut(room) { Room() }
        if (rooms.size > 8) rooms.remove(rooms.keys.first())
        return state
    }

    fun receive(room: Long, batch: List<SuperChat>): Boolean {
        if (room <= 0 || batch.isEmpty()) return false
        val state = stateFor(room)
        var changed = false
        for (item in batch) {
            if (item.id <= 0 || item.message.isBlank() || item.id in state.removed) continue
            val old = state.items.put(item.id, item)
            if (old == null) state.unread.add(item.id)
            if (old != item) changed = true
        }
        if (state.items.size > LIMIT) {
            for (item in state.items.values.sortedWith(newest).drop(LIMIT)) {
                state.items.remove(item.id)
                state.unread.remove(item.id)
            }
        }
        return changed
    }

    fun list(room: Long) = rooms[room]?.items?.values?.sortedWith(newest).orEmpty()
    fun unread(room: Long) = rooms[room]?.unread?.size ?: 0
    fun read(room: Long) { rooms[room]?.unread?.clear() }

    // Ignore late replays from a room reload after deletion or manual clearing.
    fun remove(room: Long, ids: Collection<Long>): Boolean {
        if (room <= 0 || ids.isEmpty()) return false
        val state = stateFor(room)
        var changed = false
        for (id in ids) {
            if (state.items.remove(id) != null) changed = true
            state.unread.remove(id)
            state.removed.add(id)
            if (state.removed.size > LIMIT) state.removed.remove(state.removed.first())
        }
        return changed
    }

    fun clear(room: Long) = remove(room, rooms[room]?.items?.keys?.toList().orEmpty())
    fun reset() = rooms.clear()

    private companion object { const val LIMIT = 200 }
}
