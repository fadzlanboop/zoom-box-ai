package eu.indukto.zoombox.ai

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import eu.indukto.zoombox.R
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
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
private val LockGlowBrush = Brush.sweepGradient(
    listOf(
        Color(0xFFFFC83D),
        Color(0xFF4ADE80),
        Color(0xFF60A5FA),
        Color(0xFFC084FC),
        Color(0xFFF472B6),
        Color(0xFFFFC83D)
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
    modifier: Modifier = Modifier,
    onAnalyzeClick: () -> Unit,
    onInfoClick: () -> Unit,
    onPickGhostClick: () -> Unit,
    onToggleGhostControls: () -> Unit
) {
    val isActive = aiState.stage != AiFlowStage.IDLE
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .height(34.dp)
                .adaptiveAiPill(active = isActive, cornerRadius = 17.dp)
                .clickable(enabled = !aiState.isLoading, onClick = onAnalyzeClick)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (aiState.isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                    color = AccentYellow
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = "AI Frame",
                    tint = if (isActive) AccentYellow else Color.White,
                    modifier = Modifier.size(15.dp)
                )
            }
            Text(
                text = when {
                    aiState.isLoading -> stringResource(R.string.ai_btn_scanning)
                    aiState.autoZoomEnabled -> stringResource(R.string.ai_btn_auto)
                    else -> "AI"
                },
                color = if (isActive) AccentYellow else Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        Box(
            modifier = Modifier
                .size(34.dp)
                .adaptiveAiPill(active = isActive || aiState.error != null, cornerRadius = 17.dp)
                .clickable(onClick = onInfoClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = "Info panduan AI",
                tint = if (isActive) AccentYellow else if (aiState.error != null) Color(0xFFFF7A7A) else Color.White.copy(alpha = 0.85f),
                modifier = Modifier.size(17.dp)
            )
        }

        Box(
            modifier = Modifier
                .size(34.dp)
                .adaptiveAiPill(active = hasGhost, cornerRadius = 17.dp)
                .clickable(onClick = if (hasGhost) onToggleGhostControls else onPickGhostClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Image,
                contentDescription = "Ghost hologram referensi",
                tint = if (hasGhost) AccentYellow else Color.White.copy(alpha = 0.85f),
                modifier = Modifier.size(16.dp)
            )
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
 * Interactive 4-stage Kapi-inspired AI overlay adapted to Zoom Box's square theme:
 * 1. [AiFlowStage.SELECT_SUBJECT]: Tappable white corner-bracket boxes on detected objects
 * 2. [AiFlowStage.ALIGN_CAMERA]: Live gyroscope-driven square target alignment + perspective box
 * 3. [AiFlowStage.LOCKED]: "Ting!" chime + luminous gradient border glow + yellow box + multi-angle auto-zoom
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
    onOpenInfo: () -> Unit
) {
    val animatedRoll by animateFloatAsState(
        targetValue = levelState.rollDegrees,
        animationSpec = spring(stiffness = 300f, dampingRatio = 0.78f),
        label = "horizon_roll"
    )
    val isLevel = abs(animatedRoll) <= 1.8f
    val result = aiState.result

    // Compute live normalized alignment offset (-1f..1f) during ALIGN_CAMERA
    var alignNormX = 0f
    var alignNormY = 0f
    var alignDist = 1f
    if (aiState.stage == AiFlowStage.ALIGN_CAMERA && result != null) {
        val targetOffsetX = (result.box.centerX - 0.5f) * 2.2f
        val targetOffsetY = (result.box.centerY - 0.5f) * 2.2f

        var dyaw = levelState.yawDegrees - result.anchorYaw
        while (dyaw > 180f) dyaw -= 360f
        while (dyaw < -180f) dyaw += 360f
        val dpitch = levelState.pitchDegrees - result.anchorPitch

        // Moving phone right (positive dyaw) brings a right-side target toward center
        alignNormX = (targetOffsetX - dyaw / 18f).coerceIn(-0.95f, 0.95f)
        alignNormY = (targetOffsetY - dpitch / 18f).coerceIn(-0.95f, 0.95f)
        alignDist = hypot(alignNormX, alignNormY)
    }

    // Hold steady inside the target square for 280ms -> trigger "TING!" lock-on + Auto-Zoom
    val isInsideTarget = aiState.stage == AiFlowStage.ALIGN_CAMERA && alignDist <= 0.16f
    var hasLockedThisStage by remember(aiState.stage, result) { mutableStateOf(false) }
    LaunchedEffect(isInsideTarget, hasLockedThisStage) {
        if (isInsideTarget && !hasLockedThisStage) {
            delay(280)
            hasLockedThisStage = true
            onAlignedLock()
        }
    }

    BoxWithConstraints(modifier = modifier) {
        val containerW = maxWidth
        val containerH = maxHeight

        // 0. Luminous gradient border glow when LOCKED (Kapi screenshot 4 style)
        if (aiState.stage == AiFlowStage.LOCKED && aiState.showBoxOverlay) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokePx = 4.dp.toPx()
                drawRoundRect(
                    brush = LockGlowBrush,
                    topLeft = Offset(strokePx / 2f, strokePx / 2f),
                    size = Size(size.width - strokePx, size.height - strokePx),
                    cornerRadius = CornerRadius(20.dp.toPx(), 20.dp.toPx()),
                    style = Stroke(width = strokePx)
                )
            }
        }

        // 1. Live Horizon Leveler Line (hidden during SELECT_SUBJECT to keep view super clean)
        if (showLeveler && aiState.stage != AiFlowStage.SELECT_SUBJECT) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val halfLen = size.width * 0.16f
                val color = if (isLevel) LevelGreen.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.50f)
                val stroke = if (isLevel) 2.2.dp.toPx() else 1.4.dp.toPx()

                drawLine(
                    color = Color.White.copy(alpha = 0.35f),
                    start = Offset(cx - halfLen - 14.dp.toPx(), cy),
                    end = Offset(cx - halfLen - 4.dp.toPx(), cy),
                    strokeWidth = 1.5.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = Color.White.copy(alpha = 0.35f),
                    start = Offset(cx + halfLen + 4.dp.toPx(), cy),
                    end = Offset(cx + halfLen + 14.dp.toPx(), cy),
                    strokeWidth = 1.5.dp.toPx(),
                    cap = StrokeCap.Round
                )

                val rad = Math.toRadians(animatedRoll.toDouble())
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
            AiFlowStage.SELECT_SUBJECT -> {
                val names = result?.subjects?.joinToString(" / ") { it.name }.orEmpty()
                if (names.isNotEmpty()) stringResource(R.string.ai_stage_select_subject, names) else null
            }
            AiFlowStage.ALIGN_CAMERA -> {
                if (!levelState.hasSensor) {
                    stringResource(R.string.ai_stage_align_no_sensor)
                } else {
                    stringResource(R.string.ai_stage_align_camera)
                }
            }
            AiFlowStage.LOCKED -> {
                if (result != null && aiState.showBoxOverlay) {
                    val base = stringResource(
                        R.string.ai_stage_locked,
                        result.subject,
                        String.format(Locale.US, "%.1f", result.suggestedZoom)
                    )
                    if (result.sourceMode != "AI") "$base (${result.sourceMode})" else base
                } else null
            }
            else -> null
        }

        if (bannerText != null) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 54.dp, start = 12.dp, end = 12.dp)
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
                Text(
                    text = bannerText,
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    lineHeight = 16.sp,
                    modifier = Modifier.weight(1f)
                )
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
                    Text(
                        text = sub.name,
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 4.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xB3000000))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }
        }

        // 4. STAGE 2: Interactive Square Alignment Guide (Zoom Box square theme, Kapi gyroscope feel)
        if (aiState.stage == AiFlowStage.ALIGN_CAMERA && result != null) {
            val animX by animateFloatAsState(
                targetValue = alignNormX,
                animationSpec = spring(stiffness = 260f, dampingRatio = 0.72f),
                label = "align_x"
            )
            val animY by animateFloatAsState(
                targetValue = alignNormY,
                animationSpec = spring(stiffness = 260f, dampingRatio = 0.72f),
                label = "align_y"
            )
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width * 0.5f
                val cy = size.height * 0.5f
                val maxTravelX = size.width * 0.28f
                val maxTravelY = size.height * 0.24f

                // Subtle glowing wireframe target frame (like Kapi step 2 hologram box)
                val b = result.box
                val frameLeft = b.left * size.width
                val frameTop = b.top * size.height
                val frameW = (b.right - b.left) * size.width
                val frameH = (b.bottom - b.top) * size.height
                drawRoundRect(
                    color = if (isInsideTarget) AccentYellow.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.50f),
                    topLeft = Offset(frameLeft, frameTop),
                    size = Size(frameW, frameH),
                    cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
                    style = Stroke(width = 2.dp.toPx())
                )

                // Center hollow target square (Zoom Box square identity)
                val targetSize = 52.dp.toPx()
                val targetColor = if (isInsideTarget) LevelGreen else AccentYellow
                drawRoundRect(
                    color = targetColor,
                    topLeft = Offset(cx - targetSize / 2f, cy - targetSize / 2f),
                    size = Size(targetSize, targetSize),
                    cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
                    style = Stroke(width = if (isInsideTarget) 3.5.dp.toPx() else 2.5.dp.toPx())
                )

                // Live gyroscope-driven solid rounded square sliding toward center
                val indSize = 26.dp.toPx()
                val indCx = cx + animX * maxTravelX
                val indCy = cy + animY * maxTravelY
                if (!isInsideTarget) {
                    drawLine(
                        color = AccentYellow.copy(alpha = 0.6f),
                        start = Offset(cx, cy),
                        end = Offset(indCx, indCy),
                        strokeWidth = 1.6.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)),
                        cap = StrokeCap.Round
                    )
                }
                drawRoundRect(
                    color = if (isInsideTarget) LevelGreen else Color.White,
                    topLeft = Offset(indCx - indSize / 2f, indCy - indSize / 2f),
                    size = Size(indSize, indSize),
                    cornerRadius = CornerRadius(7.dp.toPx(), 7.dp.toPx())
                )
            }
        }

        // 5. STAGE 3/4: LOCKED Yellow Framing Box — synced to centered Zoom Box crop geometry
        if (aiState.stage == AiFlowStage.LOCKED && result != null && aiState.showBoxOverlay) {
            // Zoom Box Camera always crops centered at 1/zoom; align the locked yellow frame symmetrically
            val zoomFactor = result.suggestedZoom.coerceIn(1.0f, 5.0f)
            val halfSpan = (0.44f / zoomFactor).coerceIn(0.14f, 0.43f)
            val targetLeft = (0.5f - halfSpan).coerceIn(0.06f, 0.36f)
            val targetRight = (0.5f + halfSpan).coerceIn(0.64f, 0.94f)
            val targetTop = (0.52f - halfSpan * 0.92f).coerceIn(0.20f, 0.38f)
            val targetBottom = (0.52f + halfSpan * 0.92f).coerceIn(0.66f, 0.85f)

            val animLeft by animateFloatAsState(
                targetValue = targetLeft,
                animationSpec = spring(stiffness = 280f, dampingRatio = 0.78f),
                label = "box_left"
            )
            val animTop by animateFloatAsState(
                targetValue = targetTop,
                animationSpec = spring(stiffness = 280f, dampingRatio = 0.78f),
                label = "box_top"
            )
            val animRight by animateFloatAsState(
                targetValue = targetRight,
                animationSpec = spring(stiffness = 280f, dampingRatio = 0.78f),
                label = "box_right"
            )
            val animBottom by animateFloatAsState(
                targetValue = targetBottom,
                animationSpec = spring(stiffness = 280f, dampingRatio = 0.78f),
                label = "box_bottom"
            )
            Canvas(modifier = Modifier.fillMaxSize()) {
                val left = animLeft * size.width
                val top = animTop * size.height
                val w = (animRight - animLeft) * size.width
                val h = (animBottom - animTop) * size.height
                val cornerLen = (minOf(w, h) * 0.16f).coerceIn(14.dp.toPx(), 28.dp.toPx())

                drawRoundRect(
                    color = AccentYellow.copy(alpha = 0.85f),
                    topLeft = Offset(left, top),
                    size = Size(w, h),
                    cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
                    style = Stroke(width = 2.dp.toPx())
                )

                val bracketStroke = 3.5.dp.toPx()
                val r = Offset(left + w, top + h)
                drawLine(AccentYellow, Offset(left, top), Offset(left + cornerLen, top), bracketStroke, StrokeCap.Round)
                drawLine(AccentYellow, Offset(left, top), Offset(left, top + cornerLen), bracketStroke, StrokeCap.Round)
                drawLine(AccentYellow, Offset(r.x, top), Offset(r.x - cornerLen, top), bracketStroke, StrokeCap.Round)
                drawLine(AccentYellow, Offset(r.x, top), Offset(r.x, top + cornerLen), bracketStroke, StrokeCap.Round)
                drawLine(AccentYellow, Offset(left, r.y), Offset(left + cornerLen, r.y), bracketStroke, StrokeCap.Round)
                drawLine(AccentYellow, Offset(left, r.y), Offset(left, r.y - cornerLen), bracketStroke, StrokeCap.Round)
                drawLine(AccentYellow, Offset(r.x, r.y), Offset(r.x - cornerLen, r.y), bracketStroke, StrokeCap.Round)
                drawLine(AccentYellow, Offset(r.x, r.y), Offset(r.x, r.y - cornerLen), bracketStroke, StrokeCap.Round)
            }

            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 12.dp, start = 8.dp, end = 8.dp)
                    .adaptiveAiPill(active = true, cornerRadius = 20.dp)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                result.angles.forEachIndexed { idx, option ->
                    val selected = idx == result.selectedAngleIndex
                    val chipZoom = String.format(Locale.US, "%.1f×", option.zoom)
                    val chipText = "${if (idx == 0) "★ " else ""}${option.label} $chipZoom"
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) AccentYellow else Color.White.copy(alpha = 0.14f))
                            .clickable { onSelectAngle(idx) }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = chipText,
                            color = if (selected) Color(0xFF1A160B) else Color.White,
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (abs(result.previousZoom - result.suggestedZoom) >= 0.15f) {
                    val prevLabel = String.format(Locale.US, "%.1f×", result.previousZoom)
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.12f))
                            .clickable { onUndoZoom(result.previousZoom) }
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Kembali ke zoom sebelumnya",
                            tint = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = prevLabel,
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = "Lihat penjelasan AI",
                    tint = AccentYellow,
                    modifier = Modifier.size(18.dp).clickable(onClick = onOpenInfo)
                )

                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Tutup kotak AI",
                    tint = Color.White.copy(alpha = 0.8f),
                    modifier = Modifier.size(16.dp).clickable(onClick = onDismissBox)
                )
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
    onToggleAutoZoom: (Boolean) -> Unit,
    onToggleSoundFx: (Boolean) -> Unit,
    onSelectAngle: (Int) -> Unit,
    onReanalyze: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        val style = LocalUiStyle.current
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(if (style == UiStyle.MATERIAL) UiChrome.container() else Color(0xEE181611))
                .border(1.dp, AccentYellow.copy(alpha = 0.4f), RoundedCornerShape(24.dp))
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
                    InfoRow(stringResource(R.string.ai_dialog_engine), result.sourceMode)
                    InfoRow(stringResource(R.string.ai_dialog_sensor), levelState.sensorSource)
                    InfoRow(stringResource(R.string.ai_dialog_subject), result.subject)
                    InfoRow(stringResource(R.string.ai_dialog_composition), result.composition)
                    InfoRow("Zoom Terpilih", String.format(Locale.US, "%.1f× (dari %.1f×)", result.suggestedZoom, result.previousZoom))
                    InfoRow("Sudut HP", "${String.format(Locale.US, "%.1f°", levelState.rollDegrees)} (${if (levelState.isLevel) "Sejajar" else "Agak miring"})")

                    Text(stringResource(R.string.ai_dialog_zoom_decision), color = AccentYellow, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text(result.zoomReason, color = Color.White.copy(alpha = 0.92f), fontSize = 12.sp, lineHeight = 16.sp)

                    Text(stringResource(R.string.ai_dialog_framing_tips), color = AccentYellow, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text("${result.tip} ${result.angleTip}", color = Color.White.copy(alpha = 0.92f), fontSize = 12.sp, lineHeight = 16.sp)

                    if (result.angles.size > 1) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            result.angles.forEachIndexed { idx, opt ->
                                val selected = idx == result.selectedAngleIndex
                                val lbl = "${opt.label} ${String.format(Locale.US, "%.1f×", opt.zoom)}"
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (selected) AccentYellow else Color.White.copy(alpha = 0.12f))
                                        .clickable { onSelectAngle(idx) }
                                        .padding(vertical = 7.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(lbl, color = if (selected) Color(0xFF1A160B) else Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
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
