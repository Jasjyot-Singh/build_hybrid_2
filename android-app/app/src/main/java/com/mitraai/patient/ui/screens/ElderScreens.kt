package com.mitraai.patient.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.mitraai.patient.ble.BleConnectionState
import com.mitraai.patient.service.MitraScreenBridge
import com.mitraai.patient.ui.MitraUiState
import com.mitraai.patient.ui.MitraViewModel
import com.mitraai.patient.ui.components.LiveCameraWithBoxes
import com.mitraai.patient.ui.components.MitraGoogleMapCard
import com.mitraai.patient.ui.theme.*
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ============================================================================
// PAGE 1 (ELDER HOME): TAP TO SPEAK + BACKGROUND AI + HARDWARE AUDIO + ACTIVE CO-PILOT
// ============================================================================
@Composable
fun HomeVoiceCompanionScreen(
    state: MitraUiState,
    bleState: BleConnectionState,
    vm: MitraViewModel,
    onSpeak: (String) -> Unit,
    onListenVoice: () -> Unit,
    onRequestPermissions: () -> Unit,
    onCallPriya: () -> Unit,
    onOpenHardware: () -> Unit
) {
    val context = LocalContext.current
    var showTypeModal by remember { mutableStateOf(true) }
    var typedQuery by remember { mutableStateOf("") }
    var hwMicInput by remember { mutableStateOf("") }
    val dateHeader = remember { SimpleDateFormat("EEEE, d MMM • h:mm a", Locale.getDefault()).format(Date()) }
    val nextTask = state.routineTasks.firstOrNull { !it.completedToday }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgWhite)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Hardware & Voice Listening Status Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = if (bleState.isConnected) SurfaceSoftBlue else SurfaceGrey,
                modifier = Modifier.clickable { onOpenHardware() }
            ) {
                Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.BluetoothConnected, contentDescription = null, tint = CobaltPrimary, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        tr(if (bleState.isConnected) "Pendant Audio Live" else "Phone Mic Mode"),
                        color = InkBlack,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
            }
            if (state.backgroundVoiceListening) {
                Surface(shape = RoundedCornerShape(999.dp), color = GreenSafe.copy(alpha = 0.16f)) {
                    Text(tr("BG AI ON"), color = GreenSafe, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp))
                }
            }
        }

        // Active Safe Return Co-Pilot Overlay Card (ONLY appears when activated by SOP-03 / SOP-04 alert!)
        if (state.safeReturnCoPilotActive) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = PeachAlert)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            tr(if (!state.safeReturnStabilized) "SOP-03: STEP 1 — CALM & STEP OFF ROAD" else "SOP-03: SAFE RETURN GUIDANCE ACTIVE"),
                            color = SosRed,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        TextButton(onClick = { vm.stopSafeReturnCoPilot() }) { Text(tr("Arrived Home"), fontSize = 12.sp) }
                    }
                    if (!state.safeReturnStabilized) {
                        Text(tr("Stop gently, Dadaji. Breathe calmly and move onto the footpath away from vehicles first."), color = InkBlack, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Button(
                            onClick = { vm.confirmSafeOffRoadAndGuideHome(onSpeak) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = CobaltPrimary)
                        ) { Text(tr("I Am Safe on Footpath — Start Directions Home"), color = Color.White, fontWeight = FontWeight.Bold) }
                    } else {
                        val nextDir = state.safeReturnState?.steps?.firstOrNull()?.spokenDirection
                            ?: "Walk straight 40m toward Yellow Grocery Shop -> Turn right at Big Banyan Tree"
                        Surface(shape = RoundedCornerShape(16.dp), color = BgWhite, modifier = Modifier.fillMaxWidth()) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.TurnRight, contentDescription = null, tint = CobaltPrimary)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("${tr("Next Direction")}: ${tr(nextDir)}", color = InkBlack, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                        }
                        MitraGoogleMapCard(
                            patientLat = 26.854000,
                            patientLng = 80.953000,
                            homeLat = state.patient.lastLatitude,
                            homeLng = state.patient.lastLongitude,
                            radiusMeters = state.config.wanderingRadiusMeters,
                            showRouteHome = true,
                            heightDp = 170
                        )
                        Button(
                            onClick = onCallPriya,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = CobaltPrimary)
                        ) { Text("${tr("Call")} ${state.patient.caregiverName.substringBefore(" ")}", color = Color.White, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }

        // Greeting + Active Schedule Reminder Banner
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = SurfaceGrey)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(dateHeader, color = InkMuted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text("${tr("Good Day")}, ${state.patient.preferredName}", color = InkBlack, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (state.activeReminderTask != null) PeachAlert else AzureSecondary
                ) {
                    Row(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.NotificationsActive,
                            contentDescription = null,
                            tint = if (state.activeReminderTask != null) PeachText else Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = state.activeReminderTask?.let { "${tr("Reminder")}: ${tr(it.title)} — ${tr("say 'Hogaya' to stop")}" }
                                ?: nextTask?.let { "${tr("Schedule")}: ${tr(it.title)} • ${it.scheduledTime}" }
                                ?: tr("All schedule tasks complete today"),
                            color = if (state.activeReminderTask != null) InkBlack else Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }

        // Voice Controls: (1) Tap to Speak Orb + (2) Always-On Background AI Service Toggle
        Box(
            modifier = Modifier
                .size(168.dp)
                .clip(CircleShape)
                .background(CobaltPrimary.copy(alpha = 0.09f))
                .padding(14.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .background(if (state.isProcessingAi) AzureSecondary else CobaltPrimary)
                    .clickable {
                        onRequestPermissions()
                        onListenVoice()
                    },
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.Mic, contentDescription = "Speak", tint = Color.White, modifier = Modifier.size(42.dp))
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        tr(if (state.isProcessingAi) "Thinking..." else "Tap to Speak"),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }
            }
        }

        // Second Function: Always-On Background Voice Listener (Stays active when app/phone locked)
        Button(
            onClick = {
                onRequestPermissions()
                vm.toggleBackgroundVoiceService(context, !state.backgroundVoiceListening)
            },
            modifier = Modifier.fillMaxWidth().height(54.dp),
            shape = RoundedCornerShape(999.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (state.backgroundVoiceListening) GreenSafe else SurfaceSoftBlue
            )
        ) {
            Icon(
                if (state.backgroundVoiceListening) Icons.Default.Hearing else Icons.Default.MicExternalOn,
                contentDescription = null,
                tint = if (state.backgroundVoiceListening) Color.White else CobaltPrimary
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                tr(if (state.backgroundVoiceListening) "Background AI Listening Active (Even Screen Off)" else "Start Always-On Background Listening"),
                color = if (state.backgroundVoiceListening) Color.White else CobaltPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            )
        }

        // Hardware Pendant Bi-Directional Mic <-> Speaker Stream
        if (bleState.isConnected) {
            Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = SurfaceSoftBlue), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("HARDWARE BI-DIRECTIONAL AUDIO STREAM", color = CobaltPrimary, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                    Text(
                        "Hardware RX Packets: ${bleState.packetsReceived} • AI Speaker TX Packets: ${bleState.packetsSent}",
                        color = InkBlack,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (bleState.lastHardwareMicTranscript.isNotBlank()) {
                        Text("Last Hardware Mic: “${bleState.lastHardwareMicTranscript}”", color = InkMuted, fontSize = 12.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = hwMicInput,
                            onValueChange = { hwMicInput = it },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            placeholder = { Text("Simulate hardware pendant mic...") }
                        )
                        Button(onClick = {
                            if (hwMicInput.isNotBlank()) {
                                val txt = hwMicInput
                                hwMicInput = ""
                                vm.simulateHardwareMicSpeech(txt)
                            }
                        }) { Text("Send") }
                    }
                }
            }
        }

        // Conversation Bubbles & Voice-Operated Action Badge
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(
                modifier = Modifier.fillMaxWidth().clickable { showTypeModal = !showTypeModal },
                shape = RoundedCornerShape(20.dp),
                color = SurfaceGrey
            ) {
                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Person, contentDescription = null, tint = AzureSecondary)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("${tr("Dadaji")}: “${tr(state.lastUserQuery)}”", color = InkBlack, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Icon(Icons.Default.Keyboard, contentDescription = "Type prompt", tint = InkMuted, modifier = Modifier.size(18.dp))
                }
            }
            Surface(
                modifier = Modifier.fillMaxWidth().clickable { onSpeak(state.lastSpokenReply) },
                shape = RoundedCornerShape(20.dp),
                color = SurfaceSoftBlue
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("${tr("Mitra")}: “${tr(state.lastSpokenReply)}”", color = InkBlack, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("${state.lastAiEngine} • ${tr(state.lastVocalEmotion.label)}", color = CobaltPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    state.lastExecutedVoiceAction?.let { badge ->
                        Surface(shape = RoundedCornerShape(999.dp), color = BgWhite) {
                            Text("${tr("Voice Action")}: ${tr(badge)}", color = GreenSafe, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                        }
                    }
                    state.lastVerificationStatus?.let { ver ->
                        Text(tr(ver), color = if (ver.startsWith("⚠")) SosRed else CobaltPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        if (showTypeModal) {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AssistChip(onClick = { vm.askVoiceAssistant("open the medicine section", onSpeak) }, label = { Text(tr("Open Medicine")) })
                    AssistChip(onClick = { vm.askVoiceAssistant("open who's this camera", onSpeak) }, label = { Text(tr("Who's This")) })
                    AssistChip(onClick = { vm.askVoiceAssistant("call Priya", onSpeak) }, label = { Text(tr("Call Priya")) })
                    AssistChip(onClick = { vm.askVoiceAssistant("what is on my screen", onSpeak) }, label = { Text(tr("Read Screen")) })
                    AssistChip(onClick = { vm.askVoiceAssistant("open WhatsApp", onSpeak) }, label = { Text(tr("Open WhatsApp")) })
                    AssistChip(onClick = { vm.askVoiceAssistant("open profile", onSpeak) }, label = { Text(tr("Profile")) })
                    AssistChip(onClick = { vm.askVoiceAssistant("हो गया", onSpeak) }, label = { Text(tr("हो गया (Done)")) })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = typedQuery,
                        onValueChange = { typedQuery = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = BgWhite,
                            unfocusedContainerColor = BgWhite,
                            focusedBorderColor = CobaltPrimary,
                            unfocusedBorderColor = InkMuted,
                            focusedTextColor = InkBlack,
                            unfocusedTextColor = InkBlack
                        ),
                        placeholder = { Text(tr("Type command or question (Hindi / English)...")) }
                    )
                    Button(
                        onClick = {
                            if (typedQuery.isNotBlank()) {
                                val q = typedQuery
                                typedQuery = ""
                                vm.askVoiceAssistant(q, onSpeak)
                            }
                        },
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = CobaltPrimary)
                    ) { Text(tr("Send")) }
                }
            }
        }
    }
}

// ============================================================================
// PAGE 2 (WHO'S THIS): LIVE REAL-TIME CAMERA + HARDWARE FEED + FACE/HAZARD BOXES
// ============================================================================
@Composable
fun FaceVisitorScreen(
    state: MitraUiState,
    vm: MitraViewModel,
    onRequestPermissions: () -> Unit,
    onSpeak: (String) -> Unit
) {
    val context = LocalContext.current
    val hasCamPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    val savedWithPhotos = state.familyMembers.filter { !it.photoBase64.isNullOrBlank() }
    val hasSavedPhotos = savedWithPhotos.isNotEmpty()
    val matchedMember = state.liveVisionSummary.matchedMember
    val personVisibleInCamera = state.liveVisionSummary.boxes.any { it.category == "PERSON" }
    val match = state.lastFaceMatch

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgWhite)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Safe Return Camera-First Verification Overlay (when panic/road/lost triggered!)
        if (state.safeReturnCoPilotActive) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = PeachAlert)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (state.safeReturnCameraChecking) "SAFETY SCAN: CHECKING SURROUNDINGS" else "SAFE PATHWAY HOME ACTIVE",
                            color = PeachText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        TextButton(onClick = { vm.stopSafeReturnCoPilot() }) { Text("Arrived", fontSize = 12.sp) }
                    }
                    if (!state.safeReturnStabilized) {
                        Text(
                            "Stay calm, Dadaji. Camera is checking if you are near traffic or any height danger first.",
                            color = InkBlack,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Button(
                            onClick = { vm.confirmSafeOffRoadAndGuideHome(onSpeak) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = CobaltPrimary)
                        ) { Text("Area Looks Safe — Start Directions Home", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp) }
                    } else {
                        val stepsList = state.safeReturnState?.steps.orEmpty()
                        val stepIdx = state.currentNavStepIndex.coerceIn(0, (stepsList.size - 1).coerceAtLeast(0))
                        val currentStep = stepsList.getOrNull(stepIdx)
                        val nextDir = currentStep?.spokenDirection
                            ?: "Walk straight 40m toward Yellow Grocery Shop."
                        Text(
                            "Checkpoint ${stepIdx + 1}/${stepsList.size.coerceAtLeast(1)} • Next: $nextDir",
                            color = InkBlack,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                        Button(
                            onClick = { vm.advanceNavigationStep(onSpeak) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = GreenSafe)
                        ) {
                            Text("Reached Checkpoint → Next Step", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                        MitraGoogleMapCard(
                            patientLat = state.patient.lastLatitude,
                            patientLng = state.patient.lastLongitude,
                            homeLat = state.homeLatitude,
                            homeLng = state.homeLongitude,
                            radiusMeters = state.config.wanderingRadiusMeters,
                            showRouteHome = true,
                            heightDp = 175
                        )
                    }
                }
            }
        }

        // Source Toggle: Phone Live Camera vs Front/Back Flip vs Elder Hardware Camera Feed
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            FilterChip(
                selected = !state.useHardwareCameraFeed,
                onClick = { vm.setUseHardwareCameraFeed(false) },
                label = { Text(tr("Phone Cam")) },
                leadingIcon = { Icon(Icons.Default.PhoneAndroid, contentDescription = null, modifier = Modifier.size(16.dp)) }
            )
            if (!state.useHardwareCameraFeed) {
                FilterChip(
                    selected = state.isFrontCamera,
                    onClick = { vm.toggleFrontBackCamera() },
                    label = { Text(tr(if (state.isFrontCamera) "Front" else "Back")) },
                    leadingIcon = { Icon(Icons.Default.Cameraswitch, contentDescription = null, modifier = Modifier.size(16.dp)) }
                )
            }
            FilterChip(
                selected = state.useHardwareCameraFeed,
                onClick = { vm.setUseHardwareCameraFeed(true) },
                label = { Text(tr("Hardware Cam")) },
                leadingIcon = { Icon(Icons.Default.Videocam, contentDescription = null, modifier = Modifier.size(16.dp)) }
            )
        }

        // On-Demand Safe Place / Dangerous Area / Sharp Object Scan Toggle (only active when turned ON or during lost/scared Safe Return!)
        val safetyScanActive = state.safePlaceDetectionActive || state.safeReturnCoPilotActive
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = if (safetyScanActive) PeachAlert else SurfaceSoftBlue,
            modifier = Modifier
                .fillMaxWidth()
                .clickable { vm.toggleSafePlaceDetection(!state.safePlaceDetectionActive) }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        tr(if (safetyScanActive) "Safe Place & Hazard Scan ON" else "Face Recognition Mode Active"),
                        color = if (safetyScanActive) PeachText else CobaltPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        tr(if (safetyScanActive) {
                            "Checking: Safe Place • Road / Height Danger • Sharp Objects"
                        } else {
                            "Tap here to also activate Safe Place & Sharp Object detection"
                        }),
                        color = InkBlack,
                        fontSize = 11.sp
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (safetyScanActive) SosRed else CobaltPrimary
                ) {
                    Text(
                        tr(if (safetyScanActive) "Stop Scan" else "Check Safe Area"),
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }

        // Real CameraX Viewfinder + Bounding Box Overlay (Faces + Sharp Objects / Road & Height Hazards)
        LiveCameraWithBoxes(
            useHardwareStream = state.useHardwareCameraFeed,
            useFrontCamera = state.isFrontCamera,
            hardwareStreamUrl = state.hardwareCameraUrl,
            boundingBoxes = state.liveVisionSummary.boxes,
            hasCameraPermission = hasCamPermission,
            onFrameAnalyzed = { bmp -> vm.processLiveCameraFrame(bmp) },
            onRequestPermission = onRequestPermissions,
            modifier = Modifier.height(275.dp)
        )

        // Detected Hazard Alert Pill (if Sharp Object or Dangerous Road detected in frame)
        state.liveVisionSummary.hazardLabel?.let { haz ->
            Surface(shape = RoundedCornerShape(18.dp), color = SosRed, modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = Color.White)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("VISION HAZARD DETECTED: $haz — Step back safely!", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
        }

        // Saved People Quick Selector (only for profiles with real uploaded photos)
        if (savedWithPhotos.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                savedWithPhotos.take(5).forEach { fm ->
                    FilterChip(
                        selected = matchedMember?.id == fm.id,
                        onClick = { vm.runDiscreetFaceWhisper(fm, 0.96, null, onSpeak) },
                        label = { Text(fm.name.substringBefore(" "), fontSize = 12.sp) }
                    )
                }
            }
        }

        // Strict Identity Status Card (Empty Folder vs Matched Known Person vs Unknown Stranger)
        val statusTitle = when {
            !hasSavedPhotos -> tr("Saved People Folder Is Empty")
            match != null -> match.memberName
            matchedMember != null -> matchedMember.name
            personVisibleInCamera -> tr("Unknown Person")
            else -> tr("Point Camera at Person")
        }
        val statusSubtitle = when {
            !hasSavedPhotos -> tr("Add a person with a face photo in Saved People to recognize them.")
            match != null -> "${tr(match.relationship)} • ${tr(match.whisperText)}"
            matchedMember != null -> "${tr(matchedMember.relationship)} • ${tr(matchedMember.whisperSummary ?: "")}"
            personVisibleInCamera -> tr("I don't know this person — does not match any saved photo.")
            else -> tr("Mitra will announce the person's name and relation aloud once spotted.")
        }

        Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = SurfaceGrey), modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(48.dp).clip(CircleShape).background(SurfaceSoftBlue), contentAlignment = Alignment.Center) {
                    Icon(
                        if (!hasSavedPhotos) Icons.Default.FolderOff else if (match != null || matchedMember != null) Icons.Default.VerifiedUser else Icons.Default.PersonSearch,
                        contentDescription = null,
                        tint = if (personVisibleInCamera && match == null && matchedMember == null) PeachText else CobaltPrimary
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        tr(if (match != null || matchedMember != null) "RECOGNIZED PERSON" else "LIVE IDENTITY CHECK"),
                        color = CobaltPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(statusTitle, color = InkBlack, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                    Text(statusSubtitle, color = InkMuted, fontSize = 12.sp)
                }
                IconButton(
                    onClick = {
                        val txt = when {
                            !hasSavedPhotos -> "The Saved People folder is empty. Please add a person's photo first."
                            match != null -> "This is ${match.memberName}, your ${match.relationship}. ${match.whisperText}"
                            matchedMember != null -> "This is ${matchedMember.name}, your ${matchedMember.relationship}. ${matchedMember.whisperSummary ?: ""}"
                            personVisibleInCamera -> "I don't know this person. They do not match anyone in your Saved People photos."
                            else -> "I don't see anyone directly in front of the camera right now."
                        }
                        onSpeak(txt)
                    },
                    modifier = Modifier.size(42.dp).clip(CircleShape).background(SurfaceSoftBlue)
                ) {
                    Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = "Speak", tint = CobaltPrimary)
                }
            }
        }

        Button(
            onClick = {
                when {
                    !hasSavedPhotos -> onSpeak("The Saved People folder is empty. Please add a person's photo in Saved People first.")
                    matchedMember != null -> vm.runDiscreetFaceWhisper(matchedMember, 0.96, null, onSpeak)
                    match != null -> onSpeak("This is ${match.memberName}, your ${match.relationship}. ${match.whisperText}")
                    personVisibleInCamera -> onSpeak("I don't know this person. They are not in your Saved People folder.")
                    else -> onSpeak("Point the camera toward the person in front of you so I can identify them.")
                }
            },
            modifier = Modifier.fillMaxWidth().height(56.dp),
            shape = RoundedCornerShape(999.dp),
            colors = ButtonDefaults.buttonColors(containerColor = CobaltPrimary)
        ) {
            Icon(Icons.Default.RecordVoiceOver, contentDescription = null, tint = Color.White)
            Spacer(modifier = Modifier.width(8.dp))
            Text(tr("Who is this? — Speak Answer Aloud"), color = Color.White, fontWeight = FontWeight.Bold)
        }
    }
}

// ============================================================================
// PAGE 3 (MEDICINE): ONLY 2 THINGS -> (1) CAMERA CAPTURE + (2) AI SAFETY SUMMARY
// ============================================================================
@Composable
fun MedicineScannerScreen(
    state: MitraUiState,
    vm: MitraViewModel,
    onSpeak: (String) -> Unit
) {
    var capturedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var currentSlot by remember { mutableStateOf("MORNING") }
    var fallbackOcr by remember { mutableStateOf("TELMISARTAN 40MG TELMA") }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
        capturedBitmap = bmp
        vm.scanMedicineFromCamera(bmp, fallbackOcr, currentSlot, onSpeak)
    }

    val verifyRes = state.lastMedVerify

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgWhite)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // 1. CAMERA TO CLICK PICTURE OF MEDICINE
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(250.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(ViewfinderDark)
                .clickable { cameraLauncher.launch(null) },
            contentAlignment = Alignment.Center
        ) {
            capturedBitmap?.let { bmp ->
                Image(bitmap = bmp.asImageBitmap(), contentDescription = "Medicine strip", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(modifier = Modifier.size(64.dp).clip(CircleShape).background(CobaltPrimary), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.PhotoCamera, contentDescription = "Capture", tint = Color.White, modifier = Modifier.size(30.dp))
                }
                Spacer(modifier = Modifier.height(10.dp))
                Surface(shape = RoundedCornerShape(999.dp), color = Color.Black.copy(alpha = 0.55f)) {
                    Text(
                        tr(if (state.isProcessingAi) "AI Checking Medicine & Safety..." else "Tap to Click Picture of Medicine"),
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }
        }

        // 2. BOTTOM AI VERIFICATION, SAFE AMOUNT & CLINICAL SAFETY SUMMARY
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = SurfaceGrey)
        ) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("AI MEDICINE & SAFETY CHECK"), color = CobaltPrimary, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (verifyRes?.status == "WRONG_SLOT" || verifyRes?.status == "UNRECOGNIZED") SosSoftPink else SurfaceSoftBlue
                    ) {
                        Text(
                            tr(verifyRes?.status ?: "READY TO SCAN"),
                            color = if (verifyRes?.status == "WRONG_SLOT" || verifyRes?.status == "UNRECOGNIZED") SosRed else CobaltPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                Text(
                    "${verifyRes?.matchedMedicine ?: tr("Tap Camera")} ${verifyRes?.matchedDosage ?: ""}".trim(),
                    color = InkBlack,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.ExtraBold
                )

                Surface(shape = RoundedCornerShape(16.dp), color = BgWhite, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val inSched = verifyRes?.inSchedule ?: (verifyRes?.status == "VERIFIED_CORRECT")
                        if (verifyRes != null) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (inSched) GreenSafe.copy(alpha = 0.16f) else PeachAlert
                            ) {
                                Text(
                                    tr(if (inSched) "Belongs in Your Medicine Schedule ✓" else "NOT in Your Medicine Schedule ⚠"),
                                    color = if (inSched) GreenSafe else PeachText,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                        Text("${tr("Safe Amount to Take")}: ${tr(verifyRes?.safeAmount ?: "1 tablet after breakfast")}", color = CobaltPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        if (!verifyRes?.generalUses.isNullOrBlank()) {
                            Text("${tr("Generally Used For")}: ${tr(verifyRes!!.generalUses!!)}", color = InkBlack, fontSize = 13.sp, lineHeight = 18.sp)
                        }
                        if (!verifyRes?.whenToTake.isNullOrBlank()) {
                            Text("${tr("When to Take")}: ${tr(verifyRes!!.whenToTake!!)}", color = InkBlack, fontSize = 13.sp, lineHeight = 18.sp)
                        }
                        Text(
                            tr(verifyRes?.spokenGuidance ?: "Click a medicine strip or say 'Scan medicine'. Mitra checks your schedule & online clinical safety knowledge before reading results aloud."),
                            color = InkBlack,
                            fontSize = 14.sp,
                            lineHeight = 20.sp
                        )
                        if (!verifyRes?.safetyKnowledgeNote.isNullOrBlank()) {
                            HorizontalDivider(color = SurfaceGrey)
                            Text(tr(verifyRes!!.safetyKnowledgeNote!!), color = InkMuted, fontSize = 12.sp, lineHeight = 18.sp)
                        }
                    }
                }

                Button(
                    onClick = { vm.scanMedicineFromCamera(capturedBitmap, fallbackOcr, currentSlot, onSpeak) },
                    modifier = Modifier.fillMaxWidth().height(54.dp),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CobaltPrimary)
                ) {
                    Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, tint = Color.White)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(tr("Verify & Read Result Aloud"), color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

// ============================================================================
// PAGE 4 (ELDER PROFILE): GENERAL INFO + HARDWARE + SOS + SWITCH TO CAREGIVER
// ============================================================================
@Composable
fun ElderProfileScreen(
    state: MitraUiState,
    bleState: BleConnectionState,
    vm: MitraViewModel,
    onOpenHardware: () -> Unit,
    onOpenSosScreen: () -> Unit,
    onOpenSubPage: (String) -> Unit,
    onSwitchAccount: () -> Unit
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgWhite)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // General Elder Card
        Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = SurfaceGrey), modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(62.dp).clip(CircleShape).background(CobaltPrimary), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Elderly, contentDescription = null, tint = Color.White, modifier = Modifier.size(34.dp))
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(state.patient.fullName, color = InkBlack, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Preferred: ${state.patient.preferredName} • Language: ${state.selectedLanguage}", color = InkMuted, fontSize = 13.sp)
                    Text("Primary Caregiver: ${state.patient.caregiverName} (${state.patient.emergencyPhone})", color = CobaltPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Hardware Connection Shortcut
        Button(
            onClick = onOpenHardware,
            modifier = Modifier.fillMaxWidth().height(58.dp),
            shape = RoundedCornerShape(20.dp),
            colors = ButtonDefaults.buttonColors(containerColor = CobaltPrimary)
        ) {
            Icon(Icons.Default.Bluetooth, contentDescription = null, tint = Color.White)
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                if (bleState.isConnected) "${tr("Connect / Manage Pendant Hardware")} (${bleState.connectedDeviceName ?: state.patient.pendantUdid})" else tr("Connect / Manage Pendant Hardware"),
                color = Color.White,
                fontWeight = FontWeight.Bold
            )
        }

        // SOS Alert Screen Button (Opens screen WITHOUT firing SOS directly)
        Button(
            onClick = onOpenSosScreen,
            modifier = Modifier.fillMaxWidth().height(58.dp),
            shape = RoundedCornerShape(20.dp),
            colors = ButtonDefaults.buttonColors(containerColor = SosSoftPink)
        ) {
            Icon(Icons.Default.Emergency, contentDescription = null, tint = SosRed)
            Spacer(modifier = Modifier.width(10.dp))
            Text(tr("Open SOS Alert Screen"), color = SosRed, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }

        // Background Listening & Language Quick Settings
        Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = SurfaceGrey), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AppLanguageSelectorButton(
                    selectedCode = state.appUiLanguageCode,
                    effectiveLanguage = vm.effectiveUiLanguage(state),
                    onSelectLanguage = { vm.setAppUiLanguage(it) }
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(tr("Always-On Background Voice"), color = InkBlack, fontWeight = FontWeight.Bold)
                        Text(tr("Zero-Focus AudioRecord + AEC (never pauses music/media)"), color = InkMuted, fontSize = 12.sp)
                    }
                    Switch(checked = state.backgroundVoiceListening, onCheckedChange = { vm.toggleBackgroundVoiceService(context, it) })
                }
                if (state.backgroundVoiceListening) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = CobaltPrimary.copy(alpha = 0.12f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = state.voicePipelineStatus,
                                color = CobaltPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            state.lastWakeWordSpotted?.let { tag ->
                                Text(
                                    text = "${tr("Last Wake Word Spotted")}: @$tag",
                                    color = InkMuted,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(tr("Wake-Word Gate (Sherpa KWS)"), color = InkBlack, fontWeight = FontWeight.Bold)
                        Text(tr("On-device 'Hey Mitra', 'Namaste', 'Bachao' • lowest battery"), color = InkMuted, fontSize = 12.sp)
                    }
                    Switch(checked = state.wakeWordGateEnabled, onCheckedChange = { vm.setWakeWordGateEnabled(context, it) })
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(tr("Gemini Live Audio Streaming"), color = InkBlack, fontWeight = FontWeight.Bold)
                        Text(tr("BidiGenerateContent WebSocket + native barge-in"), color = InkMuted, fontSize = 12.sp)
                    }
                    Switch(checked = state.geminiLiveStreamingEnabled, onCheckedChange = { vm.setGeminiLiveStreamingEnabled(context, it) })
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(tr("Offline On-Device Privacy Mode"), color = InkBlack, fontWeight = FontWeight.Bold)
                        Text(tr("Force Gemini Nano 4 local inference only"), color = InkMuted, fontSize = 12.sp)
                    }
                    Switch(checked = state.offlineBunkerMode, onCheckedChange = { vm.toggleOfflineBunkerMode(it) })
                }
                Text(tr("Voice & AI Language"), color = InkBlack, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Hindi + English (Auto)", "हिन्दी (hi-IN)", "English (en-IN)").forEach { lang ->
                        FilterChip(
                            selected = state.selectedLanguage == lang,
                            onClick = { vm.setLanguage(lang) },
                            label = { Text(lang.substringBefore(" "), fontSize = 11.sp) }
                        )
                    }
                }
            }
        }

        // Cross-App Gemini Nano Phone Assistant (Android Accessibility Bridge — Zero PC/ADB)
        val screenBridgeConnected by MitraScreenBridge.serviceConnected.collectAsState()
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = if (screenBridgeConnected) GreenSafe.copy(alpha = 0.14f) else SurfaceSoftBlue),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Whole-Phone AI Screen Helper"), color = InkBlack, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                    Surface(shape = RoundedCornerShape(999.dp), color = if (screenBridgeConnected) GreenSafe else CobaltPrimary) {
                        Text(
                            tr(if (screenBridgeConnected) "Active ✓" else "Tap to Enable"),
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
                Text(
                    tr("Native Android Accessibility bridge (powered by Gemini Nano + Cloud). Lets Mitra read any app screen aloud, open WhatsApp/Clock/Dialer, and tap buttons by voice — no PC or ADB needed."),
                    color = InkMuted,
                    fontSize = 12.sp
                )
                Button(
                    onClick = { MitraScreenBridge.openAccessibilitySettings(context) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = if (screenBridgeConnected) InkBlack else CobaltPrimary)
                ) {
                    Icon(Icons.Default.AccessibilityNew, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        tr(if (screenBridgeConnected) "Manage Accessibility Helper Settings" else "Enable Cross-App Voice Screen Helper"),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
            }
        }

        // Caregiver & Health Management Sub-Pages inside Elder Profile
        Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = SurfaceGrey), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr("Caregiver & Health Tools"), color = InkBlack, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                Text(tr("Access all monitoring, map, family face & schedule pages from your profile"), color = InkMuted, fontSize = 12.sp)

                val subPages = listOf(
                    Triple("caregiver_dashboard", "Master Dashboard", Icons.Default.Dashboard),
                    Triple("caregiver_sos_alert", "Caretaker SOS Alert View", Icons.Default.NotificationsActive),
                    Triple("caregiver_ai_chat", "Caretaker <-> AI Agent Chat", Icons.Default.Forum),
                    Triple("caregiver_geofence", "Geofence & Live Maps", Icons.Default.Map),
                    Triple("caregiver_faces", "Saved People & Faces", Icons.Default.Face),
                    Triple("caregiver_meds", "Medicine Schedule & Tracker", Icons.Default.Medication),
                    Triple("caregiver_daily_schedule", "Daily Schedule", Icons.Default.EventNote),
                    Triple("caregiver_daily_summary", "Daily Emotional Summary", Icons.Default.Analytics)
                )
                subPages.forEach { (route, label, icon) ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = BgWhite,
                        modifier = Modifier.fillMaxWidth().clickable { onOpenSubPage(route) }
                    ) {
                        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(icon, contentDescription = null, tint = CobaltPrimary, modifier = Modifier.size(20.dp))
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(tr(label), color = InkBlack, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            }
                            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = InkMuted)
                        }
                    }
                }
            }
        }

        OutlinedButton(
            onClick = onSwitchAccount,
            modifier = Modifier.fillMaxWidth().height(54.dp),
            shape = RoundedCornerShape(999.dp)
        ) {
            Icon(Icons.Default.SwitchAccount, contentDescription = null, tint = InkBlack)
            Spacer(modifier = Modifier.width(8.dp))
            Text(tr("Switch Profile (Elder / Caretaker / Doctor)"), color = InkBlack, fontWeight = FontWeight.Bold)
        }
    }
}

// ============================================================================
// DEDICATED SOS ALERT SCREEN (MANUAL OPEN NEVER AUTO-ACTIVATES; ACTIVE = ONLY 1 STOP BUTTON)
// ============================================================================
@Composable
fun SosAlertScreen(
    state: MitraUiState,
    vm: MitraViewModel,
    onStartSiren: () -> Unit,
    onStopSiren: () -> Unit,
    onSpeak: (String) -> Unit,
    onListenVoice: () -> Unit = {}
) {
    val context = LocalContext.current
    var countdown by remember(state.sosCheckInActive) { mutableIntStateOf(15) }

    LaunchedEffect(Unit) {
        vm.startDefaultSosListening(context)
    }

    LaunchedEffect(state.sosActive) {
        if (state.sosActive) onStartSiren() else onStopSiren()
    }

    LaunchedEffect(state.sosCheckInActive, countdown) {
        if (state.sosCheckInActive && !state.sosActive) {
            if (countdown > 0) {
                delay(1000)
                countdown--
            } else {
                vm.triggerSosEmergency(state.activeSosSopCode ?: "SOP_01_FALL_IMPACT", 4.2, onSpeak)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgWhite)
            .padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // Default Live Mic Active Pill on SOS Screen (lets elder say "Help / मदद" or "I am OK / ठीक हूँ" immediately)
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = if (state.backgroundVoiceListening) GreenSafe.copy(alpha = 0.16f) else SurfaceSoftBlue,
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    vm.startDefaultSosListening(context)
                    onListenVoice()
                }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    Icons.Default.Mic,
                    contentDescription = "SOS Mic Active",
                    tint = if (state.backgroundVoiceListening) GreenSafe else CobaltPrimary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    if (state.backgroundVoiceListening) {
                        "Mic ON — Say \"I am OK / ठीक हूँ\" or \"Help / मदद\""
                    } else {
                        "Tap to Speak — Say \"I am OK\" or \"Help\""
                    },
                    color = if (state.backgroundVoiceListening) GreenSafe else CobaltPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center
                )
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        when {
            // STATE 1: SOS IS ACTIVE -> ALERT NOTIFICATION SENT SUMMARY + ONLY A SINGLE BUTTON TO STOP IT
            state.sosActive -> {
                Surface(shape = CircleShape, color = SosRed, modifier = Modifier.size(104.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Campaign, contentDescription = null, tint = Color.White, modifier = Modifier.size(48.dp))
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                Text(tr("SOS EMERGENCY ACTIVE"), color = SosRed, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                Spacer(modifier = Modifier.height(12.dp))
                state.dispatchedSosSummary?.let { summary ->
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = SosSoftPink),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("${tr("HIGH-PRIORITY ALERT SENT")} • ${summary.timestamp}", color = SosRed, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                            Text("${tr("Alert Type")}: ${tr(summary.alertType)}", color = InkBlack, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text("${tr("Notified People")}: ${summary.recipientsText}", color = InkBlack, fontSize = 12.sp)
                            Text("${tr("Location")}: ${summary.locationText}", color = InkBlack, fontSize = 12.sp)
                            Text("${tr("Last Voice")}: \"${summary.lastMessage}\"", color = InkMuted, fontSize = 12.sp)
                        }
                    }
                } ?: Text(
                    tr(state.sosStatusMessage.ifBlank { "90 dB Siren & Caregiver Alert Broadcasted" }),
                    color = InkBlack,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(26.dp))
                Button(
                    onClick = {
                        onStopSiren()
                        vm.cancelSos()
                    },
                    modifier = Modifier.fillMaxWidth().height(68.dp),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CobaltPrimary)
                ) {
                    Icon(Icons.Default.StopCircle, contentDescription = null, tint = Color.White)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(tr("STOP SOS — I AM SAFE"), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                }
            }

            // STATE 2: FALL / VOICE DISTRESS WELLBEING CHECK-IN (15s BEFORE SOS FIRES)
            state.sosCheckInActive -> {
                Text(tr(state.activeSosSopCode ?: "SOP SAFETY CHECK-IN"), color = PeachText, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    tr("Have you fallen or need help, Dadaji?\nAre you okay?"),
                    color = InkBlack,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(20.dp))
                Box(modifier = Modifier.size(144.dp), contentAlignment = Alignment.Center) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawArc(color = SurfaceMuted, startAngle = 0f, sweepAngle = 360f, useCenter = false, style = Stroke(12.dp.toPx(), cap = StrokeCap.Round))
                        drawArc(color = SosRed, startAngle = -90f, sweepAngle = 360f * (countdown / 15f), useCenter = false, style = Stroke(12.dp.toPx(), cap = StrokeCap.Round))
                    }
                    Text("${countdown}s", color = InkBlack, fontSize = 32.sp, fontWeight = FontWeight.ExtraBold)
                }
                Spacer(modifier = Modifier.height(24.dp))
                Button(
                    onClick = { vm.cancelSos() },
                    modifier = Modifier.fillMaxWidth().height(64.dp),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CobaltPrimary)
                ) {
                    Text(tr("I AM OK — CANCEL"), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                }
            }

            // STATE 3: MANUAL OPEN -> DOES NOT ACTIVATE DIRECTLY; SINGLE ACTIVATION BUTTON
            else -> {
                Surface(shape = CircleShape, color = SosSoftPink, modifier = Modifier.size(110.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Emergency, contentDescription = null, tint = SosRed, modifier = Modifier.size(48.dp))
                    }
                }
                Spacer(modifier = Modifier.height(20.dp))
                Text(tr("Emergency SOS Ready"), color = InkBlack, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold)
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    tr("Press the button below only if you need urgent help. Falls and voice distress automatically ask if you are okay first."),
                    color = InkMuted,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(30.dp))
                Button(
                    onClick = { vm.triggerSosEmergency("MANUAL_SOS_BUTTON", 0.0, onSpeak) },
                    modifier = Modifier.fillMaxWidth().height(66.dp),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SosRed)
                ) {
                    Text(tr("ACTIVATE SOS ALARM"), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
        }
    }
}
