package com.buddyapps.ondarafm.radio

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import kotlin.math.abs

internal object RtlDriver {
    val loaded = try {
        System.loadLibrary("ondara_usb")
        System.loadLibrary("ondara_rtl")
        true
    } catch (_: UnsatisfiedLinkError) { false }

    external fun open(fd: Int): Long
    external fun tune(handle: Long, hz: Int): Int
    external fun read(handle: Long, output: ByteArray): Int
    external fun close(handle: Long)
}

class UsbFmBackend(context: Context) : FmBackend {
    private val app = context.applicationContext
    private val usb = app.getSystemService(UsbManager::class.java)
    private val permissionAction = "${app.packageName}.USB_PERMISSION"
    private val updates = MutableStateFlow(FmState())
    private val lifetime = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val session = Mutex()
    private val hardware = Any()
    private var reading: Job? = null
    @Volatile private var activeDevice: String? = null
    private var connection: UsbDeviceConnection? = null
    private var handle = 0L
    private var player: AudioTrack? = null
    private var region = Region.Europe
    private var dsp = WidebandFm(region.deemphasis)
    private data class UsbPermission(val device: UsbDevice, val response: CompletableDeferred<Boolean>)
    @Volatile private var wantedPermission: UsbPermission? = null
    @Volatile private var focusMuted = false
    @Volatile var onPcm: ((ShortArray, Int) -> Unit)? = null

    override val kind = BackendKind.Usb
    override val capabilities get() = Capabilities(tuner = RtlDriver.loaded, rds = RtlDriver.loaded, pcm = RtlDriver.loaded)
    override val state = updates.asStateFlow()

    init {
        val actions = IntentFilter(permissionAction).apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        val events = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    permissionAction -> wantedPermission?.let { request ->
                        request.response.complete(usb?.hasPermission(request.device) == true)
                    }
                    UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                        val removed = if (Build.VERSION.SDK_INT >= 33)
                            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
                        else @Suppress("DEPRECATION") intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
                        lifetime.launch {
                            if (removed?.deviceName == activeDevice) {
                                close()
                                updates.update { it.copy(availability = Availability.Disconnected) }
                            } else if (!state.value.active) probe()
                        }
                    }
                    UsbManager.ACTION_USB_DEVICE_ATTACHED -> if (!state.value.active) {
                        lifetime.launch { probe() }
                    }
                }
            }
        }
        if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(events, actions, Context.RECEIVER_NOT_EXPORTED)
        else @Suppress("UnspecifiedRegisterReceiverFlag") app.registerReceiver(events, actions)
    }

    private fun receiver(): UsbDevice? = usb?.deviceList?.values?.firstOrNull {
        (it.vendorId == 0x0BDA && it.productId in setOf(0x2832, 0x2838)) ||
            (it.vendorId == 0x1D19 && it.productId in setOf(0x1101, 0x1102, 0x1103))
    }

    override suspend fun probe(): Availability {
        val device = receiver()
        val result = when {
            !app.packageManager.hasSystemFeature("android.hardware.usb.host") -> Availability.NoUsbHost
            device == null -> Availability.NoReceiver
            !RtlDriver.loaded -> Availability.DriverMissing
            usb?.hasPermission(device) != true -> Availability.PermissionNeeded
            else -> Availability.Ready
        }
        if (!state.value.active) updates.update { it.copy(availability = result) }
        return result
    }

    @SuppressLint("MissingPermission")
    override suspend fun open(): Boolean = open { true }

    suspend fun open(requestFocus: () -> Boolean): Boolean = session.withLock {
        if (state.value.active) return true
        val device = receiver()
        if (device == null || usb == null || !RtlDriver.loaded) {
            probe()
            return false
        }
        try {
            if (!usb.hasPermission(device)) {
                val request = CompletableDeferred<Boolean>()
                wantedPermission = UsbPermission(device, request)
                val token = PendingIntent.getBroadcast(app, 0, Intent(permissionAction).setPackage(app.packageName),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                val approved = try {
                    usb.requestPermission(device, token)
                    withTimeoutOrNull(45_000) { request.await() } == true && usb.hasPermission(device)
                } finally {
                    token.cancel()
                    wantedPermission = null
                }
                if (!approved) {
                    updates.update { it.copy(availability = Availability.PermissionDenied) }
                    return false
                }
            }

            if (!requestFocus()) {
                updates.update { it.copy(availability = Availability.Ready) }
                return false
            }
            return withContext(Dispatchers.IO) {
                synchronized(hardware) {
                    release()
                    connection = usb.openDevice(device)
                    handle = connection?.let { RtlDriver.open(it.fileDescriptor) } ?: 0L
                    if (handle == 0L) throw IOException("RTL2832U")
                    activeDevice = device.deviceName
                    tuneLocked(state.value.frequency)
                    val min = AudioTrack.getMinBufferSize(48_000, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
                    if (min <= 0) throw IOException("AudioTrack")
                    player = AudioTrack.Builder()
                        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                        .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(48_000).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
                        .setBufferSizeInBytes(maxOf(min, 16_384))
                        .build().also { it.play() }
                    updates.update { it.copy(active = true, availability = Availability.Ready) }
                    reading = lifetime.launch { read() }
                    true
                }
            }
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable + Dispatchers.IO) { synchronized(hardware) { release() } }
            throw cancelled
        } catch (_: Exception) {
            withContext(Dispatchers.IO) { synchronized(hardware) { release() } }
            updates.update { it.copy(active = false, availability = Availability.OpenFailed) }
            false
        }
    }

    override suspend fun close() {
        wantedPermission?.response?.complete(false)
        session.withLock {
            reading?.cancelAndJoin()
            reading = null
            withContext(Dispatchers.IO) { synchronized(hardware) { release() } }
            updates.update { it.copy(active = false, scanning = false, signal = Signal(), rds = Rds()) }
        }
    }

    private fun release() {
        player?.let {
            runCatching { it.stop() }
            it.release()
        }
        player = null
        if (handle != 0L) RtlDriver.close(handle)
        handle = 0L
        connection?.close()
        connection = null
        activeDevice = null
    }

    override suspend fun tune(kHz: Int) = withContext(Dispatchers.IO) {
        synchronized(hardware) { tuneLocked(kHz) }
    }

    private fun tuneLocked(kHz: Int) {
        val frequency = region.snap(kHz)
        if (handle != 0L && RtlDriver.tune(handle, frequency * 1000 + 240_000) != 0) {
            throw IOException("RTL2832U tune")
        }
        dsp = WidebandFm(region.deemphasis)
        player?.let { it.pause(); it.flush(); it.play() }
        updates.update { it.copy(frequency = frequency, signal = Signal(), rds = Rds()) }
    }

    private suspend fun read() {
        val iq = ByteArray(32_768)
        val pcm = ShortArray(2048)
        var blocks = 0
        try {
            while (currentCoroutineContext().isActive) {
                synchronized(hardware) {
                    if (handle == 0L) return
                    val count = RtlDriver.read(handle, iq)
                    if (count < 0) throw IOException("USB transfer $count")
                    if (count > 1) {
                        val size = dsp.decode(iq, count, pcm)
                        if (!state.value.scanning) onPcm?.invoke(pcm, size)
                        val audio = player
                        if (audio != null && !state.value.scanning) {
                            if (state.value.muted || focusMuted) pcm.fill(0, 0, size)
                            if (audio.write(pcm, 0, size, AudioTrack.WRITE_NON_BLOCKING) < 0) throw IOException("AudioTrack")
                        }
                        if (++blocks % 4 == 0) updates.update {
                            it.copy(signal = dsp.reception, rds = dsp.metadata, audioRoute = audioRoute())
                        }
                    }
                }
                yield()
            }
        } catch (_: IOException) {
            synchronized(hardware) { release() }
            updates.update { it.copy(active = false, scanning = false, availability = Availability.Disconnected,
                signal = Signal(), rds = Rds()) }
        }
    }

    override suspend fun seek(direction: Int) {
        if (!state.value.active) {
            tune(region.next(state.value.frequency, if (direction < 0) -1 else 1))
            return
        }
        val start = state.value.frequency
        updates.update { it.copy(scanning = true) }
        var found = false
        try {
            var next = start
            repeat(region.channels.count() - 1) {
                if (!state.value.active) return
                next = region.next(next, if (direction < 0) -1 else 1)
                tune(next)
                delay(160)
                if ((state.value.signal.quality ?: 0) >= 55) {
                    found = true
                    return
                }
            }
        } finally {
            finishSearch(start.takeUnless { found })
        }
    }

    override suspend fun scan(onStation: suspend (Int) -> Unit) {
        if (!state.value.active) return
        val start = state.value.frequency
        updates.update { it.copy(scanning = true) }
        var lastReported = Int.MIN_VALUE / 2
        try {
            for (frequency in region.channels) {
                if (!state.value.active) return
                tune(frequency)
                delay(160)
                if ((state.value.signal.quality ?: 0) >= 55 && abs(frequency - lastReported) >= 200) {
                    onStation(frequency)
                    lastReported = frequency
                }
            }
        } finally {
            finishSearch(start)
        }
    }

    private suspend fun finishSearch(restoreFrequency: Int?) {
        try {
            if (restoreFrequency != null && state.value.active) {
                withContext(NonCancellable) { tune(restoreFrequency) }
            }
        } finally {
            updates.update { it.copy(scanning = false) }
        }
    }

    override fun mute(muted: Boolean) { updates.update { it.copy(muted = muted) } }
    fun suspendAudio(paused: Boolean) { focusMuted = paused }
    override fun setRegion(region: Region) { synchronized(hardware) { this.region = region } }

    override fun audioRoute() = when (player?.routedDevice?.type) {
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_BLE_SPEAKER, AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> AudioRoute.Bluetooth
        AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_USB_HEADSET -> AudioRoute.Wired
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> AudioRoute.Speaker
        else -> AudioRoute.System
    }
}

class UnavailableFmBackend(override val kind: BackendKind, private val reason: Availability) : FmBackend {
    override val capabilities = Capabilities()
    override val state = MutableStateFlow(FmState(availability = reason)).asStateFlow()
    override suspend fun probe() = reason
    override suspend fun open() = false
    override suspend fun close() = Unit
    override suspend fun tune(kHz: Int) = Unit
    override suspend fun seek(direction: Int) = Unit
    override suspend fun scan(onStation: suspend (Int) -> Unit) = Unit
    override fun mute(muted: Boolean) = Unit
    override fun setRegion(region: Region) = Unit
    override fun audioRoute() = AudioRoute.System
}
