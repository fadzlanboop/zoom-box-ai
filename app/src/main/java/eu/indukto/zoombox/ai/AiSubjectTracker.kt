package eu.indukto.zoombox.ai

import android.content.Context
import android.graphics.Bitmap
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.objects.DetectedObject
import com.google.mlkit.vision.objects.ObjectDetection
import com.google.mlkit.vision.objects.ObjectDetector
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Triple-Engine Real-Time Subject Tracker + Kalman Filter & ByteTrack (v3.8.0).
 *
 * Architecture:
 *  1. Motion Brain — 2D Constant-Velocity Kalman Filter + ByteTrack Two-Stage Association:
 *     Predicts subject trajectory & scale across frames, recovers low-confidence detections during
 *     fast motion blur, and smoothly coasts through brief occlusions (poles/trees).
 *  2. Primary Engine A — YOLO11n INT8 (LiteRT + XNNPACK, 4.4 MB offline bundled):
 *     High-resolution 640x640 detector ideal for distant/fast-moving people, motorcycles, cars,
 *     animals, and sports subjects.
 *  3. Primary Engine B — Google ML Kit Object Detection & Tracking (STREAM_MODE, offline bundled):
 *     Class-agnostic fallback for general objects outside COCO 80 classes (monuments, fans,
 *     headlights, gates, buildings, props) with persistent `trackingId`.
 *  4. Fallback Engine C — 8x8 Center-Weighted Spatial RGB + 16-bin HSV Visual Tracker:
 *     Takes over seamlessly for non-object scenes (clouds, sky, horizon, textures).
 */
class AiSubjectTracker(context: Context? = null) {
    private val appContext: Context? = context?.applicationContext
    private val kalman = KalmanByteTracker()

    private var templateR: FloatArray? = null
    private var templateG: FloatArray? = null
    private var templateB: FloatArray? = null
    private var templateHist: FloatArray? = null
    private var initialBoxW: Float = 0.22f
    private var initialBoxH: Float = 0.28f
    private var boxW: Float = 0.22f
    private var boxH: Float = 0.28f
    private var currentScale: Float = 1.0f
    private var lastX: Float = 0.5f
    private var lastY: Float = 0.5f

    // Lazy background neural engines (never block Main thread)
    @Volatile
    private var yoloDetector: Yolo11LiteRtDetector? = null
    @Volatile
    private var yoloDisabled: Boolean = false

    @Volatile
    private var mlDetector: ObjectDetector? = null
    @Volatile
    private var mlDisabled: Boolean = false

    companion object {
        private const val SMALL_W = 96
        private const val SMALL_H = 128
        private const val GRID = 8
        private const val SAMPLE_COUNT = GRID * GRID
        private const val HIST_BINS = 16
        private const val MLKIT_TIMEOUT_MS = 110L
        private const val MAX_COAST_FRAMES = 4
    }

    private fun getOrCreateYolo(): Yolo11LiteRtDetector? {
        if (yoloDisabled) return null
        val ctx = appContext ?: return null
        yoloDetector?.let { return it }
        return try {
            val det = Yolo11LiteRtDetector(ctx)
            yoloDetector = det
            det
        } catch (_: Throwable) {
            yoloDisabled = true
            null
        }
    }

    private fun getOrCreateMlKit(): ObjectDetector? {
        if (mlDisabled) return null
        mlDetector?.let { return it }
        return try {
            val options = ObjectDetectorOptions.Builder()
                .setDetectorMode(ObjectDetectorOptions.STREAM_MODE)
                .enableMultipleObjects()
                .build()
            val det = ObjectDetection.getClient(options)
            mlDetector = det
            det
        } catch (_: Throwable) {
            mlDisabled = true
            null
        }
    }

    private fun toSmallPixels(frame: Bitmap): IntArray? {
        if (frame.isRecycled || frame.width < 16 || frame.height < 16) return null
        val small = try {
            Bitmap.createScaledBitmap(frame, SMALL_W, SMALL_H, false)
        } catch (_: Exception) {
            return null
        }
        val pixels = IntArray(SMALL_W * SMALL_H)
        small.getPixels(pixels, 0, SMALL_W, 0, 0, SMALL_W, SMALL_H)
        if (small !== frame) small.recycle()
        return pixels
    }

    fun initialize(frame: Bitmap, box: AiNormalizedBox) {
        val pixels = toSmallPixels(frame) ?: return
        val clamped = box.clamped()
        initialBoxW = clamped.width.coerceIn(0.12f, 0.70f)
        initialBoxH = clamped.height.coerceIn(0.12f, 0.72f)
        boxW = initialBoxW
        boxH = initialBoxH
        currentScale = 1.0f
        lastX = clamped.centerX
        lastY = clamped.centerY
        kalman.initialize(clamped)

        val rArr = FloatArray(SAMPLE_COUNT)
        val gArr = FloatArray(SAMPLE_COUNT)
        val bArr = FloatArray(SAMPLE_COUNT)
        val hist = FloatArray(HIST_BINS)
        extractDescriptor(pixels, lastX, lastY, boxW, boxH, rArr, gArr, bArr, hist)
        templateR = rArr
        templateG = gArr
        templateB = bArr
        templateHist = hist
    }

    fun reset() {
        templateR = null
        templateG = null
        templateB = null
        templateHist = null
        currentScale = 1.0f
        kalman.reset()
    }

    fun close() {
        runCatching { yoloDetector?.close() }
        yoloDetector = null
        runCatching { mlDetector?.close() }
        mlDetector = null
    }

    data class TrackResult(
        val centerX: Float,
        val centerY: Float,
        val confidence: Float,
        val scaleRatio: Float = 1.0f,
        val boxWidth: Float = 0.22f,
        val boxHeight: Float = 0.28f
    )

    fun track(frame: Bitmap): TrackResult? {
        val tR = templateR ?: return null
        val tG = templateG ?: return null
        val tB = templateB ?: return null
        val tH = templateHist ?: return null
        if (frame.isRecycled || frame.width < 16 || frame.height < 16) return null

        val nowNs = System.nanoTime()
        // Step 1: Kalman constant-velocity prediction before reading sensors
        val predicted = kalman.predict(nowNs)
        lastX = predicted.centerX
        lastY = predicted.centerY
        boxW = predicted.width
        boxH = predicted.height

        val smallPx = toSmallPixels(frame)
        val candR = FloatArray(SAMPLE_COUNT)
        val candG = FloatArray(SAMPLE_COUNT)
        val candB = FloatArray(SAMPLE_COUNT)
        val candH = FloatArray(HIST_BINS)

        val colorBonusFn: (KalmanByteTracker.Detection) -> Float = { det ->
            if (smallPx != null) {
                extractDescriptor(smallPx, det.centerX, det.centerY, det.width, det.height, candR, candG, candB, candH)
                val err = descriptorDist(tR, tG, tB, tH, candR, candG, candB, candH)
                (0.32f - err).coerceIn(-0.22f, 0.32f)
            } else {
                0f
            }
        }

        // ── ENGINE 1: YOLO11n INT8 (LiteRT) + ByteTrack Two-Stage Association ──
        val yoloDets = getOrCreateYolo()?.detect(frame).orEmpty()
        val yoloMatch = if (yoloDets.isNotEmpty()) {
            kalman.matchByteTrack(yoloDets, colorBonusFn)
        } else null

        if (yoloMatch != null) {
            return applyMatchedDetection(yoloMatch, smallPx, tR, tG, tB, tH, candR, candG, candB, candH, nowNs)
        }

        // ── ENGINE 2: Google ML Kit STREAM_MODE (class-agnostic objects) + ByteTrack ──
        val mlDets = detectMlKit(frame)
        val mlMatch = if (mlDets.isNotEmpty()) {
            kalman.matchByteTrack(mlDets, colorBonusFn)
        } else null

        if (mlMatch != null) {
            return applyMatchedDetection(mlMatch, smallPx, tR, tG, tB, tH, candR, candG, candB, candH, nowNs)
        }

        // ── ENGINE 3: Visual 8x8 RGB + 16-bin HSV Fallback (sky/clouds/textures) ──
        val visualMatch = if (smallPx != null) {
            trackVisualPatch(smallPx, tR, tG, tB, tH, candR, candG, candB, candH)
        } else null

        if (visualMatch != null) {
            return applyMatchedDetection(visualMatch, smallPx, tR, tG, tB, tH, candR, candG, candB, candH, nowNs)
        }

        // ── OCCLUSION COASTING: smoothly follow Kalman velocity for up to 4 frames ──
        val coasted = kalman.recordMiss()
        if (coasted.missedFrames <= MAX_COAST_FRAMES) {
            lastX = coasted.centerX
            lastY = coasted.centerY
            boxW = coasted.width
            boxH = coasted.height
            updateScaleRatio()
            val coastConf = (0.72f - coasted.missedFrames * 0.12f).coerceIn(0.25f, 0.72f)
            return TrackResult(lastX, lastY, coastConf, currentScale, boxW, boxH)
        }
        return null
    }

    private fun applyMatchedDetection(
        det: KalmanByteTracker.Detection,
        smallPx: IntArray?,
        tR: FloatArray,
        tG: FloatArray,
        tB: FloatArray,
        tH: FloatArray,
        candR: FloatArray,
        candG: FloatArray,
        candB: FloatArray,
        candH: FloatArray,
        nowNs: Long
    ): TrackResult {
        val state = kalman.update(det, nowNs)
        lastX = state.centerX
        lastY = state.centerY
        boxW = state.width.coerceIn(0.12f, 0.82f)
        boxH = state.height.coerceIn(0.12f, 0.84f)
        updateScaleRatio()

        // Gentle template refresh on high-confidence neural locks so appearance adapts to lighting
        if (smallPx != null && det.source != KalmanByteTracker.Source.VISUAL && det.score >= 0.45f) {
            extractDescriptor(smallPx, lastX, lastY, boxW, boxH, candR, candG, candB, candH)
            for (i in 0 until SAMPLE_COUNT) {
                tR[i] = tR[i] * 0.94f + candR[i] * 0.06f
                tG[i] = tG[i] * 0.94f + candG[i] * 0.06f
                tB[i] = tB[i] * 0.94f + candB[i] * 0.06f
            }
            for (i in 0 until HIST_BINS) {
                tH[i] = tH[i] * 0.94f + candH[i] * 0.06f
            }
        }

        val conf = when (det.source) {
            KalmanByteTracker.Source.YOLO -> (0.78f + det.score * 0.20f).coerceIn(0.70f, 0.98f)
            KalmanByteTracker.Source.MLKIT -> 0.92f
            KalmanByteTracker.Source.VISUAL -> det.score.coerceIn(0.35f, 0.85f)
        }
        return TrackResult(lastX, lastY, conf, currentScale, boxW, boxH)
    }

    private fun updateScaleRatio() {
        val initSpan = max(initialBoxW, initialBoxH).coerceAtLeast(0.12f)
        val curSpan = max(boxW, boxH)
        val rawScale = (curSpan / initSpan).coerceIn(0.45f, 3.20f)
        currentScale = (currentScale * 0.65f + rawScale * 0.35f).coerceIn(0.45f, 3.20f)
    }

    private fun detectMlKit(frame: Bitmap): List<KalmanByteTracker.Detection> {
        val detector = getOrCreateMlKit() ?: return emptyList()
        val detected: List<DetectedObject> = try {
            val image = InputImage.fromBitmap(frame, 0)
            Tasks.await(detector.process(image), MLKIT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        } catch (_: Throwable) {
            return emptyList()
        }
        if (detected.isEmpty()) return emptyList()
        val fw = frame.width.coerceAtLeast(1).toFloat()
        val fh = frame.height.coerceAtLeast(1).toFloat()
        val out = ArrayList<KalmanByteTracker.Detection>(detected.size)
        for (obj in detected) {
            val r = obj.boundingBox
            val nL = (r.left / fw).coerceIn(0.01f, 0.97f)
            val nT = (r.top / fh).coerceIn(0.01f, 0.97f)
            val nR = (r.right / fw).coerceIn(0.03f, 0.99f)
            val nB = (r.bottom / fh).coerceIn(0.03f, 0.99f)
            if (nR - nL < 0.04f || nB - nT < 0.04f) continue
            out.add(
                KalmanByteTracker.Detection(
                    left = nL,
                    top = nT,
                    right = nR,
                    bottom = nB,
                    score = 0.85f,
                    classId = -1,
                    trackingId = obj.trackingId,
                    source = KalmanByteTracker.Source.MLKIT
                )
            )
        }
        return out
    }

    private fun trackVisualPatch(
        pixels: IntArray,
        tR: FloatArray,
        tG: FloatArray,
        tB: FloatArray,
        tH: FloatArray,
        candR: FloatArray,
        candG: FloatArray,
        candB: FloatArray,
        candH: FloatArray
    ): KalmanByteTracker.Detection? {
        val minX = (boxW * 0.40f).coerceIn(0.06f, 0.45f)
        val maxX = (1f - minX).coerceAtLeast(minX + 0.05f)
        val minY = (boxH * 0.40f).coerceIn(0.06f, 0.45f)
        val maxY = (1f - minY).coerceAtLeast(minY + 0.05f)

        var bestX = lastX
        var bestY = lastY
        var bestErr = Float.MAX_VALUE

        // Coarse search around Kalman-predicted center
        val coarseStep = 0.06f
        for (dy in -3..3) {
            val cy = (lastY + dy * coarseStep).coerceIn(minY, maxY)
            for (dx in -3..3) {
                val cx = (lastX + dx * coarseStep).coerceIn(minX, maxX)
                extractDescriptor(pixels, cx, cy, boxW, boxH, candR, candG, candB, candH)
                val err = descriptorDist(tR, tG, tB, tH, candR, candG, candB, candH)
                val prior = (abs(dx) + abs(dy)) * 0.0028f
                if (err + prior < bestErr) {
                    bestErr = err + prior
                    bestX = cx
                    bestY = cy
                }
            }
        }

        // Fine search around best coarse hit
        val fineStep = 0.018f
        val baseX = bestX
        val baseY = bestY
        for (dy in -2..2) {
            val cy = (baseY + dy * fineStep).coerceIn(minY, maxY)
            for (dx in -2..2) {
                val cx = (baseX + dx * fineStep).coerceIn(minX, maxX)
                extractDescriptor(pixels, cx, cy, boxW, boxH, candR, candG, candB, candH)
                val err = descriptorDist(tR, tG, tB, tH, candR, candG, candB, candH)
                if (err < bestErr) {
                    bestErr = err
                    bestX = cx
                    bestY = cy
                }
            }
        }

        val confidence = (1f - bestErr / 0.45f).coerceIn(0f, 1f)
        if (confidence < 0.36f) return null

        // Multi-scale probe for distance changes on non-object scenes
        var fittedW = boxW
        var fittedH = boxH
        if (confidence >= 0.56f) {
            extractDescriptor(pixels, bestX, bestY, boxW, boxH, candR, candG, candB, candH)
            var bestScaleErr = descriptorDist(tR, tG, tB, tH, candR, candG, candB, candH)
            for (factor in floatArrayOf(0.90f, 1.12f)) {
                val candBoxW = (boxW * factor).coerceIn(0.12f, 0.80f)
                val candBoxH = (boxH * factor).coerceIn(0.12f, 0.84f)
                extractDescriptor(pixels, bestX, bestY, candBoxW, candBoxH, candR, candG, candB, candH)
                val sErr = descriptorDist(tR, tG, tB, tH, candR, candG, candB, candH)
                if (sErr < bestScaleErr - 0.012f) {
                    bestScaleErr = sErr
                    fittedW = candBoxW
                    fittedH = candBoxH
                }
            }
        }

        return KalmanByteTracker.Detection(
            left = (bestX - fittedW * 0.5f).coerceIn(0.02f, 0.96f),
            top = (bestY - fittedH * 0.5f).coerceIn(0.02f, 0.96f),
            right = (bestX + fittedW * 0.5f).coerceIn(0.04f, 0.98f),
            bottom = (bestY + fittedH * 0.5f).coerceIn(0.04f, 0.98f),
            score = confidence,
            classId = -1,
            source = KalmanByteTracker.Source.VISUAL
        )
    }

    private fun extractDescriptor(
        pixels: IntArray,
        cx: Float,
        cy: Float,
        w: Float,
        h: Float,
        outR: FloatArray,
        outG: FloatArray,
        outB: FloatArray,
        outHist: FloatArray
    ) {
        outHist.fill(0f)
        val halfW = w * 0.5f
        val halfH = h * 0.5f
        val left = cx - halfW
        val top = cy - halfH
        var idx = 0
        for (gy in 0 until GRID) {
            val fy = (top + (gy + 0.5f) * h / GRID.toFloat()).coerceIn(0f, 0.999f)
            val py = (fy * SMALL_H).toInt().coerceIn(0, SMALL_H - 1)
            val rowOff = py * SMALL_W
            for (gx in 0 until GRID) {
                val fx = (left + (gx + 0.5f) * w / GRID.toFloat()).coerceIn(0f, 0.999f)
                val px = (fx * SMALL_W).toInt().coerceIn(0, SMALL_W - 1)
                val c = pixels[rowOff + px]
                val rf = ((c shr 16) and 0xFF) / 255f
                val gf = ((c shr 8) and 0xFF) / 255f
                val bf = (c and 0xFF) / 255f
                outR[idx] = rf
                outG[idx] = gf
                outB[idx] = bf
                idx++

                val mx = max(rf, max(gf, bf))
                val mn = min(rf, min(gf, bf))
                val d = mx - mn
                if (d < 0.12f || mx < 0.12f) {
                    val bin = 12 + (mx * 4f).toInt().coerceIn(0, 3)
                    outHist[bin] += 1f
                } else {
                    var hVal = when (mx) {
                        rf -> ((gf - bf) / d) % 6f
                        gf -> (bf - rf) / d + 2f
                        else -> (rf - gf) / d + 4f
                    }
                    if (hVal < 0f) hVal += 6f
                    val bin = (hVal * 2f).toInt().coerceIn(0, 11)
                    outHist[bin] += 1f
                }
            }
        }
        val inv = 1f / SAMPLE_COUNT.toFloat()
        for (i in 0 until HIST_BINS) outHist[i] *= inv
    }

    private fun descriptorDist(
        aR: FloatArray, aG: FloatArray, aB: FloatArray, aH: FloatArray,
        bR: FloatArray, bG: FloatArray, bB: FloatArray, bH: FloatArray
    ): Float {
        var rgbSum = 0f
        var weightSum = 0f
        for (i in 0 until SAMPLE_COUNT) {
            val gx = i % GRID
            val gy = i / GRID
            val isCore = gx in 2..5 && gy in 2..5
            val w = if (isCore) 2.4f else 0.65f
            rgbSum += w * (abs(aR[i] - bR[i]) + abs(aG[i] - bG[i]) + abs(aB[i] - bB[i]))
            weightSum += w * 3f
        }
        val rgbErr = rgbSum / weightSum
        var histSum = 0f
        for (i in 0 until HIST_BINS) {
            histSum += abs(aH[i] - bH[i])
        }
        val histErr = histSum * 0.5f
        return rgbErr * 0.52f + histErr * 0.48f
    }
}
