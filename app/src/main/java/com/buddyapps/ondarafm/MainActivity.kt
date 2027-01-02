package com.buddyapps.ondarafm

import android.Manifest
import android.app.TimePickerDialog
import android.content.Intent
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.content.pm.ActivityInfo
import android.database.ContentObserver
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings as AndroidSettings
import android.widget.Toast
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.core.net.toUri
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.buddyapps.ondarafm.radio.*
import kotlinx.coroutines.delay
import java.io.File
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.*

class MainActivity : ComponentActivity() {
    @Volatile private var resumedForUpdate = false
    @Volatile private var updateScreenAllowed = false
    private val updateRequests = mutableIntStateOf(0)

    internal fun safeForUpdate(): Boolean = resumedForUpdate && updateScreenAllowed &&
        (application as OndaraApplication).canCheckUpdates()

    internal fun updateScreen(allowed: Boolean) { updateScreenAllowed = allowed }

    private fun readUpdateIntent(intent: Intent?) {
        if (intent?.action == GitHubUpdates.ACTION_OPEN_UPDATES) updateRequests.intValue++
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readUpdateIntent(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) readUpdateIntent(intent)
        else updateRequests.intValue = savedInstanceState.getInt("ondara.update.requests")
        val model = (application as OndaraApplication).model
        setContent {
            val options by model.options.collectAsState()
            SideEffect {
                if (options.keepOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            OndaraTheme(options.theme) { OndaraApp(model, options, updateRequests.intValue) }
        }
    }

    override fun onResume() {
        super.onResume()
        resumedForUpdate = true
        (application as OndaraApplication).model.probe()
        GitHubUpdates.schedule(this)
    }

    override fun onPause() {
        resumedForUpdate = false
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("ondara.update.requests", updateRequests.intValue)
        super.onSaveInstanceState(outState)
    }
}

private fun Context.ondaraActivity(): MainActivity = when (this) {
    is MainActivity -> this
    is ContextWrapper -> baseContext.ondaraActivity()
    else -> error("Ondara activity unavailable")
}

private enum class Page(val title: Int, val icon: String) {
    Radio(R.string.radio, "◉"), Stations(R.string.stations, "≡"), Favorites(R.string.favorites, "♡"),
    Settings(R.string.settings, "⚙"), Diagnostics(R.string.diagnostics, "ⓘ"),
    Recordings(R.string.recordings, "▣"),
}

@Composable
private fun OndaraTheme(theme: Int, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val night = darkColorScheme(primary = Color(0xFFFF8FC8), onPrimary = Color(0xFF4A0C2A),
        primaryContainer = Color(0xFF76244F), onPrimaryContainer = Color(0xFFFFD9E9),
        secondary = Color(0xFFFFB1D5), background = Color(0xFF10090E), surface = Color(0xFF181016),
        surfaceContainer = Color(0xFF281722), surfaceContainerHigh = Color(0xFF38202E),
        onSurface = Color(0xFFFFF0F6), onSurfaceVariant = Color(0xFFE0C1CF), outline = Color(0xFFA77D91))
    val colors = when (theme) {
        1 -> lightColorScheme(primary = Color(0xFFA01555), secondary = Color(0xFF7C2850),
            primaryContainer = Color(0xFFFFD9E7), background = Color(0xFFFFF8FB),
            surface = Color(0xFFFAF7FF), surfaceContainer = Color(0xFFF0E8F8))
        2 -> if (android.os.Build.VERSION.SDK_INT >= 31) {
            if (androidx.compose.foundation.isSystemInDarkTheme()) dynamicDarkColorScheme(context)
            else dynamicLightColorScheme(context)
        } else night
        3 -> night.copy(background = Color.Black, surface = Color.Black, onSurface = Color.White,
            onSurfaceVariant = Color.White, primary = Color(0xFFFFB3D8), secondary = Color(0xFFFFD9E8),
            surfaceContainer = Color(0xFF24141D), outline = Color.White)
        else -> night
    }
    MaterialTheme(colorScheme = colors, content = content)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OndaraApp(model: RadioModel, options: Options, updateRequest: Int) {
    val context = LocalContext.current
    val updatePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) GitHubUpdates.checkIfDue(context, force = true)
    }
    val radio by model.current.collectAsState()
    val online by model.online.collectAsState()
    val stations by model.stations.collectAsState()
    val demo by model.simulated.collectAsState()
    val opening by model.playingJob.collectAsState()
    val recording by model.recordingActive.collectAsState()
    val files by model.files.collectAsState()
    val timer by model.timer.collectAsState()
    val selected = stations.firstOrNull { it.frequency == radio.frequency }
    val favorites = stations.filter(Station::favorite).sortedBy(Station::position)
    val orientation = LocalConfiguration.current.orientation
    var page by rememberSaveable { mutableStateOf(Page.Radio) }
    var showOnline by rememberSaveable { mutableStateOf(online.active || online.phase == OnlinePhase.Paused) }
    var car by rememberSaveable {
        mutableStateOf(options.carOnStart || orientation == Configuration.ORIENTATION_LANDSCAPE)
    }
    val activity = context.ondaraActivity()
    var startupUpdateChecked by rememberSaveable { mutableStateOf(false) }
    val availableUpdate by GitHubUpdates.available.collectAsState()
    var deferredUpdate by rememberSaveable { mutableStateOf<String?>(null) }
    var handledUpdateRequest by rememberSaveable { mutableIntStateOf(0) }
    SideEffect {
        UpdateInterlock.carModeActive = car
        activity.updateScreen(!car && page == Page.Settings)
    }
    // Notification only opens Settings, and never exits car mode or interrupts an audio session.
    LaunchedEffect(updateRequest) {
        if (updateRequest > handledUpdateRequest) {
            handledUpdateRequest = updateRequest
            if (!car && model.canCheckUpdates()) page = Page.Settings
            else Toast.makeText(context, R.string.update_guard, Toast.LENGTH_SHORT).show()
        }
    }
    // Re-check automatically once idle, without a modal or an APK download.
    LaunchedEffect(car, radio.active, radio.scanning, opening, recording, online.phase) {
        if (!car && !radio.active && !radio.scanning && !opening && !recording && online.phase == OnlinePhase.Idle) {
            model.awaitRestore()
            if (model.canCheckUpdates(carModeOverride = car)) {
                GitHubUpdates.checkIfDue(context, force = !startupUpdateChecked)
                startupUpdateChecked = true
            }
        }
    }
    var previousOrientation by rememberSaveable { mutableIntStateOf(orientation) }
    var autoScanTriggered by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(orientation) {
        // Auto-enter only when the user actually rotates into landscape. This
        // leaves the Exit button usable while the display is still landscape.
        if (orientation == Configuration.ORIENTATION_LANDSCAPE &&
            previousOrientation != Configuration.ORIENTATION_LANDSCAPE) {
            UpdateInterlock.carModeActive = true
            activity.updateScreen(false)
            car = true
        }
        previousOrientation = orientation
    }
    LaunchedEffect(car) {
        val activity = context as? ComponentActivity
        if (car) {
            // Repeat once after the activity has had a frame to attach. Some
            // OEM launchers ignore the first orientation request made while
            // the app is returning from the background.
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            delay(180)
            if (activity != null) activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        } else {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        activity?.let {
            val insets = WindowCompat.getInsetsController(it.window, it.window.decorView)
            if (car) {
                insets.systemBarsBehavior =
                    androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                insets.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                insets.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }
    LaunchedEffect(options.autoScan, radio.active, radio.scanning, demo) {
        if (!radio.active) autoScanTriggered = false
        if (options.autoScan && radio.active && !radio.scanning && !autoScanTriggered) {
            autoScanTriggered = true
            model.scan()
        }
    }
    var confirmCar by rememberSaveable { mutableStateOf(false) }
    var confirmRecord by rememberSaveable { mutableStateOf(false) }
    var tuneDialog by rememberSaveable { mutableStateOf(false) }
    var addFavorite by rememberSaveable { mutableStateOf(false) }
    var newFavoriteList by rememberSaveable { mutableStateOf<String?>(null) }
    var stationEdit by rememberSaveable { mutableStateOf<Int?>(null) }
    var menu by remember { mutableStateOf(false) }
    var exportPath by rememberSaveable { mutableStateOf<String?>(null) }
    val snack = remember { SnackbarHostState() }
    val radioScroll = rememberScrollState()
    var recoveredCrash by remember { mutableStateOf(CrashReports.read(context)) }
    var reviewedCrash by remember { mutableLongStateOf(CrashReports.reviewed(context)) }
    var deferredCrash by rememberSaveable { mutableLongStateOf(0L) }
    var reportReviewOpen by rememberSaveable { mutableStateOf(false) }
    var reportReady by remember { mutableStateOf(false) }
    LaunchedEffect(model) {
        model.awaitRestore()
        reportReady = true
    }
    val reportAllowed = rememberCrashReportAllowed(
        monitor = recoveredCrash != null || page == Page.Settings || reportReviewOpen || availableUpdate != null,
        ready = reportReady, car = car, radioActive = radio.active, scanning = radio.scanning,
        recording = recording, opening = opening,
        onlineIdle = online.phase == OnlinePhase.Idle || online.phase == OnlinePhase.Failed,
        checkNow = { model.canCheckUpdates(carModeOverride = car) },
    )
    LaunchedEffect(reportAllowed) { if (!reportAllowed) reportReviewOpen = false }
    fun openCrashReview() {
        if (reportAllowed && model.canCheckUpdates(carModeOverride = car)) reportReviewOpen = true
    }
    fun discardCrash() {
        recoveredCrash?.let { CrashReports.discard(context, it.event) }
        recoveredCrash = null
        reportReviewOpen = false
    }
    fun launchCrashReport(toGitHub: Boolean) {
        if (!reportAllowed || !model.canCheckUpdates(carModeOverride = car)) return
        val snapshot = recoveredCrash
        val body = CrashReports.text(context, snapshot)
        val launched = runCatching {
            val intent = if (toGitHub) CrashReports.githubDraft(snapshot, body)
                else Intent.createChooser(CrashReports.share(body), context.getString(R.string.crash_share))
            activity.startActivity(intent)
        }.isSuccess
        if (launched) {
            snapshot?.let {
                CrashReports.markReviewed(context, it.event)
                reviewedCrash = it.event
            }
            reportReviewOpen = false
        } else Toast.makeText(context, R.string.crash_open_failed, Toast.LENGTH_SHORT).show()
    }
    val showHeaderClock by remember { derivedStateOf { !showOnline && radioScroll.value > 100 } }
    val enterCarMode = {
        UpdateInterlock.carModeActive = true
        activity.updateScreen(false)
        (context as? ComponentActivity)?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        car = true
    }
    val requestUpdateNotifications = {
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            updatePermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            GitHubUpdates.checkIfDue(context, force = true)
        }
    }
    val onlineStation = online.station ?: OnlineCatalog.find(options.onlineStation) ?: OnlineCatalog.stations.first()
    val selectSource: (Boolean) -> Unit = { useOnline ->
        if (!useOnline) model.stopOnline(context)
        showOnline = useOnline
        page = Page.Radio
    }
    val json = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) {
        it?.let { model.export(it, csv = false) }
    }
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) {
        it?.let { model.export(it, csv = true) }
    }
    val wav = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/wav")) { uri ->
        val file = exportPath?.let(::File)
        if (uri != null && file != null) model.export(uri, csv = false, file)
        exportPath = null
    }
    val resources = context.resources
    LaunchedEffect(model, resources) {
        model.message.collect { snack.showSnackbar(resources.getString(it)) }
    }
    BackHandler(car || page != Page.Radio || showOnline) {
        when {
            car -> car = false
            page != Page.Radio -> page = Page.Radio
            else -> selectSource(false)
        }
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (!car) TopAppBar(
                title = {
                    if (page == Page.Radio && showHeaderClock) Text(localClock(options), fontWeight = FontWeight.Bold)
                    else Text(if (page == Page.Radio) stringResource(R.string.app_name) else stringResource(page.title),
                        fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                navigationIcon = {
                    Box(Modifier.padding(start = 16.dp, end = 6.dp)
                        .clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.primaryContainer)
                        .padding(horizontal = 10.dp, vertical = 7.dp)) {
                        Text("∿", fontSize = 23.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                },
                actions = {
                    if (page == Page.Radio) TextButton(onClick = { confirmCar = true }) { Text(stringResource(R.string.car)) }
                    Box {
                        IconButton(onClick = { menu = true }) {
                            val label = stringResource(R.string.more)
                            Text("⋮", Modifier.semantics { contentDescription = label }, fontSize = 24.sp)
                        }
                        DropdownMenu(menu, { menu = false }) {
                            for (destination in listOf(Page.Diagnostics, Page.Recordings)) {
                                DropdownMenuItem(text = { Text(stringResource(destination.title)) },
                                    onClick = { page = destination; menu = false })
                            }
                        }
                    }
                },
            )
        },
        bottomBar = {
            if (!car) NavigationBar {
                for (destination in listOf(Page.Radio, Page.Stations, Page.Favorites, Page.Settings)) {
                    NavigationBarItem(selected = page == destination, onClick = { page = destination },
                        icon = { Text(destination.icon, fontSize = 23.sp) },
                        label = { Text(stringResource(destination.title), maxLines = 1, overflow = TextOverflow.Ellipsis) })
                }
            }
        },
        snackbarHost = { SnackbarHost(snack) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (CrashReportPolicy.shouldPrompt(recoveredCrash, reviewedCrash, deferredCrash, reportAllowed)) {
                CrashRecoveryBanner(::openCrashReview, { deferredCrash = recoveredCrash?.event ?: 0L }, ::discardCrash)
            }
            if (reportAllowed && page != Page.Settings && !reportReviewOpen &&
                !CrashReportPolicy.shouldPrompt(recoveredCrash, reviewedCrash, deferredCrash, reportAllowed)) {
                availableUpdate?.takeIf { it != deferredUpdate }?.let { version ->
                    UpdateAvailableBanner(version, open = {
                        if (model.canCheckUpdates(carModeOverride = car)) page = Page.Settings
                    }, later = { deferredUpdate = version })
                }
            }
            if (demo && !showOnline) {
                Surface(color = MaterialTheme.colorScheme.tertiaryContainer) {
                    Text("${stringResource(R.string.demo)} · ${stringResource(R.string.demo_notice)}",
                        Modifier.fillMaxWidth().padding(10.dp), style = MaterialTheme.typography.labelLarge)
                }
            }
            when {
                car && showOnline -> CarFrame(online = true, selectSource, { car = false },
                    selectedPage = page, openPage = { destination -> page = destination; if (destination != Page.Radio) showOnline = false },
                    panel = { OnlinePanel(onlineStation, online, options, car = true, modifier = it) },
                    controls = { OnlineControls(onlineStation, online, model, car = true) },
                    wideContent = { OnlineDashboard(onlineStation, online, options, model, it) })
                car -> CarScreen(radio, selected, favorites, stations, options, opening, selectSource, { car = false }, model,
                    page, { destination -> page = destination; if (destination == Page.Radio) showOnline = false },
                    timer, demo, files,
                    { newFavoriteList = it; addFavorite = true }, { stationEdit = it },
                    { json.launch("ondara-emisoras.json") }, { csv.launch("ondara-emisoras.csv") }, { file ->
                        exportPath = file.absolutePath
                        wav.launch(file.name)
                    }, requestUpdateNotifications)
                page == Page.Radio -> Column(Modifier.fillMaxSize()) {
                    SourcePicker(showOnline, selectSource, Modifier.padding(horizontal = 16.dp))
                    if (showOnline) OnlineScreen(onlineStation, online, options, model)
                    else MainRadio(radio, selected, favorites, options, opening, recording, model, radioScroll,
                        tune = { tuneDialog = true }, rename = { stationEdit = radio.frequency },
                        record = { if (recording) model.stopRecording() else confirmRecord = true },
                        diagnostics = { page = Page.Diagnostics }, seeFavorites = { page = Page.Favorites })
                }
                page == Page.Stations -> StationScreen(stations, false, radio, model,
                    add = { newFavoriteList = it; addFavorite = true }, edit = { stationEdit = it })
                page == Page.Favorites -> StationScreen(favorites, true, radio, model,
                    add = { newFavoriteList = it; addFavorite = true }, edit = { stationEdit = it })
                page == Page.Settings -> SettingsScreen(options, timer, demo, model,
                    { json.launch("ondara-emisoras.json") }, { csv.launch("ondara-emisoras.csv") }, requestUpdateNotifications, carMode = false,
                    onReport = ::openCrashReview)
                page == Page.Diagnostics -> Diagnostics(model)
                page == Page.Recordings -> RecordingsScreen(files) { file ->
                    exportPath = file.absolutePath
                    wav.launch(file.name)
                }
            }
        }
    }
    if (reportReviewOpen && reportAllowed) {
        CrashReviewDialog(CrashReports.text(context, recoveredCrash), recoveredCrash != null,
            close = {
                deferredCrash = recoveredCrash?.event ?: 0L
                reportReviewOpen = false
            }, github = { launchCrashReport(true) }, share = { launchCrashReport(false) }, discard = ::discardCrash)
    }
    if (confirmCar) AlertDialog(
        onDismissRequest = { confirmCar = false },
        title = { Text(stringResource(R.string.car)) },
        text = { Text(stringResource(R.string.car_confirm)) },
        confirmButton = { TextButton(onClick = { confirmCar = false; enterCarMode() }) { Text(stringResource(R.string.activate)) } },
        dismissButton = { TextButton(onClick = { confirmCar = false }) { Text(stringResource(R.string.cancel)) } },
    )
    if (confirmRecord) AlertDialog(
        onDismissRequest = { confirmRecord = false },
        title = { Text(stringResource(R.string.record)) },
        text = { Text(stringResource(R.string.record_confirm)) },
        confirmButton = { TextButton(onClick = { confirmRecord = false; model.startRecording() }) {
            Text(stringResource(R.string.record))
        } },
        dismissButton = { TextButton(onClick = { confirmRecord = false }) { Text(stringResource(R.string.cancel)) } },
    )
    if (tuneDialog) TuneDialog(radio.frequency, Region.all[options.region], { tuneDialog = false }) {
        model.tune(it)
        tuneDialog = false
    }
    val editing = stationEdit
    if (addFavorite || editing != null) {
        StationDialog(editing, radio.frequency, Region.all[options.region], stations, newFavoriteList,
            dismiss = { addFavorite = false; stationEdit = null }) { frequency, name, list ->
            if (editing == null) model.saveFavorite(frequency, name, list) else model.rename(frequency, name, list)
            addFavorite = false
            stationEdit = null
        }
    }
}

@Composable
private fun MainRadio(
    radio: FmState, current: Station?, favorites: List<Station>, options: Options, opening: Boolean,
    recording: Boolean, model: RadioModel, scroll: androidx.compose.foundation.ScrollState,
    tune: () -> Unit, rename: () -> Unit, record: () -> Unit,
    diagnostics: () -> Unit, seeFavorites: () -> Unit,
) {
    val context = LocalContext.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 680.dp
        if (wide) {
            Row(Modifier.fillMaxSize().verticalScroll(scroll).padding(20.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Column(Modifier.weight(1.4f)) { StationPanel(radio, current, options, false) }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Controls(radio, current, opening, false, { model.power(context) }, model)
                    RadioTools(radio, recording, model, tune, rename, record, diagnostics)
                    FavoritePreview(favorites, model, seeFavorites)
                }
            }
        } else {
            Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                StationPanel(radio, current, options, false)
                Controls(radio, current, opening, false, { model.power(context) }, model)
                RadioTools(radio, recording, model, tune, rename, record, diagnostics)
                FavoritePreview(favorites, model, seeFavorites)
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

@Composable
private fun StationPanel(radio: FmState, station: Station?, options: Options, car: Boolean, modifier: Modifier = Modifier) {
    val compact = car && LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val color = MaterialTheme.colorScheme
    val frequency = frequencyLabel(radio.frequency)
    val title = stationName(station?.manual, radio.rds, frequency)
    val quality = radio.signal.quality
    val route = radio.audioRoute
    val status = when {
        radio.scanning -> stringResource(R.string.scanning)
        !radio.active -> stringResource(R.string.radio_off)
        quality != null -> stringResource(R.string.signal, quality)
        else -> stringResource(R.string.signal_na)
    }
    val animatedBackground = !car && options.theme == 0
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(if (car) 28.dp else 30.dp),
        color = if (car) color.surfaceContainer else color.surfaceContainerHigh) {
        Box {
            if (animatedBackground) SignalArtwork(Modifier.matchParentSize().align(Alignment.BottomEnd))
            Column(Modifier.fillMaxWidth().padding(if (compact) 14.dp else if (car) 20.dp else 18.dp),
                verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else if (car) 4.dp else 9.dp)) {
                val headingAlignment = if (car) Alignment.CenterHorizontally else Alignment.End
                val headingTextAlign = if (car) TextAlign.Center else TextAlign.End
                Text(localClock(options), Modifier.align(headingAlignment), fontWeight = FontWeight.Bold,
                    fontSize = if (compact) 44.sp else if (car) 56.sp else 44.sp,
                    lineHeight = if (compact) 49.sp else if (car) 62.sp else 49.sp, maxLines = 2,
                    color = color.onSurface, textAlign = headingTextAlign)
                Text(localDate(), Modifier.align(headingAlignment),
                    fontSize = if (compact) 16.sp else if (car) 20.sp else 16.sp,
                    color = color.onSurfaceVariant, textAlign = headingTextAlign)
                if (car) CarStatusStrip(radio, compact)
                if (!car) {
                    Text(listOfNotNull("FM", if (radio.rds.pi != null) stringResource(R.string.rds) else null,
                        radio.signal.stereo?.let { stringResource(if (it) R.string.stereo else R.string.mono) })
                        .joinToString("  ·  "), color = color.primary, style = MaterialTheme.typography.labelLarge)
                }
                Text(title, Modifier.fillMaxWidth(), fontSize = if (compact) 32.sp else if (car) 43.sp else 36.sp,
                    lineHeight = if (compact) 36.sp else if (car) 48.sp else 42.sp, fontWeight = FontWeight.Bold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                    textAlign = if (car) TextAlign.Center else TextAlign.Start)
                if (station?.manual?.isNotBlank() == true && !car) {
                    Text(stringResource(R.string.manual_tag), style = MaterialTheme.typography.labelMedium, color = color.onSurfaceVariant)
                }
                if (title != frequency) Text(frequency, Modifier.fillMaxWidth(), fontSize = if (compact) 20.sp else if (car) 24.sp else 31.sp,
                    fontWeight = FontWeight.SemiBold, color = color.primary,
                    textAlign = if (car) TextAlign.Center else TextAlign.Start)
                if (!car || radio.active) Text(status, Modifier.fillMaxWidth(),
                    style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodyMedium,
                    color = if (quality == null) color.onSurfaceVariant else color.secondary,
                    textAlign = if (car) TextAlign.Center else TextAlign.Start)
                if (!car) {
                    radio.rds.rt?.let { Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                    radio.rds.pty?.let { Text(stringResource(R.string.pty, it), style = MaterialTheme.typography.labelMedium) }
                    if (radio.active) Text(stringResource(R.string.antenna_usb) + " · " + stringResource(routeLabel(route)),
                        color = color.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                }
                DialTicks(radio.frequency, Region.all[options.region], compact)
                DialLabels(Region.all[options.region], compact)
            }
        }
    }
}

@Composable
private fun SignalArtwork(modifier: Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    Canvas(modifier) {
        val center = Offset(size.width * .80f, size.height * .53f)
        for (ring in 1..4) {
            drawCircle(accent.copy(alpha = (.22f - ring * .039f).coerceAtLeast(.04f)),
                radius = size.minDimension * ring * .095f, center = center,
                style = androidx.compose.ui.graphics.drawscope.Stroke(1.4.dp.toPx()))
        }
        drawCircle(accent.copy(alpha = .7f), size.minDimension * .013f, center)
        val wave = Path().apply {
            moveTo(0f, size.height * .87f)
            cubicTo(size.width * .31f, size.height * .54f, size.width * .59f, size.height * 1.06f,
                size.width, size.height * .69f)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(wave, Brush.linearGradient(listOf(Color.Transparent, accent.copy(alpha = .22f))))
    }
}

@Composable
private fun DialTicks(kHz: Int, region: Region, compact: Boolean = false) {
    val color = MaterialTheme.colorScheme.primary
    val neutral = MaterialTheme.colorScheme.outline
    Canvas(Modifier.fillMaxWidth().height(if (compact) 16.dp else 22.dp)) {
        for (tick in 0..28) {
            val x = size.width * tick / 28
            val h = if (tick % 4 == 0) size.height * .75f else size.height * .35f
            drawLine(neutral, Offset(x, (size.height - h) / 2), Offset(x, (size.height + h) / 2), 1.5.dp.toPx())
        }
        val pointer = size.width * (kHz - region.start).toFloat() / (region.end - region.start)
        drawLine(color, Offset(pointer, 0f), Offset(pointer, size.height), 3.dp.toPx())
    }
}

@Composable
private fun DialLabels(region: Region, compact: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        val style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium
        Text(frequencyLabel(region.start), style = style)
        Text(frequencyLabel((region.start + region.end) / 2), style = style)
        Text(frequencyLabel(region.end), style = style)
    }
}

@Composable
private fun CarStatusStrip(radio: FmState, compact: Boolean = false) {
    val labels = buildList {
        add("FM")
        if (radio.rds.pi != null) add("RDS")
        if (radio.signal.stereo == true) add(stringResource(R.string.stereo).uppercase())
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        labels.forEach { label ->
            Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Text(label, Modifier.padding(horizontal = if (compact) 6.dp else 10.dp,
                    vertical = if (compact) 2.dp else 5.dp),
                    style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
internal fun localClock(options: Options): String {
    val context = LocalContext.current
    var now by remember { mutableStateOf(ZonedDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = ZonedDateTime.now()
            delay(1000)
        }
    }
    val use24 = options.clock == 1 || (options.clock == 0 && android.text.format.DateFormat.is24HourFormat(context))
    val locale = LocalConfiguration.current.locales[0]
    return now.format(DateTimeFormatter.ofPattern(if (use24) "HH:mm" else "h:mm a", locale))
}

@Composable
internal fun localDate(): String {
    val locale = LocalConfiguration.current.locales[0]
    var now by remember { mutableStateOf(ZonedDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = ZonedDateTime.now()
            delay(60_000)
        }
    }
    return now.format(DateTimeFormatter.ofPattern("EEE d MMM", locale))
}

@Composable
private fun Controls(radio: FmState, station: Station?, opening: Boolean, car: Boolean, power: () -> Unit, model: RadioModel) {
    val compact = car && LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val size = if (car) if (compact) 56.dp else 64.dp else 52.dp
    val powered = radio.active || opening
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            GlyphButton("⏮", R.string.previous, Modifier.weight(1f).heightIn(min = size)) {
                if (car && radio.active) model.seek(-1) else model.step(-1)
            }
            Button(onClick = power, modifier = Modifier.weight(1.35f).heightIn(min = size + if (car) 0.dp else 8.dp)) {
                Icon(
                    painterResource(if (powered) R.drawable.ic_stop else R.drawable.ic_power),
                    contentDescription = stringResource(if (powered) R.string.stop else R.string.play),
                    modifier = Modifier.size(27.dp),
                )
            }
            GlyphButton("⏭", R.string.next, Modifier.weight(1f).heightIn(min = size)) {
                if (car && radio.active) model.seek(1) else model.step(1)
            }
        }
        VolumeControl(car, compact)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlyphButton(if (station?.favorite == true) "♥" else "♡",
                if (station?.favorite == true) R.string.unfavorite else R.string.favorite,
                Modifier.weight(1f).heightIn(min = size), onClick = { model.favorite(radio.frequency) })
            GlyphButton(if (radio.muted) "◌" else "♪", if (radio.muted) R.string.unmute else R.string.mute,
                Modifier.weight(1f).heightIn(min = size), enabled = radio.active, onClick = model::mute)
        }
        if (opening) Text(stringResource(R.string.connecting), color = MaterialTheme.colorScheme.secondary)
    }
}

@Composable
internal fun VolumeControl(car: Boolean, compact: Boolean = false, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val audio = remember { context.getSystemService(AudioManager::class.java) }
    val max = remember { audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var volume by remember { mutableFloatStateOf(audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat()) }
    val volumeLabel = stringResource(R.string.volume)
    DisposableEffect(audio) {
        // The head unit changes STREAM_MUSIC when its physical knob or
        // steering controls are used. Observe that system value so the slider
        // always mirrors the car's actual volume.
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat()
            }
        }
        context.contentResolver.registerContentObserver(
            android.provider.Settings.System.CONTENT_URI, true, observer)
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    Row(modifier.fillMaxWidth().heightIn(min = if (car) if (compact) 52.dp else 64.dp else 48.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(if (volume <= 0f) "🔇" else "🔊", Modifier.semantics {
            contentDescription = volumeLabel
        }, fontSize = if (car) 26.sp else 22.sp)
        Slider(value = volume, onValueChange = {
            volume = it
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, it.roundToInt(), 0)
        }, valueRange = 0f..max.toFloat(), steps = (max - 1).coerceAtLeast(0), modifier = Modifier.weight(1f))
    }
}

@Composable
private fun GlyphButton(glyph: String, description: Int, modifier: Modifier = Modifier,
    enabled: Boolean = true, onClick: () -> Unit) {
    val label = stringResource(description)
    FilledTonalButton(onClick, modifier, enabled = enabled) {
        Text(glyph, modifier = Modifier.semantics { contentDescription = label }, fontSize = 22.sp)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RadioTools(radio: FmState, recording: Boolean, model: RadioModel, tune: () -> Unit, rename: () -> Unit,
    record: () -> Unit, diagnostics: () -> Unit) {
    val demo by model.simulated.collectAsState()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (!radio.active && radio.availability != Availability.Ready) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column(Modifier.fillMaxWidth().padding(14.dp)) {
                    Text(stringResource(availabilityLabel(radio.availability)))
                    TextButton(onClick = diagnostics) { Text(stringResource(R.string.diagnostics)) }
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = tune) { Text(stringResource(R.string.manual)) }
            OutlinedButton(onClick = rename) { Text(stringResource(R.string.rename)) }
            if (radio.active) {
                OutlinedButton(onClick = if (radio.scanning) model::cancelScan else model::scan) {
                    Text(stringResource(if (radio.scanning) R.string.cancel_scan else R.string.scan))
                }
                if (!radio.scanning) {
                    OutlinedButton(onClick = { model.seek(-1) }) { Text(stringResource(R.string.seek_back)) }
                    OutlinedButton(onClick = { model.seek(1) }) { Text(stringResource(R.string.seek_forward)) }
                }
                if (!demo) OutlinedButton(onClick = record) {
                    Text(stringResource(if (recording) R.string.recording_stop else R.string.record))
                }
            }
        }
    }
}

@Composable
private fun FavoritePreview(favorites: List<Station>, model: RadioModel, onMore: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.favorites), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        if (favorites.isNotEmpty()) TextButton(onClick = onMore) { Text(stringResource(R.string.all)) }
    }
    if (favorites.isEmpty()) Text(stringResource(R.string.empty_favorites), color = MaterialTheme.colorScheme.onSurfaceVariant)
    else Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        favorites.take(3).forEach { station ->
            FilledTonalButton(onClick = { model.tune(station.frequency) }, modifier = Modifier.fillMaxWidth()) {
                Text(station.manual ?: station.rds ?: frequencyLabel(station.frequency), Modifier.weight(1f), maxLines = 2)
                if (station.manual != null || station.rds != null) Text(frequencyLabel(station.frequency))
            }
        }
    }
}

@Composable
private fun CarScreen(radio: FmState, station: Station?, favorites: List<Station>, stations: List<Station>, options: Options,
    opening: Boolean, selectSource: (Boolean) -> Unit, exit: () -> Unit, model: RadioModel,
    selectedPage: Page, openPage: (Page) -> Unit, timer: Int, demo: Boolean, files: List<File>,
    add: (String?) -> Unit, edit: (Int) -> Unit, json: () -> Unit, csv: () -> Unit,
    export: (File) -> Unit, requestUpdates: () -> Unit) {
    val context = LocalContext.current
    val compact = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    CarFrame(online = false, selectSource, exit, selectedPage, openPage,
        panel = { StationPanel(radio, station, options, true, it) },
        controls = {
            Controls(radio, station, opening, true, { model.power(context) }, model)
            CarFavorites(favorites, model, compact)
        },
        wideContent = { modifier ->
            if (selectedPage == Page.Radio) {
                CarDashboard(radio, station, favorites, options, opening, model, context, modifier)
            } else {
                CarPageContent(selectedPage, stations, favorites, radio, model, options, timer, demo, files,
                    add, edit, json, csv, export, requestUpdates, modifier)
            }
        },
        status = {
            if (!radio.active && radio.availability != Availability.Ready) {
                Text(stringResource(availabilityLabel(radio.availability)), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        })
}

@Composable
private fun CarPageContent(page: Page, stations: List<Station>, favorites: List<Station>, radio: FmState,
    model: RadioModel, options: Options, timer: Int, demo: Boolean, files: List<File>, add: (String?) -> Unit,
    edit: (Int) -> Unit, json: () -> Unit, csv: () -> Unit, export: (File) -> Unit,
    requestUpdates: () -> Unit, modifier: Modifier) {
    Surface(modifier.fillMaxSize(), shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer) {
        when (page) {
            Page.Favorites -> StationScreen(favorites, true, radio, model, add, edit)
            Page.Stations -> StationScreen(stations, false, radio, model, add, edit)
            Page.Settings -> SettingsScreen(options, timer, demo, model, json, csv, requestUpdates, carMode = true)
            Page.Diagnostics -> Diagnostics(model)
            Page.Recordings -> RecordingsScreen(files, export)
            Page.Radio -> Unit
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CarFrame(online: Boolean, selectSource: (Boolean) -> Unit, exit: () -> Unit,
    selectedPage: Page, openPage: (Page) -> Unit,
    panel: @Composable (Modifier) -> Unit, controls: @Composable () -> Unit,
    wideContent: (@Composable (Modifier) -> Unit)? = null,
    status: @Composable () -> Unit = {}) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
            val wide = maxWidth >= 600.dp && maxWidth > maxHeight
            val content: @Composable () -> Unit = {
                Column(verticalArrangement = Arrangement.spacedBy(if (wide) 6.dp else 14.dp),
                    modifier = if (wide) Modifier.fillMaxSize()
                    else Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                if (wide) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(stringResource(R.string.app_name), color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text(stringResource(R.string.car), color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelLarge)
                        }
                        SourcePicker(online, selectSource, Modifier.weight(1.35f), car = true)
                        Button(onClick = exit, modifier = Modifier.heightIn(min = 52.dp)) {
                            Text(stringResource(R.string.exit_car))
                        }
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(stringResource(R.string.app_name), color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text(stringResource(R.string.car) + " · " + stringResource(if (online) R.string.source_online else R.string.source_antenna),
                                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                        }
                        Button(onClick = exit, modifier = Modifier.heightIn(min = 64.dp)) {
                            Text(stringResource(R.string.exit_car))
                        }
                    }
                    SourcePicker(online, selectSource, car = true)
                }
                    if (wide) {
                        if (wideContent != null) wideContent(Modifier.fillMaxWidth())
                        else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                            panel(Modifier.weight(1.5f))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                controls()
                            }
                        }
                    } else if (wideContent != null) {
                        wideContent(Modifier.fillMaxWidth())
                    } else {
                        panel(Modifier)
                        controls()
                    }
                    status()
                }
            }
            if (wide) {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CarNavRail(selectedPage, openPage)
                    Box(Modifier.weight(1f)) { content() }
                }
            } else {
                content()
            }
        }
    }
}

@Composable
private fun CarNavRail(selected: Page, openPage: (Page) -> Unit) {
    val destinations = listOf(Page.Radio, Page.Favorites, Page.Stations, Page.Settings, Page.Diagnostics, Page.Recordings)
    Surface(Modifier.width(112.dp).fillMaxHeight(), shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxSize().padding(6.dp), verticalArrangement = Arrangement.spacedBy(3.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text("∿", color = MaterialTheme.colorScheme.primary, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            destinations.forEach { destination ->
                val modifier = Modifier.fillMaxWidth().weight(1f)
                if (selected == destination) {
                    FilledTonalButton(onClick = { openPage(destination) }, modifier = modifier,
                        contentPadding = PaddingValues(horizontal = 2.dp, vertical = 2.dp)) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(destination.icon, fontSize = 18.sp)
                            Text(stringResource(destination.title), fontSize = 9.sp, maxLines = 1,
                                overflow = TextOverflow.Ellipsis)
                        }
                    }
                } else {
                    OutlinedButton(onClick = { openPage(destination) }, modifier = modifier,
                        contentPadding = PaddingValues(horizontal = 2.dp, vertical = 2.dp)) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(destination.icon, fontSize = 18.sp)
                            Text(stringResource(destination.title), fontSize = 9.sp, maxLines = 1,
                                overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CarDashboard(radio: FmState, station: Station?, favorites: List<Station>, options: Options,
    opening: Boolean, model: RadioModel, context: android.content.Context, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        StationPanel(radio, station, options, car = true, modifier = Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            GlyphButton("⏮", R.string.previous, Modifier.weight(1f).heightIn(min = 48.dp)) {
                if (radio.active) model.seek(-1) else model.step(-1)
            }
            Button(onClick = { model.power(context) }, modifier = Modifier.weight(1.2f).heightIn(min = 48.dp)) {
                Icon(painterResource(if (radio.active || opening) R.drawable.ic_stop else R.drawable.ic_power),
                    contentDescription = stringResource(if (radio.active || opening) R.string.stop else R.string.play),
                    modifier = Modifier.size(24.dp))
            }
            GlyphButton("⏭", R.string.next, Modifier.weight(1f).heightIn(min = 48.dp)) {
                if (radio.active) model.seek(1) else model.step(1)
            }
            GlyphButton(if (station?.favorite == true) "♥" else "♡",
                if (station?.favorite == true) R.string.unfavorite else R.string.favorite,
                Modifier.weight(1f).heightIn(min = 48.dp)) { model.favorite(radio.frequency) }
            GlyphButton(if (radio.muted) "◌" else "♪", if (radio.muted) R.string.unmute else R.string.mute,
                Modifier.weight(1f).heightIn(min = 48.dp), enabled = radio.active, onClick = model::mute)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CarFavorites(favorites, model, compact = true, modifier = Modifier.weight(1.35f))
            VolumeControl(car = true, compact = true, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun OnlineDashboard(station: OnlineStation, state: OnlinePlayback, options: Options, model: RadioModel,
    modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OnlinePanel(station, state, options, car = true, modifier = Modifier.fillMaxWidth())
        OnlineControls(station, state, model, car = true)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CarFavorites(favorites: List<Station>, model: RadioModel, compact: Boolean = false,
    modifier: Modifier = Modifier) {
    val slots = favorites.take(6)
    val cards: @Composable () -> Unit = {
        FlowRow(maxItemsInEachRow = if (compact) 6 else 3,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 6.dp)) {
            repeat(6) { index ->
                val station = slots.getOrNull(index)
                val label = station?.manual ?: station?.rds ?: stringResource(R.string.memory_empty)
                if (compact) {
                    val compactLabel = if (station == null) stringResource(R.string.memory_empty)
                    else label.take(4)
                    if (station == null) {
                        Surface(modifier = Modifier.width(50.dp).height(38.dp),
                            shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("${index + 1}\n$compactLabel", fontSize = 9.sp, lineHeight = 10.sp,
                                    textAlign = TextAlign.Center, maxLines = 2)
                            }
                        }
                    } else {
                        Surface(onClick = { model.tune(station.frequency) },
                            modifier = Modifier.width(50.dp).height(38.dp),
                            shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("${index + 1}\n$compactLabel", fontSize = 9.sp, lineHeight = 10.sp,
                                    textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                } else if (station == null) {
                    val button = Modifier.widthIn(min = 96.dp).heightIn(min = 64.dp)
                    OutlinedButton(onClick = {}, enabled = false, modifier = button) {
                        Text("${index + 1}\n$label", maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                } else {
                    val button = Modifier.widthIn(min = 96.dp).heightIn(min = 64.dp)
                    FilledTonalButton(onClick = { model.tune(station.frequency) }, modifier = button) {
                        Text("${index + 1}  $label", maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
    if (compact) {
        Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.car_memories), style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Box(Modifier.weight(1f)) { cards() }
        }
    } else {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.car_memories), style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            cards()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StationScreen(stations: List<Station>, favorites: Boolean, radio: FmState, model: RadioModel,
    add: (String?) -> Unit, edit: (Int) -> Unit) {
    var history by rememberSaveable { mutableStateOf(false) }
    var list by rememberSaveable { mutableStateOf<String?>(null) }
    val lists = stations.mapNotNull(Station::listName).distinct().sorted()
    val activeList = list?.takeIf(lists::contains)
    val shown = when {
        history -> stations.filter { it.visited > 0 }.sortedByDescending(Station::visited)
        favorites -> stations.filter { activeList == null || it.listName == activeList }
        else -> stations.filter { it.discovered > 0 || it.manual != null || it.favorite }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { add(activeList) }) { Text(stringResource(R.string.add_favorite)) }
                if (!favorites && radio.active) OutlinedButton(if (radio.scanning) model::cancelScan else model::scan) {
                    Text(stringResource(if (radio.scanning) R.string.cancel_scan else R.string.scan))
                }
            }
        }
        if (!favorites) item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!history, { history = false }, label = { Text(stringResource(R.string.stations)) })
                FilterChip(history, { history = true }, label = { Text(stringResource(R.string.history)) })
            }
        }
        if (favorites && lists.isNotEmpty()) item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(activeList == null, { list = null }, label = { Text(stringResource(R.string.all)) })
                lists.forEach { name -> FilterChip(activeList == name, { list = name }, label = { Text(name) }) }
            }
        }
        if (shown.isEmpty()) item {
            Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                Text(stringResource(when {
                    history -> R.string.empty_history
                    favorites -> R.string.empty_favorites
                    else -> R.string.empty_stations
                }), Modifier.fillMaxWidth().padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        itemsIndexed(shown, key = { _, station -> station.frequency }) { index, station ->
            val reorder = favorites && activeList == null
            StationCard(station, station.frequency == radio.frequency, reorder && index > 0,
                reorder && index < shown.lastIndex, model, edit)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StationCard(station: Station, selected: Boolean, canMoveUp: Boolean, canMoveDown: Boolean,
    model: RadioModel, edit: (Int) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val frequency = frequencyLabel(station.frequency)
    val name = station.manual ?: station.rds
    Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(
        containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
    )) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(name ?: frequency, style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (name != null) Text(frequency, style = MaterialTheme.typography.bodyMedium)
                    station.listName?.let { Text(it, style = MaterialTheme.typography.labelLarge) }
                }
                Box {
                    IconButton(onClick = { menu = true }) {
                        val label = stringResource(R.string.more)
                        Text("⋮", Modifier.semantics { contentDescription = label }, fontSize = 24.sp)
                    }
                    DropdownMenu(menu, { menu = false }) {
                        if (canMoveUp) DropdownMenuItem(text = { Text(stringResource(R.string.up)) },
                            onClick = { menu = false; model.move(station.frequency, -1) })
                        if (canMoveDown) DropdownMenuItem(text = { Text(stringResource(R.string.down)) },
                            onClick = { menu = false; model.move(station.frequency, 1) })
                        DropdownMenuItem(text = { Text(stringResource(if (station.favorite) R.string.unfavorite else R.string.favorite)) },
                            onClick = { menu = false; model.favorite(station.frequency) })
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { model.tune(station.frequency) }) { Text(stringResource(R.string.manual)) }
                TextButton(onClick = { edit(station.frequency) }) { Text(stringResource(R.string.rename)) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsScreen(options: Options, timer: Int, demo: Boolean, model: RadioModel, json: () -> Unit,
    csv: () -> Unit, requestUpdates: () -> Unit, carMode: Boolean, onReport: (() -> Unit)? = null) {
    val context = LocalContext.current
    val activity = context.ondaraActivity()
    val usb by model.usb.state.collectAsState()
    val current by model.current.collectAsState()
    val online by model.online.collectAsState()
    val recording by model.recordingActive.collectAsState()
    val opening by model.playingJob.collectAsState()
    val updatePanel by GitHubUpdates.panel.collectAsState()
    val safeUpdate = rememberCrashReportAllowed(monitor = !carMode, ready = true, car = carMode,
        radioActive = usb.active || current.active, scanning = usb.scanning || current.scanning,
        recording = recording, opening = opening,
        onlineIdle = online.phase == OnlinePhase.Idle || online.phase == OnlinePhase.Failed,
        checkNow = activity::safeForUpdate)
    val safely = { action: () -> Unit ->
        if (activity.safeForUpdate()) action()
        else Toast.makeText(context, R.string.update_guard, Toast.LENGTH_SHORT).show()
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (!carMode) {
            SettingsCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Image(painterResource(R.drawable.ondarafm_nocturne_art), null, Modifier.size(72.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text(stringResource(R.string.ota_maintainer), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(stringResource(R.string.update_installed, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.labelMedium)
                    }
                }
                Text(stringResource(R.string.ota_settings_description), style = MaterialTheme.typography.bodyMedium)
            }
            SettingsCard {
                UpdatePanel(updatePanel, BuildConfig.VERSION_NAME, safeUpdate,
                    check = { safely { GitHubUpdates.checkNow(activity, activity::safeForUpdate) } },
                    download = { update -> safely { GitHubUpdates.download(activity, update, activity::safeForUpdate) } },
                    cancel = GitHubUpdates::cancel,
                    install = { update -> safely { GitHubUpdates.install(activity, update, activity::safeForUpdate) } },
                    notifications = { safely(requestUpdates) })
            }
        }
        SettingsCard {
            Text(stringResource(R.string.ota_radio_section), style = MaterialTheme.typography.titleMedium)
            Choices(R.string.region, listOf(R.string.europe, R.string.americas, R.string.japan), options.region, model::region)
        }
        SettingsCard {
            Text(stringResource(R.string.ota_appearance_section), style = MaterialTheme.typography.titleMedium)
            ThemeChoices(options.theme) { model.option(Settings.theme, it) }
            Choices(R.string.clock, listOf(R.string.clock_system, R.string.clock_24, R.string.clock_12), options.clock) {
                model.option(Settings.clock, it)
            }
            Toggle(R.string.keep_screen, options.keepOn) { model.option(Settings.keepOn, it) }
            Toggle(R.string.car_open_on_start, options.carOnStart) { model.option(Settings.carOnStart, it) }
            Toggle(R.string.auto_scan, options.autoScan) { model.option(Settings.autoScan, it) }
        }
        SettingsCard {
            Text(stringResource(R.string.sleep), style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0, 15, 30, 60).forEach { minutes ->
                    FilterChip(timer == minutes, { model.setSleep(minutes) }, label = {
                        Text(if (minutes == 0) stringResource(R.string.sleep_none) else stringResource(R.string.minutes, minutes))
                    })
                }
            }
            AlarmSettings(usb.availability)
        }
        SettingsCard {
            Text(stringResource(R.string.export_stations), style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = json) { Text(stringResource(R.string.export_json)) }
                OutlinedButton(onClick = csv) { Text(stringResource(R.string.export_csv)) }
            }
        }
        if (carMode) SettingsCard {
            Text(stringResource(R.string.updates), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.update_guard), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!carMode && onReport != null) SettingsCard {
            Text(stringResource(R.string.crash_report_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.crash_settings_body), color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(enabled = safeUpdate, onClick = onReport) { Text(stringResource(R.string.crash_review)) }
        }
        if (!carMode) SettingsCard {
            Text(stringResource(R.string.ota_about_section), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.ota_about_credits), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW,
                "https://github.com/KoalaSan/OndaraFM/blob/main/docs/AVISOS.md".toUri())) } }) {
                Text(stringResource(R.string.ota_license_link))
            }
        }
        if (model.hasDemo) Toggle(R.string.demo_mode, demo, model::switchDemo)
    }
}

@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    )) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
private fun AlarmSettings(availability: Availability) {
    val context = LocalContext.current
    var pending by remember { mutableStateOf(RadioAlarm.scheduled(context)) }
    var allowed by remember { mutableStateOf(RadioAlarm.allowed(context)) }
    val hardware = availability == Availability.Ready
    val error = stringResource(R.string.alarm_error)
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        pending = RadioAlarm.scheduled(context)
        allowed = RadioAlarm.allowed(context)
    }
    Text(stringResource(R.string.alarm), style = MaterialTheme.typography.titleMedium)
    if (!hardware) Text(stringResource(R.string.alarm_usb), color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (pending) {
        OutlinedButton(onClick = { RadioAlarm.cancel(context); pending = false }) {
            Text(stringResource(R.string.alarm_cancel))
        }
    } else if (hardware) {
        Button(onClick = {
            if (RadioAlarm.allowed(context)) {
                val now = ZonedDateTime.now()
                TimePickerDialog(context, { _, hour, minute ->
                    pending = RadioAlarm.schedule(context, hour, minute)
                    if (!pending) Toast.makeText(context, error, Toast.LENGTH_SHORT).show()
                }, now.hour, now.minute, android.text.format.DateFormat.is24HourFormat(context)).show()
            } else {
                permission.launch(Intent(AndroidSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                    ("package:" + context.packageName).toUri()))
            }
        }) { Text(stringResource(if (allowed) R.string.alarm_set else R.string.alarm_access)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Choices(heading: Int, choices: List<Int>, selected: Int, choose: (Int) -> Unit) {
    Text(stringResource(heading), style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        choices.forEachIndexed { index, id ->
            FilterChip(selected == index, { choose(index) }, label = { Text(stringResource(id)) })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ThemeChoices(selected: Int, choose: (Int) -> Unit) {
    val themes = listOf(
        R.string.theme_night to Color(0xFFFF8FC8),
        R.string.theme_day to Color(0xFFA01555),
        R.string.theme_dynamic to MaterialTheme.colorScheme.secondary,
        R.string.theme_contrast to Color.White,
    )
    Text(stringResource(R.string.appearance), style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        themes.forEachIndexed { index, (label, swatch) ->
            FilterChip(selected == index, { choose(index) }, label = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(12.dp).clip(CircleShape).background(swatch))
                    Text(stringResource(label))
                }
            })
        }
    }
}

@Composable
private fun Toggle(label: Int, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        val description = stringResource(label)
        Switch(checked, onCheckedChange, Modifier.semantics { contentDescription = description })
    }
}

@Composable
private fun Diagnostics(model: RadioModel) {
    val usb by model.usb.state.collectAsState()
    val oem by model.oem.state.collectAsState()
    val root by model.root.state.collectAsState()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        DiagnosticCard(R.string.usb, availabilityLabel(usb.availability))
        DiagnosticCard(R.string.oem, availabilityLabel(oem.availability))
        DiagnosticCard(R.string.root, availabilityLabel(root.availability))
        DiagnosticCard(R.string.audio_output, routeLabel(usb.audioRoute))
        Button(onClick = model::probe) { Text(stringResource(R.string.check_usb)) }
        Text(stringResource(R.string.wifi_offline), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun DiagnosticCard(title: Int, detail: Int) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(detail), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun RecordingsScreen(files: List<File>, export: (File) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (files.isEmpty()) item { Text(stringResource(R.string.empty_recordings)) }
        items(files, key = File::getName) { file ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column(Modifier.fillMaxWidth().padding(14.dp)) {
                    Text(file.name)
                    TextButton(onClick = { export(file) }) { Text(stringResource(R.string.export_wav)) }
                }
            }
        }
    }
}

@Composable
private fun TuneDialog(kHz: Int, region: Region, dismiss: () -> Unit, choose: (Int) -> Unit) {
    var entry by rememberSaveable { mutableStateOf((kHz / 1000.0).toString()) }
    var invalid by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.manual)) },
        text = {
            Column {
                OutlinedTextField(entry, { entry = it; invalid = false }, label = { Text(stringResource(R.string.frequency)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true,
                    isError = invalid)
                if (invalid) Text(stringResource(R.string.frequency_error), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val frequency = parseFrequency(entry, region)
                if (frequency == null) invalid = true else choose(frequency)
            }) { Text(stringResource(R.string.manual)) }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

private fun parseFrequency(entry: String, region: Region): Int? {
    val mhz = entry.trim().replace(',', '.').toDoubleOrNull() ?: return null
    val khz = mhz * 1000
    if (khz !in region.start.toDouble()..region.end.toDouble()) return null
    return region.snap(khz.roundToInt())
}

@Composable
private fun StationDialog(editing: Int?, current: Int, region: Region, stations: List<Station>, defaultList: String?,
    dismiss: () -> Unit, save: (Int, String?, String?) -> Unit) {
    var entry by rememberSaveable { mutableStateOf((current / 1000.0).toString()) }
    var name by rememberSaveable { mutableStateOf<String?>(null) }
    var list by rememberSaveable { mutableStateOf<String?>(null) }
    var invalid by rememberSaveable { mutableStateOf(false) }
    val frequency = editing ?: parseFrequency(entry, region)
    val existing = stations.firstOrNull { it.frequency == frequency }
    val displayName = name ?: existing?.manual.orEmpty()
    val displayList = list ?: existing?.listName ?: (if (editing == null) defaultList else null).orEmpty()
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(if (editing == null) stringResource(R.string.add_favorite) else frequencyLabel(editing)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (editing == null) {
                    OutlinedTextField(entry, { entry = it; invalid = false }, modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.frequency)) }, singleLine = true, isError = invalid,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    if (invalid) Text(stringResource(R.string.frequency_error), color = MaterialTheme.colorScheme.error)
                }
                OutlinedTextField(displayName, { name = it.take(100) }, modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.station_name)) }, singleLine = true)
                OutlinedTextField(displayList, { list = it.take(60) }, modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.list_name)) }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (frequency == null) invalid = true
                else save(frequency, displayName.trim().ifBlank { null }, displayList.trim().ifBlank { null })
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

private fun availabilityLabel(value: Availability) = when (value) {
    Availability.Ready -> R.string.ready
    Availability.NoUsbHost -> R.string.no_usb
    Availability.NoReceiver -> R.string.no_receiver
    Availability.PermissionNeeded -> R.string.permission_needed
    Availability.PermissionDenied -> R.string.permission_denied
    Availability.DriverMissing -> R.string.driver_missing
    Availability.NoOemApi -> R.string.no_oem
    Availability.RootDisabled -> R.string.root_disabled
    Availability.OpenFailed -> R.string.open_failed
    Availability.Disconnected -> R.string.disconnected
}

private fun routeLabel(route: AudioRoute) = when (route) {
    AudioRoute.System -> R.string.audio_system
    AudioRoute.Speaker -> R.string.audio_speaker
    AudioRoute.Wired -> R.string.audio_wired
    AudioRoute.Bluetooth -> R.string.audio_bluetooth
}
