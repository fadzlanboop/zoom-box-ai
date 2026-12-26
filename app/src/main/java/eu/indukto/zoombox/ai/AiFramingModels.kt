package eu.indukto.zoombox.ai

import android.graphics.Bitmap
import java.io.File
import androidx.compose.ui.geometry.Offset
import eu.indukto.zoombox.zoom.LensRole

/**
 * Interactive 4-stage Kapi/GudoCam/Framed-inspired AI camera flow.
 */
enum class AiFlowStage {
    IDLE,
    PICK_SUBJECT,
    DRAW_YOUR_FRAME,
    SCANNING,
    SELECT_SUBJECT,
    ALIGN_CAMERA,
    LOCKED
}

/**
 * User framing priority (GudoCam-inspired Intent slider): Person vs Auto vs Background.
 */
enum class AiCompositionIntent(val labelId: String, val labelEn: String) {
    PERSON("Orang", "Person"),
    AUTO("AUTO", "AUTO"),
    BACKGROUND("Latar", "Background")
}

/**
 * Controls when Smart Auto-Filter adapts film LUTs automatically:
 * - [AI_ONLY]: Active only when AI Framing/Director is triggered (keeps normal camera neutral/manual).
 * - [ALWAYS_ON]: Continuously adapts film LUT to live lighting even in normal camera mode.
 * - [OFF]: Strictly manual filter selection everywhere.
 */
enum class AutoFilterMode(val labelId: String, val labelEn: String) {
    AI_ONLY("Khusus AI", "AI Only"),
    ALWAYS_ON("Selalu Aktif", "Always On"),
    OFF("Mati", "Off");

    fun next(): AutoFilterMode = when (this) {
        AI_ONLY -> ALWAYS_ON
        ALWAYS_ON -> OFF
        OFF -> AI_ONLY
    }

    companion object {
        fun fromKey(key: String?): AutoFilterMode =
            key?.let { name -> runCatching { valueOf(name) }.getOrNull() } ?: AI_ONLY
    }
}

/**
 * Scene-specialized AI Director brains (v4.2.0).
 */
enum class AiDirectorPreset(val labelId: String, val labelEn: String) {
    AUTO("Auto", "Auto"),
    PORTRAIT("Potret", "Portrait"),
    CAFE_FOOD("Kafe & Makanan", "Cafe & Food"),
    ARCHITECTURE("Arsitektur", "Architecture"),
    STREET("Street", "Street")
}

/**
 * Candidate angle continuously discovered offline by Hybrid YOLO11n + 22-Pocket Live Scout.
 * Fed directly into Online Vision AI when the user taps the Scout pill or AI trigger.
 */
data class AiLiveScoutCandidate(
    val subjectName: String,
    val box: AiNormalizedBox,
    val sceneCategory: SceneCategory,
    val score: Int,
    val suggestedZoom: Float,
    val recommendedLookId: String,
    val timestampMs: Long = System.currentTimeMillis()
)

/**
 * Rolling 1.5-second gyroscope motion-vector intent captured just before AI triggers (v4.2.1).
 * Helps Vision AI predict whether the photographer is panning toward a new subject or holding steady.
 */
data class AiMotionIntent(
    val summaryPrompt: String,
    val yawDeltaDeg: Float = 0f,
    val pitchDeltaDeg: Float = 0f,
    val isSteady: Boolean = true
)

/**
 * Real-world scene categories for automatic photographer composition adaptation.
 */
enum class SceneCategory(val labelId: String, val labelEn: String) {
    OBJECT("Objek", "Object"),
    PORTRAIT("Orang / Potret", "Portrait"),
    LANDSCAPE("Pemandangan", "Landscape"),
    TREE_ARCH("Pohon / Arsitektur", "Tree / Architecture"),
    SKY("Langit / Awan", "Sky / Clouds"),
    COMBINED("Gabungan", "Combined Scene")
}

/**
 * 10 Professional photography composition rules (GudoCam + Framed catalog) with dedicated guides.
 */
enum class CompositionRule(val labelId: String, val labelEn: String) {
    RULE_OF_THIRDS("Rule of Thirds", "Rule of Thirds"),
    GOLDEN_RATIO("Golden Ratio (Phi)", "Golden Ratio (Phi)"),
    HORIZON_LOW_SKY("Langit 2/3 • Horizon Bawah", "2/3 Sky • Low Horizon"),
    HORIZON_HIGH_LAND("Latar 2/3 • Horizon Atas", "2/3 Land • High Horizon"),
    PORTRAIT_EYE_LINE("Garis Mata 1/3 + Headroom", "Upper-Third Eye Line"),
    SYMMETRY_LEADING("Simetri & Leading Lines", "Symmetry & Leading Lines"),
    COMBINED_THIRDS_HORIZON("Gabungan Thirds + Horizon", "Combined Thirds + Horizon"),
    NATURAL_FRAME("Bingkai Alami (Sela)", "Natural Frame-in-Frame"),
    TRIANGLE_PYRAMID("Segitiga / Piramida", "Triangle / Pyramid"),
    DIAGONAL_DYNAMIC("Diagonal Dinamis", "Dynamic Diagonal"),
    NEGATIVE_SPACE("Negative Space (Minimalis)", "Minimalist Negative Space"),
    SILHOUETTE_BACKLIGHT("Siluet & Backlight", "Backlit Silhouette"),
    FLAT_LAY_OVERHEAD("Flat-Lay / Overhead 90°", "Overhead Flat-Lay 90°"),
    LOW_ANGLE_HERO("Low-Angle Hero", "Low-Angle Hero Shot"),
    CENTER_DOMINANT("Pusat Dominan & Refleksi", "Center Dominant & Reflection")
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
 * One curated photographer framing angle (e.g. "Sela 50mm", "Thirds 35mm", "Wide 23mm").
 */
data class AiAngleOption(
    val label: String,
    val box: AiNormalizedBox,
    val zoom: Float,
    val composition: String,
    val tip: String,
    val rule: CompositionRule = CompositionRule.RULE_OF_THIRDS,
    val targetX: Float = 0.5f,
    val targetY: Float = 0.5f
)

/**
 * A selectable object/scene detected in the viewfinder.
 */
data class AiDetectedSubject(
    val name: String,
    val box: AiNormalizedBox,
    val angles: List<AiAngleOption>,
    val angleTip: String,
    val zoomReason: String,
    val sceneCategory: SceneCategory = SceneCategory.OBJECT,
    val isHiddenGem: Boolean = false,
    val hiddenGemHook: String = ""
)

/**
 * Result returned by the v3.0 AI Director Pro Engine (Zoom + Composition + Exposure EV + Film Look + Score).
 */

/**
 * Immutable 3x3 device-to-world ENU rotation matrix (row-major) for exact zero-drift 3D pinhole projection (v4.3.1).
 */
data class Rotation3x3(
    val m00: Float = 1f, val m01: Float = 0f, val m02: Float = 0f,
    val m10: Float = 0f, val m11: Float = 1f, val m12: Float = 0f,
    val m20: Float = 0f, val m21: Float = 0f, val m22: Float = 1f
) {
    /** Computes R * (x, y, z) (device -> world ENU). */
    fun mulVec(x: Float, y: Float, z: Float): Triple<Float, Float, Float> = Triple(
        m00 * x + m01 * y + m02 * z,
        m10 * x + m11 * y + m12 * z,
        m20 * x + m21 * y + m22 * z
    )

    /** Computes R^T * (x, y, z) (world ENU -> device). */
    fun mulTransposeVec(x: Float, y: Float, z: Float): Triple<Float, Float, Float> = Triple(
        m00 * x + m10 * y + m20 * z,
        m01 * x + m11 * y + m21 * z,
        m02 * x + m12 * y + m22 * z
    )

    companion object {
        fun fromArray(m: FloatArray): Rotation3x3 = Rotation3x3(
            m[0], m[1], m[2],
            m[3], m[4], m[5],
            m[6], m[7], m[8]
        )
    }
}

data class AiFramingResult(
    val subjects: List<AiDetectedSubject>,
    val selectedSubjectIndex: Int = 0,
    val selectedAngleIndex: Int = 0,
    val previousZoom: Float = 1.0f,
    val anchorYaw: Float = 0f,
    val anchorPitch: Float = 0f,
    val anchorRotation: Rotation3x3? = null,
    val sourceMode: String = "AI",
    val lightingNote: String = "",
    val suggestedEv: Float = 0f,
    val recommendedLookId: String = "normal",
    val recommendedLookName: String = "Standard",
    val compositionScore: Int = 88,
    val orientationSnapDeg: Int = 0,
    val suggestedLensRole: LensRole? = null,
    val lensReason: String = ""
) {
    val activeSubject: AiDetectedSubject
        get() = subjects.getOrElse(selectedSubjectIndex) { subjects.first() }

    val subject: String get() = activeSubject.name
    val sceneCategory: SceneCategory get() = activeSubject.sceneCategory
    val angles: List<AiAngleOption> get() = activeSubject.angles
    val activeAngle: AiAngleOption
        get() = angles.getOrElse(selectedAngleIndex) { angles.first() }

    val box: AiNormalizedBox get() = activeAngle.box
    val suggestedZoom: Float get() = activeAngle.zoom
    val composition: String get() = activeAngle.composition
    val rule: CompositionRule get() = activeAngle.rule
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
    val autoFilterMode: AutoFilterMode = AutoFilterMode.AI_ONLY,
    val soundFxEnabled: Boolean = true,
    val successToast: String? = null,
    val intent: AiCompositionIntent = AiCompositionIntent.AUTO,
    val tappedPoint: Offset? = null,
    val appliedLookId: String? = null,
    val previousLookId: String? = null,
    val trackedCenterX: Float? = null,
    val trackedCenterY: Float? = null,
    val trackedWidth: Float? = null,
    val trackedHeight: Float? = null,
    val showReviewDialog: Boolean = false,
    val autoShutterEnabled: Boolean = false,
    val autoShutterProgress: Float = 0f,
    val activePoseIndex: Int = -1,
    val showPoseStrip: Boolean = false,
    val autoEvApplied: Float? = null,
    val directorPreset: AiDirectorPreset = AiDirectorPreset.AUTO,
    val liveScoutEnabled: Boolean = true,
    val scoutCandidate: AiLiveScoutCandidate? = null,
    val clutterRadarEnabled: Boolean = true,
    val clutterAlert: AiClutterAlert = AiClutterAlert(),
    val lightingCoach: AiLightingCoachTip = AiLightingCoachTip(),
    val momentStatus: AiMomentStatus = AiMomentStatus()
) {
    val autoFilterEnabled: Boolean get() = autoFilterMode != AutoFilterMode.OFF
    val isLoading: Boolean get() = stage == AiFlowStage.SCANNING
}

/**
 * Post-capture session data for Before/After comparison, AI Review & Polaroid EXIF Frame export.
 */
data class AiReviewSession(
    val beforeBitmap: Bitmap?,
    val afterFile: File?,
    val framing: AiFramingResult?,
    val activeLookName: String,
    val cameraModel: String
)

/**
 * Device 3-axis orientation reading for the live horizon & interactive square alignment.
 */
data class LevelState(
    val yawDegrees: Float = 0f,
    val rollDegrees: Float = 0f,
    val pitchDegrees: Float = 0f,
    val isLevel: Boolean = true,
    val hasSensor: Boolean = true,
    val sensorSource: String = "Gyro",
    val orientationSnapDeg: Int = 0,
    val isHandSteady: Boolean = true,
    val shakeLevel: Float = 0f,
    val yawRateDegPerSec: Float = 0f,
    val pitchRateDegPerSec: Float = 0f,
    val rotationMatrix: Rotation3x3? = null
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
