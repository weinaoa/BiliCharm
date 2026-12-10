// SPDX-License-Identifier: GPL-3.0-or-later
package com.weinaoa.bilicharm

import java.nio.file.Files
import java.util.concurrent.Executors

object DiagnosticJournalTest {
    @JvmStatic
    fun main(args: Array<String>) {
        check(DiagnosticEvent.parse("[module] PLAYER_TOUCH: down") == DiagnosticEvent("PLAYER_TOUCH", "down"))
        check(DiagnosticEvent.parse("MAIN_NAV_HIDE\ttrue")?.message == "true")
        check(DiagnosticEvent.parse("FEATURE_READY")?.message == "")
        check(DiagnosticEvent.parse("FEATURE_UNSUPPORTED:host")?.message == "host")
        for (ignored in listOf("", "[broken", "CONFIG_READY", "SETTINGS_UNSUPPORTED", "UNKNOWN detail")) {
            check(DiagnosticEvent.parse(ignored) == null)
        }
        val capacity = 48 * 1024
        val shortLog = "定位完成\n"
        check(DiagnosticJournal.clipboardExcerpt(shortLog) == shortLog)
        val fullRecord = "文".repeat(capacity - 1) + "\n"
        check(DiagnosticJournal.clipboardExcerpt("x\n" + fullRecord) == fullRecord)
        check(DiagnosticJournal.clipboardExcerpt(fullRecord + shortLog) == shortLog)
        val suffix = "a".repeat(capacity - 1)
        check(DiagnosticJournal.clipboardExcerpt("😀" + suffix) == suffix)

        val storage = Files.createTempDirectory("bilicharm-journal-").toFile()
        val limit = 1536
        try {
            val journal = DiagnosticJournal(storage, limit)
            journal.append("process startup")
            check(DiagnosticJournal(storage, limit).snapshot().trimEnd() == "process startup")

            val message = "导航".repeat(60)
            val entries = (0 until 60).map { "sample $it $message" }
            entries.forEach(journal::append)
            val saved = journal.snapshot().lineSequence().filter(String::isNotEmpty).toList()
            check(saved.isNotEmpty() && saved.size < entries.size)
            check(saved == entries.takeLast(saved.size))
            check(storage.listFiles().orEmpty().sumOf { it.length() } <= 2L * limit)

            val sanitized = DiagnosticJournal.clean(
                "Playback https://example.net/v?key=one\r\n" +
                    "Cookie=session42 Authorization: Bearer header99 SESSDATA=session43"
            )
            listOf("example.net", "key=one", "session42", "header99", "session43", "\r", "\n").forEach {
                check(it !in sanitized) { "Diagnostic text retained a sensitive value or line break" }
            }

            journal.clear()
            val expected = (0..2).flatMap { worker -> (0..9).map { "worker $worker record $it" } }.toSet()
            val pool = Executors.newFixedThreadPool(3)
            try {
                expected.map { line -> pool.submit { journal.append(line) } }.forEach { it.get() }
            } finally {
                pool.shutdownNow()
            }
            val concurrent = journal.snapshot().trimEnd().lines()
            check(concurrent.size == expected.size && concurrent.toSet() == expected)
            journal.clear()
            check(journal.snapshot().isEmpty())
        } finally {
            storage.listFiles().orEmpty().forEach { it.delete() }
            storage.delete()
        }
    }
}
