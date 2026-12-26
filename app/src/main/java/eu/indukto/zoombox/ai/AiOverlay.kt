package eu.indukto.zoombox.ai

import eu.indukto.zoombox.zoom.LensRole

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
import androidx.compose.animation.scaleIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.MoreVert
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
import androidx.compose.ui.platform.LocalContext
import eu.indukto.zoombox.AppLanguage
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
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt

private val AccentYellow = Color(0xFFFFC83D)
private val LevelGreen = Color(0xFF4ADE80)
private val AccentCyan = Color(0xFF38BDF8)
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
    val overlayContext = LocalContext.current
    val isIndonesian = remember(overlayContext) { AppLanguage.getCurrent(overlayContext) == AppLanguage.INDONESIAN }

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
    onAlignedLock: () -> Unit = {},
    onCycleIntent: () -> Unit = {},
    onOpenInfo: () -> Unit = {},
    onOpenSettings: () -> Unit = {}
) {
    val result = aiState.result
    val ctx = LocalContext.current
    val isIndonesian = eu.indukto.zoombox.AppLanguage.getCurrent(ctx) == eu.indukto.zoombox.AppLanguage.INDONESIAN
    val bannerText: String = when (aiState.stage) {
        AiFlowStage.PICK_SUBJECT -> {
            if (isIndonesian) "Ketuk objek di layar" else "Tap any subject"
        }
        AiFlowStage.DRAW_YOUR_FRAME -> {
            if (isIndonesian) "Seret kotak di objek (Offline)" else "Drag box on subject (Offline)"
        }
        AiFlowStage.SCANNING -> {
            if (isIndonesian) "Memindai komposisi..." else "Scanning composition..."
        }
        AiFlowStage.SELECT_SUBJECT -> {
            if (isIndonesian) "Pilih objek target" else "Select target subject"
        }
        AiFlowStage.ALIGN_CAMERA -> {
            val modeTag = result?.sourceMode?.takeIf { it.isNotBlank() } ?: "AI"
            if (isIndonesian) "Arahkan kamera • $modeTag" else "Align camera • $modeTag"
        }
        AiFlowStage.LOCKED -> {
            if (result != null && aiState.showBoxOverlay) {
                val zoomStr = String.format(Locale.US, "%.1f", result.suggestedZoom)
                val evBadge = aiState.autoEvApplied?.takeIf { abs(it) >= 0.2f }?.let { ev ->
                    val sign = if (ev > 0f) "+" else ""
                    " • ${sign}${String.format(Locale.US, "%.1f", ev)} EV"
                } ?: ""
                val steadyStr = if (aiState.autoShutterEnabled) {
                    if (levelState.isHandSteady) (if (isIndonesian) " • Stabil" else " • Steady")
                    else (if (isIndonesian) " • Tahan..." else " • Hold...")
                } else ""
                if (isIndonesian) "Pas ${zoomStr}×$evBadge$steadyStr" else "Locked ${zoomStr}×$evBadge$steadyStr"
            } else {
                if (isIndonesian) "Siap Jepret" else "Ready"
            }
        }
        AiFlowStage.IDLE -> {
            val poseName = AiPoseCatalog.presets.getOrNull(aiState.activePoseIndex)?.let {
                if (isIndonesian) it.nameId else it.nameEn
            }
            when {
                poseName != null -> "Pose • $poseName"
                aiState.autoShutterEnabled -> if (isIndonesian) "Auto-Shutter Aktif" else "Auto-Shutter On"
                else -> "TerasFrame"
            }
        }
    }

    val isActiveStage = aiState.stage != AiFlowStage.IDLE
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Left: Minimal Framed-style status pill
        Row(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(14.dp))
                .background(
                    if (aiState.stage == AiFlowStage.LOCKED) AccentYellow.copy(alpha = 0.16f)
                    else Color.White.copy(alpha = if (isActiveStage) 0.10f else 0.06f)
                )
                .border(
                    width = 1.dp,
                    color = if (aiState.stage == AiFlowStage.LOCKED) AccentYellow.copy(alpha = 0.55f)
                    else Color.White.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(14.dp)
                )
                .padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            aiState.stage == AiFlowStage.LOCKED -> Color(0xFF4ADE80)
                            isActiveStage || aiState.activePoseIndex >= 0 -> AccentYellow
                            else -> Color.White.copy(alpha = 0.45f)
                        }
                    )
            )
            Text(
                text = bannerText,
                color = if (aiState.stage == AiFlowStage.LOCKED) AccentYellow else Color.White.copy(alpha = 0.92f),
                fontSize = 11.5.sp,
                fontWeight = if (isActiveStage) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (aiState.stage == AiFlowStage.ALIGN_CAMERA) {
                Text(
                    text = stringResource(R.string.ai_btn_lock_now),
                    color = Color.Black,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(AccentYellow)
                        .clickable(onClick = onAlignedLock)
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                )
            }
        }

        // Right: Compact Intent toggle pill (moved cleanly out of viewfinder into black header)
        val intentLabel = if (isIndonesian) aiState.intent.labelId else aiState.intent.labelEn
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(
                    if (aiState.intent != AiCompositionIntent.AUTO) AccentYellow.copy(alpha = 0.20f)
                    else Color.White.copy(alpha = 0.08f)
                )
                .border(
                    width = 1.dp,
                    color = if (aiState.intent != AiCompositionIntent.AUTO) AccentYellow.copy(alpha = 0.65f)
                    else Color.White.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(12.dp)
                )
                .clickable(onClick = onCycleIntent)
                .padding(horizontal = 9.dp, vertical = 5.dp)
        ) {
            Text(
                text = intentLabel,
                color = if (aiState.intent != AiCompositionIntent.AUTO) AccentYellow else Color.White.copy(alpha = 0.88f),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        // Info button (compact monochrome circle)
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.08f))
                .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                .clickable(onClick = onOpenInfo),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = "AI Info",
                tint = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.size(15.dp)
            )
        }

        // Settings button (moved out of viewfinder top-right corner into clean black header)
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.08f))
                .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                .clickable(onClick = onOpenSettings),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = "Settings",
                tint = Color.White.copy(alpha = 0.90f),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

/**
 * Clean Framed-style single-row AI Studio Strip placed in the black bottom deck
 * (right above the auxiliary buttons) so the live camera viewfinder stays 100% uncluttered.
 */
@Composable
fun AiBottomActionDeckStrip(
    aiState: AiFramingUiState,
    hasGhost: Boolean,
    hasCapturedPhoto: Boolean,
    onAnalyzeClick: () -> Unit,
    onYourFrameClick: () -> Unit,
    onPickSubjectClick: () -> Unit,
    onPoseClick: () -> Unit,
    onToggleAutoShutter: () -> Unit,
    onGhostClick: () -> Unit,
    onReviewClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ctx = LocalContext.current
    val isIndonesian = eu.indukto.zoombox.AppLanguage.getCurrent(ctx) == eu.indukto.zoombox.AppLanguage.INDONESIAN
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 1. Primary Auto Frame AI Pill
        val aiActive = aiState.stage in setOf(AiFlowStage.SCANNING, AiFlowStage.SELECT_SUBJECT, AiFlowStage.ALIGN_CAMERA, AiFlowStage.LOCKED)
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(if (aiActive) AccentYellow else Color.White.copy(alpha = 0.12f))
                .border(
                    width = 1.dp,
                    color = if (aiActive) AccentYellow else Color.White.copy(alpha = 0.22f),
                    shape = RoundedCornerShape(16.dp)
                )
                .clickable(onClick = onAnalyzeClick)
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = "AI Frame",
                tint = if (aiActive) Color.Black else AccentYellow,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = if (aiState.stage == AiFlowStage.SCANNING) {
                    if (isIndonesian) "Memindai..." else "Scanning..."
                } else {
                    if (isIndonesian) "AI Frame" else "AI Frame"
                },
                color = if (aiActive) Color.Black else Color.White,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold
            )
        }

        // 2. Your Frame (100% Offline Drag Box)
        val yourFrameActive = aiState.stage == AiFlowStage.DRAW_YOUR_FRAME
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(if (yourFrameActive) AccentYellow.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f))
                .border(
                    width = 1.dp,
                    color = if (yourFrameActive) AccentYellow else Color.White.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(16.dp)
                )
                .clickable(onClick = onYourFrameClick)
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.CropFree,
                contentDescription = "Your Frame",
                tint = if (yourFrameActive) AccentYellow else Color.White.copy(alpha = 0.9f),
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = "Your Frame",
                color = if (yourFrameActive) AccentYellow else Color.White.copy(alpha = 0.92f),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        // 3. Tap-to-Pick Subject
        val pickActive = aiState.stage == AiFlowStage.PICK_SUBJECT
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(if (pickActive) AccentYellow.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f))
                .border(
                    width = 1.dp,
                    color = if (pickActive) AccentYellow else Color.White.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(16.dp)
                )
                .clickable(onClick = onPickSubjectClick)
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.CenterFocusStrong,
                contentDescription = "Pick Subject",
                tint = if (pickActive) AccentYellow else Color.White.copy(alpha = 0.9f),
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = if (isIndonesian) "Pilih" else "Pick",
                color = if (pickActive) AccentYellow else Color.White.copy(alpha = 0.92f),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        // 4. Live Pose Guides
        val poseActive = aiState.activePoseIndex >= 0 || aiState.showPoseStrip
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(if (poseActive) AccentYellow.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f))
                .border(
                    width = 1.dp,
                    color = if (poseActive) AccentYellow else Color.White.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(16.dp)
                )
                .clickable(onClick = onPoseClick)
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.AccessibilityNew,
                contentDescription = "Pose",
                tint = if (poseActive) AccentYellow else Color.White.copy(alpha = 0.9f),
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = "Pose",
                color = if (poseActive) AccentYellow else Color.White.copy(alpha = 0.92f),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        // 5. Smart Auto-Shutter
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(if (aiState.autoShutterEnabled) AccentYellow.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f))
                .border(
                    width = 1.dp,
                    color = if (aiState.autoShutterEnabled) AccentYellow else Color.White.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(16.dp)
                )
                .clickable(onClick = onToggleAutoShutter)
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Bolt,
                contentDescription = "Auto-Shutter",
                tint = if (aiState.autoShutterEnabled) AccentYellow else Color.White.copy(alpha = 0.9f),
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = if (isIndonesian) "Auto Jepret" else "Auto Shot",
                color = if (aiState.autoShutterEnabled) AccentYellow else Color.White.copy(alpha = 0.92f),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        // 6. Ghost Reference
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(if (hasGhost) AccentYellow.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f))
                .border(
                    width = 1.dp,
                    color = if (hasGhost) AccentYellow else Color.White.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(16.dp)
                )
                .clickable(onClick = onGhostClick)
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Image,
                contentDescription = "Ghost",
                tint = if (hasGhost) AccentYellow else Color.White.copy(alpha = 0.88f),
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = "Ghost",
                color = if (hasGhost) AccentYellow else Color.White.copy(alpha = 0.90f),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )
        }

        // 7. Post-capture Review
        if (hasCapturedPhoto) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(16.dp))
                    .clickable(onClick = onReviewClick)
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Compare,
                    contentDescription = "Review",
                    tint = Color.White.copy(alpha = 0.88f),
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "Review",
                    color = Color.White.copy(alpha = 0.90f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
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
    onZoomInMore: () -> Unit = {},
    onYourFrameDrawn: (AiNormalizedBox) -> Unit = {},
    activeLensRole: LensRole = LensRole.PRIMARY,
    onSwitchLens: (LensRole) -> Unit = {},
    onSwitchAlignSubject: (Int) -> Unit = {},
    onLockSubject: (Int) -> Unit = {},
    nativeFocalMm: Float = 24f,
    onApplyEvNudge: (Float) -> Unit = {}
) {
    val animatedRollState = animateFloatAsState(
        targetValue = levelState.rollDegrees,
        animationSpec = spring(stiffness = 180f, dampingRatio = 0.88f),
        label = "horizon_roll"
    )
    val isLevel by remember { derivedStateOf { abs(animatedRollState.value) <= 1.8f } }
    val result = aiState.result

    // TRUE Object-Anchored 1:1 World-Locked Framed Tracking during ALIGN_CAMERA:
    // - Yellow Frame Box starts directly around the real detected subject (activeAngle.box)
    //   and glides 1:1 with real lens FOV via pure Game Gyro (anchored to result.anchorYaw/Pitch,
    //   NEVER reset by visual-tracker jitter so moving toward the target NEVER pushes the box away!).
    // - Fixed '+' crosshair sits at the AI's desired composition spot (desiredX, desiredY).
    // - Works identically across all 4 orientations: Portrait 0°, Landscape +90°/-90°, and 180°.
    var boxScreenX = 0.5f
    var boxScreenY = 0.5f
    var targetScreenX = 0.5f
    var targetScreenY = 0.5f
    var userAlignX = 0f
    var userAlignY = 0f
    var alignDist = 1f
    var secSubjectIdx = -1
    var secBoxScreenX = 0.5f
    var secBoxScreenY = 0.5f
    var secAlignDist = 1f
    var hasSecondaryOnScreen = false
    var secOffScreenCandidateIdx = -1
    var secRawEdgeX = 0.5f
    var secRawEdgeY = 0.5f
    var isPrimaryOffScreen = false
    var primaryRawEdgeX = 0.5f
    var primaryRawEdgeY = 0.5f
    var secCrosshairInsideBox = false
    if (aiState.stage == AiFlowStage.ALIGN_CAMERA && result != null) {
        val subBox = result.activeAngle.box
        val desiredX = result.activeAngle.targetX.coerceIn(0.26f, 0.74f)
        val desiredY = result.activeAngle.targetY.coerceIn(0.28f, 0.70f)
        val rawSubX = subBox.centerX.coerceIn(0.08f, 0.92f)
        val rawSubY = subBox.centerY.coerceIn(0.08f, 0.92f)

        val baseYaw = result.anchorYaw
        val basePitch = result.anchorPitch

        val snapDeg = levelState.orientationSnapDeg
        val isLandscape = snapDeg == 90 || snapDeg == -90

        // Helper: raw portrait screen offset (x - 0.5, y - 0.5) -> user-upright offset
        fun toUserUpright(dx: Float, dy: Float): Pair<Float, Float> = when (snapDeg) {
            90 -> dy to -dx
            -90 -> -dy to dx
            180 -> -dx to -dy
            else -> dx to dy
        }
        // Helper: user-upright offset -> raw portrait screen offset (x - 0.5, y - 0.5)
        fun fromUserUpright(ux: Float, uy: Float): Pair<Float, Float> = when (snapDeg) {
            90 -> -uy to ux
            -90 -> uy to -ux
            180 -> -ux to -uy
            else -> ux to uy
        }

        val (desiredUserX, desiredUserY) = toUserUpright(desiredX - 0.5f, desiredY - 0.5f)
        val (subUserX0, rawSubUserY0) = toUserUpright(rawSubX - 0.5f, rawSubY - 0.5f)
        var subUserY0 = rawSubUserY0

        // Only for open sky/horizon scenes with no discrete small subject box:
        // guide the user upward toward the sky or downward toward the foreground.
        val isOpenScenicBox = subBox.width > 0.68f && subBox.height > 0.68f
        if (isOpenScenicBox) {
            val aiHintLower = "${result.subject} ${result.tip} ${result.angleTip} ${result.composition}".lowercase(Locale.US)
            val wantsSkyUp = result.sceneCategory == SceneCategory.SKY ||
                result.rule == CompositionRule.HORIZON_LOW_SKY ||
                Regex("(langit|awan|sunset|senja|matahari|dongak|ke atas|sky|cloud|tilt up)").containsMatchIn(aiHintLower)
            val wantsGroundDown = result.rule == CompositionRule.HORIZON_HIGH_LAND ||
                Regex("(ke bawah|turunkan|tilt down)").containsMatchIn(aiHintLower)
            if (wantsSkyUp && (subUserY0 - desiredUserY) > -0.14f && basePitch < 24f) {
                subUserY0 = desiredUserY - 0.22f
            } else if (wantsGroundDown && (subUserY0 - desiredUserY) < 0.14f && basePitch > -24f) {
                subUserY0 = desiredUserY + 0.18f
            }
        }

        // 14ms Predictive Angular-Velocity Lead (compensates 1 CameraX preview frame latency on 120Hz AMOLED)
        val leadSec = 0.014f
        val predYaw = levelState.yawDegrees + (levelState.yawRateDegPerSec * leadSec).coerceIn(-2.2f, 2.2f)
        val predPitch = levelState.pitchDegrees + (levelState.pitchRateDegPerSec * leadSec).coerceIn(-2.2f, 2.2f)

        var dyaw = predYaw - baseYaw
        while (dyaw > 180f) dyaw -= 360f
        while (dyaw < -180f) dyaw += 360f
        val dpitch = (predPitch - basePitch).coerceIn(-65f, 65f)

        // Exact Physical 3:4 Lens FOV Calibration (v4.3.1):
        // Uses actual active lens 35mm-equivalent focal length (24-26mm main, 13mm ultrawide, 70mm tele)
        // on 43.2666mm full-frame equivalent diagonal (3:4 portrait sensor = 25.96mm x 34.61mm).
        val alignBaseZoom = if (result.sourceMode == "YourFrame") result.previousZoom.coerceIn(1.0f, 5.0f) else 1.0f
        val effectiveFocalEq = (nativeFocalMm.coerceIn(11f, 120f) * alignBaseZoom).coerceIn(11f, 240f)
        val tanHalfPortH = (25.96f / (2f * effectiveFocalEq)).toDouble().coerceIn(0.09, 1.45)
        val tanHalfPortV = (34.61f / (2f * effectiveFocalEq)).toDouble().coerceIn(0.12, 1.75)
        val tanHalfH = if (isLandscape) tanHalfPortV else tanHalfPortH
        val tanHalfV = if (isLandscape) tanHalfPortH else tanHalfPortV

        val avgPitchRad = Math.toRadians(((basePitch + predPitch) * 0.5f).coerceIn(-70f, 70f).toDouble())
        val effectiveDyaw = dyaw * cos(avgPitchRad).toFloat().coerceAtLeast(0.30f)

        val anchorRot = result.anchorRotation
        val currentRot = levelState.rotationMatrix

        // True 3D Rotation-Matrix Pinhole Ray Projection: R_t^T * R_0 * ray_cam0 (0.00% Euler/roll/pitch drift!)
        fun projectPoint3D(rawNormX: Float, rawNormY: Float): Pair<Float, Float> {
            val rawDx0 = rawNormX - 0.5f
            val rawDy0 = rawNormY - 0.5f
            if (anchorRot != null && currentRot != null) {
                val rx0 = (rawDx0 * 2.0 * tanHalfPortH).toFloat()
                val ry0 = (-rawDy0 * 2.0 * tanHalfPortV).toFloat()
                val rz0 = -1f
                val invLen = 1f / kotlin.math.sqrt(rx0 * rx0 + ry0 * ry0 + rz0 * rz0).coerceAtLeast(0.001f)
                val (wx, wy, wz) = anchorRot.mulVec(rx0 * invLen, ry0 * invLen, rz0 * invLen)
                val (cx, cy, cz) = currentRot.mulTransposeVec(wx, wy, wz)
                val depth = (-cz).coerceAtLeast(0.08f)
                val projRawDx = ((cx / depth) / (2.0 * tanHalfPortH)).toFloat().coerceIn(-0.95f, 0.95f)
                val projRawDy = (-(cy / depth) / (2.0 * tanHalfPortV)).toFloat().coerceIn(-0.95f, 0.95f)
                return toUserUpright(projRawDx, projRawDy)
            }
            val (uX0, uY0) = toUserUpright(rawDx0, rawDy0)
            val angX = kotlin.math.atan(uX0.toDouble() * 2.0 * tanHalfH)
            val angY = kotlin.math.atan(-uY0.toDouble() * 2.0 * tanHalfV)
            val curX = (angX - Math.toRadians(effectiveDyaw.toDouble())).coerceIn(-1.25, 1.25)
            val curY = (angY - Math.toRadians(dpitch.toDouble())).coerceIn(-1.25, 1.25)
            return Pair(
                (kotlin.math.tan(curX) / (2.0 * tanHalfH)).toFloat().coerceIn(-0.95f, 0.95f),
                (-kotlin.math.tan(curY) / (2.0 * tanHalfV)).toFloat().coerceIn(-0.95f, 0.95f)
            )
        }

        val (gyroBoxUserX, gyroBoxUserY) = if (isOpenScenicBox) {
            val (uX0, uY0) = Pair(subUserX0, subUserY0)
            val (adjRawX, adjRawY) = fromUserUpright(uX0, uY0)
            projectPoint3D(0.5f + adjRawX, 0.5f + adjRawY)
        } else {
            projectPoint3D(rawSubX, rawSubY)
        }

        // Upgraded Visual-Inertial Parallax Fusion (v4.3.1):
        // Handles close-range tabletop hand translation (where pure gyro dyaw=0 yet object shifts)
        // with wide ±28% parallax range, fast 1-frame lock convergence, and whip-pan decay protection.
        val visResidualState = remember(aiState.stage, result.selectedSubjectIndex, result.selectedAngleIndex, snapDeg) {
            floatArrayOf(0f, 0f, 0f, -1f, -1f) // [resX, resY, confirmStreak, lastSeenTx, lastSeenTy]
        }
        val angularSpeedDegPerSec = hypot(levelState.yawRateDegPerSec, levelState.pitchRateDegPerSec)
        if (angularSpeedDegPerSec > 45f) {
            visResidualState[0] *= 0.92f
            visResidualState[1] *= 0.92f
            visResidualState[2] = 0f
        }
        val tx = aiState.trackedCenterX
        val ty = aiState.trackedCenterY
        if (!isOpenScenicBox && angularSpeedDegPerSec <= 22.0f && tx != null && ty != null &&
            (abs(tx - visResidualState[3]) > 0.0005f || abs(ty - visResidualState[4]) > 0.0005f)
        ) {
            visResidualState[3] = tx
            visResidualState[4] = ty
            val (visUserX, visUserY) = toUserUpright(tx - 0.5f, ty - 0.5f)
            val innovX = visUserX - (gyroBoxUserX + visResidualState[0])
            val innovY = visUserY - (gyroBoxUserY + visResidualState[1])
            val innovDist = hypot(innovX, innovY)
            if (innovDist <= 0.22f) {
                visResidualState[2] = (visResidualState[2] + 1f).coerceAtMost(10f)
                if (visResidualState[2] >= 1f) {
                    val gain = if (innovDist > 0.09f) 0.34f else 0.24f
                    visResidualState[0] = (visResidualState[0] + innovX * gain).coerceIn(-0.28f, 0.28f)
                    visResidualState[1] = (visResidualState[1] + innovY * gain).coerceIn(-0.28f, 0.28f)
                }
            } else {
                visResidualState[2] = 0f
            }
        }

        val boxUserX = (gyroBoxUserX + visResidualState[0]).coerceIn(-0.85f, 0.85f)
        val boxUserY = (gyroBoxUserY + visResidualState[1]).coerceIn(-0.85f, 0.85f)

        // Signed alignment error from fixed '+' crosshair to the moving yellow object box
        userAlignX = (boxUserX - desiredUserX).coerceIn(-0.92f, 0.92f)
        userAlignY = (boxUserY - desiredUserY).coerceIn(-0.92f, 0.92f)
        alignDist = hypot(userAlignX, userAlignY)

        val (rawBoxDx, rawBoxDy) = fromUserUpright(boxUserX, boxUserY)
        primaryRawEdgeX = 0.5f + rawBoxDx
        primaryRawEdgeY = 0.5f + rawBoxDy
        isPrimaryOffScreen = primaryRawEdgeX !in 0.04f..0.96f || primaryRawEdgeY !in 0.06f..0.94f
        boxScreenX = primaryRawEdgeX.coerceIn(0.06f, 0.94f)
        boxScreenY = primaryRawEdgeY.coerceIn(0.08f, 0.90f)
        targetScreenX = desiredX
        targetScreenY = desiredY

        // Dual-Target World-Locked 3D Projection + Shared Parallax (v4.3.2):
        // Projects Box #2 (Hidden Gem) with the exact same 3D Rotation-Matrix + 70% tabletop parallax,
        // aligns Box #2 lock directly against the VISIBLE '+' crosshair (desiredUserX, desiredUserY),
        // and never collides with Yellow Box #1 when Box #1 goes off-screen!
        if (result.subjects.size > 1) {
            val activeIdx = result.selectedSubjectIndex.coerceIn(0, result.subjects.lastIndex)
            val gemCandidateIdx = result.subjects.indices.firstOrNull { it != activeIdx && result.subjects[it].isHiddenGem }
                ?: result.subjects.indices.firstOrNull { it != activeIdx }
                ?: -1
            if (gemCandidateIdx >= 0) {
                val secSub = result.subjects[gemCandidateIdx]
                val secAngle = secSub.angles.firstOrNull()
                val secRawBox = secAngle?.box ?: secSub.box
                val (secGyroX, secGyroY) = projectPoint3D(
                    secRawBox.centerX.coerceIn(0.06f, 0.94f),
                    secRawBox.centerY.coerceIn(0.06f, 0.94f)
                )
                val secUserX = (secGyroX + visResidualState[0] * 0.70f).coerceIn(-0.95f, 0.95f)
                val secUserY = (secGyroY + visResidualState[1] * 0.70f).coerceIn(-0.95f, 0.95f)
                val (rawSecDx, rawSecDy) = fromUserUpright(secUserX, secUserY)
                val sx = 0.5f + rawSecDx
                val sy = 0.5f + rawSecDy
                val separation = if (isPrimaryOffScreen) 1.0f else hypot(sx - boxScreenX, sy - boxScreenY)
                if (separation >= 0.11f && sx in 0.05f..0.95f && sy in 0.08f..0.88f) {
                    secSubjectIdx = gemCandidateIdx
                    secBoxScreenX = sx.coerceIn(0.08f, 0.92f)
                    secBoxScreenY = sy.coerceIn(0.12f, 0.84f)
                    // Measure Box #2 alignment directly against the VISIBLE '+' crosshair on screen!
                    secAlignDist = hypot(secUserX - desiredUserX, secUserY - desiredUserY)
                    val secHalfW = ((secRawBox.width).coerceIn(0.12f, 0.30f) * 0.44f)
                    val secHalfH = ((secRawBox.height).coerceIn(0.13f, 0.32f) * 0.44f)
                    secCrosshairInsideBox = abs(secUserX - desiredUserX) <= secHalfW && abs(secUserY - desiredUserY) <= secHalfH
                    hasSecondaryOnScreen = true
                } else if (sx !in 0.05f..0.95f || sy !in 0.08f..0.88f) {
                    secOffScreenCandidateIdx = gemCandidateIdx
                    secRawEdgeX = sx
                    secRawEdgeY = sy
                }
            }
        }
    }

    // Zoom-aware precision lock tolerance in true 1:1 screen coordinates:
    // Tight enough to never lock while off-target, smooth enough to lock cleanly when dead-on.
    val activeZoomForLock = (result?.suggestedZoom ?: 1.5f).coerceIn(1.15f, 3.2f)
    val lockTolerance = (0.075f / activeZoomForLock).coerceIn(0.036f, 0.062f)
    val isInsideTarget = aiState.stage == AiFlowStage.ALIGN_CAMERA && alignDist <= lockTolerance
    val isInsideSecondary = aiState.stage == AiFlowStage.ALIGN_CAMERA &&
        hasSecondaryOnScreen && secSubjectIdx >= 0 &&
        (secAlignDist <= (lockTolerance * 1.35f) || secCrosshairInsideBox) && !isInsideTarget
    var hasLockedThisStage by remember(aiState.stage, result) { mutableStateOf(false) }
    LaunchedEffect(isInsideTarget, isInsideSecondary, secSubjectIdx, hasLockedThisStage, aiState.stage, levelState.hasSensor) {
        if (aiState.stage == AiFlowStage.ALIGN_CAMERA && !hasLockedThisStage) {
            if (isInsideTarget) {
                delay(380)
                hasLockedThisStage = true
                onAlignedLock()
            } else if (isInsideSecondary && secSubjectIdx >= 0) {
                delay(380)
                hasLockedThisStage = true
                onLockSubject(secSubjectIdx)
            } else if (!levelState.hasSensor) {
                delay(900)
                hasLockedThisStage = true
                onAlignedLock()
            }
        }
    }

    val isIndonesian = Locale.getDefault().language.let { it == "in" || it == "id" }

    BoxWithConstraints(modifier = modifier) {
        val containerW = maxWidth
        val containerH = maxHeight

        // 00-A. AI Clutter Radar subtle edge highlight (only offending border(s), zero viewfinder clutter)
        val clutter = aiState.clutterAlert
        val showClutterEdges = (aiState.stage == AiFlowStage.ALIGN_CAMERA || aiState.stage == AiFlowStage.LOCKED) &&
            aiState.clutterRadarEnabled && clutter.hasAlert
        if (showClutterEdges) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strip = 5.dp.toPx()
                val warnCol = Color(0xCCFB7185)
                if (clutter.leftEdge) {
                    drawRect(color = warnCol, topLeft = Offset.Zero, size = Size(strip, size.height))
                }
                if (clutter.rightEdge) {
                    drawRect(color = warnCol, topLeft = Offset(size.width - strip, 0f), size = Size(strip, size.height))
                }
                if (clutter.topEdge || clutter.poleBehindHead) {
                    drawRect(color = warnCol, topLeft = Offset.Zero, size = Size(size.width, strip))
                }
                if (clutter.bottomEdge) {
                    drawRect(color = warnCol, topLeft = Offset(0f, size.height - strip), size = Size(size.width, strip))
                }
            }
        }

        // 00-B. Single-Slot Smart AI Coach Pill (Priority: Predictive Moment > Clutter Radar > Lighting Coach)
        val activeStageForCoach = aiState.stage == AiFlowStage.ALIGN_CAMERA || aiState.stage == AiFlowStage.LOCKED
        val coachText: String? = when {
            aiState.stage == AiFlowStage.LOCKED && aiState.autoShutterEnabled &&
                (if (isIndonesian) aiState.momentStatus.statusId else aiState.momentStatus.statusEn).isNotBlank() ->
                if (isIndonesian) aiState.momentStatus.statusId else aiState.momentStatus.statusEn
            activeStageForCoach && aiState.clutterRadarEnabled && clutter.hasAlert ->
                if (isIndonesian) clutter.messageId else clutter.messageEn
            activeStageForCoach && aiState.lightingCoach.hasCoachTip ->
                if (isIndonesian) aiState.lightingCoach.tipId else aiState.lightingCoach.tipEn
            else -> null
        }
        val coachIsClutter = activeStageForCoach && aiState.clutterRadarEnabled && clutter.hasAlert &&
            !(aiState.stage == AiFlowStage.LOCKED && aiState.autoShutterEnabled && aiState.momentStatus.statusId.isNotBlank())
        val coachEvNudge = if (!coachIsClutter && activeStageForCoach && aiState.lightingCoach.hasCoachTip) {
            aiState.lightingCoach.suggestedEvNudge
        } else 0f

        AnimatedVisibility(
            visible = coachText != null,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(180)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = if (aiState.stage == AiFlowStage.LOCKED) 66.dp else 80.dp, start = 14.dp, end = 14.dp)
        ) {
            coachText?.let { msg ->
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (coachIsClutter) Color(0xD92B0E14) else Color(0xCC11141C))
                        .border(
                            width = 1.dp,
                            color = if (coachIsClutter) Color(0xFFFB7185).copy(alpha = 0.75f) else AccentYellow.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(14.dp)
                        )
                        .clickable(enabled = kotlin.math.abs(coachEvNudge) >= 0.15f) {
                            onApplyEvNudge(coachEvNudge)
                        }
                        .padding(horizontal = 11.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = msg,
                        color = if (coachIsClutter) Color(0xFFFFE4E6) else Color.White.copy(alpha = 0.94f),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // 00. Brief floating pop-up toast after AI lock auto-dismisses overlay & rainbow border
        AnimatedVisibility(
            visible = aiState.successToast != null && aiState.stage == AiFlowStage.IDLE,
            enter = fadeIn(tween(380, easing = SmoothMorphEasing)) +
                slideInVertically(tween(420, easing = SmoothMorphEasing)) { -it / 4 },
            exit = fadeOut(tween(300, easing = SmoothMorphEasing)),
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
        AnimatedVisibility(
            visible = aiState.stage == AiFlowStage.SCANNING,
            enter = fadeIn(tween(320, easing = SmoothMorphEasing)),
            exit = fadeOut(tween(80, easing = SmoothMorphEasing)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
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
        }

        // 0B. Reference-video 3-phase LOCKED animation:
        //   Reference-video (1000235068.mp4) 3-phase Bloom-Hold-Zoom LOCKED animation:
        //   Phase 1 (0..620ms):     Glowing center circle (00:03) blooms outward into rounded-rect crop preview (00:04)
        //   Phase 2 (620..1100ms):  Calm iOS hold on crop preview with 60% outer dim mask so cut-out clutter is unmistakable
        //   Phase 3 (1100..1820ms): Frame smoothly expands to full viewfinder (1.0) in 1:1 sync with VSync hardware zoom-in (00:05)
        val frameApproachAnim = remember(aiState.stage, result) { Animatable(0f) }
        val zoomExpandAnim = remember(aiState.stage, result) { Animatable(0f) }
        LaunchedEffect(aiState.stage, result) {
            if (aiState.stage == AiFlowStage.LOCKED && result != null) {
                frameApproachAnim.snapTo(0f)
                zoomExpandAnim.snapTo(0f)
                // Phase 1: Morph & bloom outward from the locked center orb into the AI crop rectangle (620ms, iOS fluid)
                frameApproachAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 620, easing = SmoothMorphEasing)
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
        // 4b. 1-Tap Multi-Subject Switcher Chips during ALIGN_CAMERA (switch hero instantly before lock)
        AnimatedVisibility(
            visible = aiState.stage == AiFlowStage.ALIGN_CAMERA && result != null && result.subjects.size > 1,
            enter = fadeIn(tween(240)),
            exit = fadeOut(tween(180)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            result?.let { r ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    r.subjects.forEachIndexed { sIdx, subj ->
                        val isSel = sIdx == r.selectedSubjectIndex
                        val isGem = subj.isHiddenGem
                        val chipBg = when {
                            isSel && isGem -> AccentCyan
                            isSel -> Color(0xFFEAB308)
                            isGem -> Color(0xCC0D2230)
                            else -> Color(0xCC12141A)
                        }
                        val chipBorder = when {
                            isSel && isGem -> Color(0xFFBAE6FD)
                            isSel -> Color(0xFFFDE047)
                            isGem -> AccentCyan.copy(alpha = 0.65f)
                            else -> Color.White.copy(alpha = 0.24f)
                        }
                        val chipText = when {
                            isSel && isGem -> "✨ ${subj.name}"
                            isSel -> "● ${subj.name}"
                            isGem -> "✨ ${subj.name}"
                            else -> subj.name
                        }
                        Box(
                            modifier = Modifier
                                .height(30.dp)
                                .clip(RoundedCornerShape(15.dp))
                                .background(chipBg)
                                .border(
                                    width = 1.dp,
                                    color = chipBorder,
                                    shape = RoundedCornerShape(15.dp)
                                )
                                .clickable { onSwitchAlignSubject(sIdx) }
                                .padding(horizontal = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = chipText,
                                color = if (isSel) Color(0xFF0A121A) else if (isGem) Color(0xFFE0F2FE) else Color.White,
                                fontSize = 10.5.sp,
                                fontWeight = if (isSel || isGem) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = aiState.stage == AiFlowStage.LOCKED && aiState.showBoxOverlay && result != null,
            enter = fadeIn(tween(260, easing = SmoothMorphEasing)),
            exit = fadeOut(tween(420, easing = SmoothMorphEasing)),
            modifier = Modifier.fillMaxSize()
        ) {
            val lockedRes = result ?: return@AnimatedVisibility
            val targetCropFrac = (1f / lockedRes.suggestedZoom.coerceIn(1.25f, 4.2f)).coerceIn(0.32f, 0.78f)
            val reusableHolePath = remember { Path() }
            // Read anim values strictly inside Canvas draw phase -> 0 Compose recompositions, pure 60/120fps GPU draw!
            Canvas(modifier = Modifier.fillMaxSize()) {
                val bloomT = frameApproachAnim.value
                val expandT = zoomExpandAnim.value
                val orbStartW = (44.dp.toPx() / size.width.coerceAtLeast(1f)).coerceIn(0.08f, 0.16f)
                val orbStartH = (44.dp.toPx() / size.height.coerceAtLeast(1f)).coerceIn(0.06f, 0.14f)
                val curFracW = if (expandT <= 0f) {
                    orbStartW + (targetCropFrac - orbStartW) * bloomT
                } else {
                    targetCropFrac + (1f - targetCropFrac) * expandT
                }
                val curFracH = if (expandT <= 0f) {
                    orbStartH + (targetCropFrac - orbStartH) * bloomT
                } else {
                    targetCropFrac + (1f - targetCropFrac) * expandT
                }
                val dimAlpha = if (expandT <= 0f) {
                    (0.58f * (0.45f + 0.55f * bloomT)).coerceIn(0f, 0.60f)
                } else {
                    (0.58f * (1f - expandT)).coerceIn(0f, 0.60f)
                }

                val fw = size.width * curFracW
                val fh = size.height * curFracH
                val fl = ((size.width - fw) * 0.5f).coerceAtLeast(0f)
                val ft = ((size.height - fh) * 0.5f).coerceAtLeast(0f)
                // Morph smoothly from a perfect circle (orb at 00:03) to 24dp rounded-rect (00:04) to 18dp edge glow (00:05)
                val circleR = minOf(fw, fh) * 0.5f
                val rectR = 24.dp.toPx() * (1f - expandT * 0.25f)
                val corner = circleR + (rectR - circleR) * bloomT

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
                    if (isIndonesian) "Pas di tengah — menyusun bingkai..." else "Centered — framing up..."
                } else {
                    val isSkyGoal = result?.sceneCategory == SceneCategory.SKY ||
                        result?.rule == CompositionRule.HORIZON_LOW_SKY
                    val needRight = userAlignX > 0.045f
                    val needLeft = userAlignX < -0.045f
                    val needUp = userAlignY < -0.045f
                    val needDown = userAlignY > 0.045f
                    val bothAxes = abs(userAlignX) > 0.11f && abs(userAlignY) > 0.11f
                    val dirCue = when {
                        bothAxes && needRight && needUp ->
                            if (isIndonesian) "Geser kanan & dongakkan ke atas" else "Pan right & tilt up"
                        bothAxes && needLeft && needUp ->
                            if (isIndonesian) "Geser kiri & dongakkan ke atas" else "Pan left & tilt up"
                        bothAxes && needRight && needDown ->
                            if (isIndonesian) "Geser kanan & turunkan ke bawah" else "Pan right & tilt down"
                        bothAxes && needLeft && needDown ->
                            if (isIndonesian) "Geser kiri & turunkan ke bawah" else "Pan left & tilt down"
                        abs(userAlignX) >= abs(userAlignY) -> when {
                            needRight -> if (isIndonesian) "Geser HP ke kanan" else "Pan phone right"
                            needLeft -> if (isIndonesian) "Geser HP ke kiri" else "Pan phone left"
                            else -> if (isIndonesian) "Masukkan kotak kuning ke tanda +" else "Align yellow frame onto +"
                        }
                        else -> when {
                            needUp && isSkyGoal -> if (isIndonesian) "Dongakkan HP ke atas arah langit" else "Tilt phone up toward the sky"
                            needUp -> if (isIndonesian) "Dongakkan HP ke atas" else "Tilt phone up"
                            needDown -> if (isIndonesian) "Turunkan HP ke bawah" else "Tilt phone down"
                            else -> if (isIndonesian) "Masukkan kotak kuning ke tanda +" else "Align yellow frame onto +"
                        }
                    }
                    "$dirCue$suffix"
                }
            }
            AiFlowStage.LOCKED -> null
            else -> null
        }

        AnimatedVisibility(
            visible = bannerText != null && aiState.stage == AiFlowStage.ALIGN_CAMERA,
            enter = fadeIn(tween(240, delayMillis = 90, easing = SmoothMorphEasing)) +
                slideInVertically(tween(280, delayMillis = 90, easing = SmoothMorphEasing)) { -it / 4 },
            exit = fadeOut(tween(140, easing = SmoothMorphEasing)),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .padding(top = 12.dp, start = 12.dp, end = 12.dp)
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
                                (if (isIndonesian) "Tegakkan HP (miring ${deg}°)" else "Hold upright (${deg}° tilt)") to AccentYellow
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
                        text = bannerText.orEmpty(),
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

        // 2b-bis. YOUR FRAME (100% Offline Custom Drag-to-Draw ROI Box — Framed style)
        if (aiState.stage == AiFlowStage.DRAW_YOUR_FRAME) {
            var dragStart by remember { mutableStateOf<Offset?>(null) }
            var dragEnd by remember { mutableStateOf<Offset?>(null) }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { start ->
                                dragStart = start
                                dragEnd = start
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                dragEnd = change.position
                            },
                            onDragCancel = {
                                dragStart = null
                                dragEnd = null
                            },
                            onDragEnd = {
                                val s = dragStart
                                val e = dragEnd
                                val wPx = size.width.coerceAtLeast(1).toFloat()
                                val hPx = size.height.coerceAtLeast(1).toFloat()
                                if (s != null && e != null) {
                                    val l = (minOf(s.x, e.x) / wPx).coerceIn(0.02f, 0.94f)
                                    val r = (maxOf(s.x, e.x) / wPx).coerceIn(l + 0.05f, 0.98f)
                                    val t = (minOf(s.y, e.y) / hPx).coerceIn(0.02f, 0.94f)
                                    val b = (maxOf(s.y, e.y) / hPx).coerceIn(t + 0.05f, 0.98f)
                                    if ((r - l) >= 0.06f && (b - t) >= 0.06f) {
                                        onYourFrameDrawn(AiNormalizedBox(top = t, left = l, bottom = b, right = r).clamped())
                                    }
                                }
                                dragStart = null
                                dragEnd = null
                            }
                        )
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val s = dragStart
                    val e = dragEnd
                    if (s != null && e != null) {
                        val left = minOf(s.x, e.x).coerceIn(0f, size.width)
                        val top = minOf(s.y, e.y).coerceIn(0f, size.height)
                        val rw = kotlin.math.abs(e.x - s.x).coerceAtLeast(12f)
                        val rh = kotlin.math.abs(e.y - s.y).coerceAtLeast(12f)
                        drawRoundRect(
                            color = AccentYellow.copy(alpha = 0.14f),
                            topLeft = Offset(left, top),
                            size = Size(rw, rh),
                            cornerRadius = CornerRadius(12.dp.toPx())
                        )
                        drawRoundRect(
                            color = AccentYellow,
                            topLeft = Offset(left, top),
                            size = Size(rw, rh),
                            cornerRadius = CornerRadius(12.dp.toPx()),
                            style = Stroke(
                                width = 2.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f))
                            )
                        )
                    }
                }
            }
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

        // 4. STAGE 2: Object-Fitted Thick Yellow Rounded Frame + AI Composition Target '+'
        AnimatedVisibility(
            visible = aiState.stage == AiFlowStage.ALIGN_CAMERA && result != null,
            enter = fadeIn(tween(340, easing = SmoothMorphEasing)) +
                scaleIn(tween(380, easing = SmoothMorphEasing), initialScale = 0.94f),
            exit = fadeOut(tween(220, easing = SmoothMorphEasing)),
            modifier = Modifier.fillMaxSize()
        ) {
            // Silky critically-damped spring (high stiffness + 0.94 damping = 60/120fps buttery glide, zero bounce)
            val animBoxXState = animateFloatAsState(
                targetValue = boxScreenX,
                animationSpec = spring(stiffness = 2600f, dampingRatio = 1.0f),
                label = "align_box_x"
            )
            val animBoxYState = animateFloatAsState(
                targetValue = boxScreenY,
                animationSpec = spring(stiffness = 2600f, dampingRatio = 1.0f),
                label = "align_box_y"
            )
            val animSecXState = animateFloatAsState(
                targetValue = secBoxScreenX,
                animationSpec = spring(stiffness = 2400f, dampingRatio = 1.0f),
                label = "align_sec_box_x"
            )
            val animSecYState = animateFloatAsState(
                targetValue = secBoxScreenY,
                animationSpec = spring(stiffness = 2400f, dampingRatio = 1.0f),
                label = "align_sec_box_y"
            )
            // Dynamically size the yellow frame to fit the actual detected subject box snugly
            val activeSubBox = result?.activeAngle?.box
            val baseW = activeSubBox?.width ?: 0.24f
            val baseH = activeSubBox?.height ?: 0.26f
            val liveW = aiState.trackedWidth?.takeIf { abs(it - baseW) <= 0.18f } ?: baseW
            val liveH = aiState.trackedHeight?.takeIf { abs(it - baseH) <= 0.18f } ?: baseH
            val boxWFrac = (((baseW * 0.55f + liveW * 0.45f) * 1.04f)).coerceIn(0.13f, 0.34f)
            val boxHFrac = (((baseH * 0.55f + liveH * 0.45f) * 1.02f)).coerceIn(0.14f, 0.36f)
            Box(modifier = Modifier.fillMaxSize()) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    // Fixed AI composition target '+' crosshair (Rule of Thirds / Golden Ratio / Center)
                    val tx = size.width * targetScreenX
                    val ty = size.height * targetScreenY

                    // Subtle 3x3 photographer reference grid in Stage 2
                    val gridCol = Color.White.copy(alpha = 0.14f)
                    val gStroke = 1.dp.toPx()
                    drawLine(gridCol, Offset(size.width / 3f, 0f), Offset(size.width / 3f, size.height), gStroke)
                    drawLine(gridCol, Offset(size.width * 2f / 3f, 0f), Offset(size.width * 2f / 3f, size.height), gStroke)
                    drawLine(gridCol, Offset(0f, size.height / 3f), Offset(size.width, size.height / 3f), gStroke)
                    drawLine(gridCol, Offset(0f, size.height * 2f / 3f), Offset(size.width, size.height * 2f / 3f), gStroke)

                    // Object-fitted snug yellow rounded frame wrapping the real subject cleanly
                    val boxW = (size.width * boxWFrac).coerceIn(56.dp.toPx(), size.width * 0.36f)
                    val boxH = (size.height * boxHFrac).coerceIn(62.dp.toPx(), size.height * 0.38f)
                    val halfW = boxW * 0.5f
                    val halfH = boxH * 0.5f

                    // True 1:1 world-locked screen coordinates around the real subject
                    val boxCx = (animBoxXState.value * size.width)
                        .coerceIn(halfW + 8.dp.toPx(), size.width - halfW - 8.dp.toPx())
                    val boxCy = (animBoxYState.value * size.height)
                        .coerceIn(halfH + 62.dp.toPx(), size.height - halfH - 24.dp.toPx())

                    val frameColor = if (isInsideTarget) LevelGreen else AccentYellow
                    val cornerPx = 14.dp.toPx()
                    val topLeft = Offset(boxCx - halfW, boxCy - halfH)
                    val boxSize = Size(boxW, boxH)

                    // Only draw Yellow Box #1 when on-screen; when off-screen, an Amber Edge Pill guides the user cleanly without colliding with Box #2!
                    if (!isPrimaryOffScreen) {
                    // Dashed golden guide line connecting AI composition target '+' to the subject frame center
                    if (!isInsideTarget) {
                        drawLine(
                            color = AccentYellow.copy(alpha = 0.78f),
                            start = Offset(tx, ty),
                            end = Offset(boxCx, boxCy),
                            strokeWidth = 2.0.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f)),
                            cap = StrokeCap.Round
                        )
                        // Small center dot inside the moving yellow subject frame
                        drawCircle(
                            color = AccentYellow.copy(alpha = 0.85f),
                            radius = 3.5.dp.toPx(),
                            center = Offset(boxCx, boxCy)
                        )
                    }

                    // Soft warm outer glow halo around the yellow frame
                    drawRoundRect(
                        color = frameColor.copy(alpha = if (isInsideTarget) 0.36f else 0.24f),
                        topLeft = Offset(topLeft.x - 3.dp.toPx(), topLeft.y - 3.dp.toPx()),
                        size = Size(boxW + 6.dp.toPx(), boxH + 6.dp.toPx()),
                        cornerRadius = CornerRadius(cornerPx + 2.dp.toPx(), cornerPx + 2.dp.toPx()),
                        style = Stroke(width = 9.dp.toPx())
                    )

                    // Subtle translucent fill when locked inside the frame
                    if (isInsideTarget) {
                        drawRoundRect(
                            color = LevelGreen.copy(alpha = 0.12f),
                            topLeft = topLeft,
                            size = boxSize,
                            cornerRadius = CornerRadius(cornerPx, cornerPx)
                        )
                    }

                    // Main thick crisp yellow (or green when locked) rounded frame border
                    drawRoundRect(
                        color = frameColor,
                        topLeft = topLeft,
                        size = boxSize,
                        cornerRadius = CornerRadius(cornerPx, cornerPx),
                        style = Stroke(width = if (isInsideTarget) 4.4.dp.toPx() else 3.8.dp.toPx())
                    )
                    }

                    // Secondary Dual-Tracking Box #2 (Translucent Cyan Hidden Gem / Out-of-the-Box angle)
                    if (hasSecondaryOnScreen && secSubjectIdx >= 0) {
                        val secSub = result?.subjects?.getOrNull(secSubjectIdx)
                        val secRaw = secSub?.angles?.firstOrNull()?.box ?: secSub?.box
                        val secWFrac = (secRaw?.width ?: 0.22f).coerceIn(0.12f, 0.30f)
                        val secHFrac = (secRaw?.height ?: 0.24f).coerceIn(0.13f, 0.32f)
                        val sW = (size.width * secWFrac).coerceIn(50.dp.toPx(), size.width * 0.31f)
                        val sH = (size.height * secHFrac).coerceIn(54.dp.toPx(), size.height * 0.33f)
                        val sCx = (animSecXState.value * size.width).coerceIn(sW * 0.5f + 8.dp.toPx(), size.width - sW * 0.5f - 8.dp.toPx())
                        val sCy = (animSecYState.value * size.height).coerceIn(sH * 0.5f + 62.dp.toPx(), size.height - sH * 0.5f - 24.dp.toPx())
                        val secCol = if (isInsideSecondary) LevelGreen else AccentCyan
                        val secTopLeft = Offset(sCx - sW * 0.5f, sCy - sH * 0.5f)
                        val secCorner = 12.dp.toPx()
                        // Subtle translucent cyan halo
                        drawRoundRect(
                            color = secCol.copy(alpha = if (isInsideSecondary) 0.26f else 0.14f),
                            topLeft = secTopLeft,
                            size = Size(sW, sH),
                            cornerRadius = CornerRadius(secCorner, secCorner)
                        )
                        // Crisp thin dashed cyan (or solid green when '+' enters) border
                        drawRoundRect(
                            color = secCol.copy(alpha = if (isInsideSecondary) 0.98f else 0.85f),
                            topLeft = secTopLeft,
                            size = Size(sW, sH),
                            cornerRadius = CornerRadius(secCorner, secCorner),
                            style = Stroke(
                                width = if (isInsideSecondary) 3.6.dp.toPx() else 2.2.dp.toPx(),
                                pathEffect = if (isInsideSecondary) null else PathEffect.dashPathEffect(floatArrayOf(12f, 8f))
                            )
                        )
                    }

                    // Fixed AI target '+' crosshair (yellow while aiming, turns vivid green when either box enters)
                    val crossLen = 11.dp.toPx()
                    val crossCol = if (isInsideTarget || isInsideSecondary) LevelGreen else AccentYellow
                    drawLine(crossCol, Offset(tx - crossLen, ty), Offset(tx + crossLen, ty), 2.5.dp.toPx(), StrokeCap.Round)
                    drawLine(crossCol, Offset(tx, ty - crossLen), Offset(tx, ty + crossLen), 2.5.dp.toPx(), StrokeCap.Round)
                }

                // Compact subject caption pill anchored smoothly below the moving yellow frame (focal length NEVER cut off)
                val primarySubName = result?.subject.orEmpty()
                val primaryMm = result?.let { (nativeFocalMm * it.suggestedZoom + 0.5f).toInt().coerceAtLeast(nativeFocalMm.toInt()) } ?: 24
                if (primarySubName.isNotBlank() && !isPrimaryOffScreen) {
                    val rawCenterYFrac = animBoxYState.value.coerceIn(boxHFrac * 0.5f + 0.16f, 1f - boxHFrac * 0.5f - 0.16f)
                    val rawCenterXFrac = animBoxXState.value.coerceIn(0.28f, 0.72f)
                    val labelYFrac = (rawCenterYFrac + boxHFrac * 0.5f + 0.018f).coerceAtMost(0.79f)
                    val labelRot by animateFloatAsState(
                        targetValue = -levelState.orientationSnapDeg.toFloat(),
                        animationSpec = spring(stiffness = 220f, dampingRatio = 0.85f),
                        label = "frame_label_rot"
                    )
                    Box(
                        modifier = Modifier
                            .offset(
                                x = containerW * (rawCenterXFrac - 0.28f),
                                y = containerH * labelYFrac
                            )
                            .width(containerW * 0.56f)
                            .graphicsLayer { rotationZ = labelRot },
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.Black.copy(alpha = 0.64f))
                                .padding(horizontal = 9.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = primarySubName,
                                color = if (isInsideTarget) LevelGreen else AccentYellow,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Text(
                                text = " • ${primaryMm}mm",
                                color = Color.White.copy(alpha = 0.92f),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }

                if (primarySubName.isNotBlank() && isPrimaryOffScreen) {
                    val pArrow = when {
                        primaryRawEdgeX < 0.04f -> "← "
                        primaryRawEdgeX > 0.96f -> " →"
                        primaryRawEdgeY < 0.06f -> "↑ "
                        else -> "↓ "
                    }
                    val pAlign = when {
                        primaryRawEdgeX < 0.04f -> Alignment.CenterStart
                        primaryRawEdgeX > 0.96f -> Alignment.CenterEnd
                        primaryRawEdgeY < 0.06f -> Alignment.TopCenter
                        else -> Alignment.BottomCenter
                    }
                    val pShort = primarySubName.take(15)
                    val pLabel = if (pArrow == " →") "$pShort$pArrow" else "$pArrow$pShort"
                    Box(
                        modifier = Modifier
                            .align(pAlign)
                            .padding(horizontal = 8.dp, vertical = 126.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xD21A1404))
                            .border(1.dp, AccentYellow.copy(alpha = 0.80f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = pLabel,
                            color = AccentYellow,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }

                // Tappable '✨ Hidden Gem' mini pill anchored below Box #2 (clamped above bottom chips)
                if (hasSecondaryOnScreen && secSubjectIdx >= 0) {
                    val secSub = result?.subjects?.getOrNull(secSubjectIdx)
                    if (secSub != null) {
                        val secZoom = secSub.angles.firstOrNull()?.zoom ?: 2.0f
                        val secMm = (nativeFocalMm * secZoom + 0.5f).toInt().coerceAtLeast(28)
                        val secHFrac = (secSub.angles.firstOrNull()?.box?.height ?: secSub.box.height).coerceIn(0.13f, 0.32f)
                        val secCxFrac = animSecXState.value.coerceIn(0.26f, 0.74f)
                        val secCyFrac = animSecYState.value.coerceIn(secHFrac * 0.5f + 0.16f, 1f - secHFrac * 0.5f - 0.18f)
                        val secLabelY = (secCyFrac + secHFrac * 0.5f + 0.016f).coerceAtMost(0.76f)
                        val rawSecName = if (secSub.isHiddenGem) "✨ ${secSub.hiddenGemHook.ifBlank { secSub.name }}" else secSub.name
                        val secName = rawSecName.replace(Regex("\\s*\\d+mm\\b", RegexOption.IGNORE_CASE), "").trim()
                        Box(
                            modifier = Modifier
                                .offset(
                                    x = containerW * (secCxFrac - 0.26f),
                                    y = containerH * secLabelY
                                )
                                .width(containerW * 0.52f),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xD20B1926))
                                    .border(1.dp, (if (isInsideSecondary) LevelGreen else AccentCyan).copy(alpha = 0.78f), RoundedCornerShape(10.dp))
                                    .clickable { onSwitchAlignSubject(secSubjectIdx) }
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = secName,
                                    color = if (isInsideSecondary) LevelGreen else Color(0xFFBAE6FD),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Text(
                                    text = " • ${secMm}mm",
                                    color = Color.White.copy(alpha = 0.88f),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                } else if (secOffScreenCandidateIdx >= 0) {
                    // Off-screen Cyan Edge Indicator Pill so Hidden Gem #2 never silently disappears!
                    val offSub = result?.subjects?.getOrNull(secOffScreenCandidateIdx)
                    if (offSub != null) {
                        val arrow = when {
                            secRawEdgeX < 0.05f -> "← "
                            secRawEdgeX > 0.95f -> " →"
                            secRawEdgeY < 0.08f -> "↑ "
                            else -> "↓ "
                        }
                        val edgeAlign = when {
                            secRawEdgeX < 0.05f -> Alignment.CenterStart
                            secRawEdgeX > 0.95f -> Alignment.CenterEnd
                            secRawEdgeY < 0.08f -> Alignment.TopCenter
                            else -> Alignment.BottomCenter
                        }
                        val edgeName = offSub.hiddenGemHook.ifBlank { offSub.name }.take(16)
                        val edgeLabel = if (arrow == " →") "✨ $edgeName$arrow" else "$arrow✨ $edgeName"
                        Box(
                            modifier = Modifier
                                .align(edgeAlign)
                                .padding(horizontal = 8.dp, vertical = 86.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xD20B1926))
                                .border(1.dp, AccentCyan.copy(alpha = 0.78f), RoundedCornerShape(12.dp))
                                .clickable { onSwitchAlignSubject(secOffScreenCandidateIdx) }
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = edgeLabel,
                                color = Color(0xFFBAE6FD),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }
                }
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
                    .padding(top = 12.dp, start = 12.dp, end = 12.dp)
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
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = cardDescription,
                        color = Color.White.copy(alpha = 0.96f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 16.sp,
                        maxLines = 2,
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
                    .padding(start = 10.dp, end = 10.dp, bottom = 10.dp)
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalAlignment = Alignment.Start
                ) {
                    // Row 0: 1-Tap Multi-Subject Switcher Chips when AI detects 2+ distinct subjects
                    if (result.subjects.size > 1) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            result.subjects.forEachIndexed { sIdx, subj ->
                                val isSel = sIdx == result.selectedSubjectIndex
                                Box(
                                    modifier = Modifier
                                        .height(30.dp)
                                        .clip(RoundedCornerShape(15.dp))
                                        .background(if (isSel) Color(0xFFEAB308) else Color(0xCC12141A))
                                        .border(
                                            width = 1.dp,
                                            color = if (isSel) Color(0xFFFDE047) else Color.White.copy(alpha = 0.24f),
                                            shape = RoundedCornerShape(15.dp)
                                        )
                                        .clickable { onSelectSubject(sIdx) }
                                        .padding(horizontal = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (isSel) "● ${subj.name}" else subj.name,
                                        color = if (isSel) Color(0xFF141106) else Color.White,
                                        fontSize = 10.5.sp,
                                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    // Single sleek unified LOCKED action + angle row (minimalist Framed-style, zero 3-row clutter!)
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
                                .size(30.dp)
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
                                modifier = Modifier.size(14.dp)
                            )
                        }

                        // Compact Angle chips inline
                        result.angles.forEachIndexed { idx, option ->
                            val selected = idx == result.selectedAngleIndex
                            val chipMm = (nativeFocalMm * option.zoom + 0.5f).toInt().coerceAtLeast(nativeFocalMm.toInt())
                            Box(
                                modifier = Modifier
                                    .height(30.dp)
                                    .clip(RoundedCornerShape(15.dp))
                                    .background(if (selected) Color.White else Color(0xCC16181E))
                                    .border(
                                        width = 1.dp,
                                        color = if (selected) Color.White else Color.White.copy(alpha = 0.22f),
                                        shape = RoundedCornerShape(15.dp)
                                    )
                                    .clickable { onSelectAngle(idx) }
                                    .padding(horizontal = 9.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${chipMm}mm",
                                    color = if (selected) Color(0xFF16130A) else Color.White,
                                    fontSize = 10.5.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }

                        // 1-Tap AI Lens Suggestion Pill (0.5x Ultrawide or Optical Tele — only when real lens exists)
                        val sugLens = result.suggestedLensRole
                        if (sugLens != null && sugLens != activeLensRole) {
                            Box(
                                modifier = Modifier
                                    .height(32.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color(0xD90E2A1F))
                                    .border(1.dp, Color(0xCC34D399), RoundedCornerShape(16.dp))
                                    .clickable { onSwitchLens(sugLens) }
                                    .padding(horizontal = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = result.lensReason.ifBlank {
                                        if (sugLens == LensRole.ULTRA_WIDE) "0.5× Ultrawide" else "Tele Optik"
                                    },
                                    color = Color(0xFF6EE7B7),
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }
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
        enter = fadeIn(tween(360, easing = SmoothMorphEasing)) +
            slideInVertically(tween(400, easing = SmoothMorphEasing)) { it / 3 },
        exit = fadeOut(tween(280, easing = SmoothMorphEasing)),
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
