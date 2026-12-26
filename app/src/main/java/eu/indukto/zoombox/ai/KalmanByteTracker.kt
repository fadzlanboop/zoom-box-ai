package eu.indukto.zoombox.ai

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Strict Anchor-Locked 2D Kalman Filter + ByteTrack Association (v3.8.3).
 *
 * Key stability guarantees:
 *  - Zero-drift velocity deadzone: when the camera/subject is still, velocity snaps to 0
 *    so the tracking box stays rock-solid without micro-jitter or phantom drift.
 *  - Strict spatial + size + appearance gating: rejects nearby distractor objects
 *    (pillars, tables, floor, background walls) so the box NEVER jumps off the locked target.
 *  - Smooth, bounded size adaptation: box width/height changes gradually when walking
 *    closer or stepping back, never snapping wildly between frames.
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

    private var pPos = 0.025f
    private var pVel = 0.15f
    private var pSize = 0.025f
    private var pSizeVel = 0.10f

    private var lastTimestampNs: Long = 0L
    private var missedFrames: Int = 0
    private var lockedClassId: Int = -1
    private var lockedMlKitId: Int? = null

    fun initialize(box: AiNormalizedBox, nowNs: Long = System.nanoTime()) {
        val c = box.clamped()
        cx = c.centerX
        cy = c.centerY
        w = c.width.coerceIn(0.10f, 0.72f)
        h = c.height.coerceIn(0.10f, 0.74f)
        vx = 0f
        vy = 0f
        vw = 0f
        vh = 0f
        pPos = 0.025f
        pVel = 0.15f
        pSize = 0.025f
        pSizeVel = 0.10f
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

    fun seedLockedClass(classId: Int) {
        if (classId >= 0) lockedClassId = classId
    }

    fun getLockedClassId(): Int = lockedClassId

    fun currentState(): StateSnapshot = StateSnapshot(cx, cy, w, h, vx, vy, missedFrames)

    fun predict(
        nowNs: Long = System.nanoTime(),
        gyroDx: Float = 0f,
        gyroDy: Float = 0f
    ): StateSnapshot {
        if (!initialized) return currentState()
        val rawDt = if (lastTimestampNs > 0L) (nowNs - lastTimestampNs) / 1_000_000_000f else 0.055f
        val dt = rawDt.coerceIn(0.015f, 0.20f)
        lastTimestampNs = nowNs

        // Strong velocity damping so box never coasts into random background when camera stops
        val damp = if (missedFrames > 0) 0.55f else 0.84f
        vx *= damp
        vy *= damp
        vw *= 0.70f
        vh *= 0.70f

        // Deadzone: tiny phantom velocities snap cleanly to zero
        if (abs(vx) < 0.04f) vx = 0f
        if (abs(vy) < 0.04f) vy = 0f
        if (abs(vw) < 0.03f) vw = 0f
        if (abs(vh) < 0.03f) vh = 0f

        // v4.4.0 Gyro-Guided Control Input (u_t): inject hardware rotation shift directly
        // into Kalman state prior so fast pans immediately move the visual search window.
        val clampedGyroDx = gyroDx.coerceIn(-0.35f, 0.35f)
        val clampedGyroDy = gyroDy.coerceIn(-0.35f, 0.35f)
        cx = (cx + vx * dt + clampedGyroDx).coerceIn(0.05f, 0.95f)
        cy = (cy + vy * dt + clampedGyroDy).coerceIn(0.05f, 0.95f)
        w = (w + vw * dt).coerceIn(0.10f, 0.76f)
        h = (h + vh * dt).coerceIn(0.10f, 0.78f)

        pPos = (pPos + pVel * dt * dt + 0.010f * dt).coerceAtMost(0.12f)
        pVel = (pVel + 0.20f * dt).coerceAtMost(0.50f)
        pSize = (pSize + pSizeVel * dt * dt + 0.008f * dt).coerceAtMost(0.10f)
        pSizeVel = (pSizeVel + 0.12f * dt).coerceAtMost(0.35f)

        return currentState()
    }

    /**
     * Strict ByteTrack Two-Stage Association with mandatory appearance verification.
     * `colorErrorFn` returns [0..1] appearance distance against the IMMUTABLE origin target
     * (lower = more identical to the original locked subject).
     */
    fun matchByteTrack(
        detections: List<Detection>,
        colorErrorFn: (Detection) -> Float
    ): Detection? {
        if (!initialized || detections.isEmpty()) return null

        val highDet = ArrayList<Detection>(detections.size)
        val lowDet = ArrayList<Detection>(detections.size)
        for (d in detections) {
            // Never accept giant room-sized boxes
            if (d.width > 0.82f || d.height > 0.82f) continue
            if (d.score >= 0.30f) highDet.add(d)
            else if (d.score >= 0.16f) lowDet.add(d)
        }

        // Stage 1: High-confidence match (wider pan tolerance for class-locked YOLO targets, strict for ML Kit)
        val stage1 = findBestCandidate(
            candidates = highDet,
            minIoU = 0.18f,
            maxCenterDist = 0.22f,
            maxSizeRatio = 1.90f,
            maxColorErr = 0.25f,
            minTotalScore = 0.30f,
            colorErrorFn = colorErrorFn
        )
        if (stage1 != null) return stage1

        // Stage 2 (ByteTrack low-confidence recovery): even stricter spatial + appearance gate
        return findBestCandidate(
            candidates = lowDet,
            minIoU = 0.32f,
            maxCenterDist = 0.11f,
            maxSizeRatio = 1.60f,
            maxColorErr = 0.20f,
            minTotalScore = 0.45f,
            colorErrorFn = colorErrorFn
        )
    }

    private fun findBestCandidate(
        candidates: List<Detection>,
        minIoU: Float,
        maxCenterDist: Float,
        maxSizeRatio: Float,
        maxColorErr: Float,
        minTotalScore: Float,
        colorErrorFn: (Detection) -> Float
    ): Detection? {
        if (candidates.isEmpty()) return null
        val predL = cx - w * 0.5f
        val predT = cy - h * 0.5f
        val predR = cx + w * 0.5f
        val predB = cy + h * 0.5f

        var best: Detection? = null
        var bestScore = Float.NEGATIVE_INFINITY

        for (d in candidates) {
            val isLockedYolo = d.source == Source.YOLO && lockedClassId >= 0 && d.classId == lockedClassId
            // ML Kit generic detector in indoor rooms is stricter to prevent pillar/table jumps;
            // class-locked YOLO gets wider fast-pan tolerance so moving the phone never drops the subject.
            val reqIoU = when {
                d.source == Source.MLKIT -> max(minIoU, 0.34f)
                isLockedYolo -> min(minIoU, 0.08f)
                else -> minIoU
            }
            val reqDist = when {
                d.source == Source.MLKIT -> min(maxCenterDist, 0.14f)
                isLockedYolo -> max(maxCenterDist, 0.28f)
                else -> maxCenterDist
            }
            val reqColor = if (d.source == Source.MLKIT) min(maxColorErr, 0.20f) else maxColorErr

            val iou = computeIoU(predL, predT, predR, predB, d.left, d.top, d.right, d.bottom)
            val dist = hypot((d.centerX - cx).toDouble(), (d.centerY - cy).toDouble()).toFloat()

            if (iou < reqIoU && dist > reqDist * 0.72f) continue
            if (dist > reqDist) continue

            // Strict size ratio gate: a small TV cannot suddenly become a giant table/pillar
            val ratioW = max(d.width, w) / min(d.width, w).coerceAtLeast(0.04f)
            val ratioH = max(d.height, h) / min(d.height, h).coerceAtLeast(0.04f)
            if (ratioW > maxSizeRatio || ratioH > maxSizeRatio) continue

            // Mandatory appearance check against the IMMUTABLE original target
            val colorErr = colorErrorFn(d)
            if (colorErr > reqColor) continue

            // Class consistency gate (once YOLO locks onto a class e.g. TV/person, reject different classes)
            if (lockedClassId >= 0 && d.classId >= 0 && d.classId != lockedClassId) continue

            val sizePenalty = ((ratioW - 1f) + (ratioH - 1f)) * 0.20f
            val colorBonus = (0.30f - colorErr).coerceIn(0f, 0.30f) * 1.2f
            val idBonus = if (d.source == Source.MLKIT && lockedMlKitId != null && d.trackingId == lockedMlKitId) 0.15f else 0f

            val total = iou * 1.35f - dist * 1.40f - sizePenalty + colorBonus + idBonus + d.score * 0.20f
            if (total > bestScore) {
                bestScore = total
                best = d
            }
        }

        return if (best != null && bestScore >= minTotalScore) best else null
    }

    fun update(det: Detection, nowNs: Long = System.nanoTime()): StateSnapshot {
        val rawDt = if (lastTimestampNs > 0L) (nowNs - lastTimestampNs) / 1_000_000_000f else 0.055f
        val dt = rawDt.coerceIn(0.025f, 0.20f)

        val errX = det.centerX - cx
        val errY = det.centerY - cy
        val errW = det.width - w
        val errH = det.height - h

        // Stillness deadzone: ignore tiny detector jitter (< 1.2% screen) when stationary
        if (abs(errX) < 0.012f && abs(errY) < 0.012f && abs(errW) < 0.018f && abs(errH) < 0.018f) {
            vx *= 0.4f
            vy *= 0.4f
            vw *= 0.4f
            vh *= 0.4f
            missedFrames = 0
            return currentState()
        }

        val rPos = when (det.source) {
            Source.YOLO -> 0.016f
            Source.MLKIT -> 0.022f
            Source.VISUAL -> 0.028f
        }
        val rSize = when (det.source) {
            Source.YOLO -> 0.040f
            Source.MLKIT -> 0.050f
            Source.VISUAL -> 0.060f
        }

        val kPos = (pPos / (pPos + rPos)).coerceIn(0.28f, 0.68f)
        val kSize = (pSize / (pSize + rSize)).coerceIn(0.14f, 0.35f)

        // Clamp per-frame jump so box never teleports visually
        val stepX = (kPos * errX).coerceIn(-0.08f, 0.08f)
        val stepY = (kPos * errY).coerceIn(-0.08f, 0.08f)
        val stepW = (kSize * errW).coerceIn(-0.04f, 0.04f)
        val stepH = (kSize * errH).coerceIn(-0.04f, 0.04f)

        cx = (cx + stepX).coerceIn(0.05f, 0.95f)
        cy = (cy + stepY).coerceIn(0.05f, 0.95f)
        w = (w + stepW).coerceIn(0.10f, 0.76f)
        h = (h + stepH).coerceIn(0.10f, 0.78f)

        val measVx = (stepX / dt).coerceIn(-1.4f, 1.4f)
        val measVy = (stepY / dt).coerceIn(-1.4f, 1.4f)
        vx = (vx * 0.72f + measVx * 0.28f).coerceIn(-1.2f, 1.2f)
        vy = (vy * 0.72f + measVy * 0.28f).coerceIn(-1.2f, 1.2f)

        val measVw = (stepW / dt).coerceIn(-0.5f, 0.5f)
        val measVh = (stepH / dt).coerceIn(-0.5f, 0.5f)
        vw = (vw * 0.80f + measVw * 0.20f).coerceIn(-0.4f, 0.4f)
        vh = (vh * 0.80f + measVh * 0.20f).coerceIn(-0.4f, 0.4f)

        pPos = (1f - kPos) * pPos
        pVel = (pVel * 0.80f).coerceAtLeast(0.015f)
        pSize = (1f - kSize) * pSize
        pSizeVel = (pSizeVel * 0.80f).coerceAtLeast(0.015f)

        missedFrames = 0
        if (det.classId >= 0) lockedClassId = det.classId
        if (det.source == Source.MLKIT && det.trackingId != null) {
            lockedMlKitId = det.trackingId
        }
        return currentState()
    }

    /**
     * When no detection passes strict verification, freeze cleanly at last locked position
     * instead of drifting or jumping onto background distractors.
     */
    /**
     * Stage 3: Global Neural Re-Acquisition (v3.8.5).
     * When fast camera panning leaves the box behind (e.g. stuck near an edge/corner)
     * and the locked subject re-enters the viewfinder elsewhere, re-lock cleanly using
     * YOLO class identity + immutable origin appearance verification.
     * NEVER accepts ML Kit generic boxes so it cannot jump to background pillars/tables.
     */
    fun reacquireGlobal(
        yoloDetections: List<Detection>,
        colorErrorFn: (Detection) -> Float
    ): Detection? {
        if (!initialized || yoloDetections.isEmpty()) return null
        var best: Detection? = null
        var bestScore = Float.NEGATIVE_INFINITY
        for (d in yoloDetections) {
            if (d.source != Source.YOLO) continue
            if (d.width > 0.82f || d.height > 0.82f) continue
            if (lockedClassId >= 0) {
                if (d.classId != lockedClassId) continue
                if (d.score < 0.36f) continue
            } else {
                if (d.score < 0.50f) continue
            }
            val ratioW = max(d.width, w) / min(d.width, w).coerceAtLeast(0.04f)
            val ratioH = max(d.height, h) / min(d.height, h).coerceAtLeast(0.04f)
            val maxRatio = if (lockedClassId >= 0) 2.25f else 1.75f
            if (ratioW > maxRatio || ratioH > maxRatio) continue

            val colorErr = colorErrorFn(d)
            val maxColor = if (lockedClassId >= 0) 0.27f else 0.19f
            if (colorErr > maxColor) continue

            val sizePenalty = ((ratioW - 1f) + (ratioH - 1f)) * 0.16f
            val total = d.score * 1.10f + (0.30f - colorErr).coerceIn(0f, 0.30f) * 1.60f - sizePenalty
            if (total > bestScore) {
                bestScore = total
                best = d
            }
        }
        return best
    }

    /**
     * Smoothly snaps tracker back onto a globally re-acquired target without velocity overshoot.
     */
    fun snapReacquire(det: Detection, nowNs: Long = System.nanoTime()): StateSnapshot {
        cx = (cx * 0.25f + det.centerX * 0.75f).coerceIn(0.05f, 0.95f)
        cy = (cy * 0.25f + det.centerY * 0.75f).coerceIn(0.05f, 0.95f)
        w = (w * 0.45f + det.width * 0.55f).coerceIn(0.10f, 0.76f)
        h = (h * 0.45f + det.height * 0.55f).coerceIn(0.10f, 0.78f)
        vx = 0f
        vy = 0f
        vw = 0f
        vh = 0f
        pPos = 0.03f
        pVel = 0.12f
        lastTimestampNs = nowNs
        missedFrames = 0
        if (det.classId >= 0) lockedClassId = det.classId
        return currentState()
    }

    fun recordMissHold(): StateSnapshot {
        missedFrames++
        vx = 0f
        vy = 0f
        vw = 0f
        vh = 0f
        if (missedFrames >= 8) {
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
