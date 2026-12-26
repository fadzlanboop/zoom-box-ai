package eu.indukto.zoombox.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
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
 * Strict Anchor-Locked Triple-Engine Subject Tracker (v3.8.3).
 *
 * Keeps an IMMUTABLE origin appearance fingerprint of the exact subject selected by the user/AI
 * so the box NEVER drifts onto nearby pillars, tables, or walls.
 *  1. YOLO11n INT8 (LiteRT + XNNPACK) + Strict ByteTrack/Kalman
 *  2. Google ML Kit STREAM_MODE (strictly gated by IoU >= 0.34 & origin appearance match)
 *  3. Local Visual Patch Tracker (tight ±12% search radius around locked position)
 *  4. Hold-on-Miss: freezes rock-solid at last verified position instead of jumping to distractors.
 */
class AiSubjectTracker(context: Context? = null) {
    private val appContext: Context? = context?.applicationContext
    private val kalman = KalmanByteTracker()

    // IMMUTABLE origin appearance template — never overwritten so tracker never forgets original target
    private var originR: FloatArray? = null
    private var originG: FloatArray? = null
    private var originB: FloatArray? = null
    private var originHist: FloatArray? = null

    private var initialBoxW: Float = 0.22f
    private var initialBoxH: Float = 0.28f
    private var boxW: Float = 0.22f
    private var boxH: Float = 0.28f
    private var currentScale: Float = 1.0f
    private var prevFlowLuma: FloatArray? = null
    private var lastX: Float = 0.5f
    private var lastY: Float = 0.5f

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
        private const val MLKIT_TIMEOUT_MS = 100L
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
        initialBoxW = clamped.width.coerceIn(0.12f, 0.65f)
        initialBoxH = clamped.height.coerceIn(0.12f, 0.68f)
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
        originR = rArr
        originG = gArr
        originB = bArr
        originHist = hist

        // Seed locked YOLO class ID immediately on the initial frame so fast-pan global
        // re-acquisition knows the exact subject class (e.g. cat, person, dog, tv) from frame 0.
        val initYolo = getOrCreateYolo()?.detect(frame).orEmpty()
        var bestClass = -1
        var bestOverlap = 0f
        for (d in initYolo) {
            if (d.classId < 0 || d.score < 0.28f) continue
            val il = max(clamped.left, d.left)
            val it = max(clamped.top, d.top)
            val ir = min(clamped.right, d.right)
            val ib = min(clamped.bottom, d.bottom)
            val inter = (ir - il).coerceAtLeast(0f) * (ib - it).coerceAtLeast(0f)
            val areaA = (clamped.right - clamped.left).coerceAtLeast(0.01f) * (clamped.bottom - clamped.top).coerceAtLeast(0.01f)
            val areaB = (d.right - d.left).coerceAtLeast(0.01f) * (d.bottom - d.top).coerceAtLeast(0.01f)
            val iou = inter / (areaA + areaB - inter).coerceAtLeast(0.0001f)
            val centerInside = d.centerX in clamped.left..clamped.right && d.centerY in clamped.top..clamped.bottom
            val score = iou + (if (centerInside) 0.18f else 0f) + d.score * 0.10f
            if ((iou >= 0.18f || centerInside) && score > bestOverlap) {
                bestOverlap = score
                bestClass = d.classId
            }
        }
        if (bestClass >= 0) {
            kalman.seedLockedClass(bestClass)
        }
    }

    fun reset() {
        originR = null
        originG = null
        originB = null
        originHist = null
        currentScale = 1.0f
        kalman.reset()
        prevFlowLuma = null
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

    fun track(
        frame: Bitmap,
        gyroDx: Float = 0f,
        gyroDy: Float = 0f
    ): TrackResult? {
        val tR = originR ?: return null
        val tG = originG ?: return null
        val tB = originB ?: return null
        val tH = originHist ?: return null
        if (frame.isRecycled || frame.width < 16 || frame.height < 16) return null

        val nowNs = System.nanoTime()
        val predicted = kalman.predict(nowNs, gyroDx, gyroDy)
        lastX = predicted.centerX
        lastY = predicted.centerY
        boxW = predicted.width
        boxH = predicted.height

        val smallPx = toSmallPixels(frame) ?: return TrackResult(lastX, lastY, 0.50f, currentScale, boxW, boxH)
        val candR = FloatArray(SAMPLE_COUNT)
        val candG = FloatArray(SAMPLE_COUNT)
        val candB = FloatArray(SAMPLE_COUNT)
        val candH = FloatArray(HIST_BINS)

        // Compare every candidate strictly against the IMMUTABLE original target appearance
        val colorErrorFn: (KalmanByteTracker.Detection) -> Float = { det ->
            extractDescriptor(smallPx, det.centerX, det.centerY, det.width, det.height, candR, candG, candB, candH)
            descriptorDist(tR, tG, tB, tH, candR, candG, candB, candH)
        }

        // ── ENGINE 1: YOLO11n INT8 (LiteRT) + Strict ByteTrack ──
        val yoloDets = getOrCreateYolo()?.detect(frame).orEmpty()
        val yoloMatch = if (yoloDets.isNotEmpty()) {
            kalman.matchByteTrack(yoloDets, colorErrorFn)
        } else null
        if (yoloMatch != null) {
            return applyMatchedDetection(yoloMatch, nowNs)
        }

        // ── ENGINE 1B: Global Neural Re-Acquisition (BEFORE visual patch so box never stays stuck
        //    in a dark corner/sandal after fast panning when the real locked subject is visible again!) ──
        if (yoloDets.isNotEmpty() && (kalman.getLockedClassId() >= 0 || predicted.missedFrames >= 3)) {
            val reacquired = kalman.reacquireGlobal(yoloDets, colorErrorFn)
            if (reacquired != null) {
                val snapped = kalman.snapReacquire(reacquired, nowNs)
                lastX = snapped.centerX
                lastY = snapped.centerY
                boxW = snapped.width.coerceIn(0.12f, 0.74f)
                boxH = snapped.height.coerceIn(0.12f, 0.76f)
                updateScaleRatio()
                val conf = (0.78f + reacquired.score * 0.18f).coerceIn(0.75f, 0.96f)
                return TrackResult(lastX, lastY, conf, currentScale, boxW, boxH)
            }
        }

        // ── ENGINE 2: Local Visual Patch Tracker (tight ±12% search, rock-solid for small/still objects) ──
        // ── ENGINE 2A (v4.5.0): Sparse Optical Flow (16 corner keypoints + 5x5 SAD) ──
        // Tracks footstep translation & walking closer/farther scale changes on non-COCO objects.
        val flowRes = trackSparseOpticalFlow(smallPx, lastX, lastY, boxW, boxH, gyroDx, gyroDy)
        if (flowRes != null) {
            val (fdx, fdy, fScale) = flowRes
            val blendedScale = (1f + (fScale - 1f) * 0.35f).coerceIn(0.92f, 1.09f)
            lastX = (lastX + fdx).coerceIn(0.06f, 0.94f)
            lastY = (lastY + fdy).coerceIn(0.06f, 0.94f)
            boxW = (boxW * blendedScale).coerceIn(0.12f, 0.76f)
            boxH = (boxH * blendedScale).coerceIn(0.12f, 0.78f)
        }

        val visualMatch = trackVisualPatch(smallPx, tR, tG, tB, tH, candR, candG, candB, candH)
        if (visualMatch != null) {
            return applyMatchedDetection(visualMatch, nowNs)
        }

        // ── ENGINE 3: Google ML Kit STREAM_MODE (strictly gated for moving general objects) ──
        val mlDets = detectMlKit(frame)
        val mlMatch = if (mlDets.isNotEmpty()) {
            kalman.matchByteTrack(mlDets, colorErrorFn)
        } else null
        if (mlMatch != null) {
            return applyMatchedDetection(mlMatch, nowNs)
        }

        // ── HOLD-ON-MISS: Freeze cleanly on last verified target instead of jumping to pillars/tables ──
        val held = kalman.recordMissHold()
        lastX = held.centerX
        lastY = held.centerY
        boxW = held.width
        boxH = held.height
        return TrackResult(lastX, lastY, 0.40f, currentScale, boxW, boxH)
    }

    private fun applyMatchedDetection(
        det: KalmanByteTracker.Detection,
        nowNs: Long
    ): TrackResult {
        val state = kalman.update(det, nowNs)
        lastX = state.centerX
        lastY = state.centerY
        boxW = state.width.coerceIn(0.12f, 0.74f)
        boxH = state.height.coerceIn(0.12f, 0.76f)
        updateScaleRatio()

        val conf = when (det.source) {
            KalmanByteTracker.Source.YOLO -> (0.80f + det.score * 0.18f).coerceIn(0.76f, 0.98f)
            KalmanByteTracker.Source.MLKIT -> 0.86f
            KalmanByteTracker.Source.VISUAL -> det.score.coerceIn(0.55f, 0.90f)
        }
        return TrackResult(lastX, lastY, conf, currentScale, boxW, boxH)
    }

    private fun updateScaleRatio() {
        val initSpan = max(initialBoxW, initialBoxH).coerceAtLeast(0.12f)
        val curSpan = max(boxW, boxH)
        val rawScale = (curSpan / initSpan).coerceIn(0.50f, 2.80f)
        currentScale = (currentScale * 0.78f + rawScale * 0.22f).coerceIn(0.50f, 2.80f)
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
            if (nR - nL < 0.05f || nB - nT < 0.05f) continue
            out.add(
                KalmanByteTracker.Detection(
                    left = nL,
                    top = nT,
                    right = nR,
                    bottom = nB,
                    score = 0.78f,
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
        val minX = (boxW * 0.45f).coerceIn(0.06f, 0.45f)
        val maxX = (1f - minX).coerceAtLeast(minX + 0.05f)
        val minY = (boxH * 0.45f).coerceIn(0.06f, 0.45f)
        val maxY = (1f - minY).coerceAtLeast(minY + 0.05f)

        // First check stationary spot: if target is still right here, zero drift!
        extractDescriptor(pixels, lastX, lastY, boxW, boxH, candR, candG, candB, candH)
        val stayErr = descriptorDist(tR, tG, tB, tH, candR, candG, candB, candH)

        var bestX = lastX
        var bestY = lastY
        var bestErr = stayErr

        // Tight local coarse search (±12% around locked target — prevents jumping to distant objects)
        val coarseStep = 0.04f
        for (dy in -3..3) {
            val cy = (lastY + dy * coarseStep).coerceIn(minY, maxY)
            for (dx in -3..3) {
                if (dx == 0 && dy == 0) continue
                val cx = (lastX + dx * coarseStep).coerceIn(minX, maxX)
                extractDescriptor(pixels, cx, cy, boxW, boxH, candR, candG, candB, candH)
                val err = descriptorDist(tR, tG, tB, tH, candR, candG, candB, candH)
                val prior = (abs(dx) + abs(dy)) * 0.006f
                if (err + prior < bestErr - 0.015f) {
                    bestErr = err + prior
                    bestX = cx
                    bestY = cy
                }
            }
        }

        // Fine search around best hit
        val fineStep = 0.012f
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

        val confidence = (1f - bestErr / 0.36f).coerceIn(0f, 1f)
        if (confidence < 0.58f) return null

        // Conservative multi-scale check (only resizes if clearly a much better match)
        var fittedW = boxW
        var fittedH = boxH
        if (confidence >= 0.65f) {
            extractDescriptor(pixels, bestX, bestY, boxW, boxH, candR, candG, candB, candH)
            var bestScaleErr = descriptorDist(tR, tG, tB, tH, candR, candG, candB, candH)
            for (factor in floatArrayOf(0.92f, 1.09f)) {
                val candBoxW = (boxW * factor).coerceIn(0.12f, 0.72f)
                val candBoxH = (boxH * factor).coerceIn(0.12f, 0.74f)
                extractDescriptor(pixels, bestX, bestY, candBoxW, candBoxH, candR, candG, candB, candH)
                val sErr = descriptorDist(tR, tG, tB, tH, candR, candG, candB, candH)
                if (sErr < bestScaleErr - 0.022f) {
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
            val w = if (isCore) 2.6f else 0.55f
            rgbSum += w * (abs(aR[i] - bR[i]) + abs(aG[i] - bG[i]) + abs(aB[i] - bB[i]))
            weightSum += w * 3f
        }
        val rgbErr = rgbSum / weightSum
        var histSum = 0f
        for (i in 0 until HIST_BINS) {
            histSum += abs(aH[i] - bH[i])
        }
        val histErr = histSum * 0.5f
        return rgbErr * 0.55f + histErr * 0.45f
    }

    /**
     * Fast 16-keypoint 5x5 SAD Sparse Optical Flow on the 96x128 tracking grid (v4.5.0).
     * Recovers median 2D footstep translation and pairwise scale ratio when walking closer/farther.
     */
    private fun trackSparseOpticalFlow(
        curPx: IntArray,
        cx: Float,
        cy: Float,
        bw: Float,
        bh: Float,
        gyroDx: Float,
        gyroDy: Float
    ): Triple<Float, Float, Float>? {
        val w = SMALL_W
        val h = SMALL_H
        if (curPx.size != w * h) return null
        val curLuma = FloatArray(w * h)
        for (i in curPx.indices) {
            val c = curPx[i]
            curLuma[i] = (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f
        }
        val prev = prevFlowLuma
        prevFlowLuma = curLuma
        if (prev == null || prev.size != curLuma.size) return null

        val prevCx = (cx - gyroDx).coerceIn(0.08f, 0.92f)
        val prevCy = (cy - gyroDy).coerceIn(0.08f, 0.92f)
        val x0 = ((prevCx - bw * 0.45f) * w).toInt().coerceIn(3, w - 4)
        val x1 = ((prevCx + bw * 0.45f) * w).toInt().coerceIn(x0 + 2, w - 3)
        val y0 = ((prevCy - bh * 0.45f) * h).toInt().coerceIn(3, h - 4)
        val y1 = ((prevCy + bh * 0.45f) * h).toInt().coerceIn(y0 + 2, h - 3)

        val kps = ArrayList<Triple<Float, Int, Int>>(32)
        var py = y0
        while (py <= y1) {
            var px = x0
            while (px <= x1) {
                val idx = py * w + px
                val gx = kotlin.math.abs(prev[idx + 1] - prev[idx - 1])
                val gy = kotlin.math.abs(prev[idx + w] - prev[idx - w])
                val corner = kotlin.math.sqrt(gx * gy)
                if (corner > 0.08f) kps.add(Triple(corner, px, py))
                px += 2
            }
            py += 2
        }
        if (kps.size < 4) return null
        kps.sortByDescending { it.first }
        val picked = ArrayList<Pair<Int, Int>>(16)
        for ((_, kx, ky) in kps) {
            if (picked.none { kotlin.math.abs(it.first - kx) <= 3 && kotlin.math.abs(it.second - ky) <= 3 }) {
                picked.add(kx to ky)
                if (picked.size >= 16) break
            }
        }
        if (picked.size < 4) return null

        val priorPxX = (gyroDx * w).toInt()
        val priorPxY = (gyroDy * h).toInt()
        val searchR = 5
        val matches = ArrayList<IntArray>(16)
        for ((kx, ky) in picked) {
            var bestSad = Float.MAX_VALUE
            var bx = kx + priorPxX
            var by = ky + priorPxY
            val cxSearch = kx + priorPxX
            val cySearch = ky + priorPxY
            for (dy in -searchR..searchR) {
                val ny = cySearch + dy
                if (ny < 2 || ny >= h - 2) continue
                for (dx in -searchR..searchR) {
                    val nx = cxSearch + dx
                    if (nx < 2 || nx >= w - 2) continue
                    var sad = 0f
                    for (ry in -2..2) {
                        val pRow = (ky + ry) * w + kx
                        val cRow = (ny + ry) * w + nx
                        for (rx in -2..2) {
                            sad += kotlin.math.abs(prev[pRow + rx] - curLuma[cRow + rx])
                        }
                    }
                    if (sad < bestSad) {
                        bestSad = sad
                        bx = nx
                        by = ny
                    }
                }
            }
            if (bestSad / 25f < 0.13f) {
                matches.add(intArrayOf(kx, ky, bx, by))
            }
        }
        if (matches.size < 6) return null

        val dxs = matches.map { (it[2] - it[0] - priorPxX).toFloat() / w }.sorted()
        val dys = matches.map { (it[3] - it[1] - priorPxY).toFloat() / h }.sorted()
        val medDx = dxs[dxs.size / 2].coerceIn(-0.06f, 0.06f)
        val medDy = dys[dys.size / 2].coerceIn(-0.06f, 0.06f)

        val ratios = ArrayList<Float>(64)
        for (i in matches.indices) {
            for (j in i + 1 until matches.size) {
                val m1 = matches[i]
                val m2 = matches[j]
                val d0 = kotlin.math.hypot((m2[0] - m1[0]).toFloat(), (m2[1] - m1[1]).toFloat())
                val d1 = kotlin.math.hypot((m2[2] - m1[2]).toFloat(), (m2[3] - m1[3]).toFloat())
                if (d0 >= 4.5f) {
                    val r = d1 / d0
                    if (r in 0.72f..1.38f) ratios.add(r)
                }
            }
        }
        ratios.sort()
        val medScale = if (ratios.isNotEmpty()) ratios[ratios.size / 2] else 1.0f
        return Triple(medDx, medDy, medScale)
    }
}
