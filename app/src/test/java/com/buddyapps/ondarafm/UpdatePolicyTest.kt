package com.buddyapps.ondarafm

import org.junit.Assert.*
import org.junit.Test
import java.net.URL

class UpdatePolicyTest {
    private val hash = "a".repeat(64)
    private val base = "https://github.com/KoalaSan/OndaraFM/releases/download/v0.4.20/"
    private val manifest = UpdatePolicy.Asset("update.json", "uploaded", base + "update.json", 200, "sha256:$hash")
    private val apk = UpdatePolicy.Asset("ondara-fm-0.4.20.apk", "uploaded", base + "ondara-fm-0.4.20.apk", 34_000_000, "sha256:$hash")
    private val release = UpdatePolicy.Release("v0.4.20", false, false, listOf(manifest, apk))
    private val metadata = UpdatePolicy.Metadata("es.koalasan.ondarafm", 29, "0.4.20", apk.name, hash)
    private fun resolve(r: UpdatePolicy.Release = release, m: UpdatePolicy.Metadata = metadata,
                        pkg: String = "es.koalasan.ondarafm", code: Long = 28) = UpdatePolicy.resolve(r, m, pkg, code)

    @Test fun exactPublicStableReleaseAccepted() {
        val update = resolve()
        assertNotNull(update)
        assertEquals(apk.url, update!!.url)
        assertEquals(hash, update.sha)
        assertEquals(29L, update.code)
    }

    @Test fun releaseNotesAreBoundedPlainTextAndProgressIsBasedOnActualBytes() {
        val notes = "Nueva versión\n" + "x".repeat(9000)
        val accepted = resolve(release.copy(notes = notes))!!
        assertEquals(notes.take(6000), accepted.notes)
        assertEquals(0, UpdatePolicy.percent(0L, 400L))
        assertEquals(25, UpdatePolicy.percent(100L, 400L))
        assertEquals(99, UpdatePolicy.percent(399L, 400L))
        assertEquals(100, UpdatePolicy.percent(400L, 400L))
        assertEquals(100, UpdatePolicy.percent(900L, 400L))
        assertEquals(0, UpdatePolicy.percent(-2L, 400L))
        assertEquals(0, UpdatePolicy.percent(100L, 0L))
    }

    @Test fun legacyMetadataMissingOrDuplicatedRejected() {
        assertNull(resolve(release.copy(assets = listOf(apk))))
        assertNull(resolve(release.copy(assets = listOf(manifest, manifest, apk))))
        assertNull(resolve(release.copy(assets = listOf(manifest, apk, apk))))
    }

    @Test fun deprecatedDebugOrWrongPackageCannotBeSelected() {
        assertNull(resolve(m = metadata.copy(pkg = "es.koalasan.ondarafm.debug")))
        assertNull(resolve(pkg = "other.app"))
        assertNull(resolve(code = 29))
        assertNull(resolve(code = 30))
    }

    @Test fun draftPrereleaseAndTagMismatchRejected() {
        assertNull(resolve(release.copy(draft = true)))
        assertNull(resolve(release.copy(prerelease = true)))
        assertNull(resolve(m = metadata.copy(name = "0.4.19")))
        assertNull(resolve(release.copy(tag = "v0.4.20-rc1")))
    }

    @Test fun noncanonicalURLsAndBadHashesRejected() {
        assertNull(resolve(release.copy(assets = listOf(manifest, apk.copy(url = "https://github.com/Other/Repo/releases/download/v0.4.20/${apk.name}")))))
        assertNull(resolve(release.copy(assets = listOf(manifest.copy(url = "https://evil.example/update.json"), apk))))
        assertNull(resolve(release.copy(assets = listOf(manifest, apk.copy(digest = "sha256:${"b".repeat(64)}")))))
        assertNull(resolve(m = metadata.copy(sha = "x")))
        assertNull(resolve(m = metadata.copy(apkName = "../../other.apk")))
        assertFalse(UpdatePolicy.matchesDigest(hash, "sha256:${"b".repeat(64)}"))
    }

    @Test fun boundedAssetSizeAndUploadedState() {
        assertNull(resolve(release.copy(assets = listOf(manifest, apk.copy(size = 0)))))
        assertNull(resolve(release.copy(assets = listOf(manifest, apk.copy(size = UpdatePolicy.APK_LIMIT + 1)))))
        assertNull(resolve(release.copy(assets = listOf(manifest.copy(size = UpdatePolicy.MANIFEST_LIMIT + 1), apk))))
        assertNull(resolve(release.copy(assets = listOf(manifest, apk.copy(state = "new")))))
    }

    @Test fun HTTPSGitHubRedirectHostsOnly() {
        listOf("https://api.github.com/repos/KoalaSan/OndaraFM/releases/latest", apk.url,
            "https://release-assets.githubusercontent.com/file?sig=example").forEach { assertTrue(UpdatePolicy.allowedUrl(URL(it))) }
        listOf("http://github.com/file", "https://github.com.evil.example/file", "https://user@github.com/file",
            "https://github.com:444/file", "https://raw.githubusercontent.com/file").forEach { assertFalse(UpdatePolicy.allowedUrl(URL(it))) }
    }

    @Test fun eachRadioOperationIndependentlyBlocksChecksAndInstall() {
        val clear = BooleanArray(9)
        fun safe(values: BooleanArray) = UpdatePolicy.safeForUpdate(values[0], values[1], values[2], values[3], values[4], values[5], values[6], values[7], values[8])
        assertTrue(safe(clear))
        for (i in clear.indices) assertFalse("Unsafe flag $i", safe(clear.copyOf().also { it[i] = true }))
    }
}
