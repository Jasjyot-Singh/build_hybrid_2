package com.mitraai.patient.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference

data class ScreenSnapshot(
    val packageName: String,
    val appLabel: String,
    val visibleTexts: List<String>,
    val clickableLabels: List<String>
)

/**
 * Pure Android Accessibility Bridge powered by Gemini Nano 4 / Hybrid AI.
 * Provides safe, standalone phone screen reading and voice-driven tap/scroll/app launch
 * without requiring Appium, ADB, or a host PC.
 */
object MitraScreenBridge {
    private var serviceRef: WeakReference<MitraAccessibilityService>? = null

    private val _serviceConnected = MutableStateFlow(false)
    val serviceConnected = _serviceConnected.asStateFlow()

    @Volatile
    var latestSnapshot: ScreenSnapshot? = null
        private set

    fun attach(service: MitraAccessibilityService) {
        serviceRef = WeakReference(service)
        _serviceConnected.value = true
    }

    fun detach() {
        serviceRef = null
        _serviceConnected.value = false
    }

    fun updateSnapshotFromService(snapshot: ScreenSnapshot) {
        latestSnapshot = snapshot
    }

    fun captureLiveScreen(): ScreenSnapshot? {
        val svc = serviceRef?.get() ?: return latestSnapshot
        val snap = svc.extractCurrentScreenSnapshot()
        if (snap != null) latestSnapshot = snap
        return snap ?: latestSnapshot
    }

    fun clickElementByVoice(targetLabel: String): Boolean {
        val svc = serviceRef?.get() ?: return false
        return svc.performClickMatching(targetLabel)
    }

    fun scrollScreen(forward: Boolean): Boolean {
        val svc = serviceRef?.get() ?: return false
        return svc.performScrollAction(forward)
    }

    fun goSystemBack(): Boolean = serviceRef?.get()?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK) ?: false

    fun goPhoneHome(): Boolean = serviceRef?.get()?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME) ?: false

    fun openAccessibilitySettings(context: Context) {
        try {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
        }
    }

    fun dialPhoneNumber(context: Context, phone: String): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun launchExternalApp(context: Context, query: String): Pair<Boolean, String> {
        val q = query.lowercase()
        val pm = context.packageManager

        val candidates: List<Pair<List<String>, String>> = listOf(
            listOf("whatsapp", "व्हाट्सएप", "वाट्सएप") to "com.whatsapp",
            listOf("youtube", "यूट्यूब", "bhajan", "music") to "com.google.android.youtube",
            listOf("maps", "google maps", "मैप्स") to "com.google.android.apps.maps",
            listOf("gmail", "email", "ईमेल") to "com.google.android.gm",
            listOf("chrome", "browser", "क्रोम") to "com.android.chrome",
            listOf("photos", "gallery", "गैलरी", "फोटो") to "com.google.android.apps.photos"
        )

        for ((keywords, pkg) in candidates) {
            if (keywords.any { q.contains(it) }) {
                val launch = pm.getLaunchIntentForPackage(pkg)
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(launch)
                    val friendly = keywords.first().replaceFirstChar { it.uppercase() }
                    return true to "Opening $friendly for you, Dadaji."
                }
            }
        }

        // Standard Android system app Intents that work across all OEMs
        val systemIntent: Pair<Intent, String>? = when {
            q.contains("settings") || q.contains("सेटिंग्स") ->
                Intent(Settings.ACTION_SETTINGS) to "Opening Phone Settings for you, Dadaji."
            q.contains("alarm") || q.contains("clock") || q.contains("अलार्म") ->
                Intent(AlarmClock.ACTION_SHOW_ALARMS) to "Opening your Alarms and Clock now, Dadaji."
            q.contains("dialer") || q.contains("phone app") || q.contains("फ़ोन डायल") ->
                Intent(Intent.ACTION_DIAL) to "Opening the Phone Dialer for you, Dadaji."
            q.contains("camera app") || q.contains("system camera") ->
                Intent(MediaStore.ACTION_IMAGE_CAPTURE) to "Opening the Phone Camera for you, Dadaji."
            else -> null
        }

        if (systemIntent != null) {
            return try {
                systemIntent.first.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(systemIntent.first)
                true to systemIntent.second
            } catch (_: Exception) {
                false to "Could not open that app on this phone."
            }
        }

        // Fuzzy search installed launcher apps by display name
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
        val resolved = runCatching { pm.queryIntentActivities(mainIntent, 0) }.getOrDefault(emptyList())
        for (ri in resolved) {
            val label = ri.loadLabel(pm).toString()
            if (label.length >= 3 && q.contains(label.lowercase())) {
                val pkgIntent = pm.getLaunchIntentForPackage(ri.activityInfo.packageName)
                if (pkgIntent != null) {
                    pkgIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(pkgIntent)
                    return true to "Opening $label for you, Dadaji."
                }
            }
        }
        return false to "Tell me the exact app name like WhatsApp, YouTube, Clock, or Settings."
    }

    /**
     * Pure testable matching helper used by Gemini Nano tool routing to select a visible UI element.
     */
    fun findBestMatchingLabel(candidates: List<String>, requestedTarget: String): String? {
        val target = requestedTarget.lowercase().trim()
        if (target.isBlank() || candidates.isEmpty()) return null
        val targetWords = target.split(Regex("\\s+")).filter { it.length >= 2 }.toSet()

        candidates.firstOrNull { it.equals(target, ignoreCase = true) }?.let { return it }
        candidates.firstOrNull { it.lowercase().contains(target) }?.let { return it }

        var bestLabel: String? = null
        var bestScore = 0
        for (cand in candidates) {
            val candWords = cand.lowercase().split(Regex("\\s+")).filter { it.length >= 2 }.toSet()
            val overlap = targetWords.count { it in candWords }
            if (overlap > bestScore) {
                bestScore = overlap
                bestLabel = cand
            }
        }
        return if (bestScore > 0) bestLabel else null
    }

    fun buildReadableScreenSummary(snapshot: ScreenSnapshot?): String {
        if (snapshot == null || snapshot.visibleTexts.isEmpty()) {
            return "Accessibility screen helper is not enabled yet. Open Elder Profile and tap Enable Cross-App Screen Helper to let me read any app on your phone."
        }
        val snippet = snapshot.visibleTexts.take(8).joinToString(". ")
        val actions = if (snapshot.clickableLabels.isNotEmpty()) {
            " Available buttons: ${snapshot.clickableLabels.take(5).joinToString(", ")}."
        } else ""
        return "Right now you are on ${snapshot.appLabel}: $snippet.$actions"
    }
}

class MitraAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        MitraScreenBridge.attach(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val root = rootInActiveWindow ?: return
        val pkg = root.packageName?.toString() ?: return
        if (pkg == packageName) return // Keep in-app navigation fast via Compose NavController
        extractCurrentScreenSnapshot()?.let { MitraScreenBridge.updateSnapshotFromService(it) }
    }

    override fun onInterrupt() {
    }

    override fun onDestroy() {
        MitraScreenBridge.detach()
        super.onDestroy()
    }

    fun extractCurrentScreenSnapshot(): ScreenSnapshot? {
        val root = rootInActiveWindow ?: return null
        val pkg = root.packageName?.toString() ?: "android"
        val appLabel = runCatching {
            val info = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(info).toString()
        }.getOrDefault(pkg.substringAfterLast("."))

        val visibleTexts = LinkedHashSet<String>()
        val clickableLabels = LinkedHashSet<String>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0

        while (queue.isNotEmpty() && visited < 220) {
            val node = queue.removeFirst()
            visited++
            val label = (node.text?.toString() ?: node.contentDescription?.toString() ?: "").trim()
            if (label.isNotBlank() && label.length <= 90) {
                if (node.isClickable) clickableLabels.add(label)
                else visibleTexts.add(label)
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }

        return ScreenSnapshot(
            packageName = pkg,
            appLabel = appLabel,
            visibleTexts = visibleTexts.take(20),
            clickableLabels = clickableLabels.take(15)
        )
    }

    fun performClickMatching(targetLabel: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val nodesWithLabel = mutableListOf<Pair<String, AccessibilityNodeInfo>>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0

        while (queue.isNotEmpty() && visited < 250) {
            val node = queue.removeFirst()
            visited++
            val label = (node.text?.toString() ?: node.contentDescription?.toString() ?: "").trim()
            if (label.isNotBlank()) {
                nodesWithLabel.add(label to node)
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }

        val bestLabel = MitraScreenBridge.findBestMatchingLabel(nodesWithLabel.map { it.first }, targetLabel)
            ?: return false
        val matchedNode = nodesWithLabel.firstOrNull { it.first == bestLabel }?.second ?: return false

        var clickable: AccessibilityNodeInfo? = matchedNode
        while (clickable != null && !clickable.isClickable) {
            clickable = clickable.parent
        }
        return clickable?.performAction(AccessibilityNodeInfo.ACTION_CLICK) ?: false
    }

    fun performScrollAction(forward: Boolean): Boolean {
        val root = rootInActiveWindow ?: return false
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        val action = if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD

        while (queue.isNotEmpty() && visited < 200) {
            val node = queue.removeFirst()
            visited++
            if (node.isScrollable) {
                return node.performAction(action)
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return false
    }
}

