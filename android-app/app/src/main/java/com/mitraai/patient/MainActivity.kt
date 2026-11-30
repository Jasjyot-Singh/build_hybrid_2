package com.mitraai.patient

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.content.ContextCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.mitraai.patient.safety.AlertSopCode
import com.mitraai.patient.safety.MitraAlertNotifier
import com.mitraai.patient.safety.MitraAlertStateBus
import com.mitraai.patient.sensors.MotionFallMonitor
import com.mitraai.patient.service.MitraVoiceBus
import com.mitraai.patient.ui.MitraViewModel
import com.mitraai.patient.ui.components.CaregiverQuickStrip
import com.mitraai.patient.ui.components.MitraBottomNav
import com.mitraai.patient.ui.components.MitraTopAppBar
import com.mitraai.patient.ui.screens.*
import com.mitraai.patient.ui.theme.BgWhite
import com.mitraai.patient.ui.theme.CobaltPrimary
import com.mitraai.patient.ui.theme.InkBlack
import com.mitraai.patient.ui.theme.InkMuted
import com.mitraai.patient.ui.theme.*
import kotlinx.coroutines.delay
import java.util.Locale

class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var toneGenerator: ToneGenerator? = null
    private var motionMonitor: MotionFallMonitor? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)

        setContent {
            MitraTheme {
                val vm: MitraViewModel = viewModel()
                val state by vm.uiState.collectAsState()
                val bleState by vm.bleState.collectAsState()
                val effectiveLang = vm.effectiveUiLanguage(state)

                CompositionLocalProvider(
                    LocalAppUiLanguage provides effectiveLang,
                    LocalDynamicTranslations provides state.dynamicUiTranslations,
                    LocalTranslationRequester provides { text -> vm.requestUiTranslation(text) }
                ) {
                val navController = rememberNavController()
                val backStack by navController.currentBackStackEntryAsState()
                val currentRoute = backStack?.destination?.route ?: "login"
                LaunchedEffect(currentRoute) {
                    vm.updateCurrentScreen(currentRoute)
                }
                var sirenPlaying by remember { mutableStateOf(false) }
                var showGlobalTypeDialog by remember { mutableStateOf(false) }
                var globalTypedCmd by remember { mutableStateOf("") }

                val initialRoute = remember {
                    val notifTarget = intent?.getStringExtra(MitraAlertNotifier.EXTRA_TARGET_ROUTE)
                    when {
                        !notifTarget.isNullOrBlank() -> notifTarget
                        state.activeRole == "ELDER" -> if (state.hardwarePairedOnce || bleState.isConnected) "home" else "hardware_connect"
                        state.activeRole == "CARETAKER" -> if (state.hardwarePairedOnce || bleState.isConnected) "caregiver_dashboard" else "hardware_connect"
                        else -> "login"
                    }
                }

                val permissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) { _ -> }

                val requestAllPermissions: () -> Unit = {
                    val perms = mutableListOf(
                        Manifest.permission.CAMERA,
                        Manifest.permission.RECORD_AUDIO,
                        Manifest.permission.ACCESS_FINE_LOCATION
                    )
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        perms.add(Manifest.permission.BLUETOOTH_SCAN)
                        perms.add(Manifest.permission.BLUETOOTH_CONNECT)
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        perms.add(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    permissionLauncher.launch(perms.toTypedArray())
                }

                val speakOut: (String) -> Unit = remember(state.lastVocalEmotion) {
                    { msg ->
                        if (msg.isNotBlank()) {
                            MitraVoiceBus.onTtsStart(msg)
                        }
                        if (ttsReady) {
                            val locale = when {
                                msg.any { it in '\u0A00'..'\u0A7F' } -> Locale("pa", "IN")
                                msg.any { it in '\u0980'..'\u09FF' } -> Locale("bn", "IN")
                                msg.any { it in '\u0B80'..'\u0BFF' } -> Locale("ta", "IN")
                                msg.any { it in '\u0C00'..'\u0C7F' } -> Locale("te", "IN")
                                msg.any { it in '\u0A80'..'\u0AFF' } -> Locale("gu", "IN")
                                msg.any { it in '\u0C80'..'\u0CFF' } -> Locale("kn", "IN")
                                msg.any { it in '\u0D00'..'\u0D7F' } -> Locale("ml", "IN")
                                msg.any { it in '\u0900'..'\u097F' } ||
                                    listOf("dadaji", "namaste", "dawai", "shabash", "chashma", "kahan", "kripya", "theek", "madad").any { msg.contains(it, ignoreCase = true) } ->
                                    Locale("hi", "IN")
                                else -> Locale("en", "IN")
                            }
                            tts?.language = locale
                            tts?.setPitch(state.lastVocalEmotion.pitch)
                            tts?.setSpeechRate(state.lastVocalEmotion.speechRate)
                            tts?.speak(msg, TextToSpeech.QUEUE_FLUSH, null, "mitra_utterance")
                        }
                    }
                }

                // Automatically ensure Android 13+ notification + mic permissions are requested on authenticated entry
                var askedStartupPerms by remember { mutableStateOf(false) }
                LaunchedEffect(currentRoute) {
                    if (!askedStartupPerms && currentRoute != "login") {
                        askedStartupPerms = true
                        val missingNotif = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                        val missingAudio = ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
                        if (missingNotif || missingAudio) {
                            requestAllPermissions()
                        }
                    }
                }

                // During SOS or Fall/Distress Check-in, turn ON live listening mic by default
                LaunchedEffect(currentRoute, state.sosActive, state.sosCheckInActive) {
                    if (currentRoute == "sos" || state.sosActive || state.sosCheckInActive) {
                        val hasAudio = ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                        if (hasAudio) {
                            vm.startDefaultSosListening(this@MainActivity)
                        } else {
                            requestAllPermissions()
                        }
                    }
                }

                // Real Accelerometer + Gyroscope Fall Sensor -> triggers SOP_01 Check-In Question ("Are you okay?")
                DisposableEffect(Unit) {
                    val monitor = MotionFallMonitor(this@MainActivity) { peakG, _ ->
                        vm.triggerFallOrDistressCheckIn(AlertSopCode.SOP_01_FALL_IMPACT.code, peakG)
                    }
                    monitor.start()
                    motionMonitor = monitor
                    onDispose { monitor.stop() }
                }

                // Live Phone GPS Listener -> streams real coordinates to Geofence & Safe Return Co-Pilot
                @SuppressLint("MissingPermission")
                DisposableEffect(Unit) {
                    val locMgr = getSystemService(Context.LOCATION_SERVICE) as? LocationManager
                    val listener = object : LocationListener {
                        override fun onLocationChanged(location: Location) {
                            vm.updateLiveLocation(location.latitude, location.longitude)
                        }
                    }
                    val hasLoc = ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                        ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                    if (hasLoc && locMgr != null) {
                        runCatching {
                            val last = locMgr.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                                ?: locMgr.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                            if (last != null) vm.updateLiveLocation(last.latitude, last.longitude)
                            if (locMgr.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                                locMgr.requestLocationUpdates(LocationManager.GPS_PROVIDER, 15_000L, 10f, listener, Looper.getMainLooper())
                            } else if (locMgr.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                                locMgr.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 15_000L, 10f, listener, Looper.getMainLooper())
                            }
                        }
                    }
                    onDispose {
                        runCatching { locMgr?.removeUpdates(listener) }
                    }
                }

                // Agentic Voice Navigation & Spoken Result Listeners
                LaunchedEffect(Unit) {
                    vm.navigationRequests.collect { route ->
                        if (route == "__BACK__") {
                            navController.popBackStack()
                        } else if (route.isNotBlank()) {
                            navController.navigate(route) { launchSingleTop = true }
                        }
                    }
                }
                LaunchedEffect(Unit) {
                    vm.spokenEvents.collect { msg ->
                        speakOut(msg)
                    }
                }
                LaunchedEffect(state.sosActive, state.sosCheckInActive) {
                    if ((state.sosActive || state.sosCheckInActive) && currentRoute != "sos") {
                        navController.navigate("sos") { launchSingleTop = true }
                    }
                }

                val voiceLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.StartActivityForResult()
                ) { result ->
                    MitraVoiceBus.onTtsDone()
                    if (result.resultCode == Activity.RESULT_OK) {
                        val spoken = result.data
                            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                            ?.firstOrNull()
                        if (!spoken.isNullOrBlank()) {
                            vm.askVoiceAssistant(spoken, speakOut, isManualInput = true)
                        }
                    }
                }

                val launchSpeechInput: () -> Unit = {
                    try {
                        MitraVoiceBus.onTtsStart("")
                        val chosenUiLang = AppUiLanguage.fromCode(state.appUiLanguageCode)
                        val speechLang = when {
                            chosenUiLang != AppUiLanguage.AUTO && chosenUiLang != AppUiLanguage.ENGLISH -> chosenUiLang.voiceLocaleTag
                            state.selectedLanguage.contains("English Only", ignoreCase = true) ||
                                state.selectedLanguage == "English (en-IN)" -> "en-IN"
                            else -> "hi-IN"
                        }
                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE, speechLang)
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, speechLang)
                            putExtra(RecognizerIntent.EXTRA_PROMPT, "हिन्दी या English में बोलें, दादाजी...")
                        }
                        voiceLauncher.launch(intent)
                    } catch (_: Exception) {
                        MitraVoiceBus.onTtsDone()
                        showGlobalTypeDialog = true
                    }
                }

                val dialCaregiver: () -> Unit = {
                    try {
                        val intent = Intent(Intent.ACTION_DIAL).apply {
                            data = Uri.parse("tel:${state.patient.emergencyPhone}")
                        }
                        startActivity(intent)
                    } catch (_: Exception) {
                    }
                }

                LaunchedEffect(sirenPlaying) {
                    if (sirenPlaying) {
                        try {
                            toneGenerator = ToneGenerator(AudioManager.STREAM_ALARM, 100)
                            while (sirenPlaying) {
                                toneGenerator?.startTone(ToneGenerator.TONE_CDMA_EMERGENCY_RINGBACK, 450)
                                delay(650)
                            }
                        } catch (_: Exception) {
                        }
                    } else {
                        toneGenerator?.release()
                        toneGenerator = null
                    }
                }

                val elderBottomRoutes = setOf("home", "face", "medicine", "elder_profile")
                val caregiverSubRoutes = setOf(
                    "caregiver_dashboard", "caregiver_sos_alert", "caregiver_ai_chat",
                    "caregiver_geofence", "caregiver_faces",
                    "caregiver_meds", "caregiver_daily_schedule", "caregiver_daily_summary", "caregiver_profile"
                )
                val isCaregiverRole = state.activeRole == "CARETAKER"
                val isViewingCaregiverPage = currentRoute in caregiverSubRoutes
                val hideChrome = currentRoute == "login" || currentRoute == "hardware_connect"

                val screenTitle = tr(
                    when (currentRoute) {
                        "home" -> "Tap to Speak"
                        "face" -> "Who's This"
                        "medicine" -> "Medicine Check"
                        "elder_profile" -> "Elder Profile"
                        "sos" -> "SOS Alert"
                        "caregiver_dashboard" -> "Master Dashboard"
                        "caregiver_sos_alert" -> "Caretaker SOS Alert"
                        "caregiver_ai_chat" -> "AI Agent Chat"
                        "caregiver_geofence" -> "Geofence & Maps"
                        "caregiver_faces" -> "Saved People"
                        "caregiver_meds" -> "Medicine Schedule"
                        "caregiver_daily_schedule" -> "Daily Schedule"
                        "caregiver_daily_summary" -> "Daily Summary"
                        "caregiver_profile" -> "Caretaker Profile"
                        "hardware_connect" -> "Connect Hardware"
                        else -> "Mitra AI"
                    }
                )

                val navigateTop: (String) -> Unit = { target ->
                    if (target != currentRoute) {
                        navController.navigate(target) { launchSingleTop = true }
                    }
                }

                Scaffold(
                    modifier = Modifier.fillMaxSize().safeDrawingPadding(),
                    containerColor = BgWhite,
                    topBar = {
                        if (!hideChrome) {
                            Column {
                                MitraTopAppBar(
                                    title = screenTitle,
                                    subtitle = if (isCaregiverRole && isViewingCaregiverPage) "Signed in: ${state.activeCaretaker?.fullName ?: "Caregiver"}" else null,
                                    showBack = currentRoute == "sos" || currentRoute == "caregiver_profile" || (!isCaregiverRole && isViewingCaregiverPage),
                                    isCaregiverMode = isCaregiverRole && isViewingCaregiverPage,
                                    showVoiceMic = true,
                                    onVoiceClick = launchSpeechInput,
                                    onTypeCommandClick = { showGlobalTypeDialog = true },
                                    onBack = { navController.popBackStack() },
                                    onProfileClick = {
                                        if (isCaregiverRole) navigateTop("caregiver_profile") else navigateTop("elder_profile")
                                    }
                                )
                                if (isViewingCaregiverPage && currentRoute != "caregiver_profile") {
                                    CaregiverQuickStrip(
                                        currentRoute = currentRoute,
                                        hasPendingSos = state.alertRequiresAcceptance || state.sosActive,
                                        onNavigate = navigateTop
                                    )
                                }
                            }
                        }
                    },
                    bottomBar = {
                        if (currentRoute in elderBottomRoutes) {
                            MitraBottomNav(currentRoute = currentRoute, onNavigate = navigateTop)
                        }
                    }
                ) { innerPadding ->
                    Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                        NavHost(navController = navController, startDestination = initialRoute) {
                            composable("login") {
                                LoginProfileScreen(state = state, vm = vm) { destination ->
                                    navController.navigate(destination) {
                                        popUpTo("login") { inclusive = true }
                                    }
                                }
                            }
                            composable("hardware_connect") {
                                HardwareConnectScreen(
                                    state = state,
                                    bleState = bleState,
                                    vm = vm,
                                    onRequestPermissions = requestAllPermissions,
                                    onContinueAfterHardware = {
                                        val dest = if (state.activeRole == "CARETAKER") "caregiver_dashboard" else "home"
                                        navController.navigate(dest) {
                                            popUpTo("hardware_connect") { inclusive = true }
                                        }
                                    }
                                )
                            }

                            // ELDER PAGES
                            composable("home") {
                                HomeVoiceCompanionScreen(
                                    state = state,
                                    bleState = bleState,
                                    vm = vm,
                                    onSpeak = speakOut,
                                    onListenVoice = launchSpeechInput,
                                    onRequestPermissions = requestAllPermissions,
                                    onCallPriya = dialCaregiver,
                                    onOpenHardware = { navigateTop("hardware_connect") }
                                )
                            }
                            composable("face") {
                                FaceVisitorScreen(
                                    state = state,
                                    vm = vm,
                                    onRequestPermissions = requestAllPermissions,
                                    onSpeak = speakOut
                                )
                            }
                            composable("medicine") {
                                MedicineScannerScreen(state = state, vm = vm, onSpeak = speakOut)
                            }
                            composable("elder_profile") {
                                ElderProfileScreen(
                                    state = state,
                                    bleState = bleState,
                                    vm = vm,
                                    onOpenHardware = { navigateTop("hardware_connect") },
                                    onOpenSosScreen = { navigateTop("sos") },
                                    onOpenSubPage = { subRoute -> navigateTop(subRoute) },
                                    onSwitchAccount = {
                                        vm.logoutToLogin()
                                        navController.navigate("login") { popUpTo(0) }
                                    }
                                )
                            }
                            composable("sos") {
                                SosAlertScreen(
                                    state = state,
                                    vm = vm,
                                    onStartSiren = { sirenPlaying = true },
                                    onStopSiren = { sirenPlaying = false },
                                    onSpeak = speakOut,
                                    onListenVoice = launchSpeechInput
                                )
                            }

                            // CAREGIVER / DOCTOR PAGES
                            composable("caregiver_dashboard") {
                                MasterDashboardScreen(
                                    state = state,
                                    bleState = bleState,
                                    vm = vm,
                                    onSpeak = speakOut,
                                    onNavigate = navigateTop
                                )
                            }
                            composable("caregiver_geofence") {
                                GeofenceManagerScreen(state = state, vm = vm)
                            }
                            composable("caregiver_faces") {
                                FaceMemoryRegistryScreen(state = state, vm = vm, onSpeak = speakOut)
                            }
                            composable("caregiver_meds") {
                                MedicationScheduleScreen(state = state, vm = vm, onSpeak = speakOut)
                            }
                            composable("caregiver_daily_schedule") {
                                DailyScheduleScreen(state = state, vm = vm, onSpeak = speakOut)
                            }
                            composable("caregiver_daily_summary") {
                                DailySummaryScreen(state = state, vm = vm)
                            }
                            composable("caregiver_sos_alert") {
                                CaretakerSosAlertScreen(state = state, vm = vm)
                            }
                            composable("caregiver_ai_chat") {
                                CaretakerAiChatScreen(state = state, vm = vm, onSpeak = speakOut)
                            }
                            composable("caregiver_profile") {
                                CaretakerProfileScreen(
                                    state = state,
                                    bleState = bleState,
                                    vm = vm,
                                    onOpenHardware = { navigateTop("hardware_connect") },
                                    onSwitchAccount = {
                                        vm.logoutToLogin()
                                        navController.navigate("login") { popUpTo(0) }
                                    }
                                )
                            }
                        }
                    }

                    if (showGlobalTypeDialog) {
                        AlertDialog(
                            onDismissRequest = { showGlobalTypeDialog = false },
                            containerColor = BgWhite,
                            title = { Text(tr("Type Voice Command or Question"), color = InkBlack, fontWeight = FontWeight.ExtraBold) },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        tr("Try: \"open medicine section\", \"open who's this\", \"open geofence\", \"go back\", or ask anything in Hindi/English."),
                                        color = InkMuted
                                    )
                                    OutlinedTextField(
                                        value = globalTypedCmd,
                                        onValueChange = { globalTypedCmd = it },
                                        modifier = Modifier.fillMaxWidth(),
                                        singleLine = true,
                                        shape = RoundedCornerShape(14.dp),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedContainerColor = BgWhite,
                                            unfocusedContainerColor = BgWhite,
                                            focusedBorderColor = CobaltPrimary,
                                            unfocusedBorderColor = InkMuted,
                                            focusedTextColor = InkBlack,
                                            unfocusedTextColor = InkBlack
                                        ),
                                        placeholder = { Text(tr("Type command...")) }
                                    )
                                }
                            },
                            confirmButton = {
                                Button(
                                    onClick = {
                                        if (globalTypedCmd.isNotBlank()) {
                                            val cmd = globalTypedCmd
                                            globalTypedCmd = ""
                                            showGlobalTypeDialog = false
                                            vm.askVoiceAssistant(cmd, speakOut, isManualInput = true)
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = CobaltPrimary)
                                ) { Text(tr("Send"), color = Color.White, fontWeight = FontWeight.Bold) }
                            },
                            dismissButton = {
                                TextButton(onClick = { showGlobalTypeDialog = false }) { Text(tr("Cancel"), color = InkMuted) }
                            }
                        )
                    }
                }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        MitraVoiceBus.setForegroundUiActive(true)
    }

    override fun onStop() {
        MitraVoiceBus.setForegroundUiActive(false)
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val route = intent.getStringExtra(MitraAlertNotifier.EXTRA_TARGET_ROUTE)
        if (!route.isNullOrBlank()) {
            MitraAlertStateBus.requestOpenRoute(route)
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.setAudioAttributes(
                android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            tts?.language = Locale("en", "IN")
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    MitraVoiceBus.onTtsStart("")
                }

                override fun onDone(utteranceId: String?) {
                    MitraVoiceBus.onTtsDone()
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    MitraVoiceBus.onTtsDone()
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    MitraVoiceBus.onTtsDone()
                }
            })
            ttsReady = true
        }
    }

    override fun onDestroy() {
        motionMonitor?.stop()
        toneGenerator?.release()
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
