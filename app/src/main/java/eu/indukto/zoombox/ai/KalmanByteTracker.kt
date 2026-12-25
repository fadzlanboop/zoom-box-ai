package eu.indukto.zoombox.ai

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Lightweight 2D Constant-Velocity Kalman Filter + ByteTrack Two-Stage Association (v3.8.0).
 *
 * Inspired by sports/badminton multi-object trackers (ByteTrack / BoT-SORT):
 *  - State vector: [cx, cy, w, h, vx, vy, vw, vh] in normalized [0..1] viewfinder coordinates.
 *  - Predicts target trajectory & scale continuously across frames so fast-moving subjects
 *    stay locked and smoothly coast through brief occlusions (passing behind poles/trees).
 *  - ByteTrack Two-Stage Matching:
 *      Stage 1: Match high-confidence detections (score >= 0.28) via IoU + predicted center distance.
 *      Stage 2: If Stage 1 misses (motion blur / distant small object), recover from low-confidence
 *               detections (0.12 <= score < 0.28) that tightly agree with the Kalman prediction.
 */
class KalmanByteTracker {

    data class Detection(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
        val score: Float,
        val classId: Int = -1,
        val trackingId: Int? = null,
        val source: Source = Source.YOLO
    ) {
        val width: Float get() = (right - left).coerceAtLeast(0.02f)
        val height: Float get() = (bottom - top).coerceAtLeast(0.02f)
        val centerX: Float get() = (left + right) * 0.5f
        val centerY: Float get() = (top + bottom) * 0.5f
    }

    enum class Source { YOLO, MLKIT, VISUAL }

    data class StateSnapshot(
        val centerX: Float,
        val centerY: Float,
        val width: Float,
        val height: Float,
        val vx: Float,
        val vy: Float,
        val missedFrames: Int
    )

    private var initialized = false
    private var cx = 0.5f
    private var cy = 0.5f
    private var w = 0.22f
    private var h = 0.28f
    private var vx = 0f
    private var vy = 0f
    private var vw = 0f
    private var vh = 0f

    // Diagonal state covariance (position/size variance & velocity variance)
    private var pPos = 0.04f
    private var pVel = 0.25f
    private var pSize = 0.04f
    private var pSizeVel = 0.20f

    private var lastTimestampNs: Long = 0L
    private var missedFrames: Int = 0
    private var lockedClassId: Int = -1
    private var lockedMlKitId: Int? = null

    fun initialize(box: AiNormalizedBox, nowNs: Long = System.nanoTime()) {
        val c = box.clamped()
        cx = c.centerX
        cy = c.centerY
        w = c.width.coerceIn(0.10f, 0.80f)
        h = c.height.coerceIn(0.10f, 0.84f)
        vx = 0f
        vy = 0f
        vw = 0f
        vh = 0f
        pPos = 0.03f
        pVel = 0.25f
        pSize = 0.03f
        pSizeVel = 0.20f
        lastTimestampNs = nowNs
        missedFrames = 0
        lockedClassId = -1
        lockedMlKitId = null
        initialized = true
    }

    fun reset() {
        initialized = false
        vx = 0f
        vy = 0f
        vw = 0f
        vh = 0f
        missedFrames = 0
        lockedClassId = -1
        lockedMlKitId = null
        lastTimestampNs = 0L
    }

    fun isInitialized(): Boolean = initialized

    fun currentState(): StateSnapshot = StateSnapshot(cx, cy, w, h, vx, vy, missedFrames)

    /**
     * Advance Kalman state forward by elapsed time since last step.
     */
    fun predict(nowNs: Long = System.nanoTime()): StateSnapshot {
        if (!initialized) return currentState()
        val rawDt = if (lastTimestampNs > 0L) (nowNs - lastTimestampNs) / 1_000_000_000f else 0.055f
        val dt = rawDt.coerceIn(0.015f, 0.25f)
        lastTimestampNs = nowNs

        // Velocity damping prevents runaway drift during occlusion coasting
        val damp = if (missedFrames > 0) 0.78f else 0.94f
        vx *= damp
        vy *= damp
        vw *= 0.82f
        vh *= 0.82f

        cx = (cx + vx * dt).coerceIn(0.04f, 0.96f)
        cy = (cy + vy * dt).coerceIn(0.04f, 0.96f)
        w = (w + vw * dt).coerceIn(0.10f, 0.84f)
        h = (h + vh * dt).coerceIn(0.10f, 0.86f)

        // Process noise scales with dt
        val qPos = 0.018f * dt
        val qVel = 0.35f * dt
        val qSize = 0.012f * dt
        val qSizeVel = 0.18f * dt

        pPos += pVel * dt * dt + qPos
        pVel += qVel
        pSize += pSizeVel * dt * dt + qSize
        pSizeVel += qSizeVel

        return currentState()
    }

    /**
     * ByteTrack Two-Stage Association:
     *  - Stage 1 matches high-confidence detections (>= 0.28).
     *  - Stage 2 recovers from low-confidence detections (0.12..0.28) if tightly aligned with prediction.
     */
    fun matchByteTrack(
        detections: List<Detection>,
        colorBonusFn: ((Detection) -> Float)? = null
    ): Detection? {
        if (!initialized || detections.isEmpty()) return null

        val highDet = ArrayList<Detection>(detections.size)
        val lowDet = ArrayList<Detection>(detections.size)
        for (d in detections) {
            // Skip giant background boxes that cover almost the whole screen
            if (d.width > 0.93f && d.height > 0.93f) continue
            if (d.score >= 0.28f) highDet.add(d)
            else if (d.score >= 0.12f) lowDet.add(d)
        }

        // Fast-path: persistent ML Kit trackingId match when available and spatially plausible
        if (lockedMlKitId != null) {
            val idMatch = highDet.firstOrNull { d ->
                d.source == Source.MLKIT && d.trackingId == lockedMlKitId &&
                    hypot((d.centerX - cx).toDouble(), (d.centerY - cy).toDouble()).toFloat() < 0.36f
            }
            if (idMatch != null) return idMatch
        }

        // Stage 1: High-confidence association
        val stage1 = findBestCandidate(
            candidates = highDet,
            minIoU = 0.06f,
            maxCenterDist = if (missedFrames > 0) 0.34f else 0.26f,
            minTotalScore = -0.10f,
            colorBonusFn = colorBonusFn
        )
        if (stage1 != null) return stage1

        // Stage 2 (ByteTrack signature): Low-confidence recovery tightly gated around Kalman prediction
        return findBestCandidate(
            candidates = lowDet,
            minIoU = 0.16f,
            maxCenterDist = 0.16f,
            minTotalScore = 0.12f,
            colorBonusFn = colorBonusFn
        )
    }

    private fun findBestCandidate(
        candidates: List<Detection>,
        minIoU: Float,
        maxCenterDist: Float,
        minTotalScore: Float,
        colorBonusFn: ((Detection) -> Float)?
    ): Detection? {
        if (candidates.isEmpty()) return null
        val predL = cx - w * 0.5f
        val predT = cy - h * 0.5f
        val predR = cx + w * 0.5f
        val predB = cy + h * 0.5f

        var best: Detection? = null
        var bestScore = Float.NEGATIVE_INFINITY

        for (d in candidates) {
            val iou = computeIoU(predL, predT, predR, predB, d.left, d.top, d.right, d.bottom)
            val dist = hypot((d.centerX - cx).toDouble(), (d.centerY - cy).toDouble()).toFloat()
            if (iou < minIoU && dist > maxCenterDist) continue

            // Size consistency penalty (prevents jumping from a small person to a huge building)
            val ratioW = max(d.width, w) / min(d.width, w).coerceAtLeast(0.04f)
            val ratioH = max(d.height, h) / min(d.height, h).coerceAtLeast(0.04f)
            if (ratioW > 3.2f || ratioH > 3.2f) continue
            val sizePenalty = ((ratioW - 1f) + (ratioH - 1f)) * 0.12f

            val classBonus = when {
                lockedClassId >= 0 && d.classId == lockedClassId -> 0.22f
                lockedClassId >= 0 && d.classId >= 0 && d.classId != lockedClassId -> -0.16f
                else -> 0f
            }
            val colorBonus = colorBonusFn?.invoke(d) ?: 0f
            val confBonus = (d.score * 0.25f).coerceIn(0f, 0.25f)

            val total = iou * 1.45f - dist * 0.95f - sizePenalty + classBonus + colorBonus + confBonus
            if (total > bestScore) {
                bestScore = total
                best = d
            }
        }

        return if (best != null && bestScore >= minTotalScore) best else null
    }

    /**
     * Kalman measurement update with matched detection.
     */
    fun update(det: Detection, nowNs: Long = System.nanoTime()): StateSnapshot {
        val rawDt = if (lastTimestampNs > 0L) (nowNs - lastTimestampNs) / 1_000_000_000f else 0.055f
        val dt = rawDt.coerceIn(0.02f, 0.25f)

        // Measurement noise: YOLO & ML Kit boxes are sharper than visual patch matching
        val rPos = when (det.source) {
            Source.YOLO -> 0.012f
            Source.MLKIT -> 0.016f
            Source.VISUAL -> 0.032f
        }
        val rSize = when (det.source) {
            Source.YOLO -> 0.025f
            Source.MLKIT -> 0.030f
            Source.VISUAL -> 0.055f
        }

        val kPos = (pPos / (pPos + rPos)).coerceIn(0.32f, 0.86f)
        val kSize = (pSize / (pSize + rSize)).coerceIn(0.22f, 0.65f)

        val errX = det.centerX - cx
        val errY = det.centerY - cy
        val errW = det.width - w
        val errH = det.height - h

        cx = (cx + kPos * errX).coerceIn(0.04f, 0.96f)
        cy = (cy + kPos * errY).coerceIn(0.04f, 0.96f)
        w = (w + kSize * errW).coerceIn(0.10f, 0.84f)
        h = (h + kSize * errH).coerceIn(0.10f, 0.86f)

        // Update velocity smoothly from innovation
        val velGain = (kPos * 0.48f).coerceIn(0.15f, 0.45f)
        val measVx = (errX / dt).coerceIn(-2.5f, 2.5f)
        val measVy = (errY / dt).coerceIn(-2.5f, 2.5f)
        vx = (vx * (1f - velGain) + measVx * velGain).coerceIn(-2.2f, 2.2f)
        vy = (vy * (1f - velGain) + measVy * velGain).coerceIn(-2.2f, 2.2f)

        val sizeVelGain = (kSize * 0.30f).coerceIn(0.10f, 0.28f)
        val measVw = (errW / dt).coerceIn(-1.2f, 1.2f)
        val measVh = (errH / dt).coerceIn(-1.2f, 1.2f)
        vw = (vw * (1f - sizeVelGain) + measVw * sizeVelGain).coerceIn(-1.0f, 1.0f)
        vh = (vh * (1f - sizeVelGain) + measVh * sizeVelGain).coerceIn(-1.0f, 1.0f)

        pPos = (1f - kPos) * pPos
        pVel = (pVel * 0.85f).coerceAtLeast(0.02f)
        pSize = (1f - kSize) * pSize
        pSizeVel = (pSizeVel * 0.85f).coerceAtLeast(0.02f)

        missedFrames = 0
        if (det.classId >= 0) lockedClassId = det.classId
        if (det.source == Source.MLKIT && det.trackingId != null) {
            lockedMlKitId = det.trackingId
        }
        return currentState()
    }

    /**
     * Record a missed detection frame (allows brief Kalman coasting before releasing lock).
     */
    fun recordMiss(): StateSnapshot {
        missedFrames++
        if (missedFrames >= 6) {
            lockedMlKitId = null
        }
        return currentState()
    }

    companion object {
        fun computeIoU(
            aL: Float, aT: Float, aR: Float, aB: Float,
            bL: Float, bT: Float, bR: Float, bB: Float
        ): Float {
            val interL = max(aL, bL)
            val interT = max(aT, bT)
            val interR = min(aR, bR)
            val interB = min(aB, bB)
            val interW = (interR - interL).coerceAtLeast(0f)
            val interH = (interB - interT).coerceAtLeast(0f)
            val interArea = interW * interH
            if (interArea <= 0f) return 0f
            val areaA = ((aR - aL).coerceAtLeast(0f)) * ((aB - aT).coerceAtLeast(0f))
            val areaB = ((bR - bL).coerceAtLeast(0f)) * ((bB - bT).coerceAtLeast(0f))
            val union = (areaA + areaB - interArea).coerceAtLeast(1e-5f)
            return (interArea / union).coerceIn(0f, 1f)
        }
    }
}
