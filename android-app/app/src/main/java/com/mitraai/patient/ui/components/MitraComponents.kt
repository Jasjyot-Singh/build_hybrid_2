package com.mitraai.patient.ui.components

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.*
import com.mitraai.patient.BuildConfig
import com.mitraai.patient.ai.DetectedBoundingBox
import com.mitraai.patient.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.*

@Composable
fun MitraTopAppBar(
    title: String,
    subtitle: String? = null,
    showBack: Boolean = false,
    isCaregiverMode: Boolean = false,
    showVoiceMic: Boolean = true,
    onVoiceClick: () -> Unit = {},
    onTypeCommandClick: () -> Unit = {},
    onBack: () -> Unit = {},
    onProfileClick: () -> Unit = {}
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(BgWhite)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            if (showBack) {
                IconButton(onClick = onBack, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = InkBlack)
                }
                Spacer(modifier = Modifier.width(6.dp))
            }
            Column {
                Text(
                    text = title,
                    color = InkBlack,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(subtitle, color = InkMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (showVoiceMic) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(SurfaceGrey)
                        .clickable { onTypeCommandClick() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Keyboard,
                        contentDescription = "Type Command",
                        tint = InkBlack,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(SurfaceSoftBlue)
                        .clickable { onVoiceClick() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Mic,
                        contentDescription = "Voice Navigation",
                        tint = CobaltPrimary,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(if (isCaregiverMode) InkBlack else CobaltPrimary)
                    .clickable { onProfileClick() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isCaregiverMode) Icons.Default.MedicalServices else Icons.Default.Person,
                    contentDescription = "Profile",
                    tint = Color.White,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    }
}

@Composable
fun MitraBottomNav(
    currentRoute: String,
    onNavigate: (String) -> Unit
) {
    Surface(color = BgWhite, shadowElevation = 6.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp, horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val items = listOf(
                Triple("home", tr("Voice Orb"), Icons.Default.GraphicEq),
                Triple("face", tr("Who's This"), Icons.Default.Face),
                Triple("medicine", tr("Medicine"), Icons.Default.LocalHospital),
                Triple("elder_profile", tr("Profile"), Icons.Default.Person)
            )
            items.forEach { (route, label, icon) ->
                val selected = currentRoute == route
                val tint = if (selected) CobaltPrimary else InkMuted
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onNavigate(route) }
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = label,
                        color = tint,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
fun CaregiverQuickStrip(
    currentRoute: String,
    hasPendingSos: Boolean = false,
    onNavigate: (String) -> Unit
) {
    val pages = listOf(
        "caregiver_dashboard" to tr("Master"),
        "caregiver_sos_alert" to tr("SOS Alert"),
        "caregiver_ai_chat" to tr("AI Chat"),
        "caregiver_geofence" to tr("Geofence"),
        "caregiver_faces" to tr("Faces"),
        "caregiver_meds" to tr("Meds"),
        "caregiver_daily_schedule" to tr("Daily Schedule"),
        "caregiver_daily_summary" to tr("Daily Summary")
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(BgSoft)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        pages.forEach { (route, label) ->
            val selected = currentRoute == route
            val isSosHighlight = route == "caregiver_sos_alert" && hasPendingSos && !selected
            Surface(
                modifier = Modifier.clickable { onNavigate(route) },
                shape = RoundedCornerShape(999.dp),
                color = when {
                    selected -> CobaltPrimary
                    isSosHighlight -> SosRed
                    else -> SurfaceGrey
                }
            ) {
                Text(
                    text = if (isSosHighlight) "● $label" else label,
                    color = if (selected || isSosHighlight) Color.White else InkBlack,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                )
            }
        }
    }
}

/**
 * Renders Native Google Maps Compose SDK when MAPS_API_KEY is configured,
 * and falls back cleanly to an interactive Leaflet OpenStreetMap WebView + Turn-by-Turn Google Maps launcher
 * so there is NEVER a blank grey box during local demos without billing keys.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MitraGoogleMapCard(
    patientLat: Double,
    patientLng: Double,
    homeLat: Double = 26.846723,
    homeLng: Double = 80.946198,
    radiusMeters: Double = 300.0,
    showRouteHome: Boolean = false,
    interactive: Boolean = true,
    heightDp: Int = 220
) {
    val context = LocalContext.current
    val hasMapsKey = BuildConfig.MAPS_API_KEY.isNotBlank() &&
        !BuildConfig.MAPS_API_KEY.contains("Placeholder", ignoreCase = true)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(heightDp.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(SurfaceGrey)
        ) {
            if (hasMapsKey) {
                val patientPos = LatLng(patientLat, patientLng)
                val homePos = LatLng(homeLat, homeLng)
                val cameraState = rememberCameraPositionState {
                    position = CameraPosition.fromLatLngZoom(patientPos, 15.5f)
                }
                GoogleMap(
                    modifier = Modifier.fillMaxSize(),
                    cameraPositionState = cameraState,
                    uiSettings = MapUiSettings(
                        zoomGesturesEnabled = interactive,
                        scrollGesturesEnabled = interactive,
                        zoomControlsEnabled = interactive
                    )
                ) {
                    Marker(state = MarkerState(position = patientPos), title = "Dadaji (Live)")
                    Marker(state = MarkerState(position = homePos), title = "Shanti Nivas (Home)")
                    Circle(
                        center = homePos,
                        radius = radiusMeters,
                        strokeColor = CobaltPrimary,
                        fillColor = CobaltPrimary.copy(alpha = 0.14f),
                        strokeWidth = 4f
                    )
                    if (showRouteHome) {
                        Polyline(
                            points = listOf(patientPos, homePos),
                            color = CobaltPrimary,
                            width = 9f
                        )
                    }
                }
            } else {
                // Interactive OpenStreetMap slippy tile viewport: supports 1-finger drag pan, 2-finger pinch zoom & quick recenter
                var viewLat by remember { mutableDoubleStateOf(homeLat) }
                var viewLng by remember { mutableDoubleStateOf(homeLng) }
                var zoomLevel by remember { mutableFloatStateOf(15f) }
                var tileRevision by remember { mutableIntStateOf(0) }
                val tileCache = remember { ConcurrentHashMap<String, ImageBitmap>() }
                val inFlightTiles = remember { ConcurrentHashMap.newKeySet<String>() }

                fun lngToWorldX(lng: Double, worldPx: Double): Double = ((lng + 180.0) / 360.0) * worldPx
                fun latToWorldY(lat: Double, worldPx: Double): Double {
                    val sinLat = sin(Math.toRadians(lat.coerceIn(-85.0511, 85.0511)))
                    val yNorm = 0.5 - ln((1.0 + sinLat) / (1.0 - sinLat)) / (4.0 * PI)
                    return yNorm * worldPx
                }
                fun worldXToLng(wx: Double, worldPx: Double): Double = (wx / worldPx) * 360.0 - 180.0
                fun worldYToLat(wy: Double, worldPx: Double): Double {
                    val n = PI - 2.0 * PI * (wy / worldPx)
                    return Math.toDegrees(atan(sinh(n)))
                }

                val intZoom = zoomLevel.roundToInt().coerceIn(4, 18)
                val gridScale = (1 shl intZoom).toDouble()
                val centerTileFx = (viewLng + 180.0) / 360.0 * gridScale
                val centerSinLat = sin(Math.toRadians(viewLat.coerceIn(-85.0511, 85.0511)))
                val centerTileFy = (0.5 - ln((1.0 + centerSinLat) / (1.0 - centerSinLat)) / (4.0 * PI)) * gridScale
                val baseTileX = floor(centerTileFx).toInt()
                val baseTileY = floor(centerTileFy).toInt()

                LaunchedEffect(baseTileX, baseTileY, intZoom) {
                    withContext(Dispatchers.IO) {
                        val maxTile = (1 shl intZoom) - 1
                        val range = if (interactive) -2..2 else -1..1
                        for (dx in range) {
                            for (dy in range) {
                                val tx = (baseTileX + dx).coerceIn(0, maxTile)
                                val ty = (baseTileY + dy).coerceIn(0, maxTile)
                                val key = "$intZoom/$tx/$ty"
                                if (tileCache.containsKey(key) || !inFlightTiles.add(key)) continue
                                launch {
                                    try {
                                        val conn = (URL("https://tile.openstreetmap.org/$intZoom/$tx/$ty.png").openConnection() as HttpURLConnection).apply {
                                            setRequestProperty("User-Agent", "MitraAI-ElderCare/1.0")
                                            connectTimeout = 4500
                                            readTimeout = 4500
                                        }
                                        conn.inputStream.use { stream ->
                                            BitmapFactory.decodeStream(stream)?.let { bmp ->
                                                if (tileCache.size > 72) tileCache.clear()
                                                tileCache[key] = bmp.asImageBitmap()
                                                withContext(Dispatchers.Main) { tileRevision++ }
                                            }
                                        }
                                    } catch (_: Exception) {
                                    } finally {
                                        inFlightTiles.remove(key)
                                    }
                                }
                            }
                        }
                    }
                }

                val gestureModifier = if (interactive) {
                    Modifier.pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            do {
                                val event = awaitPointerEvent()
                                val pan = event.calculatePan()
                                val zoomChange = event.calculateZoom()
                                if (pan != Offset.Zero || zoomChange != 1f) {
                                    val nextZoom = (zoomLevel + ln(zoomChange.toDouble()).toFloat() / ln(2f)).coerceIn(4f, 18f)
                                    zoomLevel = nextZoom
                                    val worldPx = 256.0 * 2.0.pow(nextZoom.toDouble())
                                    val newWx = lngToWorldX(viewLng, worldPx) - pan.x
                                    val newWy = latToWorldY(viewLat, worldPx) - pan.y
                                    viewLng = worldXToLng(newWx, worldPx).coerceIn(-179.9, 179.9)
                                    viewLat = worldYToLat(newWy, worldPx).coerceIn(-85.0, 85.0)
                                    event.changes.forEach { it.consume() }
                                }
                            } while (event.changes.any { it.pressed })
                        }
                    }
                } else Modifier

                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFFEAF1F8))
                        .then(gestureModifier)
                ) {
                    // Read tileRevision so arriving tiles trigger redraw
                    @Suppress("UNUSED_VARIABLE")
                    val rev = tileRevision

                    // Fallback grid behind tiles
                    val step = 36.dp.toPx()
                    var gx = 0f
                    while (gx < size.width) {
                        drawLine(Color(0xFFD5E1EE), Offset(gx, 0f), Offset(gx, size.height), strokeWidth = 1.dp.toPx())
                        gx += step
                    }
                    var gy = 0f
                    while (gy < size.height) {
                        drawLine(Color(0xFFD5E1EE), Offset(0f, gy), Offset(size.width, gy), strokeWidth = 1.dp.toPx())
                        gy += step
                    }

                    // Render live OpenStreetMap tiles aligned accurately to view center & zoomLevel
                    val tileDrawSize = (256.0 * 2.0.pow((zoomLevel - intZoom).toDouble())).toFloat()
                    val halfW = size.width / 2f
                    val halfH = size.height / 2f
                    val maxTile = (1 shl intZoom) - 1
                    val drawRange = if (interactive) -2..2 else -1..1
                    for (dx in drawRange) {
                        for (dy in drawRange) {
                            val tx = baseTileX + dx
                            val ty = baseTileY + dy
                            if (tx in 0..maxTile && ty in 0..maxTile) {
                                val img = tileCache["$intZoom/$tx/$ty"]
                                if (img != null) {
                                    val leftPx = halfW + ((tx - centerTileFx) * tileDrawSize).toFloat()
                                    val topPx = halfH + ((ty - centerTileFy) * tileDrawSize).toFloat()
                                    drawImage(
                                        image = img,
                                        dstOffset = IntOffset(leftPx.roundToInt(), topPx.roundToInt()),
                                        dstSize = IntSize(ceil(tileDrawSize).toInt() + 1, ceil(tileDrawSize).toInt() + 1)
                                    )
                                }
                            }
                        }
                    }

                    // Exact pixel projection for Home Safe Zone, Home Marker, Live Elder GPS Dot, and Walk Route
                    val worldPx = 256.0 * 2.0.pow(zoomLevel.toDouble())
                    val centerWx = lngToWorldX(viewLng, worldPx)
                    val centerWy = latToWorldY(viewLat, worldPx)
                    fun toScreen(lat: Double, lng: Double): Offset {
                        val sx = halfW + (lngToWorldX(lng, worldPx) - centerWx).toFloat()
                        val sy = halfH + (latToWorldY(lat, worldPx) - centerWy).toFloat()
                        return Offset(sx, sy)
                    }

                    val homeScreen = toScreen(homeLat, homeLng)
                    val patientScreen = toScreen(patientLat, patientLng)
                    val metersPerPx = 156543.03392 * cos(Math.toRadians(homeLat)) / 2.0.pow(zoomLevel.toDouble())
                    val radiusPx = (radiusMeters / metersPerPx).toFloat().coerceAtLeast(16.dp.toPx())

                    drawCircle(color = CobaltPrimary.copy(alpha = 0.16f), radius = radiusPx, center = homeScreen)
                    drawCircle(color = CobaltPrimary, radius = radiusPx, center = homeScreen, style = Stroke(width = 2.5.dp.toPx()))

                    if (showRouteHome) {
                        drawLine(
                            color = CobaltPrimary,
                            start = patientScreen,
                            end = homeScreen,
                            strokeWidth = 4.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(16f, 10f), 0f)
                        )
                    }

                    // Home Marker
                    drawCircle(color = CobaltPrimary, radius = 10.dp.toPx(), center = homeScreen)
                    drawCircle(color = Color.White, radius = 4.dp.toPx(), center = homeScreen)

                    // Patient Live GPS Marker
                    drawCircle(color = SosRed.copy(alpha = 0.25f), radius = 15.dp.toPx(), center = patientScreen)
                    drawCircle(color = SosRed, radius = 7.5.dp.toPx(), center = patientScreen)
                    drawCircle(color = Color.White, radius = 3.dp.toPx(), center = patientScreen)
                }

                // Interactive Zoom & Recenter Controls
                if (interactive) {
                    Column(
                        modifier = Modifier.align(Alignment.TopEnd).padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        horizontalAlignment = Alignment.End
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Surface(
                                shape = CircleShape,
                                color = BgWhite.copy(alpha = 0.95f),
                                shadowElevation = 3.dp,
                                modifier = Modifier.size(32.dp).clickable { zoomLevel = (zoomLevel + 1f).coerceIn(4f, 18f) }
                            ) {
                                Box(contentAlignment = Alignment.Center) { Text("+", color = InkBlack, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp) }
                            }
                            Surface(
                                shape = CircleShape,
                                color = BgWhite.copy(alpha = 0.95f),
                                shadowElevation = 3.dp,
                                modifier = Modifier.size(32.dp).clickable { zoomLevel = (zoomLevel - 1f).coerceIn(4f, 18f) }
                            ) {
                                Box(contentAlignment = Alignment.Center) { Text("−", color = InkBlack, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp) }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = CobaltPrimary.copy(alpha = 0.94f),
                                shadowElevation = 2.dp,
                                modifier = Modifier.clickable { viewLat = homeLat; viewLng = homeLng }
                            ) {
                                Text(tr("Home"), color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                            }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = SosRed.copy(alpha = 0.94f),
                                shadowElevation = 2.dp,
                                modifier = Modifier.clickable { viewLat = patientLat; viewLng = patientLng }
                            ) {
                                Text(tr("Live"), color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                            }
                        }
                    }
                }

                // Legend & Live GPS Coordinates badge
                Surface(
                    modifier = Modifier.align(Alignment.BottomStart).padding(10.dp),
                    shape = RoundedCornerShape(999.dp),
                    color = BgWhite.copy(alpha = 0.94f)
                ) {
                    Text(
                        "${tr("Home")}: ${"%.4f".format(homeLat)}, ${"%.4f".format(homeLng)} • ${tr("Live")}: ${"%.4f".format(patientLat)}, ${"%.4f".format(patientLng)}",
                        color = InkBlack,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
            Surface(
                modifier = Modifier.align(Alignment.TopStart).padding(10.dp),
                shape = RoundedCornerShape(999.dp),
                color = BgWhite.copy(alpha = 0.92f)
            ) {
                Text(
                    if (showRouteHome) "${tr("Safe Return Route")} • ${radiusMeters.toInt()}m" else "${tr("Drag & Pinch Map")} • ${radiusMeters.toInt()}m",
                    color = InkBlack,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }
        OutlinedButton(
            onClick = {
                val uri = Uri.parse("google.navigation:q=$homeLat,$homeLng&mode=w")
                val mapIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                    setPackage("com.google.android.apps.maps")
                }
                try {
                    context.startActivity(mapIntent)
                } catch (_: Exception) {
                    context.startActivity(
                        Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse("https://www.google.com/maps/dir/?api=1&destination=$homeLat,$homeLng&travelmode=walking")
                        )
                    )
                }
            },
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.Map, contentDescription = null, modifier = Modifier.size(16.dp), tint = CobaltPrimary)
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                tr(if (showRouteHome) "Open Turn-by-Turn Home Route in Google Maps" else "Open Turn-by-Turn in Google Maps"),
                color = CobaltPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            )
        }
    }
}

/**
 * Real CameraX live viewfinder with real-time ML Kit Face + Hazard Bounding Boxes,
 * OR Elder Hardware ESP32-CAM stream WebView when toggled to Hardware Camera feed.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LiveCameraWithBoxes(
    useHardwareStream: Boolean,
    useFrontCamera: Boolean = false,
    hardwareStreamUrl: String,
    boundingBoxes: List<DetectedBoundingBox>,
    hasCameraPermission: Boolean,
    onFrameAnalyzed: (Bitmap) -> Unit,
    onRequestPermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val lastAnalyzedTimeMs = remember { AtomicLong(0L) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(ViewfinderDark)
    ) {
        val boxMaxWidth = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val boxMaxHeight = constraints.maxHeight.toFloat().coerceAtLeast(1f)

        if (useHardwareStream) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        webViewClient = WebViewClient()
                        loadUrl(hardwareStreamUrl)
                    }
                },
                update = { it.loadUrl(hardwareStreamUrl) }
            )
            Surface(
                modifier = Modifier.align(Alignment.Center).padding(16.dp),
                shape = RoundedCornerShape(16.dp),
                color = Color.Black.copy(alpha = 0.55f)
            ) {
                Text(
                    "ESP32 Hardware Cam Stream\n$hardwareStreamUrl",
                    color = Color.White,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(12.dp)
                )
            }
        } else if (hasCameraPermission) {
            val previewView = remember { PreviewView(context) }

            DisposableEffect(useFrontCamera, hasCameraPermission, useHardwareStream, lifecycleOwner) {
                val analysisExecutor = Executors.newSingleThreadExecutor()
                val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
                var boundProvider: ProcessCameraProvider? = null
                var disposed = false

                cameraProviderFuture.addListener({
                    if (disposed) return@addListener
                    try {
                        val cameraProvider = cameraProviderFuture.get()
                        boundProvider = cameraProvider
                        val preview = Preview.Builder().build().also {
                            it.surfaceProvider = previewView.surfaceProvider
                        }
                        val analysis = ImageAnalysis.Builder()
                            .setTargetResolution(android.util.Size(640, 480))
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build()
                            .also { imageAnalysis ->
                                imageAnalysis.setAnalyzer(analysisExecutor) { proxy ->
                                    try {
                                        val now = System.currentTimeMillis()
                                        val prev = lastAnalyzedTimeMs.get()
                                        if (now - prev >= 450L && lastAnalyzedTimeMs.compareAndSet(prev, now)) {
                                            val bmp = proxy.toBitmap()
                                            val matrix = Matrix().apply { postRotate(proxy.imageInfo.rotationDegrees.toFloat()) }
                                            val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
                                            onFrameAnalyzed(rotated)
                                        }
                                    } catch (_: Exception) {
                                    } finally {
                                        proxy.close()
                                    }
                                }
                            }
                        val selector = if (useFrontCamera) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                        cameraProvider.unbindAll()
                        cameraProvider.bindToLifecycle(
                            lifecycleOwner,
                            selector,
                            preview,
                            analysis
                        )
                    } catch (_: Exception) {
                    }
                }, ContextCompat.getMainExecutor(context))

                onDispose {
                    disposed = true
                    runCatching { boundProvider?.unbindAll() }
                    runCatching { analysisExecutor.shutdown() }
                }
            }

            AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
        } else {
            Column(
                modifier = Modifier.fillMaxSize().clickable { onRequestPermission() }.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Default.Videocam, contentDescription = null, tint = Color.White, modifier = Modifier.size(42.dp))
                Spacer(modifier = Modifier.height(10.dp))
                Text(tr("Tap to Enable Real-Time AI Camera"), color = Color.White, fontWeight = FontWeight.Bold)
                Text(tr("Detects registered people, dangerous road/heights & sharp objects live"), color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp)
            }
        }

        // Real-Time Bounding Box Canvas
        Canvas(modifier = Modifier.fillMaxSize()) {
            boundingBoxes.forEach { box ->
                val left = box.leftRatio * size.width
                val top = box.topRatio * size.height
                val w = ((box.rightRatio - box.leftRatio) * size.width).coerceAtLeast(48f)
                val h = ((box.bottomRatio - box.topRatio) * size.height).coerceAtLeast(48f)
                val color = if (box.isHazard) SosRed else Color(0xFF22C55E)
                drawRect(
                    color = color,
                    topLeft = Offset(left, top),
                    size = Size(w, h),
                    style = Stroke(width = 7f)
                )
            }
        }

        // Floating Labels Positioned Directly On Top Of Each Detected Bounding Box!
        boundingBoxes.forEach { box ->
            val xPx = (box.leftRatio * boxMaxWidth).toInt().coerceIn(8, (boxMaxWidth - 180f).toInt().coerceAtLeast(8))
            val yPx = (box.topRatio * boxMaxHeight - 36f).toInt().coerceIn(8, (boxMaxHeight - 48f).toInt().coerceAtLeast(8))
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = if (box.isHazard) SosRed else GreenSafe,
                modifier = Modifier.offset { androidx.compose.ui.unit.IntOffset(xPx, yPx) }
            ) {
                Text(
                    "${tr(box.label)} • ${(box.confidence * 100).toInt()}%",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}
