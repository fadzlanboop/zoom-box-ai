package eu.indukto.zoombox.ai

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset

/**
 * Interactive 4-stage Kapi-inspired AI camera flow adapted to Zoom Box's square theme.
 */
enum class AiFlowStage {
    IDLE,
    SCANNING,
    SELECT_SUBJECT,
    ALIGN_CAMERA,
    LOCKED
}

/**
 * Normalized bounding box in 0f..1f viewfinder coordinates.
 */
data class AiNormalizedBox(
    val top: Float,
    val left: Float,
    val bottom: Float,
    val right: Float
) {
    val width: Float get() = (right - left).coerceAtLeast(0.05f)
    val height: Float get() = (bottom - top).coerceAtLeast(0.05f)
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f

    fun clamped(): AiNormalizedBox {
        val t = top.coerceIn(0f, 0.95f)
        val l = left.coerceIn(0f, 0.95f)
        val b = bottom.coerceIn(t + 0.05f, 1f)
        val r = right.coerceIn(l + 0.05f, 1f)
        return AiNormalizedBox(t, l, b, r)
    }
}

/**
 * One curated framing angle discovered by Vision AI (e.g., "Detail 2.4×" or "Wide 1.0×").
 */
data class AiAngleOption(
    val label: String,
    val box: AiNormalizedBox,
    val zoom: Float,
    val composition: String,
    val tip: String
)

/**
 * A selectable object detected in the viewfinder (Stage 1: "Mau foto kipas atau speaker?").
 */
data class AiDetectedSubject(
    val name: String,
    val box: AiNormalizedBox,
    val angles: List<AiAngleOption>,
    val angleTip: String,
    val zoomReason: String
)

/**
 * Result returned by the Vision AI Interactive Subject & Angle Hunter
 * (or its Backup AI / On-Device Offline fallback engine).
 */
data class AiFramingResult(
    val subjects: List<AiDetectedSubject>,
    val selectedSubjectIndex: Int = 0,
    val selectedAngleIndex: Int = 0,
    val previousZoom: Float = 1.0f,
    val anchorYaw: Float = 0f,
    val anchorPitch: Float = 0f,
    val sourceMode: String = "AI"
) {
    val activeSubject: AiDetectedSubject
        get() = subjects.getOrElse(selectedSubjectIndex) { subjects.first() }

    val subject: String get() = activeSubject.name
    val angles: List<AiAngleOption> get() = activeSubject.angles
    val activeAngle: AiAngleOption
        get() = angles.getOrElse(selectedAngleIndex) { angles.first() }

    val box: AiNormalizedBox get() = activeAngle.box
    val suggestedZoom: Float get() = activeAngle.zoom
    val composition: String get() = activeAngle.composition
    val tip: String get() = activeAngle.tip
    val angleTip: String get() = activeSubject.angleTip
    val zoomReason: String get() = activeSubject.zoomReason
}

/**
 * UI state for the interactive AI framing assistant.
 */
data class AiFramingUiState(
    val stage: AiFlowStage = AiFlowStage.IDLE,
    val result: AiFramingResult? = null,
    val error: String? = null,
    val showInfoDialog: Boolean = false,
    val showBoxOverlay: Boolean = true,
    val autoZoomEnabled: Boolean = true,
    val soundFxEnabled: Boolean = true
) {
    val isLoading: Boolean get() = stage == AiFlowStage.SCANNING
}

/**
 * Device 3-axis orientation reading for the live horizon & interactive square alignment.
 * Includes `hasSensor` and `sensorSource` so devices without gyro/accel degrade cleanly.
 */
data class LevelState(
    val yawDegrees: Float = 0f,
    val rollDegrees: Float = 0f,
    val pitchDegrees: Float = 0f,
    val isLevel: Boolean = true,
    val hasSensor: Boolean = true,
    val sensorSource: String = "Gyro"
)

/**
 * State for the Framed-style translucent ghost/hologram reference overlay.
 */
data class GhostOverlayState(
    val bitmap: Bitmap? = null,
    val opacity: Float = 0.40f,
    val scale: Float = 1.0f,
    val offset: Offset = Offset.Zero,
    val isCuttingOut: Boolean = false,
    val showControls: Boolean = false
)
