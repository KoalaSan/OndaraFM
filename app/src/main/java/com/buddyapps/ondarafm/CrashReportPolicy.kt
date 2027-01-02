/* SPDX-License-Identifier: Apache-2.0 — KoalaSan Android suite diagnostic reports. */
package com.buddyapps.ondarafm

/** Only allow bounded technical fields. Never retain Throwable.message, cause, file paths or thread names. */
internal object CrashReportPolicy {
    const val MAX_FRAMES = 8
    private const val MAX_RECORD = 4096
    private const val RETAIN_MILLIS = 7L * 24 * 60 * 60 * 1000
    private val className = Regex("[A-Za-z0-9_.$<>-]{1,140}")
    private val methodName = Regex("[A-Za-z0-9_.$<>-]{1,96}")
    private val versionName = Regex("[A-Za-z0-9._+-]{1,64}")
    private val namespaces = listOf("com.buddyapps.ondarafm.", "android.", "androidx.", "java.", "javax.", "kotlin.", "kotlinx.", "dalvik.")

    data class Frame(val owner: String, val method: String, val line: Int)
    data class Snapshot(val event: Long, val version: String, val code: Int, val api: Int,
                        val kind: String, val frames: List<Frame>)

    private fun allowedClass(name: String) = className.matches(name) && namespaces.any { name.startsWith(it) }

    fun capture(event: Long, version: String, code: Int, api: Int, error: Throwable): Snapshot {
        val frames = error.stackTrace.asSequence()
            .take(64)
            .filter { allowedClass(it.className) && methodName.matches(it.methodName) }
            .take(MAX_FRAMES)
            .map { Frame(it.className, it.methodName, it.lineNumber.coerceIn(-1, 1_000_000)) }
            .toList()
        return Snapshot(event, version.takeIf(versionName::matches) ?: "unknown", code, api,
            error.javaClass.name.takeIf(::allowedClass) ?: "java.lang.Throwable", frames)
    }

    fun encode(snapshot: Snapshot): String = buildString {
        appendLine("v1")
        append(listOf(snapshot.event, snapshot.version, snapshot.code, snapshot.api, snapshot.kind).joinToString("|"))
        snapshot.frames.take(MAX_FRAMES).forEach { append("\n${it.owner}|${it.method}|${it.line}") }
    }

    /** Validate even preference contents before showing or sharing them. */
    fun decode(raw: String?): Snapshot? {
        if (raw == null || raw.length > MAX_RECORD) return null
        // Android's XML serializer can append indentation after an encoded final newline.
        // Accept only trailing ASCII XML whitespace from old records; every actual field is still validated.
        val lines = raw.trimEnd { it == '\n' || it == '\r' || it == ' ' || it == '\t' }.split('\n')
        if (lines.size !in 2..(2 + MAX_FRAMES) || lines[0] != "v1") return null
        val fields = lines[1].split('|')
        if (fields.size != 5) return null
        val event = fields[0].toLongOrNull()?.takeIf { it > 0L } ?: return null
        val version = fields[1].takeIf(versionName::matches) ?: return null
        val code = fields[2].toIntOrNull()?.takeIf { it > 0 } ?: return null
        val api = fields[3].toIntOrNull()?.takeIf { it in 1..1000 } ?: return null
        val kind = fields[4].takeIf(::allowedClass) ?: return null
        val frames = lines.drop(2).map {
            val f = it.split('|')
            if (f.size != 3 || !allowedClass(f[0]) || !methodName.matches(f[1])) return null
            val line = f[2].toIntOrNull()?.takeIf { n -> n in -1..1_000_000 } ?: return null
            Frame(f[0], f[1], line)
        }
        return Snapshot(event, version, code, api, kind, frames)
    }

    fun retained(snapshot: Snapshot, now: Long) =
        snapshot.event <= now && now - snapshot.event <= RETAIN_MILLIS

    fun shouldPrompt(snapshot: Snapshot?, reviewed: Long, deferred: Long, allowed: Boolean) =
        allowed && snapshot != null && snapshot.event != reviewed && snapshot.event != deferred

    fun report(snapshot: Snapshot?, packageName: String, version: String, code: Int, api: Int): String =
        buildString {
            appendLine("Ondara FM · technical report / informe técnico")
            appendLine("Package / Paquete: $packageName")
            appendLine("Version / Versión: ${snapshot?.version ?: version} (${snapshot?.code ?: code})")
            appendLine("Android API: ${snapshot?.api ?: api}")
            if (snapshot != null) {
                appendLine("Crash: ${snapshot.kind}")
                snapshot.frames.forEach { appendLine("  ${it.owner}#${it.method}:${it.line}") }
            }
        }.trimEnd()
}
