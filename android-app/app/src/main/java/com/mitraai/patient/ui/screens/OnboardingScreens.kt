package com.mitraai.patient.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mitraai.patient.ble.BleConnectionState
import com.mitraai.patient.data.model.CaregiverProfile
import com.mitraai.patient.ui.MitraUiState
import com.mitraai.patient.ui.MitraViewModel
import com.mitraai.patient.ui.theme.*

// ============================================================================
// LOGIN & MULTI-CARETAKER / ELDER PROFILE SELECTOR
// ============================================================================
@Composable
fun LoginProfileScreen(
    state: MitraUiState,
    vm: MitraViewModel,
    onNavigateAfterLogin: (String) -> Unit
) {
    var showAddCaretaker by remember { mutableStateOf(false) }
    var cgName by remember { mutableStateOf("") }
    var cgRole by remember { mutableStateOf("DOCTOR") }
    var cgPhone by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgWhite)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(tr("Welcome to Mitra AI"), color = InkBlack, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
            Text(tr("Select who is using the app today"), color = InkMuted, fontSize = 14.sp)
        }

        AppLanguageSelectorButton(
            selectedCode = state.appUiLanguageCode,
            effectiveLanguage = vm.effectiveUiLanguage(state),
            onSelectLanguage = { vm.setAppUiLanguage(it) }
        )

        // Elder Profile Card
        Card(
            modifier = Modifier.fillMaxWidth().clickable {
                onNavigateAfterLogin(vm.loginAsElder())
            },
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = CobaltPrimary)
        ) {
            Row(modifier = Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(56.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.22f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Elderly, contentDescription = null, tint = Color.White, modifier = Modifier.size(30.dp))
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(tr("ELDER COMPANION MODE"), color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text(state.patient.fullName, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                    Text(tr("Voice AI, Camera Helper & Medicine Safety"), color = Color.White.copy(alpha = 0.9f), fontSize = 13.sp)
                }
                Icon(Icons.Default.ArrowForward, contentDescription = null, tint = Color.White)
            }
        }

        // Caretaker Profiles (Multiple Caretakers for Single Elder)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text(tr("Caretaker & Doctor Profiles"), color = InkBlack, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                Text("${tr("Managing")} ${state.patient.preferredName}", color = InkMuted, fontSize = 12.sp)
            }
            TextButton(onClick = { showAddCaretaker = !showAddCaretaker }) {
                Text(tr("+ Add Caretaker"), color = CobaltPrimary, fontWeight = FontWeight.Bold)
            }
        }

        if (showAddCaretaker) {
            val cgFieldColors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = BgWhite,
                unfocusedContainerColor = BgWhite,
                focusedBorderColor = CobaltPrimary,
                unfocusedBorderColor = InkMuted,
                focusedTextColor = InkBlack,
                unfocusedTextColor = InkBlack
            )
            Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = SurfaceGrey)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = cgName, onValueChange = { cgName = it }, modifier = Modifier.fillMaxWidth(), colors = cgFieldColors, label = { Text(tr("Caretaker / Doctor Name")) })
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("FAMILY_MEMBER", "IN_HOME_NURSE", "DOCTOR").forEach { role ->
                            FilterChip(selected = cgRole == role, onClick = { cgRole = role }, label = { Text(tr(role.substringBefore("_"))) })
                        }
                    }
                    OutlinedTextField(value = cgPhone, onValueChange = { cgPhone = it }, modifier = Modifier.fillMaxWidth(), colors = cgFieldColors, label = { Text(tr("Phone Number")) })
                    Button(
                        onClick = {
                            vm.addCaretaker(cgName, cgRole, cgPhone, "")
                            cgName = ""; cgPhone = ""; showAddCaretaker = false
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = CobaltPrimary)
                    ) { Text(tr("Save Caretaker Profile")) }
                }
            }
        }

        state.caretakers.forEach { cg ->
            CaretakerLoginCard(cg = cg) {
                onNavigateAfterLogin(vm.loginAsCaretaker(cg))
            }
        }
    }
}

@Composable
private fun CaretakerLoginCard(cg: CaregiverProfile, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable { onClick() },
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceGrey)
    ) {
        Row(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.size(46.dp).clip(CircleShape).background(SurfaceSoftBlue), contentAlignment = Alignment.Center) {
                Icon(
                    if (cg.role == "DOCTOR") Icons.Default.MedicalServices else Icons.Default.SupervisorAccount,
                    contentDescription = null,
                    tint = CobaltPrimary
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(cg.fullName, color = InkBlack, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                Text("${tr(cg.role.replace("_", " "))} • ${cg.phone}", color = InkMuted, fontSize = 12.sp)
            }
            Surface(shape = RoundedCornerShape(999.dp), color = BgWhite) {
                Text(tr("Sign In"), color = CobaltPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
            }
        }
    }
}

// ============================================================================
// FIRST-TIME HARDWARE CONNECTION PAGE (SKIPPED AUTOMATICALLY IF ALREADY CONNECTED)
// ============================================================================
@Composable
fun HardwareConnectScreen(
    state: MitraUiState,
    bleState: BleConnectionState,
    vm: MitraViewModel,
    onRequestPermissions: () -> Unit,
    onContinueAfterHardware: () -> Unit
) {
    var camUrl by remember(state.hardwareCameraUrl) { mutableStateOf(state.hardwareCameraUrl) }
    var serverUrl by remember(state.backendUrl) { mutableStateOf(state.backendUrl) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgWhite)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Surface(shape = RoundedCornerShape(22.dp), color = SurfaceSoftBlue, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(tr("MITRA PENDANT & CAMERA HARDWARE"), color = CobaltPrimary, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                Text(tr("Connect Your Hardware Pendant"), color = InkBlack, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold)
                Text(tr("Enables bi-directional pendant microphone & speaker, IMU fall telemetry, and live pendant camera stream."), color = InkMuted, fontSize = 13.sp)
            }
        }

        Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = SurfaceGrey)) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(if (bleState.isConnected) "${tr("Connected")}: ${bleState.connectedDeviceName}" else tr("Hardware Not Connected"), color = InkBlack, fontWeight = FontWeight.Bold)
                    Surface(shape = RoundedCornerShape(999.dp), color = if (bleState.isConnected) SurfaceSoftBlue else PeachAlert) {
                        Text(
                            tr(if (bleState.isConnected) "Online" else "Ready to Pair"),
                            color = if (bleState.isConnected) CobaltPrimary else PeachText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(115.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(ViewfinderDark)
                        .clickable {
                            onRequestPermissions()
                            vm.startBleScan()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.BluetoothSearching, contentDescription = null, tint = Color.White, modifier = Modifier.size(32.dp))
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            tr(if (bleState.isScanning) "Scanning ESP32 BLE Pendants..." else "Tap to Scan Nearby BLE Hardware"),
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    }
                }
                bleState.discoveredDevices.take(4).forEach { dev ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("${dev.name} (${dev.rssi} dBm)", color = InkBlack, fontSize = 13.sp)
                        Button(onClick = {
                            vm.connectBlePendant(dev.address)
                            onContinueAfterHardware()
                        }) { Text(tr("Pair")) }
                    }
                }
                OutlinedTextField(
                    value = camUrl,
                    onValueChange = { camUrl = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(tr("Hardware Camera Stream URL (ESP32-CAM)")) }
                )
                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = { serverUrl = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(tr("Spring Boot Backend URL")) }
                )
            }
        }

        Button(
            onClick = {
                vm.completeHardwareSetup("Mitra Pendant ${state.patient.pendantUdid}", camUrl, serverUrl, useHwCam = true)
                onContinueAfterHardware()
            },
            modifier = Modifier.fillMaxWidth().height(58.dp),
            shape = RoundedCornerShape(999.dp),
            colors = ButtonDefaults.buttonColors(containerColor = CobaltPrimary)
        ) {
            Icon(Icons.Default.Link, contentDescription = null, tint = Color.White)
            Spacer(modifier = Modifier.width(8.dp))
            Text(tr("Connect & Continue"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }

        OutlinedButton(
            onClick = {
                vm.skipHardwareSetup()
                onContinueAfterHardware()
            },
            modifier = Modifier.fillMaxWidth().height(50.dp),
            shape = RoundedCornerShape(999.dp)
        ) {
            Text(tr("Continue with Phone Sensors Only"), color = InkBlack, fontWeight = FontWeight.SemiBold)
        }
    }
}

