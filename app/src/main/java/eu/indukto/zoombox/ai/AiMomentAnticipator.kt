package eu.indukto.zoombox.ai

import android.graphics.Bitmap
import android.graphics.Color
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * Predictive Auto-Shutter readiness status (TerasFrame v4.5.0: Motion + Face/Blink/Smile).
 */
data class AiMomentStatus(
    val isPeakMoment: Boolean = false,
    val isPathClear: Boolean = true,
    val motionDelta: Float = 0f,
    val isBlinking: Boolean = false,
    val isPeakSmile: Boolean = false,
    val leadRoomDir: Int = 0, // -1 looking left, +1 looking right, 0 facing camera
    val statusId: String = "",
    val statusEn: String = ""
)

/**
 * On-device Predictive Moment Anticipator (v4.5.0).
 * Combines central ROI passerby motion detection with lightweight ML Kit Face Detection
 * (eye-open blink guard, peak smile detection, and head-yaw lead-room direction) so
 * Auto-Shutter fires at the decisive crisp moment without catching closed eyes.
 */
class AiMomentAnticipator {
    private var prevLumaGrid: FloatArray? = null
    private var cleanStreak: Int = 0
    private var tickCount: Int = 0
    private var cachedBlink: Boolean = false
    private var cachedSmile: Boolean = false
    private var cachedLeadDir: Int = 0

    @Volatile
    private var faceDetector: FaceDetector? = null

    private fun getOrCreateFaceDetector(): FaceDetector? {
        faceDetector?.let { return it }
        return runCatching {
            val opts = FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
                .setMinFaceSize(0.12f)
                .build()
            FaceDetection.getClient(opts).also { faceDetector = it }
        }.getOrNull()
    }

    fun reset() {
        prevLumaGrid = null
        cleanStreak = 0
        tickCount = 0
        cachedBlink = false
        cachedSmile = false
        cachedLeadDir = 0
    }

    fun evaluateFrame(
        bitmap: Bitmap,
        isHandSteady: Boolean,
        isIndonesian: Boolean
    ): AiMomentStatus {
        if (bitmap.isRecycled || bitmap.width < 32 || bitmap.height < 32) {
            return AiMomentStatus(isPeakMoment = isHandSteady, isPathClear = true)
        }
        val gw = 32
        val gh = 32
        val scaled = runCatching { Bitmap.createScaledBitmap(bitmap, gw, gh, true) }.getOrNull()
            ?: return AiMomentStatus(isPeakMoment = isHandSteady, isPathClear = true)
        try {
            val pixels = IntArray(gw * gh)
            scaled.getPixels(pixels, 0, gw, 0, 0, gw, gh)
            val curGrid = FloatArray(gw * gh)
            for (i in pixels.indices) {
                val p = pixels[i]
                curGrid[i] = (0.299f * Color.red(p) + 0.587f * Color.green(p) + 0.114f * Color.blue(p)) / 255f
            }

            val prev = prevLumaGrid
            prevLumaGrid = curGrid
            if (prev == null || prev.size != curGrid.size) {
                return AiMomentStatus(
                    isPeakMoment = false,
                    isPathClear = true,
                    motionDelta = 0f,
                    statusId = "Membaca momen...",
                    statusEn = "Reading moment..."
                )
            }

            // Evaluate central 60% ROI for passerby / subject motion spikes
            var diffSum = 0f
            var cnt = 0
            for (y in 6 until 26) {
                for (x in 6 until 26) {
                    val idx = y * gw + x
                    diffSum += abs(curGrid[idx] - prev[idx])
                    cnt++
                }
            }
            val meanDelta = if (cnt > 0) diffSum / cnt else 0f
            val pathClear = meanDelta <= 0.065f

            // Run lightweight ML Kit Face classification every 2nd tick (max 45ms budget)
            tickCount++
            if (pathClear && tickCount % 2 == 0) {
                runCatching {
                    val det = getOrCreateFaceDetector()
                    if (det != null) {
                        val faces = Tasks.await(det.process(InputImage.fromBitmap(bitmap, 0)), 45L, TimeUnit.MILLISECONDS)
                        val mainFace = faces.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }
                        if (mainFace != null) {
                            val leftOpen = mainFace.leftEyeOpenProbability ?: 1f
                            val rightOpen = mainFace.rightEyeOpenProbability ?: 1f
                            val smileProb = mainFace.smilingProbability ?: 0f
                            val yaw = mainFace.headEulerAngleY
                            cachedBlink = (leftOpen < 0.35f && rightOpen < 0.35f)
                            cachedSmile = smileProb >= 0.72f
                            cachedLeadDir = when {
                                yaw > 16f -> -1
                                yaw < -16f -> 1
                                else -> 0
                            }
                        } else {
                            cachedBlink = false
                            cachedSmile = false
                            cachedLeadDir = 0
                        }
                    }
                }
            }

            if (pathClear && isHandSteady && !cachedBlink) {
                cleanStreak = (cleanStreak + 1).coerceAtMost(10)
            } else {
                cleanStreak = 0
            }

            val isPeak = isHandSteady && pathClear && !cachedBlink && (cleanStreak >= 2 || cachedSmile)
            val statusId = when {
                !pathClear -> "⏳ Ada gerakan melintas — menunggu bersih..."
                cachedBlink -> "👀 Subjek berkedip — menahan jepretan..."
                !isHandSteady -> "✋ Tahan stabil untuk jepret..."
                isPeak && cachedSmile -> "✨ Senyum pas — menjepret!"
                isPeak -> "✨ Momen pas — menjepret!"
                else -> "🎯 Mengunci momen..."
            }
            val statusEn = when {
                !pathClear -> "⏳ Motion crossing frame — waiting..."
                cachedBlink -> "👀 Subject blinking — holding shutter..."
                !isHandSteady -> "✋ Hold steady to capture..."
                isPeak && cachedSmile -> "✨ Peak smile — capturing!"
                isPeak -> "✨ Peak moment — capturing!"
                else -> "🎯 Locking moment..."
            }
            return AiMomentStatus(
                isPeakMoment = isPeak,
                isPathClear = pathClear,
                motionDelta = meanDelta,
                isBlinking = cachedBlink,
                isPeakSmile = cachedSmile,
                leadRoomDir = cachedLeadDir,
                statusId = statusId,
                statusEn = statusEn
            )
        } finally {
            if (scaled !== bitmap) runCatching { scaled.recycle() }
        }
    }
}
