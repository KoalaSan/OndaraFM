package com.buddyapps.ondarafm

import java.net.URL
import java.util.Locale

/** Pure release and radio safety policies; host-tested, no Android or network dependency. */
internal object UpdatePolicy {
    const val REPOSITORY = "KoalaSan/OndaraFM"
    const val PACKAGE = "es.koalasan.ondarafm"
    const val APK_LIMIT = 256L * 1024L * 1024L
    const val MANIFEST_LIMIT = 64L * 1024L
    private val hosts = setOf("api.github.com", "github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com")
    private val versionPattern = Regex("[0-9]+\\.[0-9]+\\.[0-9]+")
    private val hashPattern = Regex("[0-9a-f]{64}")
    private val apkPattern = Regex("[A-Za-z0-9._-]+\\.apk")

    data class Asset(val name: String, val state: String, val url: String, val size: Long, val digest: String?)
    data class Release(val tag: String, val draft: Boolean, val prerelease: Boolean, val assets: List<Asset>, val notes: String = "")
    data class Metadata(val pkg: String, val code: Long, val name: String, val apkName: String, val sha: String)
    data class Update(val code: Long, val name: String, val url: String, val size: Long, val sha: String, val notes: String = "")

    fun allowedUrl(url: URL): Boolean = url.protocol == "https" && url.userInfo == null &&
        url.port in listOf(-1, 443) && url.host.lowercase(Locale.ROOT) in hosts

    private fun assetBase(release: Release): String? {
        if (release.draft || release.prerelease || !release.tag.startsWith("v") ||
            !versionPattern.matches(release.tag.substring(1))) return null
        return "https://github.com/$REPOSITORY/releases/download/${release.tag}/"
    }

    fun manifest(release: Release): Asset? {
        val base = assetBase(release) ?: return null
        val asset = release.assets.singleOrNull { it.name == "update.json" } ?: return null
        if (asset.state != "uploaded" || asset.url != base + "update.json" ||
            asset.size !in 1..MANIFEST_LIMIT || !validDigest(asset.digest)) return null
        return asset
    }

    private fun validDigest(digest: String?): Boolean = digest == null ||
        (digest.startsWith("sha256:") && hashPattern.matches(digest.removePrefix("sha256:")))

    fun matchesDigest(actual: String, expected: String?): Boolean =
        expected == null || expected == "sha256:$actual"

    fun resolve(release: Release, metadata: Metadata, installedPackage: String, installedCode: Long): Update? {
        val base = assetBase(release) ?: return null
        if (manifest(release) == null || metadata.pkg != PACKAGE || installedPackage != PACKAGE ||
            metadata.code <= installedCode || metadata.name != release.tag.substring(1) ||
            !apkPattern.matches(metadata.apkName) || !hashPattern.matches(metadata.sha)) return null
        val apk = release.assets.singleOrNull { it.name == metadata.apkName } ?: return null
        if (apk.state != "uploaded" || apk.url != base + metadata.apkName || apk.size !in 1..APK_LIMIT ||
            !validDigest(apk.digest) || !matchesDigest(metadata.sha, apk.digest)) return null
        return Update(metadata.code, metadata.name, apk.url, apk.size, metadata.sha, release.notes.take(6000))
    }

    fun percent(received: Long, total: Long): Int = if (total <= 0L) 0 else
        (received.coerceIn(0L, total).toDouble() / total * 100).toInt().coerceIn(0, 100)

    fun safeForUpdate(car: Boolean, serviceActive: Boolean, startPending: Boolean, antennaActive: Boolean,
        scanning: Boolean, connecting: Boolean, recording: Boolean, onlineSession: Boolean, operationActive: Boolean): Boolean =
        !(car || serviceActive || startPending || antennaActive || scanning || connecting || recording || onlineSession || operationActive)
}
