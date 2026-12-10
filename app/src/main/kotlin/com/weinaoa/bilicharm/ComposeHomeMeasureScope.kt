// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

internal sealed class ComposeHomeMeasureScope {
    abstract fun size(requested: Float): Float
    open fun consumeCollapse(): Float? = null
    open fun reachedRowBoundary() {}
    open fun claimSpacer(): Float? = null

    class Container(inset: Float, fraction: Float) : ComposeHomeMeasureScope() {
        private var extra = inset.takeIf { it > 0f }
        private var collapse: Float? = fraction

        override fun size(requested: Float): Float {
            val inset = extra ?: return requested
            extra = null
            return requested + inset
        }

        override fun consumeCollapse(): Float? = collapse.also { collapse = null }
    }

    class Row(private val inset: Float) : ComposeHomeMeasureScope() {
        private enum class Stage { BeforeSkin, AfterSkin, AwaitingSpacer, Complete }
        private var stage = if (inset > 0f) Stage.BeforeSkin else Stage.Complete

        override fun size(requested: Float): Float {
            if (stage != Stage.BeforeSkin) return requested
            // Only the host's 52dp skin is resizable before the row is measured.
            if (!(requested > 51.99f && requested < 52.01f)) return requested
            stage = Stage.AfterSkin
            return requested + inset
        }

        override fun reachedRowBoundary() {
            if (stage == Stage.BeforeSkin || stage == Stage.AfterSkin) stage = Stage.AwaitingSpacer
        }

        override fun claimSpacer(): Float? {
            if (stage != Stage.AwaitingSpacer) return null
            stage = Stage.Complete
            return inset
        }
    }
}
