package eu.indukto.zoombox.ai

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class PoseCategory(val labelId: String, val labelEn: String) {
    STAND("Berdiri", "Stand"),
    SIT("Duduk", "Sit"),
    SELFIE("Selfie", "Selfie"),
    DUO("Berdua", "Duo")
}

data class PosePreset(
    val id: String,
    val nameId: String,
    val nameEn: String,
    val category: PoseCategory,
    val tipId: String,
    val tipEn: String
)

object AiPoseCatalog {
    val presets: List<PosePreset> = listOf(
        // STAND
        PosePreset("stand_casual", "Berdiri Santai", "Casual Stand", PoseCategory.STAND,
            "Berat badan di satu kaki, bahu rileks 15°.", "Shift weight to one leg, relax shoulders 15°."),
        PosePreset("stand_shoulder", "Toleh Bahu", "Over Shoulder", PoseCategory.STAND,
            "Badan menyamping 45°, menoleh santai ke lensa.", "Turn body 45°, glance naturally over shoulder."),
        PosePreset("stand_walk", "Jalan Candid", "Walking Candid", PoseCategory.STAND,
            "Melangkah pelan ke depan sambil menatap santai.", "Take a slow step forward, candid natural gaze."),
        PosePreset("stand_pocket", "Tangan Saku", "Hands in Pocket", PoseCategory.STAND,
            "Satu tangan di saku, dagu sedikit terangkat.", "One hand in pocket, chin lifted subtly."),
        PosePreset("stand_editorial", "Editorial Tengah", "Center Editorial", PoseCategory.STAND,
            "Berdiri tegak simetris tepat di tengah frame.", "Stand centered symmetrically for clean editorial look."),
        PosePreset("stand_lean", "Sandar Bingkai", "Wall / Frame Lean", PoseCategory.STAND,
            "Sandarkan bahu ke dinding/tiang, satu kaki silang.", "Lean shoulder lightly on wall/pillar, cross one foot."),
        // SIT
        PosePreset("sit_cafe", "Meja Kafe", "Cafe Table", PoseCategory.SIT,
            "Siku di meja, pegang cangkir santai, badan condong ringan.", "Rest elbow on table, hold cup gently, lean slightly."),
        PosePreset("sit_window", "Tepi Jendela", "Window Gaze", PoseCategory.SIT,
            "Menghadap cahaya jendela, profil lembut.", "Face window light softly for natural side profile."),
        PosePreset("sit_stairs", "Duduk Tangga", "Stairs Sit", PoseCategory.SIT,
            "Satu lutut lebih tinggi, tangan bertumpu santai.", "One knee higher than the other, hands relaxed."),
        PosePreset("sit_cross", "Santai Silang", "Cross-Legged", PoseCategory.SIT,
            "Duduk miring 30°, kaki disilang agar tampak jenjang.", "Angle torso 30°, cross legs to elongate posture."),
        // SELFIE
        PosePreset("selfie_chin", "Topang Dagu", "Chin Rest", PoseCategory.SELFIE,
            "Posisikan mata di garis 1/3 atas, tangan menopang ringan.", "Place eyes on upper third, rest chin lightly."),
        PosePreset("selfie_profile", "Profil Samping", "Soft Profile", PoseCategory.SELFIE,
            "Miringkan wajah 25° ke arah datangnya cahaya.", "Turn face 25° toward the soft light source."),
        PosePreset("selfie_high", "High Angle", "High Angle", PoseCategory.SELFIE,
            "Angkat kamera sedikit di atas mata, dagu rileks.", "Hold camera slightly above eye level, relax chin."),
        PosePreset("selfie_center", "Close-Up Tengah", "Center Close-Up", PoseCategory.SELFIE,
            "Pusatkan wajah di tengah dengan headroom rapi.", "Center face cleanly with balanced headroom."),
        // DUO
        PosePreset("duo_walk", "Jalan Berdua", "Couple Walk", PoseCategory.DUO,
            "Berjalan berdampingan santai, saling menoleh ringan.", "Walk side-by-side naturally, light glance."),
        PosePreset("duo_candid", "Candid Tawa", "Candid Duo", PoseCategory.DUO,
            "Saling mendekat di tengah frame, ekspresi natural.", "Bring shoulders close in center frame, candid laugh.")
    )
}

/**
 * Clean Framed-style minimalist translucent vector Pose Guide overlay drawn directly on Canvas
 * (0 APK bloat, 120fps, works on both rear and front/selfie cameras).
 */
@Composable
fun AiPoseGuideCanvas(
    poseIndex: Int,
    isFrontCamera: Boolean,
    modifier: Modifier = Modifier
) {
    val preset = AiPoseCatalog.presets.getOrNull(poseIndex) ?: return
    Canvas(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                if (isFrontCamera) scaleX = -1f
            }
    ) {
        val w = size.width
        val h = size.height
        val shadowStroke = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val mainStroke = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val shadowColor = Color.Black.copy(alpha = 0.36f)
        val lineColor = Color.White.copy(alpha = 0.78f)

        fun strokePath(path: Path) {
            drawPath(path, shadowColor, style = shadowStroke)
            drawPath(path, lineColor, style = mainStroke)
        }

        fun drawHead(cx: Float, cy: Float, rx: Float, ry: Float) {
            val p = Path().apply {
                addOval(
                    androidx.compose.ui.geometry.Rect(
                        left = cx - rx,
                        top = cy - ry,
                        right = cx + rx,
                        bottom = cy + ry
                    )
                )
            }
            strokePath(p)
        }

        when (preset.id) {
            "stand_casual", "stand_editorial" -> {
                val shift = if (preset.id == "stand_casual") 0.02f else 0f
                drawHead(w * (0.50f + shift), h * 0.24f, w * 0.055f, h * 0.055f)
                val body = Path().apply {
                    // Shoulders & torso
                    moveTo(w * (0.37f + shift), h * 0.35f)
                    quadraticTo(w * (0.50f + shift), h * 0.31f, w * (0.63f + shift), h * 0.35f)
                    // Left & right torso silhouette
                    moveTo(w * (0.40f + shift), h * 0.35f)
                    lineTo(w * (0.42f + shift), h * 0.58f)
                    lineTo(w * (0.41f + shift), h * 0.88f)
                    moveTo(w * (0.60f + shift), h * 0.35f)
                    lineTo(w * (0.58f + shift), h * 0.58f)
                    lineTo(w * (0.61f + shift), h * 0.88f)
                    // Arms relaxed
                    moveTo(w * (0.37f + shift), h * 0.35f)
                    quadraticTo(w * (0.33f + shift), h * 0.49f, w * (0.36f + shift), h * 0.62f)
                    moveTo(w * (0.63f + shift), h * 0.35f)
                    quadraticTo(w * (0.67f + shift), h * 0.49f, w * (0.64f + shift), h * 0.62f)
                }
                strokePath(body)
            }
            "stand_shoulder" -> {
                drawHead(w * 0.47f, h * 0.25f, w * 0.055f, h * 0.055f)
                val body = Path().apply {
                    moveTo(w * 0.37f, h * 0.35f)
                    quadraticTo(w * 0.49f, h * 0.32f, w * 0.62f, h * 0.38f)
                    lineTo(w * 0.60f, h * 0.62f)
                    lineTo(w * 0.63f, h * 0.88f)
                    moveTo(w * 0.39f, h * 0.36f)
                    lineTo(w * 0.43f, h * 0.61f)
                    lineTo(w * 0.42f, h * 0.88f)
                }
                strokePath(body)
            }
            "stand_walk" -> {
                drawHead(w * 0.50f, h * 0.23f, w * 0.052f, h * 0.052f)
                val body = Path().apply {
                    moveTo(w * 0.39f, h * 0.34f)
                    quadraticTo(w * 0.50f, h * 0.30f, w * 0.61f, h * 0.34f)
                    moveTo(w * 0.41f, h * 0.34f)
                    lineTo(w * 0.43f, h * 0.57f)
                    lineTo(w * 0.36f, h * 0.88f)
                    moveTo(w * 0.59f, h * 0.34f)
                    lineTo(w * 0.56f, h * 0.57f)
                    lineTo(w * 0.64f, h * 0.86f)
                    moveTo(w * 0.39f, h * 0.34f)
                    lineTo(w * 0.33f, h * 0.56f)
                    moveTo(w * 0.61f, h * 0.34f)
                    lineTo(w * 0.66f, h * 0.53f)
                }
                strokePath(body)
            }
            "stand_pocket", "stand_lean" -> {
                val leanX = if (preset.id == "stand_lean") -0.05f else 0f
                drawHead(w * (0.50f + leanX), h * 0.24f, w * 0.054f, h * 0.054f)
                val body = Path().apply {
                    moveTo(w * (0.37f + leanX), h * 0.34f)
                    quadraticTo(w * (0.50f + leanX), h * 0.31f, w * (0.63f + leanX), h * 0.35f)
                    // Bent arm to pocket
                    moveTo(w * (0.37f + leanX), h * 0.34f)
                    lineTo(w * (0.31f + leanX), h * 0.48f)
                    lineTo(w * (0.42f + leanX), h * 0.57f)
                    // Relaxed arm
                    moveTo(w * (0.63f + leanX), h * 0.35f)
                    lineTo(w * (0.65f + leanX), h * 0.58f)
                    // Legs
                    moveTo(w * (0.42f + leanX), h * 0.57f)
                    lineTo(w * (0.43f + leanX), h * 0.88f)
                    moveTo(w * (0.58f + leanX), h * 0.57f)
                    lineTo(w * (0.55f + leanX), h * 0.88f)
                }
                strokePath(body)
            }
            "sit_cafe", "sit_window" -> {
                drawHead(w * 0.50f, h * 0.31f, w * 0.068f, h * 0.068f)
                val body = Path().apply {
                    moveTo(w * 0.34f, h * 0.44f)
                    quadraticTo(w * 0.50f, h * 0.39f, w * 0.66f, h * 0.44f)
                    // Forearms resting on table line
                    moveTo(w * 0.34f, h * 0.44f)
                    lineTo(w * 0.30f, h * 0.62f)
                    lineTo(w * 0.46f, h * 0.66f)
                    moveTo(w * 0.66f, h * 0.44f)
                    lineTo(w * 0.70f, h * 0.62f)
                    lineTo(w * 0.54f, h * 0.66f)
                    // Subtle table horizon
                    moveTo(w * 0.16f, h * 0.72f)
                    lineTo(w * 0.84f, h * 0.72f)
                }
                strokePath(body)
            }
            "sit_stairs", "sit_cross" -> {
                drawHead(w * 0.48f, h * 0.28f, w * 0.058f, h * 0.058f)
                val body = Path().apply {
                    moveTo(w * 0.36f, h * 0.40f)
                    quadraticTo(w * 0.48f, h * 0.36f, w * 0.60f, h * 0.40f)
                    lineTo(w * 0.62f, h * 0.62f)
                    lineTo(w * 0.44f, h * 0.66f)
                    lineTo(w * 0.52f, h * 0.86f)
                    moveTo(w * 0.38f, h * 0.41f)
                    lineTo(w * 0.36f, h * 0.64f)
                    lineTo(w * 0.56f, h * 0.74f)
                    lineTo(w * 0.40f, h * 0.86f)
                }
                strokePath(body)
            }
            "selfie_chin", "selfie_profile", "selfie_high", "selfie_center" -> {
                val headY = if (preset.id == "selfie_high") 0.38f else 0.35f
                val headX = if (preset.id == "selfie_profile") 0.53f else 0.50f
                drawHead(w * headX, h * headY, w * 0.145f, h * 0.135f)
                val body = Path().apply {
                    // Neck & shoulders
                    moveTo(w * (headX - 0.05f), h * (headY + 0.13f))
                    lineTo(w * (headX - 0.06f), h * (headY + 0.20f))
                    quadraticTo(w * (headX - 0.24f), h * (headY + 0.23f), w * (headX - 0.30f), h * 0.84f)
                    moveTo(w * (headX + 0.05f), h * (headY + 0.13f))
                    lineTo(w * (headX + 0.06f), h * (headY + 0.20f))
                    quadraticTo(w * (headX + 0.24f), h * (headY + 0.23f), w * (headX + 0.30f), h * 0.84f)
                    // Eye-line subtle reference ticks
                    moveTo(w * (headX - 0.10f), h * (headY - 0.01f))
                    lineTo(w * (headX - 0.04f), h * (headY - 0.01f))
                    moveTo(w * (headX + 0.04f), h * (headY - 0.01f))
                    lineTo(w * (headX + 0.10f), h * (headY - 0.01f))
                }
                strokePath(body)
            }
            else -> {
                // DUO poses
                drawHead(w * 0.39f, h * 0.26f, w * 0.052f, h * 0.052f)
                drawHead(w * 0.61f, h * 0.29f, w * 0.050f, h * 0.050f)
                val body = Path().apply {
                    // Left person
                    moveTo(w * 0.28f, h * 0.37f)
                    quadraticTo(w * 0.39f, h * 0.33f, w * 0.49f, h * 0.37f)
                    moveTo(w * 0.30f, h * 0.38f)
                    lineTo(w * 0.32f, h * 0.60f)
                    lineTo(w * 0.31f, h * 0.87f)
                    moveTo(w * 0.47f, h * 0.38f)
                    lineTo(w * 0.46f, h * 0.60f)
                    lineTo(w * 0.47f, h * 0.87f)
                    // Right person
                    moveTo(w * 0.51f, h * 0.40f)
                    quadraticTo(w * 0.61f, h * 0.36f, w * 0.72f, h * 0.40f)
                    moveTo(w * 0.53f, h * 0.41f)
                    lineTo(w * 0.54f, h * 0.62f)
                    lineTo(w * 0.53f, h * 0.87f)
                    moveTo(w * 0.70f, h * 0.41f)
                    lineTo(w * 0.68f, h * 0.62f)
                    lineTo(w * 0.69f, h * 0.87f)
                }
                strokePath(body)
            }
        }
    }
}

/**
 * Compact horizontal pose picker strip designed to sit neatly in the black letterbox area
 * without obstructing the live camera viewfinder.
 */
@Composable
fun AiPoseSelectorStrip(
    activePoseIndex: Int,
    isIndonesian: Boolean,
    onSelectPose: (Int) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activePreset = AiPoseCatalog.presets.getOrNull(activePoseIndex)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.Black.copy(alpha = 0.88f))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (activePreset != null) {
            Text(
                text = if (isIndonesian) activePreset.tipId else activePreset.tipEn,
                color = Color(0xFFFBBF24),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (activePoseIndex < 0) Color(0xFFFBBF24).copy(alpha = 0.22f) else Color.White.copy(alpha = 0.10f))
                    .border(
                        width = 1.dp,
                        color = if (activePoseIndex < 0) Color(0xFFFBBF24) else Color.White.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(10.dp)
                    )
                    .clickable {
                        onSelectPose(-1)
                        onClose()
                    }
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text(
                    text = if (isIndonesian) "Off" else "Off",
                    color = if (activePoseIndex < 0) Color(0xFFFBBF24) else Color.White.copy(alpha = 0.85f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            AiPoseCatalog.presets.forEachIndexed { idx, preset ->
                val selected = idx == activePoseIndex
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) Color(0xFFFBBF24).copy(alpha = 0.22f) else Color.White.copy(alpha = 0.09f))
                        .border(
                            width = 1.dp,
                            color = if (selected) Color(0xFFFBBF24) else Color.White.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(10.dp)
                        )
                        .clickable { onSelectPose(idx) }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = if (isIndonesian) preset.nameId else preset.nameEn,
                        color = if (selected) Color(0xFFFBBF24) else Color.White.copy(alpha = 0.90f),
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }
    }
}
