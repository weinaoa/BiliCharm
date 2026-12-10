/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.weinaoa.bilicharm



/**
 * One editing session. Nothing here writes storage or notifies runtime hooks.
 */
class SettingsDraft {
    private lateinit var committed: Config
    private lateinit var current: Config

    constructor(config: Config) {
        run { current = config; committed = current; committed }
    }

    fun committed(): Config {
        return committed
    }

    fun current(): Config {
        return current
    }

    fun dirty(): Boolean {
        return !current.values.equals(committed.values)
    }

    fun edit(key: String, value: Any?) {
        current = current.with(key, value)
    }

    fun replace(config: Config) {
        current = config
    }

    fun discard() {
        current = committed
    }

    /**
     * Call only after the durable write succeeds.
     */
    fun saved() {
        committed = current
    }

    /** Rebase one independently persisted material field without committing unrelated edits. */
    fun savedField(key: String, value: Any?) {
        committed = committed.with(key, value)
        current = current.with(key, value)
    }
}
