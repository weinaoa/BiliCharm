// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** The first-line template sends literal dots to FlattenUIText before Android measures it. */
internal class LiveAnchorName {
    private class Change(val original: Layout, val width: Int, val expanded: Layout,
                         val limit: Int, val name: String, val marquee: LiveNameMarquee?, var pass: Int)

    private class Writer(binding: LynxRankBindings) {
        val layout = binding.textField()
        private val width = requireNotNull(binding.widthWriter)
        private val invalidate = layout.declaringClass.getMethod("invalidate")

        fun redraw(node: Any) { invalidate.invoke(node) }

        fun set(node: Any, value: Layout, pixels: Int) {
            layout.set(node, value)
            width.invoke(node, pixels)
            redraw(node)
        }
    }

    private var writer: Writer? = null
    private val changes = WeakHashMap<Any, Change>()
    private var failed = false

    fun apply(access: LiveHeader.Access, nodes: List<Any>, player: View, config: Config, width: Int, pass: Int) {
        if (failed) return
        val binding = access.binding
        val source = binding.anchorSource ?: return
        try {
            val entry = nodes.singleOrNull { binding.label(it) == "first-line-anchor-card-entry" } ?: return
            val hit = binding.bounds(entry)
            val buttons = nodes.filter {
                val option = LiveComponent.header(1, binding.label(it))
                (option == LiveComponent.FANS || option == LiveComponent.VOYAGE) && option.hidden(config)
            }
            val marquee = config.b(LiveNameFit.MARQUEE)
            if (buttons.isEmpty() && !marquee) return
            // The capsule, button hit targets and text are all in root coordinates.
            val capsule = nodes.singleOrNull {
                binding.label(it).isNullOrEmpty() && binding.bounds(it).let { box ->
                    box.left in hit.left until hit.centerX() && box.right in hit.right..width &&
                        hit.contains(box.left, box.centerY()) &&
                        (buttons.isEmpty() || buttons.any { button -> box.contains(binding.bounds(button)) })
                }
            } ?: return
            val box = binding.bounds(capsule)
            val children = access.children(capsule)
            val node = children.singleOrNull {
                val rect = binding.bounds(it)
                rect.top < box.centerY() && rect.bottom <= box.centerY() + box.height() / 6 &&
                    box.contains(rect) && hit.contains(rect.left, rect.centerY()) && binding.layout(it) != null
            } ?: return
            val current = binding.layout(node) ?: return
            val old = changes[node]?.takeIf { it.expanded === current }
            val original = old?.original ?: current
            val spans = original.text as? Spanned ?: return
            if (old == null && spans.getSpans(0, spans.length, Any::class.java).isNotEmpty()) return
            if (original.lineCount != 1 || original.getParagraphDirection(0) != Layout.DIR_LEFT_TO_RIGHT) return
            val short = original.text.toString()
            if (!short.endsWith("...") && !short.endsWith('…')) return
            val full = source.read(player) ?: return
            if (!LiveNameFit.matches(short, full)) return
            val bounds = binding.bounds(node)
            val originalWidth = old?.width ?: bounds.width()
            val gap = Math.round(4 * player.resources.displayMetrics.density)
            var right = box.right
            // Stop at any remaining control, including Follow and unknown future buttons.
            for (other in nodes + children) {
                if (other === entry || other === capsule || other === node || other in buttons) continue
                val rect = binding.bounds(other)
                if (!rect.isEmpty && rect.top < bounds.bottom && rect.bottom > bounds.top)
                    right = LiveNameFit.boundary(right, bounds.left + originalWidth, rect.left, rect.right)
            }
            val limit = LiveNameFit.width(bounds.left, originalWidth, right, gap,
                buttons.map { binding.bounds(it) }.filter { box.contains(it) }.map { it.left }, marquee) ?: return
            val edit = writer ?: Writer(binding).also { writer = it }
            if (edit.layout.get(node) !== current) return
            if (old != null && old.name == full && old.limit == limit) {
                old.pass = pass
                if (bounds.width() != limit) edit.set(node, current, limit)
                return
            }
            val paint = TextPaint(original.paint)
            val measured = paint.measureText(full)
            val scroll = if (marquee && measured > limit && paint.textSize > 0f) {
                val target = WeakReference(node)
                LiveNameMarquee(full, limit, measured, paint.textSize) { span ->
                    target.get()?.let { redraw(it, span, edit) }
                }
            } else null
            val text = if (scroll != null) full else TextUtils.ellipsize(full, paint, limit.toFloat(), TextUtils.TruncateAt.END)
            if (text != full && text.removeSuffix("…").length <= short.trimEnd('.', '…').length) return
            // FlattenUIText casts Layout.text to Spanned in its draw pass, even for plain names.
            val styled = SpannableStringBuilder(text)
            if (scroll != null) styled.setSpan(scroll, 0, styled.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            val expanded = StaticLayout.Builder.obtain(styled, 0, styled.length, paint, limit)
                .setIncludePad(original.topPadding != 0).setMaxLines(1).build()
            if (expanded.text !is Spanned || expanded.height > bounds.height() || expanded.getLineEnd(0) != text.length) return
            changes[node]?.marquee?.stop()
            changes[node] = Change(original, originalWidth, expanded, limit, full, scroll, pass)
            edit.set(node, expanded, limit)
        } catch (error: Exception) {
            disable(error)
        }
    }

    private fun redraw(node: Any, span: LiveNameMarquee, edit: Writer) {
        val change = changes[node] ?: return
        try {
            if (change.marquee === span && edit.layout.get(node) === change.expanded) edit.redraw(node)
        } catch (error: Exception) {
            disable(error)
        }
    }

    private fun disable(error: Exception) {
        failed = true
        release(null)
        FeatureProbe.ANCHOR_MARQUEE.failed("无法更新主播昵称")
        HookRuntime.log("LIVE_ANCHOR_NAME_UNSUPPORTED: ${error.javaClass.simpleName}")
    }

    fun release(pass: Int?) {
        val edit = writer ?: return
        val iterator = changes.entries.iterator()
        while (iterator.hasNext()) {
            val (node, change) = iterator.next()
            if (change.pass == pass) continue
            iterator.remove()
            change.marquee?.stop()
            runCatching {
                // Lynx may already have rebound this node to a different room.
                if (edit.layout.get(node) === change.expanded) edit.set(node, change.original, change.width)
            }.onFailure { HookRuntime.log("LIVE_ANCHOR_NAME_RESTORE_FAILED: $it") }
        }
    }
}
