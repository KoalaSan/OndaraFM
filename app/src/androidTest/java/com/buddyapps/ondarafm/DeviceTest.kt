package com.buddyapps.ondarafm

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.security.NetworkSecurityPolicy
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeviceTest {
    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun onlineRadioUsesEncryptedNetworkConnections() {
        @Suppress("DEPRECATION")
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        assertTrue(info.requestedPermissions.orEmpty().contains("android.permission.INTERNET"))
        assertFalse(NetworkSecurityPolicy.getInstance().isCleartextTrafficPermitted)
        assertTrue(OnlineCatalog.stations.all { it.url.startsWith("https://") })
    }

    @Test fun onlineStationControlsWrapAroundTheCatalog() {
        val first = OnlineCatalog.stations.first()
        val last = OnlineCatalog.stations.last()
        assertEquals(last, OnlineCatalog.adjacent(first, -1))
        assertEquals(first, OnlineCatalog.adjacent(last, 1))
        assertEquals(53, OnlineCatalog.stations.size)
        assertEquals(OnlineCatalog.stations.size, OnlineCatalog.stations.map { it.id }.toSet().size)
    }

    @Test fun onlineStationSearchMatchesNameAndIdentifier() {
        assertEquals(listOf("rockfm"), OnlineCatalog.search("rock").map(OnlineStation::id))
        assertTrue(OnlineCatalog.search("rne").any { it.id == "rne" })
        assertEquals(OnlineCatalog.stations.size, OnlineCatalog.search(" ").size)
    }

    @Test fun nativeDriverLoadsOnArm64() {
        if (Build.SUPPORTED_ABIS.firstOrNull() != "arm64-v8a") return
        assertTrue((context.applicationContext as OndaraApplication).model.usb.capabilities.tuner)
    }

    @Test fun updaterProviderIsPrivateAndPermissionScoped() {
        val authority = "${context.packageName}.suiteupdates"
        @Suppress("DEPRECATION") val provider = context.packageManager.resolveContentProvider(authority, PackageManager.GET_META_DATA)
        assertNotNull(provider)
        assertFalse(provider!!.exported)
        assertTrue(provider.grantUriPermissions)
        val apk = File(context.cacheDir, "suite-updates/test.apk")
        apk.parentFile?.mkdirs()
        apk.writeText("test")
        try {
            val uri = androidx.core.content.FileProvider.getUriForFile(context, authority, apk)
            assertEquals("content", uri.scheme)
            assertThrows(IllegalArgumentException::class.java) {
                androidx.core.content.FileProvider.getUriForFile(context, authority, File(context.filesDir, "private.wav"))
            }
        } finally { apk.delete() }
    }

    @Test fun activityLaunchesWithoutReceiver() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val activity = instrumentation.startActivitySync(Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        instrumentation.waitForIdleSync()
        assertFalse(activity.isFinishing)
        assertEquals(OnlinePhase.Idle, (context.applicationContext as OndaraApplication).model.online.value.phase)
        instrumentation.runOnMainSync { activity.finish() }
    }

    @Test fun favoritesKeepNamesListsAndOrderWhenDatabaseReopens() = runBlocking<Unit> {
        val name = "ondara-test-${UUID.randomUUID()}.db"
        try {
            val database = Room.databaseBuilder(context, OndaraDatabase::class.java, name).build()
            try {
                val stations = database.stations()
                stations.capture(99_300, rds = "RDS TEST")
                stations.saveFavorite(99_300, "Nombre anterior", null)
                stations.saveFavorite(101_100, null, null)
                stations.move(101_100, -1)
                stations.saveFavorite(99_300, "Nombre guardado", "Lista guardada")
            } finally {
                database.close()
            }
            val reopened = Room.databaseBuilder(context, OndaraDatabase::class.java, name).build()
            try {
                val favorites = reopened.stations().favorites()
                assertEquals(listOf(101_100, 99_300), favorites.map(Station::frequency))
                assertEquals("Nombre guardado", favorites.last().manual)
                assertEquals("Lista guardada", favorites.last().listName)
                assertEquals("RDS TEST", favorites.last().rds)
            } finally {
                reopened.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test fun preferencesSurviveDataStoreRecreation() = runBlocking<Unit> {
        val file = File(context.cacheDir, "ondara-test-${UUID.randomUUID()}.preferences_pb")
        var storageScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try {
            val original = PreferenceDataStoreFactory.create(scope = storageScope) { file }
            original.edit {
                it[Settings.region] = 2
                it[Settings.theme] = 3
                it[Settings.clock] = 1
                it[Settings.keepOn] = true
                it[Settings.carOnStart] = true
                it[Settings.frequency] = 90_400
                it[Settings.onlineStation] = "radio3"
            }
            storageScope.coroutineContext.job.cancelAndJoin()
            storageScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
            val restored = PreferenceDataStoreFactory.create(scope = storageScope) { file }
            assertEquals(Options(region = 2, theme = 3, clock = 1, keepOn = true, carOnStart = true,
                frequency = 90_400, onlineStation = "radio3"),
                Settings.options(restored.data.first()))
        } finally {
            storageScope.coroutineContext.job.cancelAndJoin()
            file.delete()
        }
    }
}
