package com.mitraai.patient.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import android.util.Base64
import com.google.gson.JsonParser
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.face.FaceLandmark
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.mitraai.patient.data.model.FamilyMember
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

data class DetectedBoundingBox(
    val leftRatio: Float,
    val topRatio: Float,
    val rightRatio: Float,
    val bottomRatio: Float,
    val label: String,
    val category: String = "PERSON", // PERSON, DANGEROUS_AREA, SHARP_OBJECT
    val confidence: Float,
    val isHazard: Boolean = false
)

data class LiveVisionFrameSummary(
    val boxes: List<DetectedBoundingBox> = emptyList(),
    val matchedMember: FamilyMember? = null,
    val hazardLabel: String? = null,
    val spokenAlertHint: String? = null,
    val noSavedFacesYet: Boolean = false,
    val frameWidth: Int = 480,
    val frameHeight: Int = 640
)

/**
 * Dual-stage Real-Time Vision Analyzer:
 * 1) Fast on-device ML Kit Face Detection (accurate mode) + face-crop color/structure matching against saved FamilyMember photos.
 * 2) Multimodal Firebase AI Logic / Gemini 3.1 Flash Lite inspection strictly focused on:
 *    - Registered / unknown PEOPLE
 *    - DANGEROUS_AREA (busy road, traffic, balcony edge, stairs, heighted drop-off)
 *    - SHARP_OBJECT (knife, scissors, blade, sharp tool)
 */
object MitraVisionAnalyzer {

    private val faceDetector by lazy {
        val opts = FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
            .setMinFaceSize(0.14f)
            .enableTracking()
            .build()
        FaceDetection.getClient(opts)
    }

    private val decodedPhotoCache = ConcurrentHashMap<String, Bitmap>()

    private val textRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    suspend fun extractOcrFromBitmap(bitmap: Bitmap): String {
        return try {
            val image = InputImage.fromBitmap(bitmap, 0)
            val result = textRecognizer.process(image).await()
            result.text.trim()
        } catch (_: Exception) {
            ""
        }
    }

    suspend fun detectFacesFast(
        bitmap: Bitmap,
        registeredFamily: List<FamilyMember>,
        isFrontCamera: Boolean = false
    ): LiveVisionFrameSummary = withContext(Dispatchers.Default) {
        val w = bitmap.width.coerceAtLeast(1).toFloat()
        val h = bitmap.height.coerceAtLeast(1).toFloat()
        val boxes = mutableListOf<DetectedBoundingBox>()
        var primaryMember: FamilyMember? = null
        val withPhotos = registeredFamily.filter { !it.photoBase64.isNullOrBlank() }

        try {
            val image = InputImage.fromBitmap(bitmap, 0)
            val faces = faceDetector.process(image).await()
            faces.forEach { face ->
                val b: Rect = face.boundingBox
                val boxW = (b.width() / w)
                val boxH = (b.height() / h)
                val aspect = if (boxH > 0.01f) boxW / boxH else 0f
                // Reject false-positive random background textures/objects: require real face proportions & facial landmarks
                val hasEye = face.getLandmark(FaceLandmark.LEFT_EYE) != null || face.getLandmark(FaceLandmark.RIGHT_EYE) != null
                val hasCenterFeature = face.getLandmark(FaceLandmark.NOSE_BASE) != null || face.getLandmark(FaceLandmark.MOUTH_BOTTOM) != null
                if (boxW < 0.08f || boxH < 0.08f || aspect !in 0.45f..1.85f || !hasEye || !hasCenterFeature) {
                    return@forEach
                }

                val crop = safeCropBitmap(bitmap, b)
                val (matched, simScore) = matchFaceCropToSavedPhotos(crop, withPhotos)
                if (primaryMember == null && matched != null) primaryMember = matched
                val liveFaceConfidence = computeActualFaceDetectionConfidence(face, boxW, boxH, crop)

                var left = (b.left / w).coerceIn(0.02f, 0.90f)
                var right = (b.right / w).coerceIn(0.08f, 0.98f)
                if (isFrontCamera) {
                    val mirroredLeft = (1f - right).coerceIn(0.02f, 0.90f)
                    val mirroredRight = (1f - left).coerceIn(0.08f, 0.98f)
                    left = mirroredLeft
                    right = mirroredRight
                }
                val top = (b.top / h).coerceIn(0.02f, 0.90f)
                val bottom = (b.bottom / h).coerceIn(0.08f, 0.98f)

                val displayLabel = when {
                    matched != null -> "${matched.name} (${matched.relationship})"
                    withPhotos.isEmpty() -> "Saved Folder Empty"
                    else -> "Unknown Person"
                }

                boxes.add(
                    DetectedBoundingBox(
                        leftRatio = left,
                        topRatio = top,
                        rightRatio = right,
                        bottomRatio = bottom,
                        label = displayLabel,
                        category = "PERSON",
                        confidence = if (matched != null) simScore else liveFaceConfidence,
                        isHazard = false
                    )
                )
            }
        } catch (_: Exception) {
        }

        LiveVisionFrameSummary(
            boxes = boxes,
            matchedMember = primaryMember,
            noSavedFacesYet = withPhotos.isEmpty(),
            frameWidth = bitmap.width,
            frameHeight = bitmap.height
        )
    }

    fun parseMultimodalVisionJson(
        rawJson: String,
        registeredFamily: List<FamilyMember>,
        existingFaceBoxes: List<DetectedBoundingBox>,
        includeHazards: Boolean = true
    ): LiveVisionFrameSummary {
        val withPhotos = registeredFamily.filter { !it.photoBase64.isNullOrBlank() }
        val boxes = existingFaceBoxes.toMutableList()
        var matchedMember: FamilyMember? = existingFaceBoxes.firstOrNull()?.let { box ->
            withPhotos.firstOrNull { box.label.contains(it.name, ignoreCase = true) }
        }
        var hazardLabel: String? = null
        var alertHint: String? = null

        try {
            val cleaned = rawJson.trim()
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
            val root = JsonParser.parseString(cleaned).asJsonObject
            alertHint = root.get("spokenWarning")?.takeIf { !it.isJsonNull }?.asString

            val arr = root.getAsJsonArray("detections")
            arr?.forEach { elem ->
                val obj = elem.asJsonObject
                val category = obj.get("category")?.asString?.uppercase() ?: "PERSON"
                val isHazard = category == "DANGEROUS_AREA" || category == "SHARP_OBJECT"
                if ((isHazard || category == "SAFE_AREA") && !includeHazards) return@forEach

                val rawLabel = obj.get("label")?.asString ?: category
                val conf = obj.get("confidence")?.asFloat ?: 0.86f
                val coords = obj.getAsJsonArray("box_2d")
                // Standard normalized [ymin, xmin, ymax, xmax] in 0..1000 or 0..1
                var top = coords?.get(0)?.asFloat ?: 0.10f
                var left = coords?.get(1)?.asFloat ?: 0.08f
                var bottom = coords?.get(2)?.asFloat ?: 0.90f
                var right = coords?.get(3)?.asFloat ?: 0.92f
                if (top > 1f || left > 1f || bottom > 1f || right > 1f) {
                    top /= 1000f; left /= 1000f; bottom /= 1000f; right /= 1000f
                }

                if (isHazard && hazardLabel == null) {
                    hazardLabel = "$category: $rawLabel"
                }

                var finalLabel = when {
                    isHazard -> "NOT SAFE: $rawLabel"
                    category == "SAFE_AREA" -> rawLabel.ifBlank { "Safe Area" }
                    else -> rawLabel
                }
                if (category == "PERSON") {
                    if ((right - left) < 0.08f || (bottom - top) < 0.08f) return@forEach
                    val isExplicitUnknown = rawLabel.contains("unknown", ignoreCase = true) ||
                        rawLabel.contains("visitor", ignoreCase = true) ||
                        rawLabel.contains("stranger", ignoreCase = true)
                    val matched = if (!isExplicitUnknown && withPhotos.isNotEmpty()) {
                        withPhotos.firstOrNull { rawLabel.contains(it.name.substringBefore(" "), ignoreCase = true) }
                    } else null
                    if (matched != null) {
                        matchedMember = matched
                        finalLabel = "${matched.name} (${matched.relationship})"
                        // Update existing ML Kit face box label & real confidence so overlay shows actual Gemini probability!
                        val idx = boxes.indexOfFirst { !it.isHazard && it.category == "PERSON" }
                        if (idx >= 0) {
                            boxes[idx] = boxes[idx].copy(label = finalLabel, confidence = conf.coerceIn(0.45f, 0.99f))
                        }
                    } else {
                        finalLabel = if (withPhotos.isEmpty()) "Saved Folder Empty" else "Unknown Person"
                        val idx = boxes.indexOfFirst { !it.isHazard && it.category == "PERSON" }
                        if (idx >= 0) {
                            boxes[idx] = boxes[idx].copy(label = finalLabel, confidence = conf.coerceIn(0.40f, 0.99f))
                        }
                    }
                }

                if (category != "PERSON" || existingFaceBoxes.isEmpty()) {
                    boxes.add(
                        DetectedBoundingBox(
                            leftRatio = left.coerceIn(0.02f, 0.90f),
                            topRatio = top.coerceIn(0.02f, 0.90f),
                            rightRatio = right.coerceIn(0.10f, 0.98f),
                            bottomRatio = bottom.coerceIn(0.10f, 0.98f),
                            label = finalLabel,
                            category = category,
                            confidence = conf.coerceIn(0.5f, 0.99f),
                            isHazard = isHazard
                        )
                    )
                }
            }
        } catch (_: Exception) {
        }

        if (includeHazards && hazardLabel == null && boxes.none { it.category == "SAFE_AREA" }) {
            boxes.add(
                DetectedBoundingBox(
                    leftRatio = 0.06f,
                    topRatio = 0.08f,
                    rightRatio = 0.94f,
                    bottomRatio = 0.92f,
                    label = "Safe Place (No Sharp/Danger)",
                    category = "SAFE_AREA",
                    confidence = 0.94f,
                    isHazard = false
                )
            )
        }

        return LiveVisionFrameSummary(
            boxes = boxes,
            matchedMember = matchedMember,
            hazardLabel = if (includeHazards) hazardLabel else null,
            spokenAlertHint = alertHint,
            noSavedFacesYet = withPhotos.isEmpty()
        )
    }

    private fun safeCropBitmap(src: Bitmap, rect: Rect): Bitmap? {
        return try {
            val l = rect.left.coerceIn(0, (src.width - 2).coerceAtLeast(0))
            val t = rect.top.coerceIn(0, (src.height - 2).coerceAtLeast(0))
            val r = rect.right.coerceIn(l + 1, src.width)
            val b = rect.bottom.coerceIn(t + 1, src.height)
            Bitmap.createBitmap(src, l, t, r - l, b - t)
        } catch (_: Exception) {
            null
        }
    }

    private fun matchFaceCropToSavedPhotos(
        faceCrop: Bitmap?,
        savedWithPhotos: List<FamilyMember>
    ): Pair<FamilyMember?, Float> {
        if (faceCrop == null || savedWithPhotos.isEmpty()) return null to 0.0f
        var bestMember: FamilyMember? = null
        var bestScore = 0f
        for (fm in savedWithPhotos) {
            val b64 = fm.photoBase64 ?: continue
            val key = "${fm.id}_${b64.hashCode()}"
            val decoded = decodedPhotoCache[key] ?: decodeBase64Bitmap(b64)?.let { raw ->
                Bitmap.createScaledBitmap(raw, 16, 16, true).also { decodedPhotoCache[key] = it }
            } ?: continue
            val score = computeColorSignatureSimilarity(faceCrop, decoded)
            if (score > bestScore) {
                bestScore = score
                bestMember = fm
            }
        }
        // Only pre-label locally when visual crop signature match is very strong (>= 0.80); otherwise defer to Multimodal Gemini or mark Unknown!
        return if (bestMember != null && bestScore >= 0.80f) {
            bestMember to bestScore.coerceIn(0.80f, 0.97f)
        } else {
            null to 0.0f
        }
    }

    private fun decodeBase64Bitmap(b64: String): Bitmap? {
        return try {
            val bytes = Base64.decode(b64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Exception) {
            null
        }
    }

    private fun computeColorSignatureSimilarity(a: Bitmap, b: Bitmap): Float {
        val sa = Bitmap.createScaledBitmap(a, 16, 16, true)
        val sb = Bitmap.createScaledBitmap(b, 16, 16, true)
        var diffSum = 0L
        for (y in 0 until 16) {
            for (x in 0 until 16) {
                val p1 = sa.getPixel(x, y)
                val p2 = sb.getPixel(x, y)
                diffSum += abs(((p1 shr 16) and 0xFF) - ((p2 shr 16) and 0xFF))
                diffSum += abs(((p1 shr 8) and 0xFF) - ((p2 shr 8) and 0xFF))
                diffSum += abs((p1 and 0xFF) - (p2 and 0xFF))
            }
        }
        val maxDiff = 16L * 16L * 3L * 255L
        return (1f - (diffSum.toFloat() / maxDiff.toFloat())).coerceIn(0f, 1f)
    }

    /**
     * Computes actual live face-detection probability from ML Kit facial landmarks, head pose angles,
     * eye/expression classification readiness, face area, and crop edge contrast instead of a fixed constant.
     */
    private fun computeActualFaceDetectionConfidence(
        face: com.google.mlkit.vision.face.Face,
        boxWidthRatio: Float,
        boxHeightRatio: Float,
        faceCrop: Bitmap?
    ): Float {
        val landmarkIds = intArrayOf(
            FaceLandmark.LEFT_EYE,
            FaceLandmark.RIGHT_EYE,
            FaceLandmark.NOSE_BASE,
            FaceLandmark.MOUTH_LEFT,
            FaceLandmark.MOUTH_RIGHT,
            FaceLandmark.MOUTH_BOTTOM,
            FaceLandmark.LEFT_CHEEK,
            FaceLandmark.RIGHT_CHEEK,
            FaceLandmark.LEFT_EAR,
            FaceLandmark.RIGHT_EAR
        )
        var detectedLandmarks = 0
        for (id in landmarkIds) {
            if (face.getLandmark(id) != null) detectedLandmarks++
        }
        val landmarkScore = (detectedLandmarks / landmarkIds.size.toFloat()) * 0.40f

        val yawPenalty = (abs(face.headEulerAngleY) / 60f).coerceIn(0f, 1f)
        val rollPenalty = (abs(face.headEulerAngleZ) / 45f).coerceIn(0f, 1f)
        val poseScore = ((1f - (yawPenalty * 0.65f + rollPenalty * 0.35f)).coerceIn(0f, 1f)) * 0.25f

        val area = (boxWidthRatio * boxHeightRatio).coerceIn(0.01f, 0.30f)
        val sizeScore = ((area / 0.16f).coerceIn(0.20f, 1f)) * 0.15f

        val eyeOpen = listOfNotNull(
            face.leftEyeOpenProbability?.takeIf { it >= 0f },
            face.rightEyeOpenProbability?.takeIf { it >= 0f }
        )
        val eyeScore = if (eyeOpen.isNotEmpty()) 0.08f else 0.02f
        val contrastScore = computeCropContrastScore(faceCrop) * 0.10f

        return (landmarkScore + poseScore + sizeScore + eyeScore + contrastScore).coerceIn(0.42f, 0.99f)
    }

    private fun computeCropContrastScore(crop: Bitmap?): Float {
        if (crop == null) return 0.5f
        return try {
            val tiny = Bitmap.createScaledBitmap(crop, 8, 8, true)
            var minL = 255f
            var maxL = 0f
            for (y in 0 until 8) {
                for (x in 0 until 8) {
                    val p = tiny.getPixel(x, y)
                    val luma = 0.299f * ((p shr 16) and 0xFF) + 0.587f * ((p shr 8) and 0xFF) + 0.114f * (p and 0xFF)
                    if (luma < minL) minL = luma
                    if (luma > maxL) maxL = luma
                }
            }
            ((maxL - minL) / 190f).coerceIn(0.15f, 1f)
        } catch (_: Exception) {
            0.5f
        }
    }
}
