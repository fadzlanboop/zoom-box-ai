package eu.indukto.zoombox.ai

import android.graphics.Bitmap

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import eu.indukto.zoombox.R
import eu.indukto.zoombox.liquidGlassRim
import eu.indukto.zoombox.ui.theme.FilmDarkColorScheme
import eu.indukto.zoombox.ui.theme.LocalUiStyle
import eu.indukto.zoombox.ui.theme.UiChrome
import eu.indukto.zoombox.ui.theme.UiStyle
import eu.indukto.zoombox.ui.theme.materialChrome
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

private val AccentYellow = Color(0xFFFFC83D)
private val LevelGreen = Color(0xFF4ADE80)
// iOS-calibrated fluid motion curves (unhurried, weighty Apple Camera feel)
private val ExpoOutEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
private val SmoothMorphEasing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)
private val LockGlowBrush = Brush.sweepGradient(
    listOf(
        Color(0xFF38BDF8),
        Color(0xFF60A5FA),
        Color(0xFFC084FC),
        Color(0xFFF472B6),
        Color(0xFFFDE047),
        Color(0xFF4ADE80),
        Color(0xFF38BDF8)
    )
)

@Composable
private fun Modifier.adaptiveAiPill(
    active: Boolean,
    cornerRadius: Dp = 20.dp
): Modifier {
    val style = LocalUiStyle.current
    val shape = RoundedCornerShape(cornerRadius)
    return if (style == UiStyle.MATERIAL) {
        this.materialChrome(
            shape = shape,
            fill = if (active) FilmDarkColorScheme.primaryContainer else Color(0xCC1E1C16)
        )
    } else {
        this
            .clip(shape)
            .background(
                if (active) {
                    Brush.linearGradient(listOf(Color(0x66FFC83D), Color(0x40C9971D)))
                } else {
                    Brush.linearGradient(listOf(Color(0x881C1B17), Color(0x6612110E)))
                },
                shape
            )
            .liquidGlassRim(
                cornerRadius = cornerRadius,
                rimColor = if (active) AccentYellow.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.45f),
                fallbackBorder = Brush.linearGradient(
                    listOf(
                        if (active) AccentYellow.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.35f),
                        Color.White.copy(alpha = 0.12f)
                    )
                )
            )
    }
}

/**
 * Top-left viewfinder control bar:
 * - **AI Auto** pill button (triggers interactive 4-stage Kapi-inspired flow)
 * - **Info (`i`)** circular button
 * - **Ghost Hologram** button
 */
@Composable
fun AiViewfinderControls(
    aiState: AiFramingUiState,
    hasGhost: Boolean,
    hasCapturedPhoto: Boolean = false,
    modifier: Modifier = Modifier,
    onAnalyzeClick: () -> Unit,
    onPickSubjectModeClick: () -> Unit = {},
    onInfoClick: () -> Unit,
    onPickGhostClick: () -> Unit,
    onToggleGhostControls: () -> Unit,
    onOpenReviewClick: () -> Unit = {}
) {
    val isActive = aiState.stage != AiFlowStage.IDLE
    val isPickMode = aiState.stage == AiFlowStage.PICK_SUBJECT
    val isIndonesian = Locale.getDefault().language.let { it == "in" || it == "id" }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Primary thumb-zone row: Pick Subject (DokaCam tap-to-pick) + AI Guide (GudoCam bottom-right)
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Tap-to-Pick Subject toggle
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .adaptiveAiPill(active = isPickMode, cornerRadius = 18.dp)
                    .clickable(enabled = !aiState.isLoading, onClick = onPickSubjectModeClick),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.CenterFocusStrong,
                    contentDescription = if (isIndonesian) "Pilih objek manual" else "Tap to pick subject",
                    tint = if (isPickMode) AccentYellow else Color.White.copy(alpha = 0.90f),
                    modifier = Modifier.size(18.dp)
                )
            }

            // Primary AI Guide button
            Row(
                modifier = Modifier
                    .height(36.dp)
                    .adaptiveAiPill(active = isActive && !isPickMode, cornerRadius = 18.dp)
                    .clickable(enabled = !aiState.isLoading, onClick = onAnalyzeClick)
                    .padding(horizontal = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (aiState.isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(13.dp),
                        strokeWidth = 1.9.dp,
                        color = AccentYellow
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = "AI Guide",
                        tint = if (isActive) AccentYellow else Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Text(
                    text = when {
                        aiState.isLoading -> if (isIndonesian) "Analisis..." else "Analyzing..."
                        aiState.stage == AiFlowStage.LOCKED -> if (isIndonesian) "AI Siap" else "AI Ready"
                        else -> "AI Guide"
                    },
                    color = if (isActive) AccentYellow else Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        // Secondary compact utility row right below AI Guide (easy thumb reach)
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .adaptiveAiPill(active = hasGhost, cornerRadius = 16.dp)
                    .clickable(onClick = if (hasGhost) onToggleGhostControls else onPickGhostClick),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Image,
                    contentDescription = "Ghost hologram",
                    tint = if (hasGhost) AccentYellow else Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(15.dp)
                )
            }

            Box(
                modifier = Modifier
                    .size(32.dp)
                    .adaptiveAiPill(active = isActive || aiState.error != null, cornerRadius = 16.dp)
                    .clickable(onClick = onInfoClick),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = "Info AI",
                    tint = if (isActive) AccentYellow else if (aiState.error != null) Color(0xFFFF7A7A) else Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(16.dp)
                )
            }

            if (hasCapturedPhoto) {
                Row(
                    modifier = Modifier
                        .height(32.dp)
                        .adaptiveAiPill(active = false, cornerRadius = 16.dp)
                        .clickable(onClick = onOpenReviewClick)
                        .padding(horizontal = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Compare,
                        contentDescription = "AI Review",
                        tint = AccentYellow,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Review",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * GudoCam-inspired right-edge vertical Intent selector (Orang / AUTO / Latar) in thumb reach.
 */
@Composable
fun AiIntentSlider(
    intent: AiCompositionIntent,
    modifier: Modifier = Modifier,
    onSelectIntent: (AiCompositionIntent) -> Unit
) {
    val isIndonesian = Locale.getDefault().language.let { it == "in" || it == "id" }
    Column(
        modifier = modifier
            .adaptiveAiPill(active = intent != AiCompositionIntent.AUTO, cornerRadius = 16.dp)
            .padding(horizontal = 5.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        listOf(
            AiCompositionIntent.PERSON,
            AiCompositionIntent.AUTO,
            AiCompositionIntent.BACKGROUND
        ).forEach { opt ->
            val selected = opt == intent
            val label = if (isIndonesian) opt.labelId else opt.labelEn
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (selected) AccentYellow else Color.Transparent)
                    .clickable { onSelectIntent(opt) }
                    .padding(horizontal = 7.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    color = if (selected) Color(0xFF16130A) else Color.White.copy(alpha = 0.78f),
                    fontSize = 9.sp,
                    fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Dedicated compact AI status bar placed in the black header area ABOVE the viewfinder
 * so the empty top strip is utilized cleanly and the camera preview stays 100% unobstructed.
 */
@Composable
fun AiTopStatusBar(
    aiState: AiFramingUiState,
    levelState: LevelState,
    modifier: Modifier = Modifier,
    onAlignedLock: () -> Unit = {}
) {
    val result = aiState.result
    val isIndonesian = Locale.getDefault().language.let { it == "in" || it == "id" }
    val bannerText: String? = when (aiState.stage) {
        AiFlowStage.PICK_SUBJECT -> {
            if (isIndonesian) "Ketuk objek di layar yang ingin difoto AI" else "Tap any subject on screen for AI"
        }
        // SCANNING renders its clean centered reference pill inside AiViewfinderOverlay (no duplicate!)
        AiFlowStage.SCANNING -> null
        AiFlowStage.SELECT_SUBJECT -> {
            if (isIndonesian) "Ketuk objek yang ingin difoto" else "Tap the subject to frame"
        }
        // ALIGN_CAMERA renders its live directional + posture banner inside AiViewfinderOverlay
        AiFlowStage.ALIGN_CAMERA -> null
        AiFlowStage.LOCKED -> {
            if (result != null && aiState.showBoxOverlay) {
                val ruleLabel = if (isIndonesian) result.rule.labelId else result.rule.labelEn
                val zoomStr = String.format(Locale.US, "%.1f", result.suggestedZoom)
                if (isIndonesian) "Pas! ${zoomStr}× • $ruleLabel" else "Locked! ${zoomStr}× • $ruleLabel"
            } else null
        }
        else -> null
    }

    if (bannerText != null) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
                .adaptiveAiPill(active = aiState.stage == AiFlowStage.LOCKED, cornerRadius = 14.dp)
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val isLand = levelState.orientationSnapDeg == 90 || levelState.orientationSnapDeg == -90
            Text(
                text = if (isLand) "Ai • LAND" else "Ai",
                color = AccentYellow,
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = bannerText,
                color = Color.White,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (aiState.stage == AiFlowStage.ALIGN_CAMERA) {
                Text(
                    text = stringResource(R.string.ai_btn_lock_now),
                    color = AccentYellow,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(AccentYellow.copy(alpha = 0.18f))
                        .clickable(onClick = onAlignedLock)
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                )
            }
        }
    }
}

@Composable
fun GhostHologramLayer(
    ghostState: GhostOverlayState,
    modifier: Modifier = Modifier,
    onTransform: (scale: Float, offset: Offset) -> Unit
) {
    val bmp = ghostState.bitmap ?: return
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .pointerInput(bmp) {
                detectTransformGestures { _, pan, zoom, _ ->
                    onTransform(
                        (ghostState.scale * zoom).coerceIn(0.4f, 3.5f),
                        ghostState.offset + pan
                    )
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = "Ghost hologram referensi",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .alpha(ghostState.opacity.coerceIn(0.05f, 0.9f))
                .graphicsLayer {
                    scaleX = ghostState.scale
                    scaleY = ghostState.scale
                    translationX = ghostState.offset.x
                    translationY = ghostState.offset.y
                }
        )
    }
}

/**
 * Draws pro-photographer composition guides (Rule of Thirds, Golden Ratio, Horizon 1/3-2/3,
 * Portrait Eye-Line, Symmetry/Leading Lines, Combined) cleanly inside the locked yellow frame.
 */
private fun DrawScope.drawProCompositionGuide(
    rule: CompositionRule,
    left: Float,
    top: Float,
    w: Float,
    h: Float,
    targetX: Float,
    targetY: Float
) {
    val subtleGrid = Color.White.copy(alpha = 0.24f)
    val goldGuide = AccentYellow.copy(alpha = 0.62f)
    val thinStroke = 1.dp.toPx()
    val dashStroke = 1.4.dp.toPx()
    val dashEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))

    val px = left + targetX.coerceIn(0.15f, 0.85f) * w
    val py = top + targetY.coerceIn(0.15f, 0.85f) * h

    fun drawPowerPoint(x: Float, y: Float) {
        drawCircle(
            color = AccentYellow.copy(alpha = 0.25f),
            radius = 12.dp.toPx(),
            center = Offset(x, y)
        )
        drawCircle(
            color = AccentYellow.copy(alpha = 0.92f),
            radius = 7.dp.toPx(),
            center = Offset(x, y),
            style = Stroke(width = 1.6.dp.toPx())
        )
        drawCircle(
            color = AccentYellow,
            radius = 2.4.dp.toPx(),
            center = Offset(x, y)
        )
    }

    when (rule) {
        CompositionRule.RULE_OF_THIRDS -> {
            val x1 = left + w / 3f
            val x2 = left + w * 2f / 3f
            val y1 = top + h / 3f
            val y2 = top + h * 2f / 3f
            drawLine(subtleGrid, Offset(x1, top), Offset(x1, top + h), thinStroke)
            drawLine(subtleGrid, Offset(x2, top), Offset(x2, top + h), thinStroke)
            drawLine(subtleGrid, Offset(left, y1), Offset(left + w, y1), thinStroke)
            drawLine(subtleGrid, Offset(left, y2), Offset(left + w, y2), thinStroke)
            drawPowerPoint(px, py)
        }
        CompositionRule.GOLDEN_RATIO -> {
            val x1 = left + w * 0.382f
            val x2 = left + w * 0.618f
            val y1 = top + h * 0.382f
            val y2 = top + h * 0.618f
            val phiCol = AccentYellow.copy(alpha = 0.26f)
            drawLine(phiCol, Offset(x1, top), Offset(x1, top + h), thinStroke)
            drawLine(phiCol, Offset(x2, top), Offset(x2, top + h), thinStroke)
            drawLine(phiCol, Offset(left, y1), Offset(left + w, y1), thinStroke)
            drawLine(phiCol, Offset(left, y2), Offset(left + w, y2), thinStroke)
            drawPowerPoint(px, py)
        }
        CompositionRule.HORIZON_LOW_SKY -> {
            val horizonY = top + h * 0.667f
            drawLine(goldGuide, Offset(left, horizonY), Offset(left + w, horizonY), dashStroke, pathEffect = dashEffect)
            drawLine(subtleGrid, Offset(left + w / 3f, top), Offset(left + w / 3f, top + h), thinStroke)
            drawLine(subtleGrid, Offset(left + w * 2f / 3f, top), Offset(left + w * 2f / 3f, top + h), thinStroke)
        }
        CompositionRule.HORIZON_HIGH_LAND -> {
            val horizonY = top + h * 0.333f
            drawLine(goldGuide, Offset(left, horizonY), Offset(left + w, horizonY), dashStroke, pathEffect = dashEffect)
            drawLine(subtleGrid, Offset(left + w / 3f, top), Offset(left + w / 3f, top + h), thinStroke)
            drawLine(subtleGrid, Offset(left + w * 2f / 3f, top), Offset(left + w * 2f / 3f, top + h), thinStroke)
        }
        CompositionRule.PORTRAIT_EYE_LINE -> {
            val eyeY = top + h * 0.333f
            val cx = left + w * 0.5f
            drawLine(goldGuide, Offset(left, eyeY), Offset(left + w, eyeY), dashStroke, pathEffect = dashEffect)
            drawLine(subtleGrid, Offset(cx, top), Offset(cx, top + h), thinStroke)
            drawPowerPoint(px, eyeY)
        }
        CompositionRule.SYMMETRY_LEADING -> {
            val cx = left + w * 0.5f
            drawLine(goldGuide, Offset(cx, top), Offset(cx, top + h), dashStroke, pathEffect = dashEffect)
            drawLine(subtleGrid, Offset(left, top + h), Offset(px, py), thinStroke)
            drawLine(subtleGrid, Offset(left + w, top + h), Offset(px, py), thinStroke)
            drawPowerPoint(px, py)
        }
        CompositionRule.COMBINED_THIRDS_HORIZON -> {
            val horizonY = top + h * 0.667f
            val x1 = left + w / 3f
            val x2 = left + w * 2f / 3f
            drawLine(goldGuide, Offset(left, horizonY), Offset(left + w, horizonY), dashStroke, pathEffect = dashEffect)
            drawLine(subtleGrid, Offset(x1, top), Offset(x1, top + h), thinStroke)
            drawLine(subtleGrid, Offset(x2, top), Offset(x2, top + h), thinStroke)
            drawPowerPoint(px, py)
        }
        CompositionRule.NATURAL_FRAME -> {
            val leftBand = left + w * 0.18f
            val rightBand = left + w * 0.82f
            drawLine(goldGuide, Offset(leftBand, top), Offset(leftBand, top + h), dashStroke, pathEffect = dashEffect)
            drawLine(goldGuide, Offset(rightBand, top), Offset(rightBand, top + h), dashStroke, pathEffect = dashEffect)
            drawLine(subtleGrid, Offset(left, top + h * 0.667f), Offset(left + w, top + h * 0.667f), thinStroke)
            drawPowerPoint(px, py)
        }
        CompositionRule.TRIANGLE_PYRAMID -> {
            // GudoCam-style golden dashed composition triangle
            val apex = Offset(left + w * 0.5f, top + h * 0.18f)
            val bl = Offset(left + w * 0.12f, top + h * 0.85f)
            val br = Offset(left + w * 0.88f, top + h * 0.85f)
            drawLine(goldGuide, apex, bl, dashStroke, pathEffect = dashEffect)
            drawLine(goldGuide, apex, br, dashStroke, pathEffect = dashEffect)
            drawLine(goldGuide, bl, br, dashStroke, pathEffect = dashEffect)
            drawPowerPoint(px, py)
        }
        CompositionRule.DIAGONAL_DYNAMIC -> {
            drawLine(goldGuide, Offset(left, top + h), Offset(left + w, top), dashStroke, pathEffect = dashEffect)
            drawLine(subtleGrid, Offset(left, top), Offset(left + w, top + h), thinStroke)
            drawPowerPoint(px, py)
        }
        CompositionRule.NEGATIVE_SPACE -> {
            val splitX = left + w * 0.68f
            drawLine(goldGuide, Offset(splitX, top), Offset(splitX, top + h), dashStroke, pathEffect = dashEffect)
            drawPowerPoint(px, py)
        }
        CompositionRule.SILHOUETTE_BACKLIGHT -> {
            val horizonY = top + h * 0.72f
            drawLine(goldGuide, Offset(left, horizonY), Offset(left + w, horizonY), dashStroke, pathEffect = dashEffect)
            drawPowerPoint(px, py)
        }
        CompositionRule.FLAT_LAY_OVERHEAD -> {
            val cx = left + w * 0.5f
            val cy = top + h * 0.5f
            drawLine(goldGuide, Offset(cx, top), Offset(cx, top + h), dashStroke, pathEffect = dashEffect)
            drawLine(goldGuide, Offset(left, cy), Offset(left + w, cy), dashStroke, pathEffect = dashEffect)
            drawPowerPoint(cx, cy)
        }
        CompositionRule.LOW_ANGLE_HERO -> {
            val horizonY = top + h * 0.75f
            drawLine(goldGuide, Offset(left, horizonY), Offset(left + w, horizonY), dashStroke, pathEffect = dashEffect)
            drawLine(subtleGrid, Offset(left + w * 0.5f, top), Offset(left + w * 0.5f, top + h), thinStroke)
            drawPowerPoint(px, py)
        }
        CompositionRule.CENTER_DOMINANT -> {
            val cx = left + w * 0.5f
            val cy = top + h * 0.5f
            drawLine(goldGuide, Offset(cx, top), Offset(cx, top + h), dashStroke, pathEffect = dashEffect)
            drawLine(subtleGrid, Offset(left, cy), Offset(left + w, cy), thinStroke)
            drawPowerPoint(cx, cy)
        }
    }
}

/**
 * Interactive 4-stage Kapi-inspired AI overlay adapted to Zoom Box's square theme:
 * 1. [AiFlowStage.SELECT_SUBJECT]: Tappable white corner-bracket boxes on detected objects
 * 2. [AiFlowStage.ALIGN_CAMERA]: Smooth gyroscope-driven alignment toward pro-photographer target point
 * 3. [AiFlowStage.LOCKED]: "Ting!" chime + luminous gradient border glow + yellow box + pro composition guides
 */
@Composable
fun AiViewfinderOverlay(
    aiState: AiFramingUiState,
    levelState: LevelState,
    showLeveler: Boolean,
    modifier: Modifier = Modifier,
    onSelectSubject: (Int) -> Unit,
    onAlignedLock: () -> Unit,
    onSelectAngle: (Int) -> Unit,
    onUndoZoom: (Float) -> Unit,
    onDismissBox: () -> Unit,
    onOpenInfo: () -> Unit,
    onTapPickSubject: (Offset) -> Unit = {},
    onApplyAiFilter: (String) -> Unit = {},
    onUndoAiFilter: () -> Unit = {},
    onZoomInMore: () -> Unit = {}
) {
    val animatedRollState = animateFloatAsState(
        targetValue = levelState.rollDegrees,
        animationSpec = spring(stiffness = 180f, dampingRatio = 0.88f),
        label = "horizon_roll"
    )
    val isLevel by remember { derivedStateOf { abs(animatedRollState.value) <= 1.8f } }
    val result = aiState.result

    // Compute live normalized alignment offset (-1f..1f) during ALIGN_CAMERA
    // Softened gain (28° span) & anchored to activeAngle's photographer target point (targetX, targetY)
    var alignNormX = 0f
    var alignNormY = 0f
    var userAlignX = 0f
    var userAlignY = 0f
    var alignDist = 1f
    var liveAnchorYaw by remember(aiState.stage, result?.selectedSubjectIndex, result?.selectedAngleIndex) {
        mutableStateOf<Float?>(null)
    }
    var liveAnchorPitch by remember(aiState.stage, result?.selectedSubjectIndex, result?.selectedAngleIndex) {
        mutableStateOf<Float?>(null)
    }
    if (aiState.stage == AiFlowStage.ALIGN_CAMERA && result != null) {
        if (liveAnchorYaw == null && levelState.hasSensor) {
            liveAnchorYaw = levelState.yawDegrees
            liveAnchorPitch = levelState.pitchDegrees
        }
        val baseYaw = liveAnchorYaw ?: result.anchorYaw
        val basePitch = liveAnchorPitch ?: result.anchorPitch

        // Anchor target to the pro-photographer composition point (targetX, targetY) —
        // supports off-center Rule of Thirds / Negative Space / Scenic Dominance (left/right/lower third)
        // as well as centered symmetry/frame-in-frame in ALL 360° orientations (Portrait, Landscape L/R, 180°).
        val desiredX = result.activeAngle.targetX.coerceIn(0.24f, 0.76f)
        val desiredY = result.activeAngle.targetY.coerceIn(0.26f, 0.74f)
        val liveSubX = aiState.trackedCenterX ?: result.box.centerX
        val liveSubY = aiState.trackedCenterY ?: result.box.centerY
        val sox = (liveSubX - desiredX) * 1.25f
        val soy = (liveSubY - desiredY) * 1.25f

        val snapDeg = levelState.orientationSnapDeg
        val (initUserX, initUserY) = when (snapDeg) {
            90 -> soy to -sox
            -90 -> -soy to sox
            180 -> -sox to -soy
            else -> sox to soy
        }

        var dyaw = levelState.yawDegrees - baseYaw
        while (dyaw > 180f) dyaw -= 360f
        while (dyaw < -180f) dyaw += 360f
        val dpitch = (levelState.pitchDegrees - basePitch).coerceIn(-45f, 45f)

        // Verified via 4-orientation 3D matrix simulation against Direct Vector Math in LevelSensor.kt:
        // In user-upright space:
        // Turn phone LEFT  -> dyaw < 0   -> -dyaw/16 > 0 (LEFT box slides RIGHT into target)
        // Turn phone RIGHT -> dyaw > 0   -> -dyaw/16 < 0 (RIGHT box slides LEFT into target)
        // Tilt camera UP   -> dpitch > 0 -> +dpitch/16 > 0 (UPPER box slides DOWN into target)
        // Tilt camera DOWN -> dpitch < 0 -> +dpitch/16 < 0 (LOWER box slides UP into target)
        userAlignX = (initUserX - dyaw / 16f).coerceIn(-0.85f, 0.85f)
        userAlignY = (initUserY + dpitch / 16f).coerceIn(-0.85f, 0.85f)

        val (sxAlign, syAlign) = when (snapDeg) {
            90 -> -userAlignY to userAlignX
            -90 -> userAlignY to -userAlignX
            180 -> -userAlignX to -userAlignY
            else -> userAlignX to userAlignY
        }
        alignNormX = sxAlign
        alignNormY = syAlign
        alignDist = hypot(userAlignX, userAlignY)
    }

    // Hold steady inside the target square for 420ms -> trigger "TING!" lock-on + Auto-Zoom
    val isInsideTarget = aiState.stage == AiFlowStage.ALIGN_CAMERA && alignDist <= 0.16f
    var hasLockedThisStage by remember(aiState.stage, result) { mutableStateOf(false) }
    LaunchedEffect(isInsideTarget, hasLockedThisStage) {
        if (isInsideTarget && !hasLockedThisStage) {
            delay(320)
            hasLockedThisStage = true
            onAlignedLock()
        }
    }

    val isIndonesian = Locale.getDefault().language.let { it == "in" || it == "id" }

    BoxWithConstraints(modifier = modifier) {
        val containerW = maxWidth
        val containerH = maxHeight

        // 00. Brief floating pop-up toast after AI lock auto-dismisses overlay & rainbow border
        AnimatedVisibility(
            visible = aiState.successToast != null && aiState.stage == AiFlowStage.IDLE,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 56.dp, start = 16.dp, end = 16.dp)
        ) {
            val parts = aiState.successToast.orEmpty().split("\n", limit = 2)
            val headline = parts.firstOrNull().orEmpty()
            val detail = parts.getOrNull(1).orEmpty()
            Row(
                modifier = Modifier
                    .adaptiveAiPill(active = true, cornerRadius = 16.dp)
                    .padding(horizontal = 13.dp, vertical = 9.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = LevelGreen,
                    modifier = Modifier
                        .padding(top = 1.dp)
                        .size(16.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = headline,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (detail.isNotBlank()) {
                        Text(
                            text = detail,
                            color = Color.White.copy(alpha = 0.88f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Normal,
                            lineHeight = 14.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // 0A. Reference-video SCANNING sparkle particle shimmer + centered status pill (00:00)
        if (aiState.stage == AiFlowStage.SCANNING) {
            val infiniteTransition = rememberInfiniteTransition(label = "ai_scan_sparkles")
            val shimmerPhaseState = infiniteTransition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 2200, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "sparkle_phase"
            )
            val sparkleSeeds = remember {
                arrayOf(
                    0.12f to 0.18f, 0.24f to 0.32f, 0.16f to 0.52f, 0.30f to 0.70f,
                    0.82f to 0.20f, 0.74f to 0.38f, 0.88f to 0.56f, 0.78f to 0.76f,
                    0.46f to 0.22f, 0.58f to 0.30f, 0.42f to 0.62f, 0.64f to 0.68f,
                    0.20f to 0.80f, 0.52f to 0.46f, 0.86f to 0.34f, 0.36f to 0.40f,
                    0.68f to 0.16f, 0.14f to 0.66f, 0.50f to 0.82f, 0.72f to 0.52f
                )
            }
            Canvas(modifier = Modifier.fillMaxSize()) {
                val shimmerPhase = shimmerPhaseState.value
                sparkleSeeds.forEachIndexed { idx, (fx, fy) ->
                    val phase = (shimmerPhase + idx * 0.17f) % 1f
                    val pulse = kotlin.math.sin(phase * Math.PI).toFloat().coerceIn(0f, 1f)
                    val cx = size.width * fx
                    val cy = size.height * fy
                    val r = (2.2.dp.toPx() + pulse * 3.8.dp.toPx())
                    val alpha = (0.18f + pulse * 0.72f)
                    drawCircle(
                        color = Color(0xFFBAE6FD).copy(alpha = alpha * 0.45f),
                        radius = r * 1.9f,
                        center = Offset(cx, cy)
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = alpha),
                        radius = r * 0.65f,
                        center = Offset(cx, cy)
                    )
                }
            }
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 18.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0x9912161E))
                    .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(18.dp))
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = if (isIndonesian) "AI sedang menganalisis" else "AI is analyzing",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (isIndonesian) "Tahan sebentar..." else "Please hold still",
                    color = AccentYellow,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // 0B. Reference-video 3-phase LOCKED animation:
        //   Phase 1 (0..680ms):    Glowing frame glides gently from full screen (1.0) onto the AI target/crop box
        //   Phase 2 (680..1160ms): Calm iOS-style hold on the target crop box with dark outer mask so framing reads clearly
        //   Phase 3 (1160..1880ms): Frame expands smoothly to full viewfinder (1.0) in sync with real hardware zoom-in
        val frameApproachAnim = remember(aiState.stage, result) { Animatable(0f) }
        val zoomExpandAnim = remember(aiState.stage, result) { Animatable(0f) }
        LaunchedEffect(aiState.stage, result) {
            if (aiState.stage == AiFlowStage.LOCKED && result != null) {
                frameApproachAnim.snapTo(0f)
                zoomExpandAnim.snapTo(0f)
                // Phase 1: Frame glides gently & hugs the AI recommended crop area (680ms, iOS fluid ease-out)
                frameApproachAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 680, easing = ExpoOutEasing)
                )
                // Phase 2: Calm hold on target crop preview so framing is clearly readable (480ms)
                delay(480L)
                // Phase 3: Expand frame to full viewfinder edges simultaneously with VSync hardware zoom-in (720ms)
                zoomExpandAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 720, easing = SmoothMorphEasing)
                )
            }
        }
        val lockedUiRevealed by remember(aiState.stage, result) {
            derivedStateOf { zoomExpandAnim.value >= 0.65f }
        }
        if (aiState.stage == AiFlowStage.LOCKED && aiState.showBoxOverlay && result != null) {
            val targetCropFrac = (1f / result.suggestedZoom.coerceIn(1.25f, 4.2f)).coerceIn(0.32f, 0.78f)
            val subCx = (aiState.trackedCenterX ?: result.box.centerX).coerceIn(0.32f, 0.68f)
            val subCy = (aiState.trackedCenterY ?: result.box.centerY).coerceIn(0.32f, 0.68f)
            val reusableHolePath = remember { Path() }
            // Read anim values strictly inside Canvas draw phase -> 0 Compose recompositions, pure 60/120fps GPU draw!
            Canvas(modifier = Modifier.fillMaxSize()) {
                val approachT = frameApproachAnim.value
                val expandT = zoomExpandAnim.value
                val curFrac = if (expandT <= 0f) {
                    1f - (1f - targetCropFrac) * approachT
                } else {
                    targetCropFrac + (1f - targetCropFrac) * expandT
                }
                val focusWeight = approachT * (1f - expandT) * 0.45f
                val centerNormX = 0.5f + (subCx - 0.5f) * focusWeight
                val centerNormY = 0.5f + (subCy - 0.5f) * focusWeight
                val dimAlpha = (0.60f * approachT * (1f - expandT)).coerceIn(0f, 0.60f)

                val fw = size.width * curFrac
                val fh = size.height * curFrac
                val fl = (size.width * centerNormX - fw * 0.5f).coerceIn(0f, (size.width - fw).coerceAtLeast(0f))
                val ft = (size.height * centerNormY - fh * 0.5f).coerceIn(0f, (size.height - fh).coerceAtLeast(0f))
                val corner = (22.dp.toPx() * (0.85f + 0.15f * approachT * (1f - expandT)))

                if (dimAlpha > 0.01f) {
                    reusableHolePath.reset()
                    reusableHolePath.addRoundRect(
                        androidx.compose.ui.geometry.RoundRect(
                            left = fl,
                            top = ft,
                            right = fl + fw,
                            bottom = ft + fh,
                            cornerRadius = CornerRadius(corner, corner)
                        )
                    )
                    clipPath(reusableHolePath, clipOp = ClipOp.Difference) {
                        drawRect(color = Color.Black.copy(alpha = dimAlpha))
                    }
                }

                // Soft outer cyan/iridescent aura
                drawRoundRect(
                    brush = LockGlowBrush,
                    topLeft = Offset(fl, ft),
                    size = Size(fw, fh),
                    cornerRadius = CornerRadius(corner, corner),
                    style = Stroke(width = (6.dp.toPx() - 2.dp.toPx() * expandT)),
                    alpha = 0.32f
                )
                // Crisp luminous iridescent frame border
                val strokePx = (3.4.dp.toPx() - 0.6.dp.toPx() * expandT)
                drawRoundRect(
                    brush = LockGlowBrush,
                    topLeft = Offset(fl + strokePx / 2f, ft + strokePx / 2f),
                    size = Size((fw - strokePx).coerceAtLeast(1f), (fh - strokePx).coerceAtLeast(1f)),
                    cornerRadius = CornerRadius(corner, corner),
                    style = Stroke(width = strokePx)
                )
            }
        }

        // 1. Live Horizon Leveler Line (only shown during ALIGN_CAMERA / LOCKED)
        if (showLeveler && aiState.stage != AiFlowStage.SELECT_SUBJECT) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val halfLen = size.width * 0.16f
                val color = if (isLevel) LevelGreen.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.50f)
                val stroke = if (isLevel) 2.2.dp.toPx() else 1.4.dp.toPx()

                val snapRad = Math.toRadians(levelState.orientationSnapDeg.toDouble())
                val sCos = kotlin.math.cos(snapRad).toFloat()
                val sSin = kotlin.math.sin(snapRad).toFloat()
                val tickInner = halfLen + 4.dp.toPx()
                val tickOuter = halfLen + 14.dp.toPx()

                drawLine(
                    color = Color.White.copy(alpha = 0.35f),
                    start = Offset(cx - sCos * tickOuter, cy - sSin * tickOuter),
                    end = Offset(cx - sCos * tickInner, cy - sSin * tickInner),
                    strokeWidth = 1.5.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = Color.White.copy(alpha = 0.35f),
                    start = Offset(cx + sCos * tickInner, cy + sSin * tickInner),
                    end = Offset(cx + sCos * tickOuter, cy + sSin * tickOuter),
                    strokeWidth = 1.5.dp.toPx(),
                    cap = StrokeCap.Round
                )

                val rad = Math.toRadians((levelState.orientationSnapDeg + animatedRollState.value).toDouble())
                val dx = (kotlin.math.cos(rad) * halfLen).toFloat()
                val dy = (kotlin.math.sin(rad) * halfLen).toFloat()
                drawLine(
                    color = color,
                    start = Offset(cx - dx, cy - dy),
                    end = Offset(cx + dx, cy + dy),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round
                )
            }
        }

        // 2. Kapi-style top translucent instruction banner
        val bannerText: String? = when (aiState.stage) {
            AiFlowStage.PICK_SUBJECT -> {
                if (isIndonesian) "Ketuk objek di layar yang ingin difoto AI" else "Tap any subject on screen for AI"
            }
            AiFlowStage.SCANNING -> {
                if (isIndonesian) "AI sedang menganalisis, tahan sebentar..." else "AI is analyzing, please hold still..."
            }
            AiFlowStage.SELECT_SUBJECT -> {
                if (isIndonesian) "Ketuk objek yang ingin difoto" else "Tap the subject to frame"
            }
            AiFlowStage.ALIGN_CAMERA -> {
                val ruleTag = result?.let { if (isIndonesian) it.rule.labelId else it.rule.labelEn }.orEmpty()
                val suffix = if (ruleTag.isNotBlank()) " • $ruleTag" else ""
                if (!levelState.hasSensor) {
                    stringResource(R.string.ai_stage_align_no_sensor)
                } else if (isInsideTarget) {
                    if (isIndonesian) "Pas! Mengunci & Auto-Zoom..." else "Locked! Auto-zooming..."
                } else {
                    if (isIndonesian) "Arahkan ke lingkaran berwarna$suffix" else "Aim at the colored ring$suffix"
                }
            }
            AiFlowStage.LOCKED -> null
            else -> null
        }

        if (bannerText != null && aiState.stage == AiFlowStage.ALIGN_CAMERA) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 12.dp, start = 12.dp, end = 48.dp)
                    .fillMaxWidth()
                    .adaptiveAiPill(active = aiState.stage == AiFlowStage.LOCKED, cornerRadius = 14.dp)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Ai",
                    color = AccentYellow,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                val postureHint: Pair<String, Color>? = if (aiState.stage == AiFlowStage.ALIGN_CAMERA && levelState.hasSensor && result != null) {
                    val p = levelState.pitchDegrees
                    when (result.rule) {
                        CompositionRule.FLAT_LAY_OVERHEAD -> {
                            if (p > -74f) {
                                (if (isIndonesian) "Arahkan HP tegak lurus 90° ke bawah (Flat-Lay)" else "Point phone straight down 90° (Flat-Lay)") to AccentYellow
                            } else {
                                (if (isIndonesian) "Sudut Flat-Lay 90° pas ✓" else "90° Flat-Lay angle ideal ✓") to LevelGreen
                            }
                        }
                        CompositionRule.LOW_ANGLE_HERO -> {
                            if (p < 8f) {
                                (if (isIndonesian) "Rendahkan HP & dongakkan sedikit ke atas" else "Lower phone & tilt slightly upward") to AccentYellow
                            } else {
                                (if (isIndonesian) "Sudut Low-Angle pas ✓" else "Low-angle tilt ideal ✓") to LevelGreen
                            }
                        }
                        CompositionRule.RULE_OF_THIRDS,
                        CompositionRule.PORTRAIT_EYE_LINE,
                        CompositionRule.SYMMETRY_LEADING,
                        CompositionRule.GOLDEN_RATIO,
                        CompositionRule.NEGATIVE_SPACE,
                        CompositionRule.HORIZON_LOW_SKY,
                        CompositionRule.HORIZON_HIGH_LAND,
                        CompositionRule.COMBINED_THIRDS_HORIZON -> {
                            if (p < -24f && p > -72f) {
                                val deg = abs(p).roundToInt()
                                (if (isIndonesian) "Tegakkan HP sejajar subjek (miring ${deg}° ke bawah)" else "Hold phone upright at subject level (${deg}° tilt down)") to AccentYellow
                            } else if (abs(p) <= 18f && isLevel) {
                                (if (isIndonesian) "Posisi HP tegak & lurus ✓" else "Phone upright & level ✓") to LevelGreen
                            } else null
                        }
                        else -> null
                    }
                } else null

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = bannerText,
                        color = Color.White,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 15.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (postureHint != null) {
                        Text(
                            text = postureHint.first,
                            color = postureHint.second,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (aiState.stage == AiFlowStage.ALIGN_CAMERA) {
                    Text(
                        text = stringResource(R.string.ai_btn_lock_now),
                        color = AccentYellow,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(AccentYellow.copy(alpha = 0.16f))
                            .clickable(onClick = onAlignedLock)
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }
        }

        // 2b. STAGE 0 (DokaCam Tap-to-Pick): Tap any subject on viewfinder before AI renders
        if (aiState.stage == AiFlowStage.PICK_SUBJECT) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures { tapOffset ->
                            val nx = (tapOffset.x / size.width.coerceAtLeast(1)).coerceIn(0.08f, 0.92f)
                            val ny = (tapOffset.y / size.height.coerceAtLeast(1)).coerceIn(0.10f, 0.90f)
                            onTapPickSubject(Offset(nx, ny))
                        }
                    }
            )
        }

        // 2c. SCANNING indicator box on user-tapped subject (DokaCam / Kapi Cam style)
        val tappedPt = aiState.tappedPoint
        if (aiState.stage == AiFlowStage.SCANNING && tappedPt != null) {
            val boxW = 96.dp
            val boxH = 96.dp
            val bx = (containerW * tappedPt.x - boxW / 2f).coerceIn(8.dp, (containerW - boxW - 8.dp).coerceAtLeast(8.dp))
            val by = (containerH * tappedPt.y - boxH / 2f).coerceIn(56.dp, (containerH - boxH - 40.dp).coerceAtLeast(56.dp))
            Column(
                modifier = Modifier.offset(x = bx, y = by),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Canvas(modifier = Modifier.size(width = boxW, height = boxH)) {
                    val c = 20.dp.toPx()
                    val st = 3.dp.toPx()
                    drawLine(AccentYellow, Offset(0f, 0f), Offset(c, 0f), st, StrokeCap.Round)
                    drawLine(AccentYellow, Offset(0f, 0f), Offset(0f, c), st, StrokeCap.Round)
                    drawLine(AccentYellow, Offset(size.width, 0f), Offset(size.width - c, 0f), st, StrokeCap.Round)
                    drawLine(AccentYellow, Offset(size.width, 0f), Offset(size.width, c), st, StrokeCap.Round)
                    drawLine(AccentYellow, Offset(0f, size.height), Offset(c, size.height), st, StrokeCap.Round)
                    drawLine(AccentYellow, Offset(0f, size.height), Offset(0f, size.height - c), st, StrokeCap.Round)
                    drawLine(AccentYellow, Offset(size.width, size.height), Offset(size.width - c, size.height), st, StrokeCap.Round)
                    drawLine(AccentYellow, Offset(size.width, size.height), Offset(size.width, size.height - c), st, StrokeCap.Round)
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(AccentYellow)
                        .padding(horizontal = 10.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = if (isIndonesian) "Subjek" else "Subject",
                        color = Color(0xFF16130A),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }

        // 3. STAGE 1: Interactive Subject Selection (tappable white corner brackets)
        if (aiState.stage == AiFlowStage.SELECT_SUBJECT && result != null) {
            result.subjects.forEachIndexed { idx, sub ->
                val bx = containerW * sub.box.left
                val by = containerH * sub.box.top
                val bw = (containerW * sub.box.width).coerceAtLeast(64.dp)
                val bh = (containerH * sub.box.height).coerceAtLeast(64.dp)
                Box(
                    modifier = Modifier
                        .offset(x = bx, y = by)
                        .size(width = bw, height = bh)
                        .clickable { onSelectSubject(idx) }
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val c = (minOf(size.width, size.height) * 0.24f).coerceIn(14.dp.toPx(), 26.dp.toPx())
                        val st = 2.8.dp.toPx()
                        val col = Color.White
                        drawLine(col, Offset(0f, 0f), Offset(c, 0f), st, StrokeCap.Round)
                        drawLine(col, Offset(0f, 0f), Offset(0f, c), st, StrokeCap.Round)
                        drawLine(col, Offset(size.width, 0f), Offset(size.width - c, 0f), st, StrokeCap.Round)
                        drawLine(col, Offset(size.width, 0f), Offset(size.width, c), st, StrokeCap.Round)
                        drawLine(col, Offset(0f, size.height), Offset(c, size.height), st, StrokeCap.Round)
                        drawLine(col, Offset(0f, size.height), Offset(0f, size.height - c), st, StrokeCap.Round)
                        drawLine(col, Offset(size.width, size.height), Offset(size.width - c, size.height), st, StrokeCap.Round)
                        drawLine(col, Offset(size.width, size.height), Offset(size.width, size.height - c), st, StrokeCap.Round)
                    }
                    val labelAlign = when (idx % 3) {
                        0 -> Alignment.TopCenter
                        1 -> Alignment.BottomCenter
                        else -> Alignment.Center
                    }
                    Text(
                        text = sub.name,
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(labelAlign)
                            .padding(horizontal = 4.dp, vertical = 4.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xCC000000))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }
        }

        // 4. STAGE 2: Smooth Pro-Photographer Target Alignment Guide
        if (aiState.stage == AiFlowStage.ALIGN_CAMERA && result != null) {
            val animXState = animateFloatAsState(
                targetValue = alignNormX,
                animationSpec = spring(stiffness = 155f, dampingRatio = 0.88f),
                label = "align_x"
            )
            val animYState = animateFloatAsState(
                targetValue = alignNormY,
                animationSpec = spring(stiffness = 155f, dampingRatio = 0.88f),
                label = "align_y"
            )
            Canvas(modifier = Modifier.fillMaxSize()) {
                // Pro-photographer composition target box (supports off-center left/right/lower third or center)
                val desiredX = result.activeAngle.targetX.coerceIn(0.24f, 0.76f)
                val desiredY = result.activeAngle.targetY.coerceIn(0.26f, 0.74f)
                val tx = size.width * desiredX
                val ty = size.height * desiredY
                val maxTravelX = size.width * 0.32f
                val maxTravelY = size.height * 0.28f

                // Subtle 3x3 photographer reference grid in Stage 2
                val gridCol = Color.White.copy(alpha = 0.16f)
                val gStroke = 1.dp.toPx()
                drawLine(gridCol, Offset(size.width / 3f, 0f), Offset(size.width / 3f, size.height), gStroke)
                drawLine(gridCol, Offset(size.width * 2f / 3f, 0f), Offset(size.width * 2f / 3f, size.height), gStroke)
                drawLine(gridCol, Offset(0f, size.height / 3f), Offset(size.width, size.height / 3f), gStroke)
                drawLine(gridCol, Offset(0f, size.height * 2f / 3f), Offset(size.width, size.height * 2f / 3f), gStroke)

                // Reference-video glowing Colored Ring anchored at photographer target point (00:01-00:02)
                val ringRadius = if (isInsideTarget) 24.dp.toPx() else 21.dp.toPx()
                drawCircle(
                    brush = LockGlowBrush,
                    radius = ringRadius + 5.dp.toPx(),
                    center = Offset(tx, ty),
                    style = Stroke(width = 6.dp.toPx()),
                    alpha = if (isInsideTarget) 0.45f else 0.25f
                )
                if (isInsideTarget) {
                    drawCircle(
                        color = LevelGreen,
                        radius = ringRadius,
                        center = Offset(tx, ty),
                        style = Stroke(width = 3.5.dp.toPx())
                    )
                } else {
                    drawCircle(
                        brush = LockGlowBrush,
                        radius = ringRadius,
                        center = Offset(tx, ty),
                        style = Stroke(width = 3.2.dp.toPx())
                    )
                }

                // Sleek white 4-point star/crosshair sliding smoothly into the colored ring
                val indCx = (tx + animXState.value * maxTravelX).coerceIn(28.dp.toPx(), size.width - 28.dp.toPx())
                val indCy = (ty + animYState.value * maxTravelY).coerceIn(90.dp.toPx(), size.height - 60.dp.toPx())
                if (!isInsideTarget) {
                    drawLine(
                        color = Color.White.copy(alpha = 0.55f),
                        start = Offset(tx, ty),
                        end = Offset(indCx, indCy),
                        strokeWidth = 1.4.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 7f)),
                        cap = StrokeCap.Round
                    )
                }
                val crossLen = 11.dp.toPx()
                val crossCol = if (isInsideTarget) LevelGreen else Color.White
                drawCircle(
                    color = crossCol.copy(alpha = 0.28f),
                    radius = 12.dp.toPx(),
                    center = Offset(indCx, indCy)
                )
                drawLine(crossCol, Offset(indCx - crossLen, indCy), Offset(indCx + crossLen, indCy), 2.4.dp.toPx(), StrokeCap.Round)
                drawLine(crossCol, Offset(indCx, indCy - crossLen), Offset(indCx, indCy + crossLen), 2.4.dp.toPx(), StrokeCap.Round)
                drawCircle(color = crossCol, radius = 3.2.dp.toPx(), center = Offset(indCx, indCy))
            }
        }

        // 5. STAGE 3/4: Reference-Video Clean LOCKED View (00:05-00:06)
        // Zero stuck yellow tracking box — clean full-zoom viewfinder with frosted top description card
        // and prominent "Zoom In More" + 1-tap AI Filter & Angle chips!
        if (aiState.stage == AiFlowStage.LOCKED && result != null && aiState.showBoxOverlay) {
            val summaryTip = result.angleTip.trim().ifBlank { result.activeAngle.tip.trim() }
            val ruleLabel = if (isIndonesian) result.rule.labelId else result.rule.labelEn
            val filterBit = if (result.recommendedLookName.isNotBlank()) {
                if (isIndonesian) " • Filter ${result.recommendedLookName}" else " • Filter ${result.recommendedLookName}"
            } else ""
            val cardDescription = buildString {
                append(result.subject.ifBlank { ruleLabel })
                append(", ")
                append(ruleLabel)
                append(filterBit)
                if (summaryTip.isNotBlank()) {
                    append('\n')
                    append(summaryTip)
                }
            }

            // Top Frosted-Glass Description Card (reference video 00:05)
            AnimatedVisibility(
                visible = lockedUiRevealed,
                enter = fadeIn(tween(380, easing = ExpoOutEasing)) +
                    slideInVertically(tween(440, easing = SmoothMorphEasing)) { -it / 4 },
                exit = fadeOut(tween(260, easing = ExpoOutEasing)),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 14.dp, start = 14.dp, end = 48.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xAD151E2B))
                        .border(
                            width = 1.dp,
                            brush = Brush.linearGradient(
                                listOf(
                                    Color(0x9938BDF8),
                                    Color(0x66C084FC),
                                    Color(0x44FFFFFF)
                                )
                            ),
                            shape = RoundedCornerShape(16.dp)
                        )
                        .padding(horizontal = 13.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = cardDescription,
                        color = Color.White.copy(alpha = 0.96f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 16.sp,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Grounded Bottom-Left 2-Row Action Dock aligned flush with the Bottom-Right AI Dock (ZERO floating!)
            // Top row aligns with AI Siap (36dp), Bottom row aligns with Ghost/Info/Review (32dp).
            AnimatedVisibility(
                visible = lockedUiRevealed,
                enter = fadeIn(tween(380, easing = ExpoOutEasing)) +
                    slideInVertically(tween(440, easing = SmoothMorphEasing)) { it / 3 },
                exit = fadeOut(tween(260, easing = ExpoOutEasing)),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 166.dp, bottom = 10.dp)
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalAlignment = Alignment.Start
                ) {
                    // Row 1 (aligned with AI Siap): Angle chips (scrollable)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        result.angles.forEachIndexed { idx, option ->
                            val selected = idx == result.selectedAngleIndex
                            val chipZoom = String.format(Locale.US, "%.1f×", option.zoom)
                            val baseChip = if (option.label.endsWith("mm", ignoreCase = true)) option.label else "${option.label} $chipZoom"
                            Box(
                                modifier = Modifier
                                    .height(34.dp)
                                    .clip(RoundedCornerShape(17.dp))
                                    .background(if (selected) Color.White else Color(0xCC16181E))
                                    .border(
                                        width = 1.dp,
                                        color = if (selected) Color.White else Color.White.copy(alpha = 0.22f),
                                        shape = RoundedCornerShape(17.dp)
                                    )
                                    .clickable { onSelectAngle(idx) }
                                    .padding(horizontal = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = baseChip,
                                    color = if (selected) Color(0xFF16130A) else Color.White,
                                    fontSize = 10.5.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    // Row 2 (aligned flush with bottom dock): Exit X + Zoom In More + 1-tap AI Pick Filter
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        // Dismiss / Exit AI Compose button
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Color(0xCC16181E))
                                .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                                .clickable(onClick = onDismissBox),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Keluar AI Compose",
                                tint = Color.White,
                                modifier = Modifier.size(15.dp)
                            )
                        }

                        // Reference-video "Zoom In More" pill
                        Row(
                            modifier = Modifier
                                .height(32.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color(0xCC121720))
                                .border(1.dp, Color(0xAA38BDF8), RoundedCornerShape(16.dp))
                                .clickable(onClick = onZoomInMore)
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ZoomIn,
                                contentDescription = "Zoom In More",
                                tint = Color(0xFF7DD3FC),
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = if (isIndonesian) "Perbesar" else "Zoom In",
                                color = Color.White,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }

                        // 1-tap AI Pick Filter (Apply / Undo)
                        if (result.recommendedLookId.isNotBlank()) {
                            val isApplied = aiState.appliedLookId == result.recommendedLookId
                            Row(
                                modifier = Modifier
                                    .height(32.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(if (isApplied) LevelGreen else AccentYellow)
                                    .clickable {
                                        if (isApplied) onUndoAiFilter() else onApplyAiFilter(result.recommendedLookId)
                                    }
                                    .padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = if (isApplied) Icons.Rounded.Refresh else Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = Color(0xFF16130A),
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = if (isApplied) {
                                        if (isIndonesian) "Batal" else "Undo"
                                    } else {
                                        result.recommendedLookName
                                    },
                                    color = Color(0xFF16130A),
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun GhostControlsBar(
    ghostState: GhostOverlayState,
    modifier: Modifier = Modifier,
    onOpacityChange: (Float) -> Unit,
    onCutoutClick: () -> Unit,
    onReplaceClick: () -> Unit,
    onClearClick: () -> Unit
) {
    AnimatedVisibility(
        visible = ghostState.bitmap != null && ghostState.showControls,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .adaptiveAiPill(active = false, cornerRadius = 18.dp)
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Hologram (${(ghostState.opacity * 100).roundToInt()}%)",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White.copy(alpha = 0.14f))
                            .clickable(enabled = !ghostState.isCuttingOut, onClick = onCutoutClick)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (ghostState.isCuttingOut) {
                            CircularProgressIndicator(modifier = Modifier.size(11.dp), strokeWidth = 1.5.dp, color = AccentYellow)
                        } else {
                            Icon(Icons.Rounded.ContentCut, null, tint = AccentYellow, modifier = Modifier.size(13.dp))
                        }
                        Text(stringResource(R.string.ai_btn_cutout), color = Color.White, fontSize = 11.sp)
                    }
                    Text(
                        text = "Ganti",
                        color = AccentYellow,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable(onClick = onReplaceClick)
                    )
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Hapus hologram",
                        tint = Color.White.copy(alpha = 0.8f),
                        modifier = Modifier.size(16.dp).clickable(onClick = onClearClick)
                    )
                }
            }
            Slider(
                value = ghostState.opacity,
                onValueChange = onOpacityChange,
                valueRange = 0.08f..0.85f,
                colors = SliderDefaults.colors(
                    thumbColor = AccentYellow,
                    activeTrackColor = AccentYellow,
                    inactiveTrackColor = Color.White.copy(alpha = 0.25f)
                ),
                modifier = Modifier.height(28.dp)
            )
        }
    }
}

@Composable
fun AiInfoDialog(
    aiState: AiFramingUiState,
    levelState: LevelState,
    learnedSummary: String = "",
    onToggleAutoZoom: (Boolean) -> Unit,
    onToggleSoundFx: (Boolean) -> Unit,
    onSelectAngle: (Int) -> Unit,
    onApplyLook: (String) -> Unit = {},
    onApplyExposure: (Float) -> Unit = {},
    onUseReferenceAsGhost: (Bitmap) -> Unit = {},
    onResetLearning: () -> Unit = {},
    onReanalyze: () -> Unit,
    onDismiss: () -> Unit
) {
    val isIndonesian = Locale.getDefault().language.let { it == "in" || it == "id" }
    Dialog(onDismissRequest = onDismiss) {
        val style = LocalUiStyle.current
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(if (style == UiStyle.MATERIAL) UiChrome.container() else Color(0xEE181611))
                .border(1.dp, AccentYellow.copy(alpha = 0.4f), RoundedCornerShape(24.dp))
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.AutoAwesome, null, tint = AccentYellow, modifier = Modifier.size(20.dp))
                    Text(stringResource(R.string.ai_dialog_title), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Rounded.Close, "Tutup", tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(18.dp))
                }
            }

            ToggleRow(
                title = stringResource(R.string.ai_dialog_toggle_autozoom_title),
                subtitle = stringResource(R.string.ai_dialog_toggle_autozoom_sub),
                checked = aiState.autoZoomEnabled,
                onCheckedChange = onToggleAutoZoom
            )
            ToggleRow(
                title = stringResource(R.string.ai_dialog_toggle_sound_title),
                subtitle = stringResource(R.string.ai_dialog_toggle_sound_sub),
                checked = aiState.soundFxEnabled,
                onCheckedChange = onToggleSoundFx
            )

            val result = aiState.result
            when {
                result != null -> {
                    val sceneLabel = if (isIndonesian) result.sceneCategory.labelId else result.sceneCategory.labelEn
                    val ruleLabel = if (isIndonesian) result.rule.labelId else result.rule.labelEn
                    InfoRow(stringResource(R.string.ai_dialog_sensor), levelState.sensorSource)
                    InfoRow(if (isIndonesian) "Skor Komposisi" else "Composition Score", "${result.compositionScore}/100")
                    InfoRow(stringResource(R.string.ai_dialog_subject), "${result.subject} ($sceneLabel)")
                    InfoRow(stringResource(R.string.ai_dialog_composition), ruleLabel)

                    // GudoCam-inspired 1-Tap Recommended Film Look & Exposure EV action row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.07f))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isIndonesian) "Filter Cocok" else "Matched Film",
                                color = Color.White.copy(alpha = 0.65f),
                                fontSize = 10.5.sp
                            )
                            Text(
                                text = result.recommendedLookName,
                                color = AccentYellow,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = if (isIndonesian) "Pakai" else "Apply",
                            color = Color(0xFF1A160B),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(AccentYellow)
                                .clickable {
                                    onApplyLook(result.recommendedLookId)
                                    onDismiss()
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                        if (abs(result.suggestedEv) >= 0.15f) {
                            val evStr = String.format(Locale.US, "%+.1f EV", result.suggestedEv)
                            Text(
                                text = evStr,
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.White.copy(alpha = 0.14f))
                                    .clickable {
                                        onApplyExposure(result.suggestedEv)
                                        onDismiss()
                                    }
                                    .padding(horizontal = 8.dp, vertical = 5.dp)
                            )
                        }
                    }
                    InfoRow("Zoom Terpilih", String.format(Locale.US, "%.1f× (dari %.1f×)", result.suggestedZoom, result.previousZoom))
                    InfoRow("Sudut HP", "${String.format(Locale.US, "%.1f°", levelState.rollDegrees)} (${if (levelState.isLevel) "Sejajar" else "Agak miring"})")

                    Text(stringResource(R.string.ai_dialog_zoom_decision), color = AccentYellow, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text(result.zoomReason, color = Color.White.copy(alpha = 0.92f), fontSize = 12.sp, lineHeight = 16.sp)

                    Text(stringResource(R.string.ai_dialog_framing_tips), color = AccentYellow, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text("${result.tip} ${result.angleTip}", color = Color.White.copy(alpha = 0.92f), fontSize = 12.sp, lineHeight = 16.sp)
                    if (result.lightingNote.isNotBlank()) {
                        Text(if (isIndonesian) "Cahaya & Eksposur" else "Lighting & Exposure", color = AccentYellow, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text(result.lightingNote, color = Color.White.copy(alpha = 0.90f), fontSize = 12.sp, lineHeight = 16.sp)
                    }

                    if (result.angles.size > 1) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            result.angles.forEachIndexed { idx, opt ->
                                val selected = idx == result.selectedAngleIndex
                                val lbl = if (opt.label.endsWith("mm", ignoreCase = true)) opt.label else "${opt.label} ${String.format(Locale.US, "%.1f×", opt.zoom)}"
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (selected) AccentYellow else Color.White.copy(alpha = 0.12f))
                                        .clickable { onSelectAngle(idx) }
                                        .padding(vertical = 7.dp, horizontal = 4.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = lbl,
                                        color = if (selected) Color(0xFF1A160B) else Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    // Adaptive On-Device Learning Summary
                    if (learnedSummary.isNotBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White.copy(alpha = 0.06f))
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isIndonesian) "Pembelajaran Gaya AI" else "Adaptive AI Style",
                                    color = AccentYellow,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = learnedSummary,
                                    color = Color.White.copy(alpha = 0.85f),
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = "Reset",
                                color = Color.White.copy(alpha = 0.7f),
                                fontSize = 10.5.sp,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color.White.copy(alpha = 0.1f))
                                    .clickable(onClick = onResetLearning)
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    // 5-Model AI Pro Coach (Gemini 3.1 Flash / Gemini 2.5 Pro / Blackbox / GPT / Grok failover)
                    val coachScope = rememberCoroutineScope()
                    var coachAdvice by remember(result.subject, result.rule) { mutableStateOf<AiCoachAdvice?>(null) }
                    var coachLoading by remember(result.subject, result.rule) { mutableStateOf(false) }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (coachAdvice != null) {
                                    "Saran Pro • ${coachAdvice!!.modelLabel}"
                                } else {
                                    if (isIndonesian) "Sutradara Pro (5-Model AI)" else "Pro Director (5-Model AI)"
                                },
                                color = AccentYellow,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (coachLoading) "..." else if (coachAdvice != null) {
                                    if (isIndonesian) "Muat Ulang" else "Refresh"
                                } else {
                                    if (isIndonesian) "Minta Saran" else "Ask Pro"
                                },
                                color = Color(0xFF1A160B),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(AccentYellow)
                                    .clickable(enabled = !coachLoading) {
                                        coachLoading = true
                                        coachScope.launch {
                                            coachAdvice = AiEnsembleClient.fetchProCoaching(
                                                result = result,
                                                learnedSummary = learnedSummary,
                                                isIndonesian = isIndonesian
                                            )
                                            coachLoading = false
                                        }
                                    }
                                    .padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                        if (coachLoading) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(13.dp), strokeWidth = 1.8.dp, color = AccentYellow)
                                Text(
                                    text = if (isIndonesian) "Meracik tips sudut, cahaya & pantangan..." else "Generating pro angle & light tips...",
                                    color = Color.White.copy(alpha = 0.72f),
                                    fontSize = 11.sp
                                )
                            }
                        } else if (coachAdvice != null) {
                            Text(
                                text = coachAdvice!!.adviceText,
                                color = Color.White.copy(alpha = 0.92f),
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp
                            )
                        }
                    }

                    // Live Internet Photography References (Rule of Thirds, Golden Hour, etc.) -> 1-tap Ghost Overlay!
                    var refPreset by remember(result.subject, result.rule) { mutableStateOf<String?>(null) }
                    var refPhotos by remember(result.subject, result.rule) { mutableStateOf<List<AiPhotoReference>>(emptyList()) }
                    var refLoading by remember(result.subject, result.rule) { mutableStateOf(true) }
                    LaunchedEffect(result.subject, result.rule, refPreset) {
                        refLoading = true
                        val q = AiReferenceClient.buildQueryForResult(result, refPreset)
                        refPhotos = AiReferenceClient.fetchReferences(q, maxItems = 4)
                        refLoading = false
                    }

                    Text(
                        text = if (isIndonesian) "Referensi Foto Internet (Ketuk = Hologram)" else "Internet Photo Inspo (Tap = Ghost)",
                        color = AccentYellow,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    val presets = listOf(
                        null to (if (isIndonesian) "Objek Ini" else "This Shot"),
                        "RULE_OF_THIRDS" to "Rule of Thirds",
                        "GOLDEN_HOUR" to "Golden Hour",
                        "GOLDEN_RATIO" to "Golden Ratio",
                        "LEADING_LINES" to "Leading Lines",
                        "NATURAL_FRAME" to (if (isIndonesian) "Bingkai Alami" else "Natural Frame"),
                        "NEGATIVE_SPACE" to "Negative Space",
                        "SILHOUETTE" to (if (isIndonesian) "Siluet" else "Silhouette"),
                        "FLAT_LAY" to "Flat-Lay",
                        "LOW_ANGLE" to "Low-Angle",
                        "BLUE_HOUR" to "Blue Hour",
                        "PORTRAIT" to (if (isIndonesian) "Potret" else "Portrait")
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        presets.forEach { (key, label) ->
                            val active = refPreset == key
                            Text(
                                text = label,
                                color = if (active) Color(0xFF1A160B) else Color.White,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (active) AccentYellow else Color.White.copy(alpha = 0.12f))
                                    .clickable { refPreset = key }
                                    .padding(horizontal = 9.dp, vertical = 5.dp)
                            )
                        }
                    }
                    if (refLoading) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = AccentYellow)
                            Text(
                                text = if (isIndonesian) "Mengambil contoh komposisi pro dari internet..." else "Loading pro composition references...",
                                color = Color.White.copy(alpha = 0.72f),
                                fontSize = 11.sp
                            )
                        }
                    } else if (refPhotos.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            refPhotos.forEach { ref ->
                                Box(
                                    modifier = Modifier
                                        .width(86.dp)
                                        .height(108.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .border(1.dp, AccentYellow.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                                        .clickable {
                                            onUseReferenceAsGhost(ref.bitmap)
                                            onDismiss()
                                        }
                                ) {
                                    Image(
                                        bitmap = ref.bitmap.asImageBitmap(),
                                        contentDescription = ref.query,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { onDismiss(); onReanalyze() }, modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.ai_dialog_rescan), color = Color.White)
                        }
                        Button(
                            onClick = onDismiss,
                            colors = ButtonDefaults.buttonColors(containerColor = AccentYellow, contentColor = Color(0xFF1A160B)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(stringResource(R.string.ai_dialog_done), fontWeight = FontWeight.Bold)
                        }
                    }
                }
                aiState.error != null -> {
                    Text(aiState.error, color = Color(0xFFFFA5A5), fontSize = 13.sp, lineHeight = 18.sp)
                    Button(
                        onClick = { onDismiss(); onReanalyze() },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentYellow, contentColor = Color(0xFF1A160B)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.ai_dialog_retry), fontWeight = FontWeight.Bold)
                    }
                }
                else -> {
                    Text(
                        text = stringResource(R.string.ai_dialog_empty_desc),
                        color = Color.White.copy(alpha = 0.88f),
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp
                    )
                    Button(
                        onClick = { onDismiss(); onReanalyze() },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentYellow, contentColor = Color(0xFF1A160B)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.ai_dialog_start_scan), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = Color.White.copy(alpha = 0.65f), fontSize = 10.5.sp, lineHeight = 14.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color(0xFF1A160B),
                checkedTrackColor = AccentYellow
            )
        )
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(text = label, color = Color.White.copy(alpha = 0.65f), fontSize = 12.sp)
        Text(text = value, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}
