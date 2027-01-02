package com.buddyapps.ondarafm

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.Preferences
import androidx.room.Room
import com.buddyapps.ondarafm.radio.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.File
import java.time.Instant
import java.util.concurrent.atomic.AtomicReference

class OndaraApplication : Application() {
    private val lazyModel = lazy { RadioModel(this, createDemoBackend()) }
    val model by lazyModel

    // Receiver checks do not initialize the radio or open hardware.
    fun canCheckUpdates(): Boolean = UpdateInterlock.idle() &&
        (!lazyModel.isInitialized() || model.canCheckUpdates())

    override fun onCreate() {
        super.onCreate()
        CrashReports.install(this)
        GitHubUpdates.schedule(this)
    }
}

class RadioModel(private val app: Context, private val demoBackend: FmBackend?) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val usb = UsbFmBackend(app)
    val oem = UnavailableFmBackend(BackendKind.Oem, Availability.NoOemApi)
    val root = UnavailableFmBackend(BackendKind.Root, Availability.RootDisabled)
    private val store = app.ondaraSettings
    private val database = Room.databaseBuilder(app, OndaraDatabase::class.java, "ondara.db").build()
    private val dao = database.stations()
    val options = store.data.map(Settings::options).stateIn(scope, SharingStarted.Eagerly, Options())
    val stations = dao.observe().stateIn(scope, SharingStarted.Eagerly, emptyList())
    val simulated = MutableStateFlow(false)
    val backend: FmBackend get() = if (simulated.value) demoBackend ?: usb else usb
    @OptIn(ExperimentalCoroutinesApi::class)
    val current = simulated.flatMapLatest { backend.state }.stateIn(scope, SharingStarted.Eagerly, FmState())
    val online = MutableStateFlow(OnlinePlayback())
    val playingJob = MutableStateFlow(false)
    val timer = MutableStateFlow(0)
    val message = MutableSharedFlow<Int>(extraBufferCapacity = 8)
    private val recording = AtomicReference<WaveRecording?>()
    val recordingActive = MutableStateFlow(false)
    private val records = File(app.filesDir, "recordings").apply { mkdirs() }
    val files = MutableStateFlow(recordings())
    @Volatile private var operation: Job? = null
    @Volatile private var onlineLaunch: Job? = null
    private var sleep: Job? = null
    val hasDemo = demoBackend != null
    private val restore = scope.launch {
        val stored = Settings.options(store.data.first())
        usb.setRegion(Region.all[stored.region])
        usb.tune(stored.frequency)
        usb.probe()
    }

    init {
        usb.onPcm = { pcm, count ->
            runCatching { recording.get()?.write(pcm, count) }.onFailure {
                stopRecording()
                message.tryEmit(R.string.record_error)
            }
        }
        scope.launch {
            var last: Pair<Int, String?>? = null
            usb.state.collect { state ->
                if (!state.active) stopRecording()
                if (state.active && !state.scanning && !simulated.value) {
                    val key = state.frequency to state.rds.ps
                    if (last != key) {
                        dao.capture(state.frequency, state.rds.ps)
                        last = key
                    }
                } else if (!state.active) last = null
            }
        }
        scope.launch {
            awaitRestore()
            combine(usb.state, stations, simulated) { radio, stations, demo ->
                if (demo || radio.scanning) null else Triple(radio.frequency,
                    stations.firstOrNull { it.frequency == radio.frequency }?.manual ?: radio.rds.ps, radio.active)
            }.filterNotNull().distinctUntilChanged().collect { (frequency, name, _) ->
                store.edit {
                    it[Settings.frequency] = frequency
                    it[Settings.station] = name.orEmpty()
                }
                runCatching { OndaraWidget().updateAllWidgets(app) }
            }
        }
    }

    // A Compose report knows the current car state before its SideEffect synchronizes the process interlock.
    // Other callers intentionally retain the process-wide car flag.
    fun canCheckUpdates(carModeOverride: Boolean? = null): Boolean = UpdatePolicy.safeForUpdate(
        car = carModeOverride ?: UpdateInterlock.carModeActive,
        serviceActive = UpdateInterlock.serviceActive(),
        startPending = UpdateInterlock.startPending(),
        antennaActive = current.value.active || usb.state.value.active || backend.state.value.active,
        scanning = current.value.scanning || usb.state.value.scanning || backend.state.value.scanning,
        connecting = playingJob.value,
        recording = recordingActive.value || recording.get() != null,
        // A paused online session may resume via audio focus/media controls. It must be stopped first.
        onlineSession = online.value.phase != OnlinePhase.Idle && online.value.phase != OnlinePhase.Failed,
        operationActive = restore.isActive || operation?.isActive == true || onlineLaunch?.isActive == true,
    )

    suspend fun awaitRestore() = restore.join()

    suspend fun startupOptions(): Options = Settings.options(store.data.first())

    fun power(context: Context) {
        if (simulated.value) {
            if (!backend.state.value.active) UpdateInterlock.startingRadio()
            scope.launch {
                try { if (backend.state.value.active) backend.close() else backend.open() }
                finally { UpdateInterlock.finishedStarting() }
            }
        } else if (current.value.active || playingJob.value) {
            app.stopService(Intent(app, RadioService::class.java))
        } else {
            UpdateInterlock.startingRadio()
            scope.launch {
                awaitRestore()
                val status = usb.probe()
                if (status == Availability.Ready || status == Availability.PermissionNeeded) {
                    runCatching { context.startForegroundService(Intent(context, RadioService::class.java)) }
                        .onFailure { UpdateInterlock.finishedStarting(); message.tryEmit(R.string.cannot_start) }
                } else UpdateInterlock.finishedStarting()
            }
        }
    }

    fun playOnline(context: Context, station: OnlineStation) {
        if (online.value.station == station && online.value.active) return
        if (recordingActive.value) {
            message.tryEmit(R.string.online_recording_active)
            return
        }
        UpdateInterlock.startingRadio()
        onlineLaunch?.cancel()
        onlineLaunch = scope.launch {
            if (simulated.value) {
                operation?.cancelAndJoin()
                backend.close()
                simulated.value = false
            }
            val intent = Intent(context, RadioService::class.java).setAction(RadioService.PLAY_ONLINE)
                .putExtra(RadioService.ONLINE_STATION, station.id)
            runCatching { context.startForegroundService(intent) }
                .onSuccess { online.value = OnlinePlayback(station, OnlinePhase.Connecting) }
                .onFailure { UpdateInterlock.finishedStarting(); online.value = OnlinePlayback(station, OnlinePhase.Failed) }
        }
    }

    fun toggleOnline(context: Context, station: OnlineStation) {
        if (online.value.active) {
            sendOnlineCommand(context, RadioService.MUTE)
        } else playOnline(context, station)
    }

    fun stepOnline(context: Context, station: OnlineStation, direction: Int) {
        val next = OnlineCatalog.adjacent(station, direction)
        if (online.value.active) playOnline(context, next)
        else {
            stopOnline(context)
            option(Settings.onlineStation, next.id)
        }
    }

    fun stopOnline(context: Context) {
        onlineLaunch?.cancel()
        when (online.value.phase) {
            OnlinePhase.Idle -> Unit
            OnlinePhase.Failed -> online.value = OnlinePlayback()
            else -> sendOnlineCommand(context, RadioService.STOP_ONLINE)
        }
    }

    private fun sendOnlineCommand(context: Context, action: String) {
        runCatching { context.startService(Intent(context, RadioService::class.java).setAction(action)) }
            .onFailure { message.tryEmit(R.string.cannot_start) }
    }

    fun switchDemo(enabled: Boolean) {
        if (!hasDemo || enabled == simulated.value) return
        app.stopService(Intent(app, RadioService::class.java))
        scope.launch {
            awaitRestore()
            operation?.cancelAndJoin()
            backend.close()
            simulated.value = enabled
            backend.setRegion(Region.all[options.value.region])
            backend.tune(options.value.frequency)
        }
    }

    fun tune(kHz: Int) = operate { backend.tune(kHz) }
    fun step(direction: Int) = operate {
        val next = Region.all[options.value.region].next(backend.state.value.frequency, direction)
        backend.tune(next)
    }
    fun seek(direction: Int) = operate { backend.seek(direction) }
    fun scan() = operate {
        if (!simulated.value) backend.scan { dao.capture(it, discovered = true) }
        else backend.scan {}
    }
    fun cancelScan() { operation?.cancel() }
    fun mute() { backend.mute(!backend.state.value.muted) }
    fun probe() { scope.launch { usb.probe() } }
    fun favorite(kHz: Int) { scope.launch { dao.favorite(kHz) } }
    fun saveFavorite(kHz: Int, name: String?, list: String?) {
        scope.launch {
            try {
                dao.saveFavorite(kHz, name, list)
                message.tryEmit(R.string.station_saved)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                message.tryEmit(R.string.station_save_error)
            }
        }
    }
    fun move(kHz: Int, by: Int) { scope.launch { dao.move(kHz, by) } }
    fun rename(kHz: Int, name: String?, list: String?) { scope.launch { dao.label(kHz, name, list) } }

    fun <T> option(key: Preferences.Key<T>, value: T) {
        scope.launch { store.edit { it[key] = value } }
    }

    fun region(index: Int) {
        option(Settings.region, index)
        operate {
            backend.setRegion(Region.all[index])
            backend.tune(backend.state.value.frequency)
        }
    }

    fun setSleep(minutes: Int) {
        sleep?.cancel()
        timer.value = minutes
        if (minutes > 0) sleep = scope.launch {
            delay(minutes * 60_000L)
            app.stopService(Intent(app, RadioService::class.java))
            if (simulated.value) backend.close()
            timer.value = 0
        }
    }

    fun startRecording() {
        if (!usb.state.value.active || simulated.value || recording.get() != null) return
        runCatching {
            val file = File(records, "Ondara-${Instant.now().toEpochMilli()}.wav")
            recording.set(WaveRecording(file))
            recordingActive.value = true
        }.onFailure { message.tryEmit(R.string.record_error) }
    }

    fun stopRecording() {
        val active = recording.getAndSet(null) ?: return
        runCatching { active.close() }
        recordingActive.value = false
        files.value = recordings()
    }

    private fun recordings() = records.listFiles { file -> file.extension == "wav" && file.length() > 44 }
        ?.sortedByDescending(File::lastModified).orEmpty()

    fun export(uri: Uri, csv: Boolean, file: File? = null) {
        scope.launch(Dispatchers.IO) {
            val success = runCatching {
                val output = checkNotNull(app.contentResolver.openOutputStream(uri))
                output.use { sink ->
                    if (file != null) file.inputStream().use { it.copyTo(sink) }
                    else sink.write(exportStations(stations.value, csv).toByteArray())
                }
            }.isSuccess
            message.tryEmit(if (success) R.string.export_done else R.string.export_error)
        }
    }

    private fun operate(action: suspend () -> Unit) {
        val previous = operation
        operation = scope.launch {
            previous?.cancelAndJoin()
            awaitRestore()
            try { action() } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { message.tryEmit(R.string.tune_error) }
        }
    }
}
