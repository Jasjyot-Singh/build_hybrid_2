package com.mitraai.patient.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mitraai.patient.ble.BleConnectionState
import com.mitraai.patient.data.model.FamilyMember
import com.mitraai.patient.data.model.Prescription
import com.mitraai.patient.data.model.RoutineTask
import com.mitraai.patient.ui.MitraUiState
import com.mitraai.patient.ui.MitraViewModel
import com.mitraai.patient.ui.components.MitraGoogleMapCard
import com.mitraai.patient.ui.theme.*
import com.patrykandpatrick.vico.compose.cartesian.CartesianChartHost
import com.patrykandpatrick.vico.compose.cartesian.axis.rememberBottom
import com.patrykandpatrick.vico.compose.cartesian.axis.rememberStart
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberColumnCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.rememberCartesianChart
import com.patrykandpatrick.vico.core.cartesian.axis.HorizontalAxis
import com.patrykandpatrick.vico.core.cartesian.axis.VerticalAxis
import com.patrykandpatrick.vico.core.cartesian.data.CartesianChartModelProducer
import com.patrykandpatrick.vico.core.cartesian.data.columnSeries
import com.patrykandpatrick.vico.core.cartesian.data.lineSeries
import kotlinx.coroutines.delay
import java.io.ByteArrayOutputStream

// ============================================================================
// CAREGIVER 1: MASTER DASHBOARD
// ============================================================================
@Composable
fun MasterDashboardScreen(
    state: MitraUiState,
    bleState: BleConnectionState,
    vm: MitraViewModel,
    onSpeak: (String) -> Unit,
    onNavigate: (String) -> Unit
) {
    val takenRx = state.prescriptions.count { it.takenToday }
    val totalRx = state.prescriptions.size.coerceAtLeast(1)
    val doneTasks = state.routineTasks.count { it.completedToday }
    val totalTasks = state.routineTasks.size

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgWhite)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (state.alertRequiresAcceptance || state.sosActive) {
            Card(
                modifier = Modifier.fillMaxWidth().clickable { onNavigate("caregiver_sos_alert") },
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = SosRed)
            ) {
                Row(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(tr("ACTIVE SOS ALERT — ACTION REQUIRED"), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                        Text(
                            tr(state.dispatchedSosSummary?.alertReason ?: "Elder triggered SOS emergency."),
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Surface(shape = RoundedCornerShape(999.dp), color = BgWhite) {
                        Text(tr("Open SOS"), color = SosRed, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                    }
                }
            }
        }

        // Active Caretaker & Patient Status Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = SurfaceGrey)
        ) {
            Row(modifier = Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(54.dp).clip(CircleShape).background(SurfaceSoftBlue), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Elderly, contentDescription = null, tint = CobaltPrimary, modifier = Modifier.size(28.dp))
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(state.patient.preferredName, color = InkBlack, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                        Surface(shape = RoundedCornerShape(999.dp), color = SurfaceSoftBlue) {
                            Text(
                                state.activeCaretaker?.fullName?.substringBefore(" ") ?: "Priya",
                                color = CobaltPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Text("At Home • ${state.currentRoom}", color = InkBlack, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text("Stability ${state.dailyDigest.overallStabilityScore}/10 • ${state.caretakers.size} Caretakers Connected", color = CobaltPrimary, fontSize = 12.sp)
                }
            }
        }

        // Live Drop-In & Sound Chime Action Tiles
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Card(
                modifier = Modifier.weight(1f).height(118.dp).clickable {
                    onSpeak("Caregiver drop-in: Namaste Papa, how are you feeling?")
                },
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = CobaltPrimary)
            ) {
                Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.SpaceBetween) {
                    Icon(Icons.Default.Mic, contentDescription = null, tint = Color.White)
                    Column {
                        Text(tr("Live Drop-In"), color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                        Text(tr("Two-way intercom"), color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
                    }
                }
            }
            Card(
                modifier = Modifier.weight(1f).height(118.dp).clickable {
                    vm.soundPendantChime(onSpeak)
                },
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = AzureSecondary)
            ) {
                Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.SpaceBetween) {
                    Icon(Icons.Default.NotificationsActive, contentDescription = null, tint = Color.White)
                    Column {
                        Text(tr("Sound Chime"), color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                        Text(tr("Locate pendant"), color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
                    }
                }
            }
        }

        // Today's Checklist
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = SurfaceGrey)) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr("Today's Checklist"), color = InkBlack, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                Surface(shape = RoundedCornerShape(16.dp), color = BgWhite, modifier = Modifier.fillMaxWidth().clickable { onNavigate("caregiver_meds") }) {
                    Row(modifier = Modifier.padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text(tr("Medication Schedule"), color = InkBlack, fontWeight = FontWeight.Bold)
                            Text("$takenRx/$totalRx ${tr("Taken Today")}", color = InkMuted, fontSize = 12.sp)
                        }
                        Icon(Icons.Default.Medication, contentDescription = null, tint = CobaltPrimary)
                    }
                }
                Surface(shape = RoundedCornerShape(16.dp), color = BgWhite, modifier = Modifier.fillMaxWidth().clickable { onNavigate("caregiver_daily_schedule") }) {
                    Row(modifier = Modifier.padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text(tr("Daily Schedule"), color = InkBlack, fontWeight = FontWeight.Bold)
                            Text("$doneTasks/$totalTasks ${tr("Completed Today")}", color = InkMuted, fontSize = 12.sp)
                        }
                        Icon(Icons.Default.EventNote, contentDescription = null, tint = CobaltPrimary)
                    }
                }
                Surface(shape = RoundedCornerShape(16.dp), color = BgWhite, modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text(tr("Hydration Logged"), color = InkBlack, fontWeight = FontWeight.Bold)
                            Text("${state.patient.hydrationGlassesToday}/${state.patient.hydrationTargetGlasses} ${tr("glasses")}", color = InkMuted, fontSize = 12.sp)
                        }
                        Button(onClick = { vm.logHydrationGlass() }, shape = RoundedCornerShape(999.dp)) {
                            Text(tr("+1 Glass"), fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // Mini Google Maps Live Preview
        Card(modifier = Modifier.fillMaxWidth().clickable { onNavigate("caregiver_geofence") }, shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = SurfaceGrey)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(tr(if (state.patient.wandering) "Outside Safe Zone" else "Inside Home Safe Zone"), color = InkBlack, fontWeight = FontWeight.Bold)
                    Text(tr("Open Map →"), color = CobaltPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
                MitraGoogleMapCard(
                    patientLat = state.patient.lastLatitude,
                    patientLng = state.patient.lastLongitude,
                    homeLat = state.homeLatitude,
                    homeLng = state.homeLongitude,
                    radiusMeters = state.config.wanderingRadiusMeters,
                    showRouteHome = state.safeReturnCoPilotActive || state.patient.wandering || state.alertRequiresAcceptance,
                    interactive = false,
                    heightDp = 160
                )
            }
        }
    }
}

// ============================================================================
// CAREGIVER 2: GOOGLE MAPS GEOFENCE MANAGER & DEFINED SOP REGISTRY
// ============================================================================
@Composable
fun GeofenceManagerScreen(
    state: MitraUiState,
    vm: MitraViewModel
) {
    var showAddZone by remember { mutableStateOf(false) }
    var newZoneName by remember { mutableStateOf("") }
    var editHomeLat by remember(state.homeLatitude) { mutableStateOf("%.6f".format(state.homeLatitude)) }
    var editHomeLng by remember(state.homeLongitude) { mutableStateOf("%.6f".format(state.homeLongitude)) }
    var sliderRadius by remember(state.config.wanderingRadiusMeters) {
        mutableFloatStateOf(state.config.wanderingRadiusMeters.toFloat().coerceIn(100f, 1000f))
    }

    val routeActive = state.safeReturnCoPilotActive || state.patient.wandering || state.alertRequiresAcceptance
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = BgWhite,
        unfocusedContainerColor = BgWhite,
        focusedBorderColor = CobaltPrimary,
        unfocusedBorderColor = InkMuted,
        focusedTextColor = InkBlack,
        unfocusedTextColor = InkBlack
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgWhite)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Geofence Live Status Pill
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = if (state.patient.wandering) SosSoftPink else GreenSafe.copy(alpha = 0.14f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    if (state.patient.wandering) {
                        "⚠ OUTSIDE SAFE ZONE (${state.safeReturnState?.distanceFromHomeMeters?.toInt() ?: 0}m from Home)"
                    } else {
                        "✓ Inside Home Safe Zone (${state.safeReturnState?.distanceFromHomeMeters?.toInt() ?: 0}m)"
                    },
                    color = if (state.patient.wandering) SosRed else GreenSafe,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 12.sp
                )
            }
        }

        MitraGoogleMapCard(
            patientLat = state.patient.lastLatitude,
            patientLng = state.patient.lastLongitude,
            homeLat = state.homeLatitude,
            homeLng = state.homeLongitude,
            radiusMeters = sliderRadius.toDouble(),
            showRouteHome = routeActive,
            heightDp = 250
        )

        // Editable Home Geofence Coordinates Card
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = SurfaceGrey)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr("Edit Home Geofence Location"), color = InkBlack, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = editHomeLat,
                        onValueChange = { editHomeLat = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        colors = fieldColors,
                        label = { Text(tr("Home Lat")) }
                    )
                    OutlinedTextField(
                        value = editHomeLng,
                        onValueChange = { editHomeLng = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        colors = fieldColors,
                        label = { Text(tr("Home Lng")) }
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            val lat = editHomeLat.toDoubleOrNull()
                            val lng = editHomeLng.toDoubleOrNull()
                            if (lat != null && lng != null) {
                                vm.updateHomeLocation(lat, lng)
                            }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = CobaltPrimary)
                    ) { Text(tr("Save Home"), fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                    OutlinedButton(
                        onClick = { vm.updateHomeLocation(state.patient.lastLatitude, state.patient.lastLongitude) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(999.dp)
                    ) { Text(tr("Use Live GPS"), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = CobaltPrimary) }
                }
                OutlinedButton(
                    onClick = { vm.updateLiveLocation(state.homeLatitude + 0.006, state.homeLongitude + 0.006) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(999.dp)
                ) { Text(tr("Test Geofence Breach Alert (Step Outside)"), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = SosRed) }
            }
        }

        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = SurfaceGrey)) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(tr("Safe Zone Perimeter"), color = InkBlack, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                    Text("${sliderRadius.toInt()}m", color = CobaltPrimary, fontWeight = FontWeight.Bold)
                }
                Slider(
                    value = sliderRadius,
                    onValueChange = { sliderRadius = it },
                    onValueChangeFinished = { vm.updateWanderingRadius(sliderRadius.toDouble()) },
                    valueRange = 100f..1000f
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.geofences.take(2).forEach { gz ->
                        Surface(shape = RoundedCornerShape(999.dp), color = CobaltPrimary) {
                            Text("${tr(gz.name.substringBefore(" "))} • ${gz.radiusMeters.toInt()}m", color = Color.White, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                        }
                    }
                    Surface(shape = RoundedCornerShape(999.dp), color = AzureSecondary, modifier = Modifier.clickable { showAddZone = !showAddZone }) {
                        Text(tr("+ Add Zone"), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                    }
                }
                if (showAddZone) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(value = newZoneName, onValueChange = { newZoneName = it }, modifier = Modifier.weight(1f), singleLine = true, label = { Text(tr("Zone Name")) })
                        Button(onClick = { vm.addGeofence(newZoneName, sliderRadius.toDouble()); newZoneName = ""; showAddZone = false }) { Text(tr("Save")) }
                    }
                }
            }
        }

        Surface(shape = RoundedCornerShape(20.dp), color = SurfaceGrey, modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(tr("TIER 1 ALERT (SOP-06)"), color = InkMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text(tr("In-home alert on BLE pendant-phone separation"), color = InkBlack, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                Switch(checked = state.tier1AlertEnabled, onCheckedChange = { vm.setTierAlerts(it, state.tier2AlertEnabled) })
            }
        }
        Surface(shape = RoundedCornerShape(20.dp), color = SurfaceGrey, modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(tr("TIER 2 ALERT (SOP-03 / SOP-04)"), color = PeachText, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text(tr("Remote caregiver alert + Background Safe Return Nav"), color = InkBlack, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                Switch(checked = state.tier2AlertEnabled, onCheckedChange = { vm.setTierAlerts(state.tier1AlertEnabled, it) })
            }
        }
    }
}

// ============================================================================
// CAREGIVER 3 (SIMPLIFIED FACES): SAVED PEOPLE CARDS + '+' BUTTON (PHOTO, INFO, OPTIONAL VOICE)
// ============================================================================
@Composable
fun FaceMemoryRegistryScreen(
    state: MitraUiState,
    vm: MitraViewModel,
    onSpeak: (String) -> Unit
) {
    var showPersonDialog by remember { mutableStateOf(false) }
    var editingMember by remember { mutableStateOf<FamilyMember?>(null) }
    var pName by remember { mutableStateOf("") }
    var pRel by remember { mutableStateOf("") }
    var pCity by remember { mutableStateOf("") }
    var pInfo by remember { mutableStateOf("") }
    var pVoiceOpt by remember { mutableStateOf("") }
    var capturedPhotoBmp by remember { mutableStateOf<Bitmap?>(null) }
    val context = LocalContext.current

    fun openAddPersonDialog() {
        editingMember = null
        pName = ""; pRel = ""; pCity = ""; pInfo = ""; pVoiceOpt = ""; capturedPhotoBmp = null
        showPersonDialog = true
    }

    fun openEditPersonDialog(fm: FamilyMember) {
        editingMember = fm
        pName = fm.name
        pRel = fm.relationship
        pCity = fm.city ?: ""
        pInfo = fm.whisperSummary ?: ""
        pVoiceOpt = fm.voiceSampleNote ?: ""
        capturedPhotoBmp = fm.photoBase64?.let { b64 ->
            runCatching {
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }.getOrNull()
        }
        showPersonDialog = true
    }

    val photoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
        if (bmp != null) {
            capturedPhotoBmp = Bitmap.createScaledBitmap(bmp, 320, 320, true)
        }
    }
    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val decoded = BitmapFactory.decodeStream(stream)
                    if (decoded != null) {
                        capturedPhotoBmp = Bitmap.createScaledBitmap(decoded, 320, 320, true)
                    }
                }
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(BgWhite)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("${tr("Saved People")} (${state.familyMembers.size})", color = InkBlack, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
            Text(tr("Real-time camera AI matches these saved photos & speaks their details aloud in Who's This."), color = InkMuted, fontSize = 12.sp)

            state.familyMembers.forEach { fm ->
                val bmp = remember(fm.photoBase64) {
                    fm.photoBase64?.let {
                        runCatching {
                            val bytes = Base64.decode(it, Base64.DEFAULT)
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        }.getOrNull()
                    }
                }
                Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = SurfaceGrey), modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(modifier = Modifier.size(62.dp).clip(CircleShape).background(SurfaceSoftBlue), contentAlignment = Alignment.Center) {
                            if (bmp != null) {
                                Image(bitmap = bmp.asImageBitmap(), contentDescription = fm.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            } else {
                                Icon(Icons.Default.Person, contentDescription = null, tint = CobaltPrimary, modifier = Modifier.size(28.dp))
                            }
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(fm.name, color = InkBlack, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                            Text("${fm.relationship} • ${fm.city ?: "Home"}", color = CobaltPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text(fm.whisperSummary ?: "", color = InkMuted, fontSize = 12.sp)
                            if (bmp == null) {
                                Text("No photo saved yet — tap Edit to add photo", color = PeachText, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }
                            if (!fm.voiceSampleNote.isNullOrBlank()) {
                                Text("Voice Sample: ${fm.voiceSampleNote}", color = GreenSafe, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            IconButton(onClick = { openEditPersonDialog(fm) }) {
                                Icon(Icons.Default.Edit, contentDescription = "Edit Person", tint = InkBlack)
                            }
                            IconButton(onClick = { onSpeak(fm.whisperSummary ?: "This is ${fm.name}.") }) {
                                Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = "Test Voice", tint = CobaltPrimary)
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(72.dp))
        }

        FloatingActionButton(
            onClick = { openAddPersonDialog() },
            containerColor = CobaltPrimary,
            contentColor = Color.White,
            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp)
        ) {
            Icon(Icons.Default.Add, contentDescription = "Add Person")
        }

        if (showPersonDialog) {
            val fieldColors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = BgWhite,
                unfocusedContainerColor = BgWhite,
                focusedBorderColor = CobaltPrimary,
                unfocusedBorderColor = InkMuted,
                focusedTextColor = InkBlack,
                unfocusedTextColor = InkBlack,
                focusedLabelColor = CobaltPrimary,
                unfocusedLabelColor = InkMuted
            )
            val isEditMode = editingMember != null
            AlertDialog(
                onDismissRequest = { showPersonDialog = false },
                containerColor = BgWhite,
                title = { Text(tr(if (isEditMode) "Edit Known Person" else "Add Known Person"), color = InkBlack, fontWeight = FontWeight.ExtraBold) },
                text = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Live Photo Preview Before Finalizing Profile
                        Box(
                            modifier = Modifier
                                .size(98.dp)
                                .clip(CircleShape)
                                .background(SurfaceSoftBlue),
                            contentAlignment = Alignment.Center
                        ) {
                            val bmp = capturedPhotoBmp
                            if (bmp != null) {
                                Image(bitmap = bmp.asImageBitmap(), contentDescription = "Selected Face Preview", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            } else {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(Icons.Default.AccountCircle, contentDescription = null, tint = CobaltPrimary, modifier = Modifier.size(44.dp))
                                    Text(tr("No Photo"), color = CobaltPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        if (capturedPhotoBmp != null) {
                            TextButton(onClick = { capturedPhotoBmp = null }) {
                                Text(tr("Remove Photo"), color = SosRed, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = { photoLauncher.launch(null) },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.outlinedButtonColors(containerColor = SurfaceSoftBlue)
                            ) {
                                Icon(Icons.Default.PhotoCamera, contentDescription = null, modifier = Modifier.size(16.dp), tint = CobaltPrimary)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(tr("Take Photo"), fontSize = 12.sp, color = CobaltPrimary, fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = { galleryLauncher.launch("image/*") },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.outlinedButtonColors(containerColor = SurfaceGrey)
                            ) {
                                Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp), tint = InkBlack)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(tr("Gallery"), fontSize = 12.sp, color = InkBlack, fontWeight = FontWeight.Bold)
                            }
                        }
                        OutlinedTextField(value = pName, onValueChange = { pName = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, colors = fieldColors, label = { Text(tr("Full Name")) })
                        OutlinedTextField(value = pRel, onValueChange = { pRel = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, colors = fieldColors, label = { Text(tr("Relationship (e.g. Daughter)")) })
                        OutlinedTextField(value = pCity, onValueChange = { pCity = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, colors = fieldColors, label = { Text(tr("City / Info")) })
                        OutlinedTextField(value = pInfo, onValueChange = { pInfo = it }, modifier = Modifier.fillMaxWidth(), colors = fieldColors, label = { Text(tr("Helpful Memory Whisper")) })
                        OutlinedTextField(value = pVoiceOpt, onValueChange = { pVoiceOpt = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, colors = fieldColors, label = { Text(tr("Voice Note Tag (Optional)")) })
                        if (isEditMode) {
                            TextButton(onClick = {
                                editingMember?.let { vm.deleteFamilyMember(it.id) }
                                showPersonDialog = false
                            }) {
                                Icon(Icons.Default.Delete, contentDescription = null, tint = SosRed, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(tr("Delete Profile"), color = SosRed, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            if (pName.isNotBlank()) {
                                val encodedPhoto = capturedPhotoBmp?.let { bmp ->
                                    val out = ByteArrayOutputStream()
                                    bmp.compress(Bitmap.CompressFormat.JPEG, 75, out)
                                    Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                                }
                                val target = editingMember
                                if (target != null) {
                                    vm.updateFamilyMember(
                                        target.copy(
                                            name = pName,
                                            relationship = pRel.ifBlank { "Family" },
                                            city = pCity,
                                            whisperSummary = pInfo.ifBlank { "This is $pName, your ${pRel.ifBlank { "Family" }}." },
                                            sharedMemories = pInfo,
                                            photoBase64 = encodedPhoto,
                                            voiceSampleNote = pVoiceOpt.ifBlank { null }
                                        )
                                    )
                                } else {
                                    vm.addFamilyMember(pName, pRel.ifBlank { "Family" }, pCity, pInfo, encodedPhoto, pVoiceOpt.ifBlank { null })
                                }
                                showPersonDialog = false
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = CobaltPrimary)
                    ) { Text(tr(if (isEditMode) "Save Changes" else "Save Person"), color = Color.White, fontWeight = FontWeight.Bold) }
                },
                dismissButton = {
                    TextButton(onClick = { showPersonDialog = false }) { Text(tr("Cancel"), color = InkMuted) }
                }
            )
        }
    }
}

// ============================================================================
// CAREGIVER 4 (SIMPLIFIED MEDS): (1) EXISTING SCHEDULE + EDIT & (2) INTEGRATED DAILY TRACKER
// ============================================================================
@Composable
fun MedicationScheduleScreen(
    state: MitraUiState,
    vm: MitraViewModel,
    onSpeak: (String) -> Unit
) {
    var editingRx by remember { mutableStateOf<Prescription?>(null) }
    var showAddMed by remember { mutableStateOf(false) }
    var rxName by remember { mutableStateOf("") }
    var rxDose by remember { mutableStateOf("") }
    var rxSlot by remember { mutableStateOf("MORNING") }
    var rxMeal by remember { mutableStateOf("After meal with water") }

    val takenCount = state.prescriptions.count { it.takenToday }
    val totalCount = state.prescriptions.size

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgWhite)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header + Daily Tracker Ratio
        Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = SurfaceGrey)) {
            Row(modifier = Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text(tr("MEDICINE SCHEDULE & TRACKER"), color = InkMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text("$takenCount / $totalCount ${tr("Taken Today")}", color = InkBlack, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                    Text(tr("Voice AI can also edit slots & mark doses"), color = CobaltPrimary, fontSize = 11.sp)
                }
                Button(onClick = { showAddMed = !showAddMed }, shape = RoundedCornerShape(999.dp), colors = ButtonDefaults.buttonColors(containerColor = CobaltPrimary)) {
                    Text(tr("+ Add Med"), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        if (showAddMed) {
            Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = SurfaceGrey)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = rxName, onValueChange = { rxName = it }, modifier = Modifier.fillMaxWidth(), label = { Text(tr("Medicine Name")) })
                    OutlinedTextField(value = rxDose, onValueChange = { rxDose = it }, modifier = Modifier.fillMaxWidth(), label = { Text(tr("Dosage (e.g. 5mg)")) })
                    OutlinedTextField(value = rxMeal, onValueChange = { rxMeal = it }, modifier = Modifier.fillMaxWidth(), label = { Text(tr("Meal Instruction")) })
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("MORNING", "AFTERNOON", "NIGHT").forEach { s ->
                            FilterChip(selected = rxSlot == s, onClick = { rxSlot = s }, label = { Text(tr(s)) })
                        }
                    }
                    Button(onClick = {
                        vm.addPrescription(rxName, rxDose, rxSlot, rxMeal, rxName.uppercase())
                        rxName = ""; rxDose = ""; showAddMed = false
                    }) { Text(tr("Save to Schedule")) }
                }
            }
        }

        // 1 & 2 Combined cleanly: Each schedule card shows Edit Option + Daily Taken/Pending Toggle!
        state.prescriptions.forEach { rx ->
            Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = SurfaceGrey), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${rx.medicineName} ${rx.dosage}", color = InkBlack, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                            Text("${tr(rx.timingSlot)} • ${tr(rx.mealInstruction ?: "With water")}", color = InkMuted, fontSize = 13.sp)
                        }
                        Row {
                            IconButton(onClick = { editingRx = rx }) {
                                Icon(Icons.Default.Edit, contentDescription = "Edit Medicine", tint = CobaltPrimary)
                            }
                            IconButton(onClick = { vm.deletePrescriptionByNameOrId(rx.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete Medicine", tint = SosRed)
                            }
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            tr(if (rx.takenToday) "Status: Taken Today ✓" else "Status: Not Taken Yet"),
                            color = if (rx.takenToday) GreenSafe else PeachText,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                        Button(
                            onClick = {
                                vm.togglePrescriptionTaken(rx.id)
                                onSpeak(if (!rx.takenToday) "Marked ${rx.medicineName} as taken." else "Reset ${rx.medicineName} status.")
                            },
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = if (rx.takenToday) GreenSafe else CobaltPrimary),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
                        ) {
                            Text(tr(if (rx.takenToday) "Taken ✓" else "Mark Taken"), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    editingRx?.let { target ->
        var editDose by remember(target.id) { mutableStateOf(target.dosage) }
        var editSlot by remember(target.id) { mutableStateOf(target.timingSlot) }
        var editMeal by remember(target.id) { mutableStateOf(target.mealInstruction ?: "") }
        AlertDialog(
            onDismissRequest = { editingRx = null },
            containerColor = BgWhite,
            title = { Text("Edit ${target.medicineName}", color = InkBlack, fontWeight = FontWeight.Bold) },
            text = {
                val medFieldColors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = BgWhite,
                    unfocusedContainerColor = BgWhite,
                    focusedBorderColor = CobaltPrimary,
                    unfocusedBorderColor = InkMuted,
                    focusedTextColor = InkBlack,
                    unfocusedTextColor = InkBlack
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = editDose, onValueChange = { editDose = it }, colors = medFieldColors, label = { Text("Dosage") })
                    OutlinedTextField(value = editMeal, onValueChange = { editMeal = it }, colors = medFieldColors, label = { Text("Meal Instruction") })
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("MORNING", "AFTERNOON", "NIGHT").forEach { s ->
                            FilterChip(selected = editSlot == s, onClick = { editSlot = s }, label = { Text(s) })
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.updatePrescriptionSchedule(target.copy(dosage = editDose, timingSlot = editSlot, mealInstruction = editMeal))
                    editingRx = null
                }) { Text("Save Changes") }
            },
            dismissButton = { TextButton(onClick = { editingRx = null }) { Text("Cancel") } }
        )
    }
}

// ============================================================================
// CAREGIVER 4B: DAILY SCHEDULE & ROUTINE TRACKER (ADD / EDIT / DELETE / MARK DONE)
// ============================================================================
@Composable
fun DailyScheduleScreen(
    state: MitraUiState,
    vm: MitraViewModel,
    onSpeak: (String) -> Unit
) {
    var editingTask by remember { mutableStateOf<RoutineTask?>(null) }
    var showAddTask by remember { mutableStateOf(false) }
    var taskTitle by remember { mutableStateOf("") }
    var taskTime by remember { mutableStateOf("08:30 AM") }
    var taskCategory by remember { mutableStateOf("EXERCISE") }
    var taskPrompt by remember { mutableStateOf("") }

    val completedCount = state.routineTasks.count { it.completedToday }
    val totalCount = state.routineTasks.size
    val scheduleFieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = BgWhite,
        unfocusedContainerColor = BgWhite,
        focusedBorderColor = CobaltPrimary,
        unfocusedBorderColor = InkMuted,
        focusedTextColor = InkBlack,
        unfocusedTextColor = InkBlack
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgWhite)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = SurfaceGrey)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(tr("DAILY SCHEDULE & TRACKER"), color = InkMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text("$completedCount / $totalCount ${tr("Completed Today")}", color = InkBlack, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                    Text(tr("Voice AI also reminds & marks tasks 'Hogaya'"), color = CobaltPrimary, fontSize = 11.sp)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = { showAddTask = !showAddTask },
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CobaltPrimary)
                ) {
                    Text(tr("+ Add Task"), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        if (showAddTask) {
            Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = SurfaceGrey)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = taskTitle,
                        onValueChange = { taskTitle = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        colors = scheduleFieldColors,
                        label = { Text(tr("Activity / Routine Title")) }
                    )
                    OutlinedTextField(
                        value = taskTime,
                        onValueChange = { taskTime = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        colors = scheduleFieldColors,
                        label = { Text(tr("Scheduled Time (e.g. 05:30 PM)")) }
                    )
                    OutlinedTextField(
                        value = taskPrompt,
                        onValueChange = { taskPrompt = it },
                        modifier = Modifier.fillMaxWidth(),
                        colors = scheduleFieldColors,
                        label = { Text(tr("Voice Reminder Message (Optional)")) }
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        listOf("EXERCISE", "MEAL", "HYDRATION", "MEDICATION", "SOCIAL").forEach { cat ->
                            FilterChip(selected = taskCategory == cat, onClick = { taskCategory = cat }, label = { Text(tr(cat), fontSize = 11.sp) })
                        }
                    }
                    Button(
                        onClick = {
                            if (taskTitle.isNotBlank()) {
                                vm.addRoutineTask(taskTitle, taskTime, taskCategory, taskPrompt)
                                taskTitle = ""
                                taskPrompt = ""
                                showAddTask = false
                            }
                        },
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = CobaltPrimary)
                    ) { Text(tr("Save to Daily Schedule"), color = Color.White, fontWeight = FontWeight.Bold) }
                }
            }
        }

        state.routineTasks.forEach { task ->
            Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = SurfaceGrey), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tr(task.title), color = InkBlack, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                            Text("${task.scheduledTime} • ${tr(task.category)}", color = CobaltPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            if (task.promptText.isNotBlank()) {
                                Text(tr(task.promptText), color = InkMuted, fontSize = 12.sp)
                            }
                        }
                        Row {
                            IconButton(onClick = { editingTask = task }) {
                                Icon(Icons.Default.Edit, contentDescription = "Edit Schedule Task", tint = CobaltPrimary)
                            }
                            IconButton(onClick = { vm.deleteRoutineTask(task.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete Schedule Task", tint = SosRed)
                            }
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            tr(if (task.completedToday) "Status: Completed Today ✓" else "Status: Pending Today"),
                            color = if (task.completedToday) GreenSafe else PeachText,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                        Button(
                            onClick = {
                                vm.toggleRoutineTaskCompleted(task.id)
                                onSpeak(if (!task.completedToday) "Marked ${task.title} as done." else "Reset ${task.title} status.")
                            },
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = if (task.completedToday) GreenSafe else CobaltPrimary),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
                        ) {
                            Text(tr(if (task.completedToday) "Done ✓" else "Mark Done"), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    editingTask?.let { target ->
        var editTitle by remember(target.id) { mutableStateOf(target.title) }
        var editTime by remember(target.id) { mutableStateOf(target.scheduledTime) }
        var editCat by remember(target.id) { mutableStateOf(target.category) }
        var editPrompt by remember(target.id) { mutableStateOf(target.promptText) }
        AlertDialog(
            onDismissRequest = { editingTask = null },
            containerColor = BgWhite,
            title = { Text("${tr("Edit")} ${tr(target.title)}", color = InkBlack, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = editTitle, onValueChange = { editTitle = it }, colors = scheduleFieldColors, label = { Text(tr("Title")) })
                    OutlinedTextField(value = editTime, onValueChange = { editTime = it }, colors = scheduleFieldColors, label = { Text(tr("Scheduled Time")) })
                    OutlinedTextField(value = editPrompt, onValueChange = { editPrompt = it }, colors = scheduleFieldColors, label = { Text(tr("Reminder Message")) })
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        listOf("EXERCISE", "MEAL", "HYDRATION", "MEDICATION", "SOCIAL").forEach { cat ->
                            FilterChip(selected = editCat == cat, onClick = { editCat = cat }, label = { Text(tr(cat), fontSize = 11.sp) })
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.updateRoutineTask(
                        target.copy(
                            title = editTitle.ifBlank { target.title },
                            scheduledTime = editTime.ifBlank { target.scheduledTime },
                            category = editCat,
                            promptText = editPrompt
                        )
                    )
                    editingTask = null
                }, colors = ButtonDefaults.buttonColors(containerColor = CobaltPrimary)) {
                    Text(tr("Save Changes"), color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = { TextButton(onClick = { editingTask = null }) { Text(tr("Cancel"), color = InkMuted) } }
        )
    }
}

// ============================================================================
// CAREGIVER 5: DAILY SUMMARY (CLINICAL EMOTIONAL ANALYTICS + GRAPHS — REPLACES DIGEST)
// ============================================================================
@Composable
fun DailySummaryScreen(
    state: MitraUiState,
    vm: MitraViewModel
) {
    LaunchedEffect(Unit) { vm.refreshDailyDigest() }
    val d = state.dailyDigest

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgWhite)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Overall Clinical Stability Score Header
        Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = CobaltPrimary)) {
            Row(modifier = Modifier.fillMaxWidth().padding(20.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(tr("DAILY EMOTIONAL & CLINICAL SUMMARY"), color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                    Text("${tr("Stability Score")}: ${d.overallStabilityScore} / 10", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                    Text("${tr("Peak Window")}: ${d.peakAgitationWindow}", color = Color.White.copy(alpha = 0.9f), fontSize = 12.sp)
                }
                Box(modifier = Modifier.size(56.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.22f)), contentAlignment = Alignment.Center) {
                    Text("${d.overallStabilityScore}", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
        }

        // Core Emotional & Behavioral Metrics Grid
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            MetricTile(title = "Emotional Imbalances", value = "${d.emotionalImbalanceEvents}", bg = PeachAlert, modifier = Modifier.weight(1f))
            MetricTile(title = "Forgetting / Repeats", value = "${d.repetitiveQueriesCount}", bg = SurfaceGrey, modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            MetricTile(title = "Concerning Questions", value = "${d.concerningQuestionsCount}", bg = SosSoftPink, modifier = Modifier.weight(1f))
            MetricTile(title = "Wandering / Sleep", value = "${d.wanderingEventsCount} • ${d.sleepHoursLastNight}h", bg = SurfaceSoftBlue, modifier = Modifier.weight(1f))
        }

        // Animated Vico Line Chart: 24-Hour Emotional Stability & Sundowning Curve
        var visibleAnim by remember { mutableStateOf(false) }
        val stabilityPts = remember(d.stabilityCurvePoints) {
            (if (d.stabilityCurvePoints.isNotEmpty()) d.stabilityCurvePoints else listOf(0.18, 0.22, 0.20, 0.28, 0.78, 0.22))
                .map { (it * 100.0).coerceIn(5.0, 100.0) }
        }
        val hourlyBars = remember(d.hourlyRepetitionCounts) {
            (if (d.hourlyRepetitionCounts.isNotEmpty()) d.hourlyRepetitionCounts else listOf(1, 2, 1, 3, 4, 2))
                .map { it.toDouble() }
        }
        val lineProducer = remember { CartesianChartModelProducer() }
        val barProducer = remember { CartesianChartModelProducer() }

        LaunchedEffect(stabilityPts, hourlyBars) {
            visibleAnim = true
            delay(80L)
            lineProducer.runTransaction {
                lineSeries { series(stabilityPts) }
            }
            barProducer.runTransaction {
                columnSeries { series(hourlyBars) }
            }
        }

        val takenMedsCount = state.prescriptions.count { it.takenToday }
        val totalMedsCount = state.prescriptions.size
        val liveAdherenceFraction = if (totalMedsCount > 0) {
            (takenMedsCount.toFloat() / totalMedsCount.toFloat()).coerceIn(0f, 1f)
        } else {
            (d.medicationAdherencePct.toFloat() / 100f).coerceIn(0f, 1f)
        }
        val adherenceProgress by animateFloatAsState(
            targetValue = if (visibleAnim) liveAdherenceFraction else 0f,
            animationSpec = tween(durationMillis = 1100, easing = FastOutSlowInEasing),
            label = "adherence_ring"
        )

        AnimatedVisibility(
            visible = visibleAnim,
            enter = fadeIn(tween(550)) + slideInVertically(tween(550)) { it / 6 }
        ) {
            Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = SurfaceGrey), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(tr("24h Emotional Instability Curve"), color = InkBlack, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                        Surface(shape = RoundedCornerShape(999.dp), color = if (d.sundowningRiskFlag) SosSoftPink else SurfaceSoftBlue) {
                            Text(
                                tr(if (d.sundowningRiskFlag) "Sundowning Risk" else "Calm Trend"),
                                color = if (d.sundowningRiskFlag) SosRed else CobaltPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                    CartesianChartHost(
                        chart = rememberCartesianChart(
                            rememberLineCartesianLayer(),
                            startAxis = VerticalAxis.rememberStart(),
                            bottomAxis = HorizontalAxis.rememberBottom()
                        ),
                        modelProducer = lineProducer,
                        modifier = Modifier.fillMaxWidth().height(170.dp)
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        listOf("8AM", "11AM", "2PM", "5PM", "6:30PM", "9PM").forEach { lbl ->
                            Text(lbl, color = InkMuted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        // Animated Vico Bar Graph: Hourly Forgetting & Repetitive Questioning Frequency
        AnimatedVisibility(
            visible = visibleAnim,
            enter = fadeIn(tween(750, delayMillis = 120)) + slideInVertically(tween(750, delayMillis = 120)) { it / 5 }
        ) {
            Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = SurfaceGrey), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(tr("Hourly Forgetting & Repetitive Questions"), color = InkBlack, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                    CartesianChartHost(
                        chart = rememberCartesianChart(
                            rememberColumnCartesianLayer(),
                            startAxis = VerticalAxis.rememberStart(),
                            bottomAxis = HorizontalAxis.rememberBottom()
                        ),
                        modelProducer = barProducer,
                        modifier = Modifier.fillMaxWidth().height(165.dp)
                    )
                    Text("${tr("Primary Themes")}: ${d.topRecurringThemes.joinToString(" • ")}", color = InkMuted, fontSize = 12.sp)
                }
            }
        }

        // Animated Medication Adherence Progress Donut (live from today's prescriptions)
        Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = SurfaceSoftBlue), modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(modifier = Modifier.size(76.dp), contentAlignment = Alignment.Center) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawArc(color = Color.White, startAngle = 0f, sweepAngle = 360f, useCenter = false, style = Stroke(10.dp.toPx(), cap = StrokeCap.Round))
                        drawArc(color = GreenSafe, startAngle = -90f, sweepAngle = 360f * adherenceProgress, useCenter = false, style = Stroke(10.dp.toPx(), cap = StrokeCap.Round))
                    }
                    Text("${(adherenceProgress * 100).toInt()}%", color = InkBlack, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(tr("Daily Medication & Hydration Adherence"), color = InkBlack, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                    Text("${tr("Verified Doses")}: $takenMedsCount/$totalMedsCount • ${tr("Hydration")}: ${state.patient.hydrationGlassesToday}/${state.patient.hydrationTargetGlasses} ${tr("glasses")}", color = InkMuted, fontSize = 12.sp)
                }
            }
        }

        val pdfContext = LocalContext.current
        Button(
            onClick = { vm.exportClinicalSummary() },
            modifier = Modifier.fillMaxWidth().height(54.dp),
            shape = RoundedCornerShape(999.dp),
            colors = ButtonDefaults.buttonColors(containerColor = CobaltPrimary)
        ) {
            Icon(Icons.Default.PictureAsPdf, contentDescription = null, tint = Color.White)
            Spacer(modifier = Modifier.width(8.dp))
            Text(tr("Download Summary as PDF"), color = Color.White, fontWeight = FontWeight.Bold)
        }

        state.exportedReportText?.let { report ->
            AlertDialog(
                onDismissRequest = { vm.clearExportedReport() },
                containerColor = BgWhite,
                confirmButton = {
                    val uriStr = state.exportedPdfUri
                    if (!uriStr.isNullOrBlank()) {
                        Button(
                            onClick = {
                                val openPdf = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(Uri.parse(uriStr), "application/pdf")
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                runCatching { pdfContext.startActivity(openPdf) }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = CobaltPrimary)
                        ) { Text(tr("Open PDF"), color = Color.White, fontWeight = FontWeight.Bold) }
                    }
                },
                dismissButton = { TextButton(onClick = { vm.clearExportedReport() }) { Text(tr("Close"), color = InkMuted) } },
                title = { Text(state.exportedPdfFileName?.let { "${tr("PDF Saved")}: $it" } ?: tr("Clinical Summary Exported"), color = InkBlack, fontWeight = FontWeight.Bold) },
                text = { Text(tr(report), fontSize = 12.sp, color = InkBlack) }
            )
        }
    }
}

@Composable
private fun MetricTile(title: String, value: String, bg: Color, modifier: Modifier = Modifier) {
    Card(modifier = modifier, shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = bg)) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(value, color = InkBlack, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            Text(tr(title), color = InkMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

// ============================================================================
// CARETAKER / DOCTOR PROFILE: MULTI-CARETAKER MANAGEMENT, HARDWARE & SOP PLAYBOOK
// ============================================================================
@Composable
fun CaretakerProfileScreen(
    state: MitraUiState,
    bleState: BleConnectionState,
    vm: MitraViewModel,
    onOpenHardware: () -> Unit,
    onSwitchAccount: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgWhite)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = CobaltPrimary), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(tr("ACTIVE CARETAKER / DOCTOR PROFILE"), color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text(state.activeCaretaker?.fullName ?: "Priya Sharma", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold)
                Text("${state.activeCaretaker?.role ?: "PRIMARY_DAUGHTER"} • ${state.patient.fullName}", color = Color.White.copy(alpha = 0.9f), fontSize = 13.sp)
            }
        }

        AppLanguageSelectorButton(
            selectedCode = state.appUiLanguageCode,
            effectiveLanguage = vm.effectiveUiLanguage(state),
            onSelectLanguage = { vm.setAppUiLanguage(it) }
        )

        Button(
            onClick = onOpenHardware,
            modifier = Modifier.fillMaxWidth().height(56.dp),
            shape = RoundedCornerShape(20.dp),
            colors = ButtonDefaults.buttonColors(containerColor = SurfaceSoftBlue)
        ) {
            Icon(Icons.Default.Bluetooth, contentDescription = null, tint = CobaltPrimary)
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                if (bleState.isConnected) "${tr("Hardware & Pendant Connection")} (${bleState.connectedDeviceName})" else tr("Hardware & Pendant Connection"),
                color = CobaltPrimary,
                fontWeight = FontWeight.Bold
            )
        }

        OutlinedButton(
            onClick = onSwitchAccount,
            modifier = Modifier.fillMaxWidth().height(54.dp),
            shape = RoundedCornerShape(999.dp)
        ) {
            Icon(Icons.Default.SwitchAccount, contentDescription = null, tint = InkBlack)
            Spacer(modifier = Modifier.width(8.dp))
            Text(tr("Switch Caretaker / Elder Profile"), color = InkBlack, fontWeight = FontWeight.Bold)
        }
    }
}

// ============================================================================
// CARETAKER NEW PAGE 1: SOS ALERT VIEW (ELDER ALERT REASON + 1 LIVE LOCATION LINK + ACCEPT)
// ============================================================================
@Composable
fun CaretakerSosAlertScreen(
    state: MitraUiState,
    vm: MitraViewModel
) {
    val context = LocalContext.current
    val summary = state.dispatchedSosSummary
    val notifsAllowed = remember(state.alertRequiresAcceptance, summary) {
        com.mitraai.patient.safety.MitraAlertNotifier.areNotificationsAllowed(context)
    }
    LaunchedEffect(Unit) { vm.refreshCaretakerAlertsFromBackend() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgWhite)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (!notifsAllowed) {
            Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = PeachAlert), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(tr("Phone Notifications Disabled"), color = PeachText, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                    Text(tr("Allow notifications for Mitra AI so SOS alerts appear in your phone's top notification drawer."), color = InkBlack, fontSize = 12.sp)
                    Button(
                        onClick = {
                            val i = Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
                            }
                            runCatching { context.startActivity(i) }
                        },
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = CobaltPrimary)
                    ) { Text(tr("Enable Phone Notifications"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp) }
                }
            }
        }
        if (summary == null) {
            Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = SurfaceSoftBlue), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = GreenSafe, modifier = Modifier.size(40.dp))
                    Text(tr("No Active SOS Alert"), color = InkBlack, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                    Text(
                        tr("${state.patient.fullName} is currently safe in ${state.currentRoom}. Any SOS, fall, geofence breach, or road danger alert will appear here with the exact reason and live location link."),
                        color = InkMuted,
                        fontSize = 13.sp
                    )
                }
            }
        } else {
            Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = SosSoftPink), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Default.Emergency, contentDescription = null, tint = SosRed, modifier = Modifier.size(30.dp))
                        Text(
                            tr("SOS has been alerted by your elder (${summary.elderName})"),
                            color = SosRed,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Surface(shape = RoundedCornerShape(16.dp), color = BgWhite, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(tr("REASON FOR ALERT"), color = SosRed, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                            Text(tr(summary.alertReason), color = InkBlack, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Text("${tr("Alert Type")}: ${tr(summary.alertType)} • ${summary.timestamp}", color = InkMuted, fontSize = 12.sp)
                            Text("${tr("Last Voice")}: \"${summary.lastMessage}\"", color = InkMuted, fontSize = 12.sp)
                        }
                    }
                }
            }

            // ONLY the direct Live Location button (no ambulance/extra clutter buttons as requested)
            Button(
                onClick = {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(summary.mapsLink))
                    runCatching { context.startActivity(intent) }
                },
                modifier = Modifier.fillMaxWidth().height(58.dp),
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(containerColor = CobaltPrimary)
            ) {
                Icon(Icons.Default.LocationOn, contentDescription = null, tint = Color.White)
                Spacer(modifier = Modifier.width(8.dp))
                Text("${tr("Live")} ${summary.locationText.substringBefore(" ")}", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
            }

            if (state.alertRequiresAcceptance || !summary.acceptedByCaretaker) {
                OutlinedButton(
                    onClick = { vm.acceptAlertAsCaretaker() },
                    modifier = Modifier.fillMaxWidth().height(54.dp),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Icon(Icons.Default.DoneAll, contentDescription = null, tint = GreenSafe)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(tr("Accept Alert & Clear Notification"), color = InkBlack, fontWeight = FontWeight.Bold)
                }
            } else {
                Surface(shape = RoundedCornerShape(999.dp), color = GreenSafe.copy(alpha = 0.14f), modifier = Modifier.fillMaxWidth()) {
                    Text(
                        tr("Alert Accepted by Caretaker ✓"),
                        color = GreenSafe,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }
            }
        }
    }
}

// ============================================================================
// CARETAKER NEW PAGE 2: PRIVATE CARETAKER <-> AI AGENT CHAT & BROADCAST FEED
// ============================================================================
@Composable
fun CaretakerAiChatScreen(
    state: MitraUiState,
    vm: MitraViewModel,
    onSpeak: (String) -> Unit
) {
    var directiveInput by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgWhite)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(shape = RoundedCornerShape(18.dp), color = SurfaceSoftBlue, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(tr("PRIVATE CARETAKER <-> MITRA AI AGENT"), color = CobaltPrimary, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    tr("Guide Mitra AI on what to say/remind Dadaji in real time, and view automatic broadcasts (medicines taken, schedule updates, SOS alerts & concerns)."),
                    color = InkBlack,
                    fontSize = 12.sp
                )
            }
        }

        // Message Feed (AI Broadcasts + Caretaker Directives)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            state.caretakerAiMessages.forEach { msg ->
                val isCaretaker = msg.sender == "CARETAKER"
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = when {
                        isCaretaker -> CobaltPrimary
                        msg.category == "ALERT_BROADCAST" -> SosSoftPink
                        msg.category == "MED_UPDATE" -> GreenSafe.copy(alpha = 0.14f)
                        else -> SurfaceGrey
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            if (isCaretaker) "Caretaker Directive • ${msg.timestamp}" else "Mitra AI (${msg.category.replace("_", " ")}) • ${msg.timestamp}",
                            color = if (isCaretaker) Color.White.copy(alpha = 0.85f) else if (msg.category == "ALERT_BROADCAST") SosRed else CobaltPrimary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            tr(msg.text),
                            color = if (isCaretaker) Color.White else InkBlack,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        // Quick Human-Instinct Directive Chips
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AssistChip(
                onClick = { vm.sendCaretakerDirective("Tell Dadaji I am coming in 10 minutes, please sit safely and calm down.", onSpeak) },
                label = { Text(tr("Calm & Say I'm Coming")) }
            )
            AssistChip(
                onClick = { vm.sendCaretakerDirective("Gently remind Dadaji to drink water and take his scheduled medicine.", onSpeak) },
                label = { Text(tr("Remind Medicine & Water")) }
            )
            AssistChip(
                onClick = { vm.sendCaretakerDirective("Reassure Dadaji that Priya and family are right at home.", onSpeak) },
                label = { Text(tr("Reassure Home Safe")) }
            )
        }

        // Directive Input Bar
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = directiveInput,
                onValueChange = { directiveInput = it },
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
                placeholder = { Text(tr("Command Mitra AI (e.g. Tell Dadaji I'm coming)...")) }
            )
            Button(
                onClick = {
                    if (directiveInput.isNotBlank()) {
                        val txt = directiveInput
                        directiveInput = ""
                        vm.sendCaretakerDirective(txt, onSpeak)
                    }
                },
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = CobaltPrimary)
            ) { Text(tr("Send"), color = Color.White, fontWeight = FontWeight.Bold) }
        }
    }
}
