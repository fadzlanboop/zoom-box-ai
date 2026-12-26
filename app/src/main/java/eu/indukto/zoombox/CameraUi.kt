@file:Suppress(
    "unused",
    "UnusedImport",
    "UnusedImports",
    "RedundantQualifierName",
    "RemoveRedundantQualifierName",
    "RedundantSuppression"
)

package eu.indukto.zoombox

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.annotation.DrawableRes
import androidx.camera.core.ImageCapture
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.EaseInOutCubic
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FlashAuto
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.FlipCameraAndroid
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.GridOff
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.FilterVintage
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.RateReview
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.TextButton
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import eu.indukto.zoombox.ui.theme.Inter
import eu.indukto.zoombox.ui.theme.LocalUiStyle
import eu.indukto.zoombox.ui.theme.materialChrome
import eu.indukto.zoombox.ui.theme.UiChrome
import eu.indukto.zoombox.ui.theme.UiStyle
import kotlin.time.Duration.Companion.milliseconds
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.rememberAsyncImagePainter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.TransformOrigin
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import java.util.Locale
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import eu.indukto.zoombox.ai.AiFlowStage
import eu.indukto.zoombox.ai.SceneCategory
import eu.indukto.zoombox.ai.AiNormalizedBox
import eu.indukto.zoombox.ai.AiBestShotSelector
import eu.indukto.zoombox.ai.AiDirectorPreset
import eu.indukto.zoombox.ai.AiLiveScoutCandidate
import eu.indukto.zoombox.ai.AiReferenceClient
import eu.indukto.zoombox.ai.AiReferenceCloneStyle
import eu.indukto.zoombox.ai.AutoFilterMode
import eu.indukto.zoombox.ai.AiCompositionIntent
import eu.indukto.zoombox.ai.AiFramingResult
import eu.indukto.zoombox.ai.AiFramingUiState
import eu.indukto.zoombox.ai.AiReviewSession
import eu.indukto.zoombox.ai.AiLearningMemory
import eu.indukto.zoombox.ai.AiSoundFx
import eu.indukto.zoombox.ai.AiSubjectTracker
import eu.indukto.zoombox.ai.AiInfoDialog
import eu.indukto.zoombox.ai.AiPostCaptureReviewDialog
import eu.indukto.zoombox.ai.AiIntentSlider
import eu.indukto.zoombox.ai.AiViewfinderControls
import eu.indukto.zoombox.ai.AiBottomActionDeckStrip
import eu.indukto.zoombox.ai.AiPoseGuideCanvas
import eu.indukto.zoombox.ai.AiPoseSelectorStrip
import eu.indukto.zoombox.ai.AiTopStatusBar
import eu.indukto.zoombox.ai.AiViewfinderOverlay
import eu.indukto.zoombox.ai.GhostControlsBar
import eu.indukto.zoombox.ai.GhostHologramLayer
import eu.indukto.zoombox.ai.GhostOverlayState
import eu.indukto.zoombox.ai.VisionAdvisorClient
import eu.indukto.zoombox.ai.rememberLevelState
import eu.indukto.zoombox.zoom.AspectRatio
import eu.indukto.zoombox.zoom.ViewfinderLayout
import eu.indukto.zoombox.zoom.CaptureExtension
import eu.indukto.zoombox.zoom.edgeLabelAnchor
import eu.indukto.zoombox.zoom.focalLabelAnchor
import eu.indukto.zoombox.color.CubeLut
import eu.indukto.zoombox.color.LookEntry
import eu.indukto.zoombox.color.LookSwatch
import eu.indukto.zoombox.color.profileId
import eu.indukto.zoombox.zoom.LensRole
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import com.google.accompanist.permissions.shouldShowRationale
import java.io.File

private const val FLASH_BURST_DURATION_MS = 140L
// Front-camera screen flash: let auto-exposure settle under the white screen,
// then keep it lit while the sensor reads out.
private const val SCREEN_FLASH_LEAD_MS = 300L
private const val SCREEN_FLASH_HOLD_MS = 500L

/**
 * Per-pointer state kept by the passive full-screen swipe overlay.
 */
private class TrackedPointer(
    val start: Offset,
    val initialExposure: Float,
    val initialTemp: Float,
    val initialTint: Float,
    var moved: Boolean = false
)

/**
 * Frosted-glass style for the floating control bubble: the Figma
 * `bubble-surface` black-20% tint plus a subtle live blur of the video
 * underneath. Works on every preset because both preview paths (CameraX
 * PreviewView and the LUT TextureView) composite in-window.
 */
private val BubbleHazeStyle = HazeStyle(
    backgroundColor = Color.Black.copy(alpha = 0.20f),
    tints = emptyList(),
    blurRadius = 16.dp,
    noiseFactor = 0f
)

/**
 * Frosted-glass style for the expanded color/exposure panels: same blur as
 * the control bubble (16 dp) over the Figma `color balance` black-20% fill.
 */
private val PanelHazeStyle = HazeStyle(
    backgroundColor = Color.Black.copy(alpha = 0.20f),
    tints = emptyList(),
    blurRadius = 16.dp,
    noiseFactor = 0f
)

/** Top-left-lit glass rim shared by the panel card and the color plot. */
private val PanelGlassRim: Brush = Brush.linearGradient(
    colors = listOf(
        Color.White.copy(alpha = 0.40f),
        Color.White.copy(alpha = 0.05f),
        Color.White.copy(alpha = 0.06f)
    ),
    start = Offset.Infinite,
    end = Offset.Zero
)

/**
 * Liquid-glass fill for the round aux buttons, lit from the bottom-right: a
 * tight specular hotspot in the bottom-right corner over an otherwise clear
 * face, fading into dark translucent chrome — real glass keeps the middle
 * clean and puts the light on the edge, not a wash across the whole button.
 */
private fun auxGlassBackground(active: Boolean = false): Brush = Brush.linearGradient(
    colorStops = arrayOf(
        0.0f to Color.White.copy(alpha = 0.18f),
        0.30f to Color.White.copy(alpha = 0.0f),
        1.0f to if (active) Color(0xFFFBBF24).copy(alpha = 0.14f)
        else Color(0xFF1C1C1E).copy(alpha = 0.55f)
    ),
    start = Offset.Infinite,
    end = Offset.Zero
)

private fun auxGlassBorder(active: Boolean = false): Brush = Brush.linearGradient(
    colorStops = arrayOf(
        0.0f to if (active) Color(0xFFFBBF24).copy(alpha = 0.60f) else Color.White.copy(alpha = 0.40f),
        0.40f to if (active) Color(0xFFFBBF24).copy(alpha = 0.12f) else Color.White.copy(alpha = 0.05f),
        1.0f to if (active) Color(0xFFFBBF24).copy(alpha = 0.12f) else Color.White.copy(alpha = 0.06f)
    ),
    start = Offset.Infinite,
    end = Offset.Zero
)

/**
 * Shared chrome modifier for the round aux buttons (40/56 dp). Liquid glass
 * draws the bottom-right sheen + AGSL rim; Material 3 Expressive swaps both
 * for a flat tonal container so the button reads as a Material surface.
 */
@Composable
private fun Modifier.auxGlass(active: Boolean = false): Modifier =
    if (LocalUiStyle.current == UiStyle.MATERIAL) {
        this.materialChrome(CircleShape, UiChrome.control(active))
    } else {
        this
            .clip(CircleShape)
            .background(auxGlassBackground(active), CircleShape)
            .liquidGlassRim(
                cornerRadius = null,
                rimColor = if (active) Color(0xFFFBBF24) else Color.White,
                fallbackBorder = auxGlassBorder(active)
            )
    }

/**
 * Same chrome for the bottom-deck tiles. Material 3 Expressive uses the
 * theme's large shape token (16 dp in the expressive scale) and keeps the
 * artwork clipped inside a tonal card; glass keeps the 14 dp sheen + rim.
 */
@Composable
internal fun Modifier.deckGlass(active: Boolean = false): Modifier =
    if (LocalUiStyle.current == UiStyle.MATERIAL) {
        val shape = MaterialTheme.shapes.large
        this.materialChrome(shape, UiChrome.control(active))
    } else {
        this
            .clip(RoundedCornerShape(14.dp))
            .background(deckGlassBackground(active), RoundedCornerShape(14.dp))
            .liquidGlassRim(
                cornerRadius = 14.dp,
                rimColor = if (active) Color(0xFFFBBF24) else Color.White,
                fallbackBorder = deckGlassBorder(active),
                fallbackWidth = 1.25.dp
            )
    }

/**
 * Deck-tile glass fill, lit from the bottom-right like [auxGlassBackground]: the
 * specular lives on the bottom-right corner and falls off toward the
 * top-left, so every tile shares one light direction.
 */
private fun deckGlassBackground(active: Boolean = false): Brush = Brush.linearGradient(
    colorStops = arrayOf(
        0.0f to Color.White.copy(alpha = 0.22f),
        0.35f to Color.White.copy(alpha = 0.0f),
        1.0f to if (active) Color(0xFFFBBF24).copy(alpha = 0.14f)
        else Color(0xFF1C1C1E).copy(alpha = 0.55f)
    ),
    start = Offset.Infinite,
    end = Offset.Zero
)

/**
 * Deck-tile glass rim, brightest on the bottom-right (0.0) stop and quiet at the
 * top-left (1.0) — matching a bottom-right key light.
 */
private fun deckGlassBorder(active: Boolean = false): Brush = Brush.linearGradient(
    colorStops = arrayOf(
        0.0f to if (active) Color(0xFFFBBF24).copy(alpha = 0.60f) else Color.White.copy(alpha = 0.45f),
        0.40f to if (active) Color(0xFFFBBF24).copy(alpha = 0.14f) else Color.White.copy(alpha = 0.07f),
        1.0f to if (active) Color(0xFFFBBF24).copy(alpha = 0.14f) else Color.White.copy(alpha = 0.08f)
    ),
    start = Offset.Infinite,
    end = Offset.Zero
)

/**
 * ZoomBox Figma spec (393×852 `zoombox-camera-main-screen`).
 * All fractions are relative to the full screen so the layout scales to
 * any device while keeping the design's proportions:
 * - viewfinder: 3.94% side margins, top 13.22%, bottom reserve 30.13%
 *   (the fractions themselves live in `ViewfinderLayout`, which owns the
 *   box geometry both the camera screen and the tutorial mirror read)
 * - zoom-box: sides 19.61%, top 22.85%, bottom reserve 39.76%
 * - control-bubble: sides ~25.7%, top 61.38%, bottom reserve 31.69%
 * - bottom-deck: top 72.77%; aux-row height ~45px; primary-row 81.69-91.55%
 */
private object ZoomBoxSpec {
    const val BUBBLE_BOTTOM_OFFSET_DP = 10 // bubble sits ~10dp above viewfinder bottom
    const val ZOOM_GRID_ALPHA = 0.55f
    const val ZOOM_OUTLINE_ALPHA = 0.9f
}

/**
 * Draws a rule-of-thirds grid (4 lines at width/height thirds) inside [rect].
 * Shared between the inner zoom-box grid and the full-viewfinder grid so
 * their styling stays in lock-step.
 */
private fun DrawScope.drawThirdsGrid(
    rect: Rect,
    color: Color,
    strokeWidth: Float
) {
    val w = rect.width
    val h = rect.height
    val thirdW1 = rect.left + w / 3f
    val thirdW2 = rect.left + 2f * w / 3f
    val thirdH1 = rect.top + h / 3f
    val thirdH2 = rect.top + 2f * h / 3f
    drawLine(color = color, start = Offset(thirdW1, rect.top), end = Offset(thirdW1, rect.bottom), strokeWidth = strokeWidth)
    drawLine(color = color, start = Offset(thirdW2, rect.top), end = Offset(thirdW2, rect.bottom), strokeWidth = strokeWidth)
    drawLine(color = color, start = Offset(rect.left, thirdH1), end = Offset(rect.right, thirdH1), strokeWidth = strokeWidth)
    drawLine(color = color, start = Offset(rect.left, thirdH2), end = Offset(rect.right, thirdH2), strokeWidth = strokeWidth)
}

/**
 * Zoom-box framing overlay, isolated in its own leaf scope for performance.
 *
 * Previously the spring (`animateFloatAsState`) and the dim/grid `Canvas`
 * lived in `CameraActiveScreen`'s root scope, so every animation tick
 * (~60fps until the spring settles) recomposed the whole screen — viewfinder
 * wrapper, bottom deck, bubble row — plus re-ran `toPx()` / `Color.copy()` /
 * `Path()` allocations inside the draw blocks on each frame.
 *
 * Now only this leaf subscribes to `boxScaleFlow` and runs the spring, so
 * animation ticks recompose just this overlay. Geometry pixel values,
 * colors, radii, alphas and thresholds are identical to the previous inline
 * implementation (same Figma spec: 20dp corner, 2px 0.9-alpha outline,
 * 0.65 dim, 0.55 inner grid, 0.40 full-VF grid, 14sp label 30dp above box,
 * `< 0.99f` mount threshold).
 *
 * Spring physics: the box chases the committed zoom on a snappy,
 * slightly under-damped spring (`spring(350, 0.68)` — settles with a hint
 * of bounce instead of gliding). Past the 1x/5x limits the gesture feeds a
 * rubber-band overshoot (zoom-ratio units, 0 when settled) that rides its
 * own stiffer spring (`spring(550, 0.6)`) and is converted to a box-fraction
 * delta off the *target* scale (box = 1/zoom on primary). Releasing past a
 * limit snaps the overshoot target to 0, so the box visibly over-shrinks
 * then bounces back. The overshoot never reaches the capture path: the
 * reported crop fraction is the clamped base animation only. At 1x the box
 * already fills the frame, so downward overshoot is absorbed there (felt
 * as gesture resistance + settle rather than pixels).
 */
@Composable
private fun BoxScope.ZoomBoxOverlay(
    boxScaleFlow: StateFlow<Float>,
    overshootZoomFlow: StateFlow<Float>,
    selectedLensRole: LensRole,
    effectiveFocalLength: Int,
    vfX: Dp,
    vfTop: Dp,
    vfWidth: Dp,
    vfHeight: Dp,
    aspectRatio: AspectRatio,
    gridAlpha: Float,
    parentWidth: Dp,
    parentHeight: Dp,
    showFocalLabel: Boolean = true,
    suppressZoomBox: Boolean = false,
    controlAngle: Float = 0f,
    onAnimatedFraction: (Float) -> Unit
) {
    val boxScale by boxScaleFlow.collectAsState()
    val animatedBoxWidthFraction by animateFloatAsState(
        targetValue = boxScale,
        animationSpec = spring(stiffness = 210f, dampingRatio = 0.86f),
        label = "box_width_fraction"
    )
    val overshootZoom by overshootZoomFlow.collectAsState()
    val animatedOvershootZoom by animateFloatAsState(
        targetValue = overshootZoom,
        animationSpec = spring(stiffness = 320f, dampingRatio = 0.82f),
        label = "zoom_overshoot"
    )
    // Box-domain stretch for the current overshoot. Derived from the target
    // (unanimated) scale so it composes cleanly with the base spring above;
    // exactly 0 when settled. Clamped to full-frame: at 1x there is nowhere
    // for the box to grow, so that end's band is gesture resistance only.
    val targetZoom = 1f / boxScale.coerceAtLeast(0.05f)
    val renderedBoxWidthFraction = (animatedBoxWidthFraction +
        (1f / (targetZoom + animatedOvershootZoom).coerceAtLeast(0.05f) -
            1f / targetZoom)).coerceIn(0f, 1f)
    // Report the clamped base animation (WITHOUT overshoot) for the capture
    // crop path. The root's `captureBoxFraction` ref has no composition
    // readers, so this write never schedules a recomposition outside this
    // leaf.
    SideEffect { onAnimatedFraction(animatedBoxWidthFraction) }

    val showZoomBox = !suppressZoomBox && selectedLensRole == LensRole.PRIMARY && animatedBoxWidthFraction < 0.99f

    // Hoisted out of the draw blocks: density lookups and Color allocations
    // run once per input change instead of on every animation frame.
    val density = LocalDensity.current
    val cornerPx = remember(density) { with(density) { 20.dp.toPx() } }
    val thinStrokePx = remember(density) { with(density) { 1.dp.toPx() } }
    val dimColor = remember { Color.Black.copy(alpha = 0.65f) }
    val outlineColor = remember { Color.White.copy(alpha = ZoomBoxSpec.ZOOM_OUTLINE_ALPHA) }
    val fullGridColor = remember(gridAlpha) { Color.White.copy(alpha = 0.40f * gridAlpha) }
    val boxGridColor = remember(gridAlpha) {
        Color.White.copy(alpha = ZoomBoxSpec.ZOOM_GRID_ALPHA * gridAlpha)
    }
    // Viewfinder rect in px, cached across animation frames (same density →
    // same numeric result as calling `toPx()` inside the DrawScope).
    val vfLeftPx = remember(vfX, density) { with(density) { vfX.toPx() } }
    val vfTopPx = remember(vfTop, density) { with(density) { vfTop.toPx() } }
    val vfWPx = remember(vfWidth, density) { with(density) { vfWidth.toPx() } }
    val vfHPx = remember(vfHeight, density) { with(density) { vfHeight.toPx() } }

    // Coarse 3x3 grid over the full viewfinder when no zoom box is active
    // (e.g. ultra-wide / tele lens).
    if (gridAlpha > 0f && !showZoomBox) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawThirdsGrid(
                rect = Rect(vfLeftPx, vfTopPx, vfLeftPx + vfWPx, vfTopPx + vfHPx),
                color = fullGridColor,
                strokeWidth = thinStrokePx
            )
        }
    }

    if (showZoomBox) {
        // Aspect-ratio-aware box dimensions: box height = box width × heightToWidth.
        // When the natural box height exceeds the viewfinder height (e.g. 3:2
        // portrait at full boxFraction), clamp height to vfHeight and re-derive
        // width so the selected ratio is preserved within the available space.
        val ratioFraction = aspectRatio.heightToWidth
        val naturalBoxW = vfWidth * renderedBoxWidthFraction
        val naturalBoxH = naturalBoxW * ratioFraction
        val (boxWf, boxHf) = if (naturalBoxH > vfHeight) {
            (vfHeight / ratioFraction) to vfHeight
        } else {
            naturalBoxW to naturalBoxH
        }
        val zoomBoxTop = vfTop + (vfHeight - boxHf) / 2f
        // Left edge of the zoom box; the outline Box below is a TopStart
        // offset child, so this is NOT the centre.
        val boxLeft = vfX + (vfWidth - boxWf) / 2f

        // Box rect in px, cached per size step instead of converted per frame.
        val boxW = remember(boxWf, density) { with(density) { boxWf.toPx() } }
        val boxH = remember(boxHf, density) { with(density) { boxHf.toPx() } }

        Canvas(modifier = Modifier.fillMaxSize()) {
            val left = vfLeftPx + (vfWPx - boxW) / 2f
            val top = vfTopPx + (vfHPx - boxH) / 2f

            val rect = Rect(left, top, left + boxW, top + boxH)
            val path = Path().apply {
                addRoundRect(RoundRect(rect = rect, cornerRadius = CornerRadius(cornerPx)))
            }
            clipPath(path = path, clipOp = ClipOp.Difference) {
                drawRect(color = dimColor)
            }

            if (gridAlpha > 0f) {
                // Rule-of-thirds grid lines, clipped to the zoom box rounded rect
                clipPath(path = path, clipOp = ClipOp.Intersect) {
                    drawThirdsGrid(
                        rect = rect,
                        color = boxGridColor,
                        strokeWidth = thinStrokePx
                    )
                }
            }
        }

        // Focal-length label (spec `focal-length-label`: 14px Bold white,
        // 30dp above the zoom box). Monospace, not the Inter the spec names:
        // the number changes with every zoom tick and proportional digits
        // jitter as they swap width — tabular figures keep it pinned.
        // The anchor keeps the number hugging the ZOOM BOX itself in the
        // VIEWER'S frame at any device angle — see [focalLabelAnchor] for
        // the geometry.
        var labelHeightPx by remember { mutableIntStateOf(0) }
        val labelHalfHeight = with(density) { (labelHeightPx / 2).toDp() }
        val labelAnchor = focalLabelAnchor(
            boxLeft = boxLeft,
            boxTop = zoomBoxTop,
            boxWidth = boxWf,
            boxHeight = boxHf,
            labelHalfHeight = labelHalfHeight,
            controlAngle = controlAngle,
            screenWidth = parentWidth,
            screenHeight = parentHeight
        )
        val labelX = labelAnchor.x
        val labelY = labelAnchor.y.coerceAtLeast(vfTop + 26.dp)
        if (showFocalLabel) Text(
            text = stringResource(R.string.focal_length_mm, effectiveFocalLength),
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            textAlign = TextAlign.Center,
            modifier = Modifier
                // Centre-anchored (not TopCenter) so one offset can express
                // both anchors; the offset is measured from the screen
                // centre, which equals the viewfinder's centre line.
                .align(Alignment.Center)
                .offset(
                    x = labelX - parentWidth / 2f,
                    y = labelY - parentHeight / 2f
                )
                .rotate(controlAngle)
                .onSizeChanged { labelHeightPx = it.height }
        )

        // Zoom box outline (spec `zoom-box-outline`:
        // 2px rgba(255,255,255,0.9), grid rgba(255,255,255,0.55)).
        Box(
            modifier = Modifier
                .offset(
                    x = boxLeft,
                    y = zoomBoxTop
                )
                .width(boxWf)
                .height(boxHf)
                .border(2.dp, outlineColor, RoundedCornerShape(20.dp))
        )
    }
}

/**
 * Swatch for a look id. The hand-tuned colors live in [LookSwatch] next to
 * the look catalog so the picker tiles and the chips all read one table;
 * looks without a hand-tuned entry get a stable derived hue.
 */
private fun filmPresetColor(lookId: String): Color = Color(LookSwatch.colorFor(lookId))

/**
 * Camera silhouette for a look id. The drawables live in `res/drawable/ic_camera_*.xml`
 * (SVG masters in `design/camera-icons/`) and are resolved by [LookSwatch] from
 * the same hand-tuned table the swatch colors come from, so the chip, the preset
 * button and the picker tile can never disagree about which camera a look is.
 *
 * Draw these with `Image(painterResource(...))`, never `Icon`: Material 3's
 * `Icon` defaults `tint` to `LocalContentColor.current`, which collapses the
 * multi-colour artwork into a single silhouette colour.
 */
@DrawableRes
private fun filmPresetIcon(lookId: String): Int = LookSwatch.iconFor(lookId)

/** Display name for a look id, resolved through the registry catalog. */
private fun lookDisplayName(viewModel: CameraViewModel, lookId: String): String =
    viewModel.lookDisplayName(lookId)

// ─────────────────────────────────────────────────────────────────────────────
// Color-temperature & exposure controls
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Material 3 centered exposure slider: the amber band grows outward from the
 * 0 detent in both directions over a dim track, with a glass thumb that
 * gains an amber ring whenever the value leaves center. 61 snapped stops
 * (-3..3 EV in 1/10 steps); M3 handles tap-to-set, drag, ripple, and
 * accessibility. Double-tapping the thumb circle resets to 0 EV. Reported
 * values are re-quantized to kill float drift (0.30000004) and keep the
 * exact center reading exactly 0.
 */
@Composable
private fun CenteredEvSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val amber = Color(0xFFFBBF24)
    Box(
        modifier = modifier.fillMaxWidth().height(40.dp),
        contentAlignment = Alignment.Center
    ) {
        Slider(
            value = value,
            onValueChange = {
                val clean = (kotlin.math.round(it * 10f) / 10f).coerceIn(-3f, 3f)
                if (clean != value) onValueChange(clean)
            },
            valueRange = -3f..3f,
            steps = 59,
            modifier = Modifier.fillMaxWidth(),
            thumb = {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .pointerInput(value) {
                            detectTapGestures(
                                onDoubleTap = {
                                    if (value != 0f) onValueChange(0f)
                                }
                            )
                        }
                        .background(Color.White, CircleShape)
                        .border(
                            2.dp,
                            if (value != 0f) amber else Color.White.copy(alpha = 0.4f),
                            CircleShape
                        )
                )
            },
            track = { sliderState ->
                val fraction = ((sliderState.value + 3f) / 6f).coerceIn(0f, 1f)
                BoxWithConstraints(
                    modifier = Modifier.fillMaxWidth().height(10.dp)
                ) {
                    // Dim base track
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Color.White.copy(alpha = 0.14f),
                                RoundedCornerShape(5.dp)
                            )
                    )
                    // Amber band from the center detent out to the thumb
                    val bandStart = minOf(0.5f, fraction)
                    val bandEnd = maxOf(0.5f, fraction)
                    if (bandEnd - bandStart > 0.001f) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .offset(x = maxWidth * bandStart)
                                .width(maxWidth * (bandEnd - bandStart))
                                .fillMaxHeight()
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(amber, Color(0xFFD97706))
                                    ),
                                    RoundedCornerShape(5.dp)
                                )
                        )
                    }
                    // Center (0 EV) detent
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(width = 2.dp, height = 14.dp)
                            .background(
                                Color.White.copy(alpha = 0.5f),
                                RoundedCornerShape(1.dp)
                            )
                    )
                }
            }
        )
    }
}

@Composable
private fun PresetButton(
    onClick: () -> Unit,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    // Circle reusing the aux-button chrome: glass sheen + rim, or a flat tonal
    // fill in the expressive style; amber when selected. 40 dp per the Figma
    // preset ellipses.
    Box(
        modifier = modifier
            .size(40.dp)
            .auxGlass(active = isSelected)
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
        content = content
    )
}

@Composable
private fun ColorPlot(
    temperature: Float,
    tint: Float,
    onValueChange: (Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var size by remember { mutableStateOf(IntSize.Zero) }

    val xFraction = ((temperature + 2f) / 4f).coerceIn(0f, 1f)
    val yFraction = (1f - (tint + 2f) / 4f).coerceIn(0f, 1f)

    // pointerInput(Unit) launches its coroutine once and outlives a single
    // composition. Reading xFraction / yFraction directly inside the
    // awaitEachGesture block would freeze them at the values from the first
    // launch and reset the cursor to (0, 0) on every re-press. rememberUpdatedState
    // exposes the latest parameter values to the long-running coroutine without
    // restarting it on each state change (which would kill ongoing gestures).
    val currentXFraction by rememberUpdatedState(xFraction)
    val currentYFraction by rememberUpdatedState(yFraction)
    val currentOnValueChange by rememberUpdatedState(onValueChange)

    // Snap-to-grid step for both axes. Picked so the 9x9 stop grid lines up
    // with the presets below (Auto = 0/0, Daylight = 0.5/0, Tungsten = -1.5/-0.5)
    // and gives 81 discrete positions inside the -2..+2 design space.
    val colorStep = 0.5f
    fun snap(value: Float): Float =
        (kotlin.math.round(value / colorStep) * colorStep).coerceIn(-2f, 2f)

    // Map a box-pixel coordinate to (temperature, tint). Each gesture
    // anchors the cursor at its current box position with a finger-based
    // offset, so consecutive touches don't teleport the selector.
    fun emitAtPosition(position: Offset) {
        if (size.width > 0 && size.height > 0) {
            val currentX = position.x.coerceIn(0f, size.width.toFloat())
            val currentY = position.y.coerceIn(0f, size.height.toFloat())
            val newTemp = snap((currentX / size.width.toFloat()) * 4f - 2f)
            val newTint = snap((1f - currentY / size.height.toFloat()) * 4f - 2f)
            currentOnValueChange(newTemp, newTint)
        }
    }

    Box(
        modifier = modifier
            .onSizeChanged { size = it }
            .pointerInput(Unit) {                // Unified press-then-drag handler:
                //   1. Touch-down snaps the cursor instantly to the clicked
                //      cell (no touch-slop wait -- fires on awaitFirstDown).
                //   2. Each subsequent pointer event tracks the finger
                //      across cells, emitting a snapped position per step.
                //   3. On release the cursor stays where the finger lifted.
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    // Unconditional consume: prevent sibling gesture detectors
                    // from receiving events even before size has been laid out.
                    down.consume()
                    // Capture the cursor's current box position plus the
                    // offset from where the finger pressed. The selector
                    // never resets between gestures -- only finger movement
                    // walks the cursor, by an amount equal to the finger's
                    // path. Repeat touches just re-anchor the offset.
                    val cursorStartX = currentXFraction * size.width.toFloat()
                    val cursorStartY = currentYFraction * size.height.toFloat()
                    val pressOffsetX = down.position.x - cursorStartX
                    val pressOffsetY = down.position.y - cursorStartY
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        emitAtPosition(Offset(
                            change.position.x - pressOffsetX,
                            change.position.y - pressOffsetY
                        ))
                        change.consume()
                    }
                }
            }
            .clip(RoundedCornerShape(7.dp))
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val horizontalBrush = Brush.linearGradient(
                colors = listOf(
                    Color(0xFF87CEEB), // cool cyan/blue
                    Color(0xFFF8FAFC), // neutral white
                    Color(0xFFFBBF24)  // warm amber/orange
                ),
                start = Offset(0f, 0f),
                end = Offset(size.width.toFloat(), 0f)
            )

            val verticalBrush = Brush.linearGradient(
                colors = listOf(
                    Color(0xFFEC4899), // magenta/pink
                    Color.Transparent,
                    Color(0xFF22C55E)  // green
                ),
                start = Offset(0f, 0f),
                end = Offset(0f, size.height.toFloat())
            )

            drawRect(brush = horizontalBrush)
            drawRect(brush = verticalBrush, alpha = 0.65f)

            // Snap grid: 8 faint internal lines per axis so the 0.5-step
            // cadence is visually discoverable. Drawn before the crosshair
            // and thumb so the cursor sits on top.
            val cellColor = Color.White.copy(alpha = 0.10f)
            val cellStroke = 0.5f
            val cells = 15 // 9 stops -> 8 internal lines
            for (i in 1 until cells) {
                val x = size.width.toFloat() * i / cells
                drawLine(
                    color = cellColor,
                    start = Offset(x, 0f),
                    end = Offset(x, size.height.toFloat()),
                    strokeWidth = cellStroke
                )
            }
            for (i in 1 until cells) {
                val y = size.height.toFloat() * i / cells
                drawLine(
                    color = cellColor,
                    start = Offset(0f, y),
                    end = Offset(size.width.toFloat(), y),
                    strokeWidth = cellStroke
                )
            }

            val xPos = xFraction * size.width
            val yPos = yFraction * size.height

            val pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
            // Horizontal dashed line
            drawLine(
                color = Color.Black.copy(alpha = 0.45f),
                start = Offset(0f, yPos),
                end = Offset(size.width.toFloat(), yPos),
                strokeWidth = 1f,
                pathEffect = pathEffect
            )
            // Vertical dashed line
            drawLine(
                color = Color.Black.copy(alpha = 0.45f),
                start = Offset(xPos, 0f),
                end = Offset(xPos, size.height.toFloat()),
                strokeWidth = 1f,
                pathEffect = pathEffect
            )

            // Draw selection thumb (black circle with white border)
            drawCircle(
                color = Color.White,
                radius = 8.dp.toPx(),
                center = Offset(xPos, yPos)
            )
            drawCircle(
                color = Color.Black,
                radius = 6.dp.toPx(),
                center = Offset(xPos, yPos)
            )
        }
    }
}

/**
 * White balance (color temperature & tint) panel. Shows a live Kelvin/tint readout and a
 * 2D color-plot space with preset buttons.
 */
@Composable
internal fun WhiteBalancePanel(
    temperature: Float,
    tint: Float,
    onValueChange: (Float, Float) -> Unit,
    headerActions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {}
) {
    val expressive = LocalUiStyle.current == UiStyle.MATERIAL
    Column(modifier = Modifier.fillMaxWidth()) {
        // Title row: "Color Balance" Inter Bold 14 white left, X right.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.color_balance_title),
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = Inter
            )
            headerActions()
        }
        Spacer(modifier = Modifier.height(8.dp))
        // Content row (Figma `color balance` 295×125): 166×83 color field
        // left, 2×2 preset grid right (40 px circles → 10 dp gap keeps the
        // 166 + 88 row inside the 264 dp content slot).
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ColorPlot(
                temperature = temperature,
                tint = tint,
                onValueChange = onValueChange,
                modifier = Modifier
                    .width(166.dp)
                    .height(83.dp)
                    .then(
                        if (expressive) {
                            // Flat plot well one tone below the panel card.
                            Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(
                                    UiChrome.lowest,
                                    RoundedCornerShape(7.dp)
                                )
                        } else {
                            Modifier.liquidGlassRim(
                                cornerRadius = 7.dp,
                                fallbackBorder = PanelGlassRim
                            )
                        }
                    )
            )

            // 2×2 preset grid: Auto / Daylight / Tungsten / Shade.
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Auto preset (A)
                    PresetButton(
                        onClick = { onValueChange(0f, 0f) },
                        isSelected = temperature == 0f && tint == 0f
                    ) {
                        Text(
                            text = stringResource(R.string.wb_auto_label),
                            color = if (temperature == 0f && tint == 0f) Color(0xFFFBBF24) else Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    // Daylight preset (Sun)
                    PresetButton(
                        onClick = { onValueChange(0.5f, 0.5f) },
                        isSelected = temperature == 0.5f && tint == 0.5f
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WbSunny,
                            contentDescription = stringResource(R.string.wb_preset_daylight),
                            tint = if (temperature == 0.5f && tint == 0.5f) Color(0xFFFBBF24) else Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Tungsten preset (Bulb)
                    PresetButton(
                        onClick = { onValueChange(-1.5f, -0.5f) },
                        isSelected = temperature == -1.5f && tint == -0.5f
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lightbulb,
                            contentDescription = stringResource(R.string.wb_preset_incandescent),
                            tint = if (temperature == -1.5f && tint == -0.5f) Color(0xFFFBBF24) else Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    // Shade preset (Cloud)
                    PresetButton(
                        onClick = { onValueChange(1f, 0.5f) },
                        isSelected = temperature == 1f && tint == 0.5f
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Cloud,
                            contentDescription = stringResource(R.string.wb_preset_shade),
                            tint = if (temperature == 1f && tint == 0.5f) Color(0xFFFBBF24) else Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Exposure compensation panel. Shows a live EV readout and a Material 3
 * centered slider whose amber band grows outward from the 0 detent.
 */
@Composable
internal fun ExposurePanel(
    exposure: Float,
    onValueChange: (Float) -> Unit,
    headerActions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {}
) {
    // Locale-aware so a German locale sees "1,5" rather than "1.5".
    val evLabel = if (exposure >= 0) "+${String.format(Locale.getDefault(), "%.1f", exposure)}" else String.format(Locale.getDefault(), "%.1f", exposure)

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.exposure_title),
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.ev_readout, evLabel),
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    // Tabular so the readout doesn't breathe as the value
                    // slides through narrow/wide digits on every drag tick.
                    fontFamily = FontFamily.Monospace
                )
                headerActions()
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        CenteredEvSlider(
            value = exposure,
            onValueChange = onValueChange
        )
        // Tick labels
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = "-3", color = Color.White.copy(alpha = 0.55f), fontSize = 9.sp)
            Text(text = "0", color = Color.White.copy(alpha = 0.75f), fontSize = 9.sp, fontWeight = FontWeight.Bold)
            Text(text = "+3", color = Color.White.copy(alpha = 0.55f), fontSize = 9.sp)
        }
    }
}

// ────────────────────────────────────────────────────────────────────────────
// Floating control surface (Morph)
// ────────────────────────────────────────────────────────────────────────────

/**
 * Three discrete visual modes the floating control surface can occupy.
 * [BUBBLE] is the compact 3-button row (temperature + lens + exposure).
 * [COLOR] / [EXPOSURE] replace it with the expanded settings panel; both
 * anchored at the same bottom edge so the bubble doesn't get shoved
 * downward when the panel opens.
 */
/**
 * Leaf scopes for the high-frequency color/exposure state. `temperature`,
 * `tint` and `exposure` change on every drag tick; collecting them in
 * `CameraActiveScreen` recomposed the whole screen per tick (~20 ms
 * whole-screen recomposes in the system trace). Each wrapper below collects
 * only what its panel needs, so drag ticks recompose just the panel.
 * Existing panel signatures are untouched (screenshot tests use them).
 */
@Composable
private fun LiveBubbleRow(
    viewModel: CameraViewModel,
    hazeState: HazeState,
    effectiveFocalLength: Int,
    isFrontCamera: Boolean,
    controlAngle: Float
) {
    val haptic = LocalHapticFeedback.current
    val temperature by viewModel.temperature.collectAsState()
    val tint by viewModel.tint.collectAsState()
    val exposure by viewModel.exposure.collectAsState()
    val catalogReady by viewModel.lensCatalogReady.collectAsState()
    // Front camera is single-lens; the back bubble also stays inert until the
    // first enumeration lands, suppressing the "buzz-and-nothing" dead tap on
    // slow CameraX init. Visuals are untouched (no golden churn).
    val lensEnabled = !isFrontCamera && catalogReady
    FloatingBubbleRow(
        effectiveFocalLength = effectiveFocalLength,
        temperature = temperature,
        tint = tint,
        exposure = exposure,
        hazeState = hazeState,
        isFrontCamera = isFrontCamera,
        isLensSwitchEnabled = lensEnabled,
        controlAngle = controlAngle,
        onTemperatureClick = {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            viewModel.toggleTemperatureSlider()
        },
        onLensClick = {
            // Guarded here too (cycleLens no-ops internally): suppresses
            // the "buzz-and-nothing" feel of the dead click on front camera
            // or before the catalog arrives.
            if (lensEnabled) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                viewModel.cycleLens()
            }
        },
        onExposureClick = {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            viewModel.toggleExposureSlider()
        }
    )
}

@Composable
private fun LiveColorPanel(viewModel: CameraViewModel, hazeState: HazeState) {
    val haptic = LocalHapticFeedback.current
    val temperature by viewModel.temperature.collectAsState()
    val tint by viewModel.tint.collectAsState()
    MorphedPanelChrome(hazeState = hazeState) {
        WhiteBalancePanel(
            temperature = temperature,
            tint = tint,
            onValueChange = { tempVal, tintVal ->
                viewModel.setTemperature(tempVal)
                viewModel.setTint(tintVal)
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            },
            headerActions = {
                MorphedPanelHeaderButton(
                    icon = Icons.Rounded.Close,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        viewModel.closeSliders()
                    }
                )
            }
        )
    }
}

@Composable
private fun LiveExposurePanel(viewModel: CameraViewModel, hazeState: HazeState) {
    val haptic = LocalHapticFeedback.current
    val exposure by viewModel.exposure.collectAsState()
    MorphedPanelChrome(hazeState = hazeState) {
        ExposurePanel(
            exposure = exposure,
            onValueChange = { value ->
                viewModel.setExposure(value)
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            },
            headerActions = {
                MorphedPanelHeaderButton(
                    icon = Icons.Rounded.Close,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        viewModel.closeSliders()
                    }
                )
            }
        )
    }
}

private enum class MorphMode { BUBBLE, COLOR, EXPOSURE }

/**
 * Shared chrome (padded 300 dp slot) wrapped around both expanded panels.
 * Liquid glass blurs the live preview and adds the diagonal rim; Material 3
 * Expressive uses a flat tonal card. Keeping both panels inside one wrapper
 * makes their visual weight match so the morph between them stays symmetric.
 *
 * 20 dp joins the one radius scale in the app: 28 dp sheets, 20 dp cards
 * (settings cards, zoom-box outline), 14 dp deck tiles, full pills.
 */
@Composable
internal fun MorphedPanelChrome(
    hazeState: HazeState,
    content: @Composable () -> Unit
) {
    val expressive = LocalUiStyle.current == UiStyle.MATERIAL
    val shape: Shape = if (expressive) MaterialTheme.shapes.extraLarge else RoundedCornerShape(20.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .then(
                if (expressive) {
                    // Flat tonal card, one step above the black viewfinder.
                    Modifier.materialChrome(shape, UiChrome.container())
                } else {
                    Modifier
                        .hazeEffect(state = hazeState, style = PanelHazeStyle)
                        .liquidGlassRim(cornerRadius = 20.dp, fallbackBorder = PanelGlassRim)
                }
            )
            .padding(horizontal = 18.dp, vertical = 14.dp)
            .width(300.dp)
    ) {
        content()
    }
}

/**
 * Icon button shown in a panel's title row. The glyph stays a compact
 * 20 dp so the title stays legible when two of these sit next to the EV
 * readout in the ExposurePanel header, but the tap target is the full
 * 48 dp accessibility minimum.
 */
@Composable
private fun MorphedPanelHeaderButton(
    icon: ImageVector,
    onClick: () -> Unit
) {
    IconButton(onClick = onClick, modifier = Modifier.size(48.dp)) {
        Icon(
            imageVector = icon,
            contentDescription = stringResource(R.string.close_label),
            tint = Color.White,
            modifier = Modifier.size(20.dp)
        )
    }
}

/**
 * The compact 3-button bubble row. Identical visual to the inline row that
 * lived at the bottom of the viewfinder before the morph refactor; extracted
 * so it can be swapped in/out of the same composable slot as the expanded
 * settings panels.
 */
@Composable
internal fun FloatingBubbleRow(
    effectiveFocalLength: Int,
    temperature: Float,
    tint: Float,
    exposure: Float,
    hazeState: HazeState,
    isFrontCamera: Boolean = false,
    isLensSwitchEnabled: Boolean = true,
    controlAngle: Float = 0f,
    onTemperatureClick: () -> Unit,
    onLensClick: () -> Unit,
    onExposureClick: () -> Unit
) {
    // Liquid glass blurs the live video and adds a hairline rim; Material 3
    // Expressive drops both for a flat tonal surface with an expressive
    // shape. The row keeps its exact size and padding in either style.
    val expressive = LocalUiStyle.current == UiStyle.MATERIAL
    val bubbleShape: Shape =
        if (expressive) MaterialTheme.shapes.extraLarge else RoundedCornerShape(26.dp)
    Row(
        modifier = Modifier
            .clip(bubbleShape)
            .then(
                if (expressive) {
                    Modifier.materialChrome(bubbleShape, UiChrome.container())
                } else {
                    // True backdrop blur over the live video (spec
                    // `bubble-surface`: black 20% + blur). Both preview paths
                    // composite in-window, so Haze samples the actual video
                    // frame. The hairline glass rim shares the bottom-right
                    // key light.
                    Modifier
                        .hazeEffect(state = hazeState, style = BubbleHazeStyle)
                        .liquidGlassRim(
                            cornerRadius = 26.dp,
                            fallbackBorder = Brush.linearGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.40f),
                                    Color.White.copy(alpha = 0.05f),
                                    Color.White.copy(alpha = 0.08f)
                                ),
                                start = Offset.Infinite,
                                end = Offset.Zero
                            )
                        )
                }
            )
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        IconButton(
            onClick = onTemperatureClick,
            modifier = Modifier.size(48.dp).testTag("bubble_temperature_button")
        ) {
            Icon(
                imageVector = Icons.Rounded.Thermostat,
                contentDescription = stringResource(R.string.temperature_label),
                tint = if (temperature != 0f || tint != 0f) Color(0xFFFBBF24) else Color.White,
                modifier = Modifier.size(22.dp).rotate(controlAngle)
            )
        }
        // Spec `Rectangle 3`: 52.68px tall, full-pill radius 26px. Glass gets
        // the bottom-right sheen over the grey tint; the expressive style
        // gets a flat container one tone above the bubble.
        val pillChrome = if (expressive) {
            Modifier.materialChrome(RoundedCornerShape(26.dp), UiChrome.control())
        } else {
            Modifier
                .background(
                    brush = Brush.linearGradient(
                        colorStops = arrayOf(
                            0.0f to Color.White.copy(alpha = 0.16f),
                            0.35f to if (isFrontCamera) Color.White.copy(alpha = 0.03f)
                            else Color(0xFFB1B1B1).copy(alpha = 0.10f),
                            1.0f to if (isFrontCamera) Color.White.copy(alpha = 0.02f)
                            else Color(0xFFB1B1B1).copy(alpha = 0.04f)
                        ),
                        start = Offset.Infinite,
                        end = Offset.Zero
                    ),
                    shape = RoundedCornerShape(26.dp)
                )
                .liquidGlassRim(
                    cornerRadius = 26.dp,
                    fallbackBorder = Brush.linearGradient(
                        colorStops = arrayOf(
                            0.0f to Color.White.copy(alpha = 0.36f),
                            0.40f to Color.White.copy(alpha = 0.05f),
                            1.0f to Color.White.copy(alpha = 0.07f)
                        ),
                        start = Offset.Infinite,
                        end = Offset.Zero
                    )
                )
        }
        Box(
            modifier = Modifier
                .height(52.dp)
                .clip(RoundedCornerShape(26.dp))
                .then(pillChrome)
                .clickable(enabled = isLensSwitchEnabled) { onLensClick() }
                .padding(horizontal = 16.dp)
                .testTag("bubble_lens_button"),
            contentAlignment = Alignment.Center
        ) {
            if (isFrontCamera) {
                // Selfie camera has only one lens — show a fixed indicator
                // instead of one of the back-camera focal lengths. If we
                // left `effectiveFocalLength.toString()` here the user
                // would still see the 13/24/116 cycle when tapping a stale
                // recomposition path. cycleLens() also short-circuits
                // when isFrontCamera so the click is a no-op either way.
                Text(
                    text = stringResource(R.string.front_lens_label),
                    color = Color.White.copy(alpha = 0.55f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.sp,
                    modifier = Modifier.rotate(controlAngle)
                )
            } else {
                Text(
                    text = effectiveFocalLength.toString(),
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.rotate(controlAngle)
                )
            }
        }
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .clickable { onExposureClick() }
                .padding(horizontal = 10.dp, vertical = 14.dp)
                .testTag("bubble_exposure_button"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.WbSunny,
                contentDescription = stringResource(R.string.exposure_label),
                tint = if (exposure != 0f) Color(0xFFFBBF24) else Color.White,
                modifier = Modifier.size(20.dp).rotate(controlAngle)
            )
            Text(
                text = exposure.toInt().toString(),
                color = if (exposure != 0f) Color(0xFFFBBF24) else Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                // Tabular with the focal pill beside it: both numbers sit in
                // one row, so both use one numeral face or the row shimmers.
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.rotate(controlAngle)
            )
        }
    }
}

/**
 * Preset-change toast chip. Extracted from the camera screen so the Roborazzi
 * suite can capture both chrome styles without a camera surface.
 */
@Composable
internal fun LookToastChip(
    lookId: String,
    displayName: String
) {
    val expressive = LocalUiStyle.current == UiStyle.MATERIAL
    val shape = RoundedCornerShape(24.dp)
    Row(
        modifier = Modifier
            .then(
                if (expressive) {
                    Modifier.materialChrome(shape, UiChrome.container())
                } else {
                    Modifier
                        .background(Color.Black.copy(alpha = 0.72f), shape)
                        .border(1.dp, Color.White.copy(alpha = 0.18f), shape)
                }
            )
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Image(
            painter = painterResource(filmPresetIcon(lookId)),
            contentDescription = null,
            modifier = Modifier.size(26.dp)
        )
        Text(
            text = displayName,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
            fontFamily = Inter
        )
    }
}

/**
 * Root camera screen. The chrome style is provided here, inside the screen,
 * so the camera, settings, tutorial and gallery all read one local even when
 * CameraUi is hosted outside MainActivity.
 */
@Composable
fun CameraUi(
    viewModel: CameraViewModel = viewModel()
) {
    val uiStyle by viewModel.uiStyle.collectAsState()
    androidx.compose.runtime.CompositionLocalProvider(LocalUiStyle provides uiStyle) {
        CameraUiContent(viewModel)
    }
}

@OptIn(ExperimentalPermissionsApi::class)
@Composable
private fun CameraUiContent(
    viewModel: CameraViewModel
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    var showSettingsPage by remember { mutableStateOf(false) }
    // A permanent denial reports shouldShowRationale = false, which is the same
    // value a never-asked install reports. Remember that a request actually
    // happened so the setup screen can offer the system settings page instead
    // of an Enable button that the OS silently ignores.
    var cameraPermissionRequested by androidx.compose.runtime.saveable.rememberSaveable {
        mutableStateOf(false)
    }

    // Two-step gesture tutorial, sequential (ZoomBox first,
    // swipe-to-change-style second). Only shown on the very first app
    // launch — after the user completes or skips it, a flag is persisted
    // in SharedPreferences so it never appears again. `null` means "no
    // tutorial visible" (settled state after both gestures are
    // completed or the user taps skip).
    val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
    val isFirstLaunch = remember { prefs.getBoolean("is_first_launch", true) }
    var tutorialStep by remember { mutableStateOf<TutorialStep?>(if (isFirstLaunch) TutorialStep.Zoom else null) }

    // Once the tutorial is dismissed (completed or skipped), persist the
    // flag so it never shows again on subsequent launches.
    LaunchedEffect(tutorialStep) {
        if (tutorialStep == null) {
            prefs.edit().putBoolean("is_first_launch", false).apply()
        }
    }

    // Tutorial zoom bump, read on demand (NOT collected): subscribing the
    // CameraUi root to digitalZoomRatio recomposed the ENTIRE screen on
    // every pinch-zoom tick (~20 ms whole-screen recomposes in the system
    // trace). The value is only needed at tutorial-gesture time, where a
    // direct .value read is fresher anyway.
    // (No `by collectAsState` here on purpose — see above.)

    // Aspect ratio drives the viewfinder box geometry (mirrored in
    // the tutorial section below) so the tutorial arrow's base can be
    // pinned to the actual bottom edge of the live viewfinder.
    val aspectRatio by viewModel.aspectRatio.collectAsState()

    val cameraPermissionState = rememberPermissionState(android.Manifest.permission.CAMERA) { granted ->
        if (!granted) cameraPermissionRequested = true
    }

    // The gallery reads only photos this installation created (app-owned
    // MediaStore rows plus the private working copies), so no media-library
    // permission is requested. Keyed on the camera grant so the first scan
    // happens once the camera UI is actually up.
    LaunchedEffect(cameraPermissionState.status.isGranted) {
        viewModel.loadPhotos(context)
    }

    LaunchedEffect(Unit) {
        // Small delay so gallery I/O doesn't compete with camera init
        kotlinx.coroutines.delay(100.milliseconds)
        viewModel.loadPhotos(context)
    }

    // Refresh the gallery whenever the activity returns to the foreground.
    // Most external-gallery changes are already covered by the MediaStore
    // ContentObserver installed in CameraViewModel, but this is a cheap
    // belt-and-braces fallback: photos added to Pictures/ZoomBoxCamera/ by a
    // non-MediaStore path (USB MTP, ADB `cp`, OEM auto-backup restorers, etc.)
    // wouldn't fire a MediaStore notify and the filmstrip would stay stale
    // until the next capture or relaunch.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.loadPhotos(context)
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        // Root letterbox behind the live viewfinder follows the system palette
        // (dynamic color on Android 12+; the film-chrome fallback below it).
        color = MaterialTheme.colorScheme.background
    ) {
        if (cameraPermissionState.status.isGranted) {
            // FIX: Black viewfinder after returning from settings. Previously this
            // branch sibling-swapped SettingsScreen ↔ CameraActiveScreen via an
            // `if (showSettingsPage)` conditional. Swapping un-mounted
            // CameraPreviewView, which disposed its LutPreviewView AndroidView,
            // its `remember`-ed PreviewSessionManager, and its CameraX
            // bindings. CameraX `bindToLifecycle` was registered against the
            // activity's LifecycleOwner (still RESUMED across settings nav),
            // so the implicit unbind was not clean — the HAL reported
            // `cancelRepeatingRequest() call failed: ILLEGAL_ARGUMENT`,
            // `ConsumerBase abandoned`, and `CameraService::connect evicting
            // conflicting client for camera ID 1` (logged in the bug report).
            // On re-mount the new CameraPreviewView created a fresh
            // PreviewSessionManager whose `currentPreview/currentImageCapture/
            // currentLogicalCameraId` were null, so the recovery branch inside
            // PreviewSessionManager.bindPreview() had nothing to restore from.
            // The first rebind raced against the HAL's still-tearing-down
            // device nodes, lost, and left the viewfinder black. The lens-switch
            // workaround succeeded because by the next user-triggered bind
            // (~hundreds of ms later) the HAL had finished settling.
            //
            // Keeping CameraActiveScreen perpetually mounted under the
            // overlay means the camera session is never torn down across the
            // settings navigation — there's no disposal/race to recover
            // from, and the viewfinder is live the instant the overlay
            // closes.
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                // Viewfinder-bottom fraction, mirrored from the same
                // ViewfinderLayout the camera screen places the box with, so
                // the tutorial's arrow base tracks the live viewfinder.
                val vf = ViewfinderLayout.box(maxWidth, maxHeight, aspectRatio)
                val viewfinderBottomFraction = vf.bottom.value / maxHeight.value

                CameraActiveScreen(
                    viewModel = viewModel,
                    onOpenSettings = { showSettingsPage = true },
                    // Keep the camera bound while settings is open. Releasing
                    // here (previewPaused = showSettingsPage) ran unbindAll()
                    // on the main thread in the same frame as the enter
                    // animation + SettingsScreen first composition, which read
                    // as a ~1s open stall, and the rebind on close (80ms+
                    // HAL bind) read as a black flash before the preview
                    // resumed. Photo-viewer and RAW still pause via
                    // CameraActiveScreen's internal
                    // `selectedPhoto / isRawCapturing` handling.
                    previewPaused = false
                )

                // AnimatedVisibility REMOVES SettingsScreen from composition
                // only after the exit animation completes; CameraActiveScreen
                // sits in the Box OUTSIDE AnimatedVisibility so its lifecycle
                // is never tied to `showSettingsPage`. The camera session
                // stays bound under the opaque overlay so open/close is just
                // a compose + animation cost with no HAL teardown/rebind.
                // Slide-from-right + a short fade matches the conventional
                // Android "new screen entering" idiom; the camera underneath
                // reads as a steady surface rather than a blink because the
                // overlay is opaque.
                AnimatedVisibility(
                    visible = showSettingsPage,
                    enter = fadeIn(tween(durationMillis = 280, easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f))) +
                            slideInHorizontally(
                                animationSpec = tween(durationMillis = 380, easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)),
                                initialOffsetX = { it }
                            ),
                    exit = fadeOut(tween(durationMillis = 240, easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f))) +
                           slideOutHorizontally(
                                animationSpec = tween(durationMillis = 320, easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)),
                                targetOffsetX = { it }
                            )
                ) {
                    SettingsScreen(
                        viewModel = viewModel,
                        onClose = { showSettingsPage = false }
                    )
                }

                // Sequential gesture tutorial. Each step is a thin
                // coach-mark that floats above the live viewfinder
                // WITHOUT dimming it, advances on the matching gesture,
                // and disappears completely (no second step rendered)
                // once both steps have been completed or the user taps
                // skip. TutorialStep.Zoom must be detected before
                // TutorialStep.Swipe becomes visible.
                AnimatedVisibility(
                    visible = tutorialStep != null,
                    enter = fadeIn(tween(durationMillis = 360, easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f))),
                    exit = fadeOut(tween(durationMillis = 280, easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)))
                ) {
                    val step = tutorialStep ?: return@AnimatedVisibility
                    TutorialOverlay(
                        step = step,
                        // Anchor the demo arrow's base to the bottom
                        // edge of the live viewfinder (see the mirror
                        // computation at the top of this Box).
                        viewfinderBottomFraction = viewfinderBottomFraction,
                        // When a step completes, advance along the
                        // fixed Zoom → Swipe → none sequence. We do
                        // NOT honor the user's preferred "next" — the
                        // order is canonical so the onboarding always
                        // teaches zoom first.
                        onAdvance = {
                            tutorialStep = when (step) {
                                TutorialStep.Zoom -> TutorialStep.Swipe
                                TutorialStep.Swipe -> null
                            }
                        },
                        // Force a +20% zoom-in step on the camera so
                        // the gesture demonstrably does something
                        // even if Compose's pointer-pipeline drops
                        // the rest of the motion after the overlay
                        // unmounts. Bounded against the camera's own
                        // MIN/MAX so we never push past the hardware.
                        // Via the ViewModel rather than direct
                        // CameraControl so the box-scale derivation in
                        // `recalculateState()` (the chain that snaps
                        // the on-screen zoom-box rect) stays in sync.
                        onZoomAction = {
                            viewModel.setZoom(viewModel.digitalZoomRatio.value * 1.20f)
                        },
                        // Cycle the active look directly. Direction
                        // convention matches the camera's own
                        // `detectHorizontalDragGestures` block so
                        // LEFT → next, RIGHT → prev.
                        onSwipeAction = { direction ->
                            viewModel.cycleLook(direction)
                        },
                        // Either skip button drops the user straight
                        // into the camera. Power users shouldn't be
                        // forced through two animations.
                        onSkipAll = { tutorialStep = null }
                    )
                }
            }
        } else {
            CameraPermissionOnboarding(
                showRationale = cameraPermissionState.status.shouldShowRationale,
                permissionRequested = cameraPermissionRequested,
                selectedStyle = LocalUiStyle.current,
                onSelectStyle = { style ->
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    viewModel.setUiStyle(style)
                },
                onRequestPermission = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    cameraPermissionState.launchPermissionRequest()
                },
                onOpenSettings = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    try {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null)
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    } catch (_: Exception) {
                        cameraPermissionState.launchPermissionRequest()
                    }
                }
            )
        }
    }
}

/**
 * First-run style choice. Two equal tiles, so neither option reads as bigger
 * than the other, and short names ("Glass" / "Material") fit on one line.
 */
@Composable
private fun OnboardingStylePicker(
    selected: UiStyle,
    onSelect: (UiStyle) -> Unit
) {
    val typography = MaterialTheme.typography
    val helper = stringResource(selected.helperRes)
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(R.string.ui_style_label),
            style = typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            letterSpacing = 2.sp
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            UiStyle.entries.forEach { style ->
                UiStyleOption(
                    label = stringResource(style.labelRes),
                    icon = when (style) {
                        UiStyle.GLASS -> Icons.Rounded.BlurOn
                        UiStyle.MATERIAL -> Icons.Rounded.AutoAwesome
                    },
                    selected = style == selected,
                    onClick = { if (style != selected) onSelect(style) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ui_style_chip_${style.name}")
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = helper,
            style = typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            // Two lines are reserved so a longer helper cannot move the tiles
            // when the selection changes.
            modifier = Modifier.heightIn(min = 34.dp)
        )
    }
}

/**
 * One style tile: tonal fill, an icon in a soft capsule, the short name and a
 * check mark when active. The caller weights both tiles equally.
 */
@Composable
private fun UiStyleOption(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    val container by animateColorAsState(
        targetValue = if (selected) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
        label = "ui_style_container"
    )
    val content by animateColorAsState(
        targetValue = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
        label = "ui_style_content"
    )
    Surface(
        // `selectable` gives the tile the radio-button role, so a screen
        // reader announces which style is active. The outer clip keeps the
        // ripple inside the rounded shape.
        modifier = modifier
            .heightIn(min = 88.dp)
            .clip(shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        shape = shape,
        color = container,
        contentColor = content,
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) colorScheme.primary else colorScheme.outlineVariant
        )
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            // No fixed height: a large font scale grows the tile instead of
            // clipping the name.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .background(content.copy(alpha = 0.14f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = content,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = content,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(16.dp)
                )
            }
        }
    }
}

@Composable
fun CameraPermissionOnboarding(
    showRationale: Boolean = false,
    permissionRequested: Boolean = false,
    selectedStyle: UiStyle = UiStyle.GLASS,
    onSelectStyle: (UiStyle) -> Unit = {},
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit = {}
) {
    val colorScheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    // Denied with no rationale left: another request is ignored by the OS, so
    // the primary action must go to the app's system settings page instead.
    val openSettingsOnly = permissionRequested && !showRationale

    // ── Staggered entrance animation ──────────────────────────────────────
    // The pulse is skipped in inspection mode (previews and the deterministic
    // setup screenshot), where an infinite animation would depend on capture
    // timing.
    val iconPulse: Float = if (LocalInspectionMode.current) {
        1f
    } else {
        val infiniteTransition = rememberInfiniteTransition(label = "splash_pulse")
        val pulse by infiniteTransition.animateFloat(
            initialValue = 1f,
            targetValue = 1.06f,
            animationSpec = infiniteRepeatable(
                animation = tween(1800, easing = EaseInOutCubic),
                repeatMode = RepeatMode.Reverse
            ),
            label = "icon_pulse"
        )
        pulse
    }

    // Track whether each element has entered for staggered reveal
    var revealIcon by remember { mutableStateOf(false) }
    var revealTitle by remember { mutableStateOf(false) }
    var revealTagline by remember { mutableStateOf(false) }
    var revealDesc by remember { mutableStateOf(false) }
    var revealFeatures by remember { mutableStateOf(false) }
    var revealButton by remember { mutableStateOf(false) }
    var revealFooter by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        revealIcon = true
        kotlinx.coroutines.delay(180.milliseconds)
        revealTitle = true
        kotlinx.coroutines.delay(160.milliseconds)
        revealTagline = true
        kotlinx.coroutines.delay(160.milliseconds)
        revealDesc = true
        kotlinx.coroutines.delay(160.milliseconds)
        revealFeatures = true
        kotlinx.coroutines.delay(200.milliseconds)
        revealButton = true
        kotlinx.coroutines.delay(200.milliseconds)
        revealFooter = true
    }

    val enterSpec =
        fadeIn(tween(500, easing = EaseInOutCubic)) +
            slideInVertically(tween(500, easing = EaseInOutCubic)) { it / 2 }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = colorScheme.background
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // ── Subtle radial gradient overlay ────────────────────────────
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            colorScheme.primary.copy(alpha = 0.08f),
                            Color.Transparent
                        ),
                        center = Offset(size.width / 2f, size.height * 0.42f),
                        radius = size.maxDimension * 0.7f
                    )
                )
            }

            // ── Main content column ───────────────────────────────────────
            // Inset-aware so the CTA clears the system bars. The page holds
            // still: there is no scroll, so a drag on the setup copy does
            // nothing and the layout never shifts by a few pixels.
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .displayCutoutPadding()
                    .navigationBarsPadding()
            ) {
                // Content takes the free space above the pinned action
                // column and centres there, so the page stays balanced.
                // It is measured with an unbounded height: a large font then
                // grows the tiles instead of squeezing them to zero, and the
                // page itself never scrolls.
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .wrapContentHeight(
                            align = Alignment.CenterVertically,
                            unbounded = true
                        )
                        .padding(horizontal = 24.dp, vertical = 28.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                // ── Icon ──────────────────────────────────────────────────
                AnimatedVisibility(visible = revealIcon, enter = enterSpec) {
                    Box(
                        modifier = Modifier
                            .size(88.dp)
                            .scale(iconPulse)
                            .background(colorScheme.surfaceContainerHigh, CircleShape)
                            .border(2.dp, colorScheme.primary, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CameraAlt,
                            contentDescription = stringResource(R.string.retro_camera_icon_desc),
                            tint = colorScheme.primary,
                            modifier = Modifier.size(44.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                // ── Title ─────────────────────────────────────────────────
                AnimatedVisibility(visible = revealTitle, enter = enterSpec) {
                    Text(
                        text = stringResource(R.string.splash_title),
                        style = typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onBackground,
                        letterSpacing = 3.sp,
                        fontFamily = Inter,
                        textAlign = TextAlign.Center
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                // ── Tagline ───────────────────────────────────────────────
                AnimatedVisibility(visible = revealTagline, enter = enterSpec) {
                    Text(
                        text = stringResource(R.string.splash_tagline),
                        style = typography.labelMedium,
                        color = colorScheme.primary.copy(alpha = 0.8f),
                        letterSpacing = 4.sp,
                        fontFamily = Inter,
                        textAlign = TextAlign.Center
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // ── Description ───────────────────────────────────────────
                AnimatedVisibility(
                    visible = revealDesc,
                    enter = fadeIn(tween(600, easing = EaseInOutCubic)) +
                        slideInVertically(tween(600, easing = EaseInOutCubic)) { it / 2 }
                ) {
                    Text(
                        text = stringResource(
                            if (showRationale) R.string.splash_rationale_description
                            else R.string.splash_description
                        ),
                        style = typography.bodyMedium,
                        color = colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        lineHeight = 24.sp,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                // ── Feature trio + privacy pill ───────────────────────────
                AnimatedVisibility(
                    visible = revealFeatures,
                    enter = fadeIn(tween(600, easing = EaseInOutCubic)) +
                        slideInVertically(tween(600, easing = EaseInOutCubic)) { it / 2 }
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            OnboardingFeature(
                                icon = Icons.Rounded.Crop,
                                label = stringResource(R.string.splash_feature_zoom)
                            )
                            OnboardingFeature(
                                icon = Icons.Rounded.Layers,
                                label = stringResource(R.string.splash_feature_film)
                            )
                            OnboardingFeature(
                                icon = Icons.Rounded.PrivacyTip,
                                label = stringResource(R.string.splash_feature_offline)
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Surface(
                            color = colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.splash_privacy_note),
                                style = typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(
                                    horizontal = 12.dp,
                                    vertical = 6.dp
                                ),
                                textAlign = TextAlign.Center
                            )
                        }
                        Spacer(modifier = Modifier.height(20.dp))
                        OnboardingStylePicker(
                            selected = selectedStyle,
                            onSelect = onSelectStyle
                        )
                    }
                }

                }

                // ── Button ────────────────────────────────────────────────
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                        .padding(bottom = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                AnimatedVisibility(
                    visible = revealButton,
                    enter = fadeIn(tween(600, easing = EaseInOutCubic)) +
                        slideInVertically(tween(600, easing = EaseInOutCubic)) { it / 2 }
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Button(
                            onClick = if (openSettingsOnly) onOpenSettings else onRequestPermission,
                            modifier = Modifier
                                .fillMaxWidth(0.75f)
                                .height(56.dp)
                                .testTag("enable_camera_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colorScheme.primary,
                                contentColor = colorScheme.onPrimary
                            )
                        ) {
                            Text(
                                text = stringResource(
                                    if (openSettingsOnly) R.string.splash_open_settings
                                    else R.string.enable_camera
                                ),
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                letterSpacing = 1.5.sp
                            )
                        }
                        if (showRationale) {
                            Spacer(modifier = Modifier.height(4.dp))
                            TextButton(
                                onClick = onOpenSettings,
                                modifier = Modifier.testTag("open_settings_button")
                            ) {
                                Text(text = stringResource(R.string.splash_open_settings))
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                // ── Version footer ────────────────────────────────────────
                AnimatedVisibility(
                    visible = revealFooter,
                    enter = fadeIn(tween(800))
                ) {
                    Text(
                        // Sourced from `versionName` in app/build.gradle.kts via
                        // BuildConfig.VERSION_NAME. Bump the gradle line and the
                        // splash footer reacts — see AppVersion.kt for the single
                        // source-of-truth story.
                        text = stringResource(R.string.splash_footer, AppVersion.display),
                        color = colorScheme.primary.copy(alpha = 0.4f),
                        fontSize = 10.sp,
                        letterSpacing = 2.sp,
                        fontFamily = Inter,
                        textAlign = TextAlign.Center
                    )
                }
                }
            }
        }
    }
}

/**
 * Single onboarding feature cell: small icon over a two-line-safe label.
 * Fixed width keeps the trio evenly spaced on narrow screens.
 */
@Composable
private fun OnboardingFeature(
    icon: ImageVector,
    label: String
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.width(96.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colorScheme.primary,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 2
        )
    }
}

/**
 * Viewfinder leaf scope. Collects the high-frequency color/exposure state
 * here (instead of `CameraActiveScreen`) so slider ticks recompose only
 * this preview call: the GL params are pushed via `LaunchedEffect` and the
 * bind keys don't include exposure, so no CameraX rebind happens per tick.
 * Rare state (lens, flash, look, viewer open) arrives as plain params.
 */
@Composable
private fun LiveViewfinderPreview(
    viewModel: CameraViewModel,
    activeLookId: String,
    selectedLensRole: LensRole,
    flashMode: Int,
    isFrontCamera: Boolean,
    activeExtension: CaptureExtension,
    isRawCapturing: Boolean,
    previewPausedBase: Boolean,
    photoViewerOpen: Boolean,
    flingEnabled: Boolean,
    zoomEnabled: Boolean,
    tapToMeterEnabled: Boolean = true,
    evRangeLimit: Float = 2.5f,
    activeLut: CubeLut?,
    aiLiveHardwareZoom: Float = 1.0f,
    onImageCapture: (ImageCapture) -> Unit,
    onFlingFired: (direction: Int) -> Unit,
    onZoomTick: () -> Unit,
    onZoomOvershoot: (Float) -> Unit,
    onSnapshotProviderReady: ((() -> Bitmap?) -> Unit)? = null,
    onCameraReady: ((androidx.camera.core.Camera?) -> Unit)? = null
) {
    val exposure by viewModel.exposure.collectAsState()
    val hardwareProfile by viewModel.hardwareProfile.collectAsState()
    val preview60FpsEnabled by viewModel.preview60FpsEnabled.collectAsState()
    val hardwareHqIspEnabled by viewModel.hardwareHqIspEnabled.collectAsState()
    val temperature by viewModel.temperature.collectAsState()
    val tint by viewModel.tint.collectAsState()

    // One immutable render snapshot for the GL viewfinder, built from the
    // same CameraProfileRegistry the capture pipeline uses. Computed with
    // `remember` keyed on the same inputs the capture path reads, so a JSON
    // profile tweak changes preview and JPEG together instead of letting
    // them drift (preview used to flatten the FilmPreset enum directly).
    // Look switches crossfade inside CameraPreviewView (~250 ms dual-LUT
    // blend); slider ticks snap through — see the driver there.
    //
    // Deliberately not `remember`-ed on (look, WB, exposure): the snapshot also
    // depends on the look's *own* parameters, which change when the editor
    // previews a draft or when a user look is saved under the same id. Keying
    // on those three would hand back a stale grade in exactly those cases, and
    // the call itself is a map lookup plus a copy on a leaf that already
    // recomposes per slider tick.
    val previewRenderParams =
        viewModel.previewRenderParams(activeLookId, temperature, tint, exposure)

    // The preview does not wait for persisted settings (cold-start):
    // CameraPreviewView opens the camera session on the GL surface as soon
    // as its chain is up (~0.3 s), which is also the surface it keeps for
    // the session — so a look switch never moves the stream to another
    // surface (that move costs a capture-session rebuild, ~0.5 s of no
    // frames). `useFilteredPreview` only has to force that route for a
    // graded look when the GL chain is not up in time; the stock CameraX
    // surface is the fallback in that window.
    //
    // The route is one-way: once the GL surface has been used it stays for the
    // rest of the session, including for the pass-through look. Dropping back
    // to CameraX's stock PreviewView on NORMAL swapped the view under the
    // camera and re-requested its surface, which is the black blink users saw
    // right after switching to NORMAL (and again when leaving it, because the
    // GL chain had to be torn down and rebuilt). The shader renders a
    // pass-through snapshot — identity params, no LUT — exactly like the plain
    // preview, so there is nothing to gain from swapping. The cold-start route
    // stays stock CameraX until a graded look is needed, which keeps the
    // startup surface race out of first launch.
    //
    // While the editor is open the *draft* decides whether the GL surface is
    // needed: a params-only draft grades nothing but still has to be rendered
    // by the shader, and on the plain CameraX surface every slider would look
    // dead. distinctUntilChanged keeps this to one recomposition per crossing
    // instead of one per slider tick.
    val draftGradedFlow = remember(viewModel) {
        viewModel.lookDraft
            .map { draft -> draft?.let { !it.look.isPassThrough } }
            .distinctUntilChanged()
    }
    val draftGraded by draftGradedFlow.collectAsState(initial = null)
    val settledFiltered = draftGraded ?: !viewModel.isPassThroughLook(activeLookId)
    var routeFiltered by remember { mutableStateOf(settledFiltered) }
    LaunchedEffect(settledFiltered) {
        if (settledFiltered) routeFiltered = true
    }
    CameraPreviewView(
        modifier = Modifier
            .fillMaxSize()
            // Horizontal-fling preset cycler, chained onto the SAME
            // modifier path as `CameraPreviewView`'s internal zoom
            // pointerInput. Hitting on a sibling Box layered over the
            // viewfinder (the previous approach) made the top Box win
            // hit-testing and starved both `CameraPreviewView`'s zoom
            // `pointerInput` AND its underlying native `AndroidView`
            // of touches for the entire viewfinder rect — the user's
            // report was that vertical-swipe zoom stopped working once
            // the cycler landed. Putting the detector on this modifier
            // chain puts both gestures on the same hit path so neither
            // shadows the other, and matches the
            // `awaitFirstDown(requireUnconsumed = false) +
            // awaitPointerEvent(PointerEventPass.Main)` pattern that
            // `CameraPreviewView` uses for its pan/zoom handler — so
            // neither consume-semantic nor pass-order conflicts arise.
            // Keying on the gating flags tears down / restarts the
            // gesture coroutine cleanly when sliders open/close or the
            // photo viewer state flips, matching the prior guard set.
            .pointerInput(
                flingEnabled
            ) {
                // Compose's `detectHorizontalDragGestures` uses
                // `awaitTouchSlopOrCancellation` internally with
                // `Orientation.Horizontal`: it only activates when the
                // user crosses the slop (~24 dp via
                // `ViewConfiguration.touchSlop`) in a HORIZONTAL
                // direction FIRST. If vertical motion reaches touch
                // slop first (i.e. the user intends to zoom), the
                // gesture cancels and `CameraPreviewView`'s
                // `awaitFirstDown + calculatePan().y` loop owns the
                // gesture. Conversely, a clear horizontal swipe
                // claims here; `CameraPreviewView` then sees
                // `change.isConsumed = true` on subsequent moves — even
                // though it does not break on consume, its
                // `calculatePan().y` returns the Y delta since the
                // previous event which is near zero during a horizontal
                // sweep, so the zoom branch short-circuits via
                // `if (dragPx == 0f) null` and zoom stays put. Net
                // effect: cleanly separated horizontal vs vertical
                // swipe intent at the framework level, with no
                // percentage-based drift or jitter sensitivity bugs.
                var totalDrag = 0f
                var firedThisGesture = false
                detectHorizontalDragGestures(
                    onDragStart = {
                        totalDrag = 0f
                        firedThisGesture = false
                    },
                    onDragEnd = { totalDrag = 0f },
                    onDragCancel = { totalDrag = 0f },
                    onHorizontalDrag = { change, dragAmount ->
                        // Guard: once we fire one cycle on a given
                        // gesture, do not fire another even if the
                        // user keeps swiping. One gesture = one cycle.
                        // Keeps a single finger-flick from jumping two
                        // presets in a row.
                        if (!firedThisGesture) {
                            totalDrag += dragAmount
                            val threshold = size.width.toFloat() * 0.22f
                            // 0.22 instead of 0.18 + a real touch-slop
                            // gate from Compose means the user has to
                            // commit clearly to a horizontal sweep.
                            // Slight bump from 0.18 because the slop
                            // gate already filters short accidental
                            // brushes; the wider threshold makes a
                            // success feel more deliberate.
                            if (kotlin.math.abs(totalDrag) > threshold) {
                                firedThisGesture = true
                                // Convention: swipe LEFT reveals the
                                // next preset; swipe RIGHT returns to
                                // the previous one.
                                val direction = if (totalDrag < 0f) 1 else -1
                                onFlingFired(direction)
                                change.consume()
                            }
                        }
                    }
                )
            },
        selectedLensRole = selectedLensRole,
        digitalZoomRatioFlow = viewModel.digitalZoomRatio,
        exposure = exposure,
        flashMode = flashMode,
        isFrontCamera = isFrontCamera,
        activeExtension = activeExtension,
        isRawCapturing = isRawCapturing,
        previewPaused = previewPausedBase || photoViewerOpen,
        zoomEnabled = zoomEnabled,
        tapToMeterEnabled = tapToMeterEnabled,
        evRangeLimit = evRangeLimit,
        renderParams = previewRenderParams,
        activeLut = activeLut,
        useFilteredPreview = routeFiltered,
        aiLiveHardwareZoom = aiLiveHardwareZoom,
        onZoomChanged = { viewModel.setZoom(it) },
        onZoomTick = onZoomTick,
        onZoomOvershoot = onZoomOvershoot,
        onSnapshotProviderReady = onSnapshotProviderReady,
        onAvailableFocalLengths = { viewModel.setAvailableFocalLengths(it) },
        imageCaptureProvider = onImageCapture,
        onLensCatalogReady = { result -> viewModel.setLensCatalogResult(result) },
        onCameraReady = onCameraReady,
        preferLogicalForOpticalZoom = hardwareProfile.preferLogicalMultiCamOpticalZoom,
        allowHighQualityStillIsp = hardwareHqIspEnabled && hardwareProfile.supportsHighQualityStillIsp,
        prefer60FpsPreview = preview60FpsEnabled,
        maxOptimalCapturePixels = hardwareProfile.maxOptimalCapturePixels
    )
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun CameraActiveScreen(
    viewModel: CameraViewModel,
    onOpenSettings: () -> Unit,
    previewPaused: Boolean = false
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    val selectedLensRole by viewModel.selectedLensRole.collectAsState()
    val effectiveFocalLength by viewModel.effectiveFocalLength.collectAsState()
    // NOTE: exposure / temperature / tint are intentionally NOT collected
    // here: they tick every drag frame, and subscribing this root scope
    // recomposed the whole screen per tick. They are collected in the
    // LiveViewfinderPreview + LiveBubbleRow/LiveColorPanel/LiveExposurePanel
    // leaf scopes instead (gesture code reads live .value, no subscription).
    val flashMode by viewModel.flashMode.collectAsState()
    val isFrontCamera by viewModel.isFrontCamera.collectAsState()
    val hardwareProfile by viewModel.hardwareProfile.collectAsState()
    val persistedAutoFilterMode by viewModel.autoFilterMode.collectAsState()
    val autoSwitchTelephoto by viewModel.autoSwitchTelephoto.collectAsState()
    val aiBestShotEnabled by viewModel.aiBestShotEnabled.collectAsState()
    val nightHdrFusionEnabled by viewModel.nightHdrFusionEnabled.collectAsState()
    var activeReferenceClone by remember { mutableStateOf<AiReferenceCloneStyle?>(null) }
    var liveAmbientLuma by remember { mutableFloatStateOf(0.55f) }
    LaunchedEffect(hardwareProfile) {
        VisionAdvisorClient.configureDeviceUploadProfile(
            maxEdge = hardwareProfile.aiUploadMaxEdge,
            jpegQuality = hardwareProfile.aiUploadJpegQuality
        )
        VisionAdvisorClient.prewarmConnections()
    }
    // Full-screen white illumination for the front camera. One state gates
    // the shutter and shows the overlay.
    var screenFlashActive by remember { mutableStateOf(false) }
    // Auto only, and read only at capture time, so sensor updates do not
    // recompose the screen. Unregister while the screen itself is lit so its
    // light cannot leave Auto thinking the room is bright.
    val ambientLuxState = rememberAmbientLuxState(
        enabled = isFrontCamera && flashMode == 0 && !screenFlashActive
    )
    val capturedPhotos by viewModel.capturedPhotos.collectAsState()
    val selectedPhoto by viewModel.selectedPhoto.collectAsState()
    val showGridLines by viewModel.showGridLines.collectAsState()
    val aspectRatio by viewModel.aspectRatio.collectAsState()

    // Cross-fade the grid in/out so flipping the aux toggle never reads as a hard snap.
    val gridAlpha by animateFloatAsState(
        targetValue = if (showGridLines) 1f else 0f,
        animationSpec = tween(durationMillis = 340, easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)),
        label = "grid_alpha"
    )

    // Backdrop-blur source for the floating control bubble. The root Box
    // below registers as the capture source, so the bubble samples the live
    // preview (both TextureView paths composite in-window) plus the dim/grid
    // chrome drawn over it.
    val hazeState = rememberHazeState()

    // Every control icon (three-point menu, film style, gallery, and the four
    // auxiliary rail icons) rotates with the physical device: +90° in regular
    // landscape, -90° in reverse landscape, 0° in portrait. The activity is
    // locked to portrait, so LocalConfiguration never reports landscape — this
    // comes from the sensor-based OrientationEventListener (same source the
    // capture pipeline uses for photo orientation). A soft spring keeps the
    // rotation a smooth glide instead of a hard snap.
    val physicalRotation by viewModel.physicalRotation.collectAsState()
    val controlAngle = when (physicalRotation) {
        android.view.Surface.ROTATION_90 -> 90f
        android.view.Surface.ROTATION_270 -> -90f
        else -> 0f
    }
    val animatedControlAngle by animateFloatAsState(
        targetValue = controlAngle,
        animationSpec = spring(dampingRatio = 0.9f, stiffness = 200f),
        label = "control_rail_angle"
    )

    val showTempSlider by viewModel.showTemperatureSlider.collectAsState()
    val showExpSlider by viewModel.showExposureSlider.collectAsState()
    val isCapturing by viewModel.isCapturing.collectAsState()
    // Drives ONLY the shutter button's visual scale and click-debounce.
    // Distinct from `isCapturing` which covers the entire
    // bitmap-decode → EXIF → crop → LUT → encode → save window — that's
    // why the previous implementation felt "stuck down for 1–3 seconds
    // after the click". `captureInFlight` flips back to false the moment
    // the camera hardware hands back the image (synchronously, inside
    // `processAndSavePhoto.top` for the JPEG path and inside the
    // Camera2 callbacks for the RAW path), so the button releases the
    // instant the picture is captured while the heavy work continues in
    // the background.
    val captureInFlight by viewModel.captureInFlight.collectAsState()

    val rawModeEnabled by viewModel.rawModeEnabled.collectAsState()
    val activeExtension by viewModel.activeExtension.collectAsState()
    val activeLookId by viewModel.activeLookId.collectAsState()
    // (settingsLoaded no longer gates the preview — the viewfinder binds
    // immediately for a sub-second cold start; the flag remains a VM-level
    // diagnostic/test seam.)
    // NOTE: Film-Style picker scroll position is intentionally NOT
    // collected via `collectAsState`. Doing so would subscribe this whole
    // composable to a StateFlow that mutates on every scroll tick, which
    // would re-launch the LazyRow on each frame of an inertia fling.
    // The seed value is captured once per sheet open (see below) and the
    // save path operates through `snapshotFlow`.

    // Load the active look's LUT for the live viewfinder GL shader.
    // Goes through the JSON profile registry (loadPreviewLut) so a profile's
    // lutPath — not just the enum's — drives the preview, matching capture.
    var previewLut by remember { mutableStateOf<CubeLut?>(null) }
    // The LUT's *path* is part of the key, not just the look id: a draft
    // of a bundled look grades through that look's `.cube` before
    // anything is saved, so the path can change while the active look stays
    // put. Null means "no draft open — use the active look's LUT".
    val draftLutPathFlow = remember(viewModel) {
        viewModel.lookDraft
            .map { draft -> draft?.look?.lutPath }
            .distinctUntilChanged()
    }
    val draftLutPath by draftLutPathFlow.collectAsState(initial = null)
    LaunchedEffect(activeLookId, draftLutPath) {
        previewLut = withContext(Dispatchers.IO) {
            val path = draftLutPath
            if (path == null) viewModel.loadPreviewLut(context, activeLookId)
            else viewModel.previewLutForPath(context, path)
        }
    }

    // (previewRenderParams lives in LiveViewfinderPreview's leaf scope —
    // see the NOTE on the removed exposure/temperature/tint collects above.)

    val mainExecutor = ContextCompat.getMainExecutor(context)
    var activeImageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var activeCamera by remember { mutableStateOf<androidx.camera.core.Camera?>(null) }
    val coroutineScope = rememberCoroutineScope()
    var timerCountdown by remember { mutableStateOf(-1) }

    // Probe OEM extension availability whenever the lens switches (or on first
    // entry). Extensions are per-logical-camera, so re-query on every rebinding.
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(selectedLensRole, isFrontCamera) {
        if (isFrontCamera) return@LaunchedEffect
        // Use the already-cached lens catalog instead of re-enumerating
        val catalog = viewModel.lensCatalogResult ?: return@LaunchedEffect
        val targetProfile = when (selectedLensRole) {
            LensRole.ULTRA_WIDE -> catalog.ultraWide
            LensRole.PRIMARY -> catalog.primary
            LensRole.TELE -> catalog.tele
        } ?: return@LaunchedEffect
        // Reuse the ViewModel's pre-warmed provider when it's ready (the
        // normal case — warm-up started in the ViewModel init, this probe
        // runs after first composition); fall back to fetching the future
        // on IO otherwise. A bare get() here would block the Main thread
        // for the whole CameraX init at cold start (the exact case where
        // the warm-up hasn't finished), freezing zoombox/UI scrolling.
        val provider = viewModel.cameraProviderForBind()
            ?: try {
                withContext(Dispatchers.IO) {
                    androidx.camera.lifecycle.ProcessCameraProvider.getInstance(context).get()
                }
            } catch (e: Exception) { return@LaunchedEffect }
        viewModel.probeExtensions(context, provider, targetProfile.logicalCameraId, false, lifecycleOwner)
    }

    var flashFlashActive by remember { mutableStateOf(false) }
    LaunchedEffect(flashFlashActive) {
        if (flashFlashActive) {
            delay(FLASH_BURST_DURATION_MS.milliseconds)
            flashFlashActive = false
        }
    }

    // The viewfinder Box was previously BoxWithConstraints here so its children's
    // .width/.height/.offset could read maxWidth/maxHeight synchronously inside
    // the same measure phase. Compose's lint flags BoxWithConstraints with a
    // "scope is not used" warning whenever the scope lives inside a single
    // composition, so instead we cache the measured size in state and read
    // it back as `totalWidth` / `totalHeight`. The first composition pass uses
    // a placeholder size and pops into the real layout on the very next frame,
    // which is imperceptible.
    val parentSize = remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val totalWidth = with(density) { parentSize.value.width.toDp() }
    val totalHeight = with(density) { parentSize.value.height.toDp() }
    Box(
        modifier = Modifier.fillMaxSize().onSizeChanged { parentSize.value = it }
    ) {

        // Viewfinder bounds — ZoomBox Figma spec (393×852), owned by
        // ViewfinderLayout: 92.12% width (3.94% side margins) fixed across
        // ratios, 13.22% top inset, 30.13% bottom reserve for the bubble +
        // two-row bottom deck, height from the selected aspect ratio
        // (4:3 → 1.33× width, 3:2 → 1.5×, 16:9 → 1.78×, 1:1 → square).
        // Width is never shrunk for the ratios that fit (4:3, 1:1, 3:2) —
        // that shrink is what produced the side black bars; 16:9 is the one
        // ratio too tall for the band at full width and it letterboxes there.
        // The zoom-box clamp + Canvas overlay keep working unchanged because
        // they size themselves from vfWidth / aspectRatio.
        val vf = ViewfinderLayout.box(totalWidth, totalHeight, aspectRatio)
        val vfX = vf.left
        val vfTop = vf.top
        val vfWidth = vf.width
        val vfHeight = vf.height

        // ─────────────────────────────────────────────────────────────────
        // Preset-change toast state (declared ahead of the viewfinder Box
        // because `CameraPreviewView`'s modifier-chain pointerInput below
        // writes to these on a horizontal-fling fire).
        // ─────────────────────────────────────────────────────────────────
        // Invariant: `toastLookIdSnapshot` always names a look (it is seeded with
        // the default and only ever written from `activeLookId`, itself
        // rejected when it names nothing). Driving visibility from a separate
        // Boolean avoids the AnimatedVisibility-exit NPE a nullable + `!!`
        // design hit earlier. A rapid "next, next, next" sequence bumps
        // `toastEpoch` each time so the LaunchedEffect below restarts its
        // 900 ms delay cleanly.
        var toastLookIdSnapshot by remember {
            mutableStateOf(UserPreferencesRepository.DEFAULT_LOOK_ID)
        }
        var showToast by remember { mutableStateOf(false) }
        var toastEpoch by remember { mutableStateOf(0) }

        // Latest animated zoom-box width fraction for the capture crop.
        // The overlay owns the spring animation (see ZoomBoxOverlay) so the
        // ~60fps animation ticks recompose only that leaf, not this whole
        // screen. The overlay reports each animated value here; this ref is
        // read only inside doCapture (non-compositional execution), so the
        // writes never schedule a recomposition of this scope. Crop math and
        // pixels are unchanged.
        val captureBoxFraction = remember { mutableFloatStateOf(1f) }

        // Rubber-band overshoot channel (zoom-ratio units, 0 when settled).
        // Written per gesture frame by the preview's pointerInput and
        // collected ONLY by ZoomBoxOverlay, so the writes never recompose
        // this scope — same isolation as boxScale. The capture crop reads
        // the clamped base fraction above, never this overshoot.
        val zoomOvershoot = remember { MutableStateFlow(0f) }
        val aiScope = rememberCoroutineScope()
        val snapshotProviderRef = remember { mutableStateOf<(() -> Bitmap?)?>(null) }
        var aiFramingState by remember { mutableStateOf(AiFramingUiState()) }
        val aiContext = LocalContext.current
        var ghostState by remember { mutableStateOf(GhostOverlayState()) }
        LaunchedEffect(ghostState.bitmap) {
            val bmp = ghostState.bitmap
            if (bmp == null || bmp.isRecycled) {
                activeReferenceClone = null
            } else {
                val isIdRef = AppLanguage.getCurrent(aiContext) == AppLanguage.INDONESIAN
                val cloned = withContext(Dispatchers.Default) {
                    AiReferenceClient.extractReferenceStyle(bmp, isIdRef)
                }
                activeReferenceClone = cloned
                if (aiFramingState.autoFilterMode != AutoFilterMode.OFF) {
                    runCatching { viewModel.setLook(cloned.recommendedLookId) }
                }
            }
        }
        var beforeScanBitmap by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
        val subjectTracker = remember(aiContext) { AiSubjectTracker(aiContext.applicationContext) }
        androidx.compose.runtime.DisposableEffect(subjectTracker) {
            onDispose { subjectTracker.close() }
        }
        val levelState by rememberLevelState(enabled = true)
        val scoutBuffer = remember { ScoutPrevFrameHolder() }
        androidx.compose.runtime.DisposableEffect(scoutBuffer) {
            onDispose { scoutBuffer.clear() }
        }
        val latestLevelForMotion by androidx.compose.runtime.rememberUpdatedState(levelState)
        val gyroMotionHistory = remember { ArrayDeque<Triple<Long, Float, Float>>() }
        LaunchedEffect(Unit) {
            while (true) {
                val nowMs = System.currentTimeMillis()
                val curLvl = latestLevelForMotion
                gyroMotionHistory.addLast(Triple(nowMs, curLvl.yawDegrees, curLvl.pitchDegrees))
                while (gyroMotionHistory.size > 12 || (gyroMotionHistory.isNotEmpty() && nowMs - gyroMotionHistory.first().first > 1650L)) {
                    gyroMotionHistory.removeFirst()
                }
                kotlinx.coroutines.delay(180L)
            }
        }
        val computeCurrentMotionIntent: () -> eu.indukto.zoombox.ai.AiMotionIntent = {
            val first = gyroMotionHistory.firstOrNull()
            val last = gyroMotionHistory.lastOrNull()
            if (first == null || last == null) {
                eu.indukto.zoombox.ai.AiMotionIntent("USER_HOLDING_STEADY_ON_INTENDED_SCENE", 0f, 0f, true)
            } else {
                var dy = last.second - first.second
                while (dy > 180f) dy -= 360f
                while (dy < -180f) dy += 360f
                val dp = last.third - first.third
                val steady = kotlin.math.abs(dy) <= 3.8f && kotlin.math.abs(dp) <= 3.8f
                val summary = when {
                    steady -> "USER_HOLDING_STEADY_ON_INTENDED_SCENE"
                    kotlin.math.abs(dy) >= kotlin.math.abs(dp) && dy > 7.5f ->
                        String.format(java.util.Locale.US, "USER_PANNING_RIGHT (+%.0fdeg toward right side)", dy)
                    kotlin.math.abs(dy) >= kotlin.math.abs(dp) && dy < -7.5f ->
                        String.format(java.util.Locale.US, "USER_PANNING_LEFT (%.0fdeg toward left side)", dy)
                    dp > 6.5f ->
                        String.format(java.util.Locale.US, "USER_TILTING_UP (+%.0fdeg toward upper subject/sky)", dp)
                    dp < -6.5f ->
                        String.format(java.util.Locale.US, "USER_TILTING_DOWN (%.0fdeg toward foreground/table)", dp)
                    else -> "USER_ADJUSTING_FINE_COMPOSITION"
                }
                eu.indukto.zoombox.ai.AiMotionIntent(summary, dy, dp, steady)
            }
        }
        val loadGhostUri: (android.net.Uri?) -> Unit = { uri ->
            if (uri != null) {
                aiScope.launch(Dispatchers.IO) {
                    val bmp = runCatching {
                        // Two-pass downsampled decode so 50MP photos never OOM on budget devices
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        aiContext.contentResolver.openInputStream(uri)?.use {
                            BitmapFactory.decodeStream(it, null, bounds)
                        }
                        val maxSide = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
                        var sample = 1
                        while (maxSide / sample > 1080) sample *= 2
                        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                        aiContext.contentResolver.openInputStream(uri)?.use {
                            BitmapFactory.decodeStream(it, null, opts)
                        }
                    }.getOrNull()
                    if (bmp != null) {
                        kotlinx.coroutines.withContext(Dispatchers.Main) {
                            ghostState = ghostState.copy(
                                bitmap = bmp,
                                opacity = 0.40f,
                                scale = 1.0f,
                                offset = androidx.compose.ui.geometry.Offset.Zero,
                                showControls = true
                            )
                        }
                    }
                }
            }
        }
        val ghostPickerLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.PickVisualMedia(),
            onResult = loadGhostUri
        )
        val ghostFallbackPickerLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.GetContent(),
            onResult = loadGhostUri
        )
        val momentAnticipator = remember { eu.indukto.zoombox.ai.AiMomentAnticipator() }
        var aiResultShownAtMs by remember { mutableStateOf(0L) }
        var aiLockedInSession by remember { mutableStateOf(false) }
        val colorDnaPickerLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.GetContent()
        ) { uri ->
            if (uri != null) {
                aiScope.launch(Dispatchers.IO) {
                    val isIdDna = AppLanguage.getCurrent(aiContext) == AppLanguage.INDONESIAN
                    val bmp = runCatching {
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        aiContext.contentResolver.openInputStream(uri)?.use {
                            BitmapFactory.decodeStream(it, null, bounds)
                        }
                        val maxSide = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
                        var sample = 1
                        while (maxSide / sample > 512) sample *= 2
                        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                        aiContext.contentResolver.openInputStream(uri)?.use {
                            BitmapFactory.decodeStream(it, null, opts)
                        }
                    }.getOrNull()
                    if (bmp != null) {
                        val stamp = java.text.SimpleDateFormat("HHmm", java.util.Locale.US).format(java.util.Date())
                        val createdId = viewModel.createAndActivateColorDnaLook(
                            context = aiContext,
                            bitmap = bmp,
                            displayName = "AI DNA $stamp"
                        )
                        runCatching { if (!bmp.isRecycled) bmp.recycle() }
                        withContext(Dispatchers.Main) {
                            if (createdId != null) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                aiFramingState = aiFramingState.copy(
                                    successToast = if (isIdDna) "🎨 3D LUT Color-DNA aktif!\nFilter tersimpan di daftar Look"
                                                   else "🎨 Color-DNA 3D LUT active!\nSaved to your Look catalog"
                                )
                            }
                        }
                    }
                }
            }
        }
        // Lightweight 650ms AI Clutter Radar + Lighting Direction Coach loop (runs ONLY during ALIGN_CAMERA / LOCKED)
        LaunchedEffect(aiFramingState.stage, aiFramingState.clutterRadarEnabled, selectedPhoto) {
            if (selectedPhoto != null ||
                (aiFramingState.stage != AiFlowStage.ALIGN_CAMERA && aiFramingState.stage != AiFlowStage.LOCKED)
            ) {
                momentAnticipator.reset()
                if (aiFramingState.clutterAlert.hasAlert || aiFramingState.lightingCoach.hasCoachTip || aiFramingState.momentStatus.statusId.isNotBlank()) {
                    aiFramingState = aiFramingState.copy(
                        clutterAlert = eu.indukto.zoombox.ai.AiClutterAlert(),
                        lightingCoach = eu.indukto.zoombox.ai.AiLightingCoachTip(),
                        momentStatus = eu.indukto.zoombox.ai.AiMomentStatus()
                    )
                }
                return@LaunchedEffect
            }
            kotlinx.coroutines.delay(350L)
            while (aiFramingState.stage == AiFlowStage.ALIGN_CAMERA || aiFramingState.stage == AiFlowStage.LOCKED) {
                val snap = withContext(Dispatchers.Main) { snapshotProviderRef.value?.invoke() }
                if (snap != null) {
                    val isIdCoach = AppLanguage.getCurrent(aiContext) == AppLanguage.INDONESIAN
                    val curBox = aiFramingState.result?.box
                    val curCat = aiFramingState.result?.sceneCategory
                    val (clutterRes, lightRes) = withContext(Dispatchers.Default) {
                        val cl = if (aiFramingState.clutterRadarEnabled) {
                            eu.indukto.zoombox.ai.AiClutterRadar.analyzeFrame(snap, curBox, curCat, isIdCoach)
                        } else eu.indukto.zoombox.ai.AiClutterAlert()
                        val lt = eu.indukto.zoombox.ai.AiLightingCoach.evaluate(snap, isIdCoach)
                        cl to lt
                    }
                    aiFramingState = aiFramingState.copy(
                        clutterAlert = clutterRes,
                        lightingCoach = lightRes
                    )
                }
                kotlinx.coroutines.delay(650L)
            }
        }
        val launchGhostPicker: () -> Unit = {
            runCatching {
                ghostPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            }.onFailure {
                runCatching { ghostFallbackPickerLauncher.launch("image/*") }
            }
        }
        LaunchedEffect(persistedAutoFilterMode) {
            if (aiFramingState.autoFilterMode != persistedAutoFilterMode) {
                aiFramingState = aiFramingState.copy(autoFilterMode = persistedAutoFilterMode)
            }
        }
        val applyAiRecommendation: (AiFramingResult) -> Unit = { cur ->
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            if (aiFramingState.soundFxEnabled) {
                aiScope.launch { AiSoundFx.playTing() }
            }
            if (aiFramingState.autoZoomEnabled && !isFrontCamera && selectedLensRole == LensRole.PRIMARY) {
                val teleThresh = (hardwareProfile.opticalTeleZoomRatio ?: 3.0f) * 0.90f
                val shouldAutoRebindTele = autoSwitchTelephoto &&
                    hardwareProfile.hasOpticalTelephoto &&
                    !hardwareProfile.preferLogicalMultiCamOpticalZoom &&
                    cur.suggestedZoom >= teleThresh
                if (shouldAutoRebindTele) {
                    runCatching { viewModel.selectLensRole(LensRole.TELE, 1.0f) }
                } else {
                    runCatching { viewModel.setZoom(cur.suggestedZoom.coerceIn(1.25f, 5f)) }
                }
            }
            if (aiFramingState.autoZoomEnabled && kotlin.math.abs(cur.suggestedEv) >= 0.2f) {
                runCatching { viewModel.setExposure(cur.suggestedEv.coerceIn(-2.0f, 2.0f)) }
            }
            val autoLookApplied = if (aiFramingState.autoFilterEnabled && cur.recommendedLookId.isNotBlank()) {
                val prevLook = aiFramingState.previousLookId ?: activeLookId
                runCatching { viewModel.setLook(cur.recommendedLookId) }
                cur.recommendedLookId to prevLook
            } else null
            val isId = AppLanguage.getCurrent(aiContext) == AppLanguage.INDONESIAN
            val mm = (23f * cur.suggestedZoom + 0.5f).toInt().coerceAtLeast(23)
            aiLockedInSession = true
            AiLearningMemory.recordPreference(aiContext, cur.rule, mm, cur.recommendedLookId)
            AiLearningMemory.recordSubjectChoice(aiContext, acceptedLabel = cur.subject, rejectedLabel = null)
            val evSuffix = if (kotlin.math.abs(cur.suggestedEv) >= 0.2f) {
                val sign = if (cur.suggestedEv > 0f) "+" else ""
                " • ${sign}${String.format(java.util.Locale.US, "%.1f", cur.suggestedEv)} EV"
            } else ""
            val tipLine = cur.angleTip.trim().ifBlank { cur.activeAngle.tip.trim() }
            val titleLine = "${cur.subject} • ${mm}mm$evSuffix"
            val toastMsg = if (tipLine.isNotBlank()) "$titleLine\n$tipLine" else titleLine
            aiFramingState = aiFramingState.copy(
                stage = AiFlowStage.LOCKED,
                result = cur,
                error = null,
                showBoxOverlay = true,
                tappedPoint = null,
                successToast = null,
                autoShutterProgress = 0f,
                appliedLookId = autoLookApplied?.first ?: aiFramingState.appliedLookId,
                previousLookId = autoLookApplied?.second ?: aiFramingState.previousLookId,
                autoEvApplied = if (aiFramingState.autoZoomEnabled && kotlin.math.abs(cur.suggestedEv) >= 0.2f) cur.suggestedEv else null
            )
        }
        fun isInternetAvailable(): Boolean {
            return runCatching {
                val cm = aiContext.getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
                    ?: return false
                val activeNet = cm.activeNetwork ?: return false
                val caps = cm.getNetworkCapabilities(activeNet) ?: return false
                caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            }.getOrDefault(false)
        }
        val runAiAnalyze: (androidx.compose.ui.geometry.Offset?) -> Unit = { tapped ->
            if (!aiFramingState.isLoading) {
                run {
                subjectTracker.reset()
                aiFramingState = aiFramingState.copy(
                    stage = AiFlowStage.SCANNING,
                    error = null,
                    successToast = null,
                    tappedPoint = tapped,
                    trackedCenterX = null,
                    trackedCenterY = null,
                    trackedWidth = null,
                    trackedHeight = null,
                    appliedLookId = null
                )
                val currentZoomNow = viewModel.digitalZoomRatio.value
                val snapYaw = levelState.yawDegrees
                val snapPitch = levelState.pitchDegrees
                val snapOrient = levelState.orientationSnapDeg
                val snapRot = levelState.rotationMatrix
                val currentIntent = aiFramingState.intent
                aiScope.launch {
                    val snap = snapshotProviderRef.value?.invoke() ?: run {
                        kotlinx.coroutines.delay(160)
                        snapshotProviderRef.value?.invoke()
                    }
                    if (snap == null) {
                        aiFramingState = aiFramingState.copy(
                            stage = AiFlowStage.IDLE,
                            tappedPoint = null,
                            error = "Pratinjau kamera belum siap. Coba lagi sebentar.",
                            showInfoDialog = true
                        )
                    } else {
                        // Preserve pre-AI snapshot for Before/After comparison in AI Review
                        runCatching {
                            val copyCfg = snap.config ?: android.graphics.Bitmap.Config.ARGB_8888
                            beforeScanBitmap = snap.copy(copyCfg, false)
                        }
                        val isId = AppLanguage.getCurrent(aiContext) == AppLanguage.INDONESIAN
                        val learnedHint = AiLearningMemory.buildPromptStyleHint(aiContext)
                        // Honor the user's manual white ZoomBox frame (e.g. 38mm / 1.65x) if they sized it
                        // before pressing AI Guide — VisionAdvisorClient automatically adds a +42% invisible
                        // outer lookahead margin around the white frame to find the best angle!
                        val scanZoomContext = currentZoomNow.coerceAtLeast(1.0f)
                        val freshScout = aiFramingState.scoutCandidate?.takeIf {
                            (System.currentTimeMillis() - it.timestampMs) <= 4500L
                        }
                        val motionIntentNow = computeCurrentMotionIntent()
                        val prevSnapPair = scoutBuffer.snapshotCopyIfFresh(
                            nowMs = System.currentTimeMillis(),
                            curYaw = snapYaw,
                            curPitch = snapPitch,
                            maxAgeMs = 6500L
                        )
                        val res = try {
                            VisionAdvisorClient.analyzeFrame(
                                bitmap = snap,
                                currentZoom = scanZoomContext,
                                anchorYaw = snapYaw,
                                anchorPitch = snapPitch,
                                isIndonesian = isId,
                                learnedStyleHint = learnedHint,
                                orientationSnapDeg = snapOrient,
                                intent = currentIntent,
                                focusPointX = tapped?.x,
                                focusPointY = tapped?.y,
                                context = aiContext,
                                directorPreset = aiFramingState.directorPreset,
                                scoutCandidate = if (tapped == null) freshScout else null,
                                referenceClone = activeReferenceClone,
                                previousScoutBitmap = if (tapped == null) prevSnapPair?.first else null,
                                previousScoutDeltaDeg = prevSnapPair?.second ?: 0f,
                                motionIntent = motionIntentNow
                            )
                        } finally {
                            prevSnapPair?.first?.let { bmp -> runCatching { if (!bmp.isRecycled) bmp.recycle() } }
                        }
                        res.fold(
                            onSuccess = { framing ->
                                // If the user tapped a specific subject, guarantee the box & tracker anchor
                                // right on the tapped point (preventing AI box drift onto background roof/floor)
                                // and scale zoom automatically for distant/small tapped subjects!
                                val anchoredFraming = if (tapped != null && framing.subjects.isNotEmpty()) {
                                    val tx = tapped.x.coerceIn(0.08f, 0.92f)
                                    val ty = tapped.y.coerceIn(0.08f, 0.92f)
                                    val selIdx = framing.selectedSubjectIndex.coerceIn(0, framing.subjects.lastIndex)
                                    val curSub = framing.subjects[selIdx]
                                    val cb = curSub.box
                                    val tapInside = tx >= cb.left - 0.08f && tx <= cb.right + 0.08f &&
                                        ty >= cb.top - 0.08f && ty <= cb.bottom + 0.08f
                                    val tapDist = kotlin.math.hypot((cb.centerX - tx).toDouble(), (cb.centerY - ty).toDouble()).toFloat()
                                    val finalBox = if (tapInside && tapDist <= 0.16f && cb.width <= 0.42f && cb.height <= 0.44f) {
                                        cb
                                    } else {
                                        val w = cb.width.coerceIn(0.14f, 0.26f)
                                        val h = cb.height.coerceIn(0.15f, 0.28f)
                                        eu.indukto.zoombox.ai.AiNormalizedBox(
                                            top = (ty - h * 0.5f).coerceIn(0.04f, 0.96f - h),
                                            left = (tx - w * 0.5f).coerceIn(0.04f, 0.96f - w),
                                            bottom = (ty + h * 0.5f).coerceIn(0.04f + h, 0.96f),
                                            right = (tx + w * 0.5f).coerceIn(0.04f + w, 0.96f)
                                        ).clamped()
                                    }
                                    val adaptiveZ = VisionAdvisorClient.computeDistanceAdaptiveZoom(finalBox, curSub.sceneCategory)
                                    val updatedAngles = curSub.angles.mapIndexed { idx, ang ->
                                        val newZ = if (idx == 0) {
                                            val span = kotlin.math.max(finalBox.width, finalBox.height)
                                            val isScenic = curSub.sceneCategory in setOf(
                                                eu.indukto.zoombox.ai.SceneCategory.LANDSCAPE,
                                                eu.indukto.zoombox.ai.SceneCategory.TREE_ARCH,
                                                eu.indukto.zoombox.ai.SceneCategory.COMBINED,
                                                eu.indukto.zoombox.ai.SceneCategory.SKY
                                            )
                                            if (span < 0.30f) kotlin.math.max(ang.zoom, adaptiveZ).coerceIn(1.25f, 4.2f)
                                            else if (isScenic) kotlin.math.max(ang.zoom, 1.75f).coerceIn(1.60f, 3.6f)
                                            else if (span > 0.66f) kotlin.math.min(ang.zoom, adaptiveZ).coerceIn(1.25f, 1.55f)
                                            else adaptiveZ.coerceIn(1.25f, 4.2f)
                                        } else ang.zoom.coerceIn(1.25f, 4.5f)
                                        val mm = (23f * newZ + 0.5f).toInt().coerceAtLeast(29)
                                        val newLabel = ang.label.replace(Regex("""\b\d{2,3}\s*mm\b""", RegexOption.IGNORE_CASE), "${mm}mm")
                                        ang.copy(box = finalBox, zoom = newZ, label = newLabel)
                                    }
                                    val updatedSub = curSub.copy(box = finalBox, angles = updatedAngles)
                                    val newSubs = framing.subjects.toMutableList().apply { this[selIdx] = updatedSub }
                                    framing.copy(
                                        subjects = newSubs,
                                        anchorYaw = snapYaw,
                                        anchorPitch = snapPitch,
                                        anchorRotation = snapRot
                                    )
                                } else {
                                    framing.copy(
                                        anchorYaw = snapYaw,
                                        anchorPitch = snapPitch,
                                        anchorRotation = snapRot
                                    )
                                }.let { rawAnchored ->
                                    if (rawAnchored.subjects.size <= 1) rawAnchored
                                    else {
                                        val deduped = mutableListOf<eu.indukto.zoombox.ai.AiDetectedSubject>()
                                        for (sub in rawAnchored.subjects) {
                                            val dup = deduped.any { prev ->
                                                prev.name.equals(sub.name, ignoreCase = true) &&
                                                    kotlin.math.hypot(
                                                        (prev.box.centerX - sub.box.centerX).toDouble(),
                                                        (prev.box.centerY - sub.box.centerY).toDouble()
                                                    ) < 0.09
                                            }
                                            if (!dup) deduped.add(sub)
                                        }
                                        val nameTotals = deduped.groupingBy { it.name.trim().lowercase() }.eachCount()
                                        val nameCounters = HashMap<String, Int>()
                                        val disambiguated = deduped.map { sub ->
                                            val key = sub.name.trim().lowercase()
                                            if ((nameTotals[key] ?: 0) > 1) {
                                                val n = (nameCounters[key] ?: 0) + 1
                                                nameCounters[key] = n
                                                sub.copy(name = "${sub.name.trim()} $n")
                                            } else sub
                                        }
                                        rawAnchored.copy(
                                            subjects = disambiguated,
                                            selectedSubjectIndex = rawAnchored.selectedSubjectIndex.coerceIn(0, disambiguated.lastIndex)
                                        )
                                    }
                                }
                                // Open scenic scenes (SKY / LANDSCAPE without explicit user tap) have no discrete
                                // patch to track visually; use pure 1:1 real-FOV gyroscope so tilting up toward
                                // the sky or panning across a landscape is NEVER hijacked by noisy patch drift!
                                // Static world scenes (SKY, LANDSCAPE, TREE_ARCH without explicit user tap)
                                // use pure 3D world-locked Game Gyro so the yellow frame NEVER jumps or switches targets!
                                val isOpenScenicGyroOnly = tapped == null && anchoredFraming.sceneCategory in setOf(
                                    eu.indukto.zoombox.ai.SceneCategory.SKY,
                                    eu.indukto.zoombox.ai.SceneCategory.LANDSCAPE,
                                    eu.indukto.zoombox.ai.SceneCategory.TREE_ARCH
                                )
                                if (!isOpenScenicGyroOnly) {
                                    runCatching { subjectTracker.initialize(snap, anchoredFraming.box) }
                                }
                                if (aiFramingState.soundFxEnabled) {
                                    aiScope.launch { AiSoundFx.playTick() }
                                }
                                // Cinematic AI Compose flow (reference video): stay at 1.0x while user aims at the
                                // colored ring, then trigger the glowing crop-frame -> smooth full-viewfinder auto-zoom on LOCK!
                                if (!isFrontCamera && selectedLensRole == LensRole.PRIMARY) {
                                    runCatching { viewModel.setZoom(1.0f) }
                                }
                                val lensEnhancedFraming = VisionAdvisorClient.computeSmartLensSuggestion(
                                    result = anchoredFraming,
                                    hasUltrawide = hardwareProfile.hasUltrawide,
                                    hasOpticalTele = hardwareProfile.hasOpticalTelephoto,
                                    activeLensRole = selectedLensRole,
                                    isIndonesian = isId
                                )
                                aiResultShownAtMs = System.currentTimeMillis()
                                aiLockedInSession = false
                                aiFramingState = aiFramingState.copy(
                                    stage = AiFlowStage.ALIGN_CAMERA,
                                    result = lensEnhancedFraming,
                                    trackedCenterX = if (isOpenScenicGyroOnly) null else anchoredFraming.box.centerX,
                                    trackedCenterY = if (isOpenScenicGyroOnly) null else anchoredFraming.box.centerY,
                                    trackedWidth = if (isOpenScenicGyroOnly) null else anchoredFraming.box.width,
                                    trackedHeight = if (isOpenScenicGyroOnly) null else anchoredFraming.box.height,
                                    error = null,
                                    showBoxOverlay = true,
                                    tappedPoint = null
                                )
                            },
                            onFailure = {
                                aiFramingState = aiFramingState.copy(
                                    stage = AiFlowStage.IDLE,
                                    tappedPoint = null,
                                    error = it.message ?: "Gagal menganalisis adegan.",
                                    showInfoDialog = true
                                )
                            }
                        )
                    }
                }
                }
            }
        }
        val triggerAiAnalyze: () -> Unit = { runAiAnalyze(null) }

        // ZERO-RECOMPOSITION VSync (60/120Hz) cinematic hardware zoom driver for AI Compose LOCKED stage:
        // Drives activeCamera.cameraControl.setZoomRatio directly via withFrameNanos without mutating any
        // Compose State in CameraActiveScreen root — guarantees silky 60/120fps with 0 screen recompositions!
        val currentHwZoomRef = remember { androidx.compose.runtime.mutableFloatStateOf(1.0f) }
        var isZoomingOutAfterAi by remember { mutableStateOf(false) }
        LaunchedEffect(aiFramingState.stage, aiFramingState.showBoxOverlay, aiFramingState.autoZoomEnabled, activeCamera, isFrontCamera, selectedLensRole) {
            val camCtrl = activeCamera?.cameraControl
            val maxHw = activeCamera?.cameraInfo?.zoomState?.value?.maxZoomRatio?.coerceAtLeast(1.0f) ?: 1.0f
            val shouldHwZoom = aiFramingState.stage == AiFlowStage.LOCKED &&
                aiFramingState.showBoxOverlay &&
                aiFramingState.autoZoomEnabled &&
                !isFrontCamera &&
                selectedLensRole == LensRole.PRIMARY &&
                camCtrl != null
            if (!shouldHwZoom) {
                val startZ = currentHwZoomRef.floatValue
                if (startZ > 1.01f && camCtrl != null) {
                    // Unhurried iPhone-style 560ms VSync quartic ease-out zoom-out back to 1.0x (ZERO hard-cut blink!)
                    isZoomingOutAfterAi = true
                    val outDurationNs = 560_000_000L
                    val startNs = withFrameNanos { it }
                    while (true) {
                        val nowNs = withFrameNanos { it }
                        val t = ((nowNs - startNs).toFloat() / outDurationNs.toFloat()).coerceIn(0f, 1f)
                        val inv = 1f - t
                        val eased = 1f - inv * inv * inv * inv
                        val z = (startZ + (1.0f - startZ) * eased).coerceAtLeast(1.0f)
                        currentHwZoomRef.floatValue = z
                        runCatching { camCtrl.setZoomRatio(z) }
                        if (t >= 1f) break
                    }
                    currentHwZoomRef.floatValue = 1.0f
                    runCatching { camCtrl.setZoomRatio(1.0f) }
                    isZoomingOutAfterAi = false
                } else {
                    currentHwZoomRef.floatValue = 1.0f
                    isZoomingOutAfterAi = false
                }
                return@LaunchedEffect
            }
            isZoomingOutAfterAi = false
            viewModel.digitalZoomRatio.collect { rawTarget ->
                val targetZ = rawTarget.coerceIn(1.25f, maxHw.coerceAtMost(5.0f))
                val startZ = currentHwZoomRef.floatValue.coerceIn(1.0f, maxHw)
                if (kotlin.math.abs(targetZ - startZ) < 0.01f) return@collect
                if (startZ <= 1.02f) {
                    // Hold 1.0x for 1100ms while Phase 1 (620ms orb-to-crop bloom) + Phase 2 (480ms hold) play cleanly
                    kotlinx.coroutines.delay(1100L)
                }
                // Unhurried iPhone-style 720ms optical-feel VSync zoom-in synced 1:1 with Phase 3 frame expand
                val durationNs = 720_000_000L
                val startNs = withFrameNanos { it }
                while (true) {
                    val nowNs = withFrameNanos { it }
                    val t = ((nowNs - startNs).toFloat() / durationNs.toFloat()).coerceIn(0f, 1f)
                    // iOS fluid S-curve (gentle start, long silky deceleration tail like iPhone Camera)
                    val eased = if (t < 0.4f) {
                        val u = t / 0.4f
                        0.32f * u * u * u
                    } else {
                        val u = (t - 0.4f) / 0.6f
                        val inv = 1f - u
                        0.32f + 0.68f * (1f - inv * inv * inv)
                    }
                    val z = (startZ + (targetZ - startZ) * eased).coerceIn(1.0f, maxHw)
                    currentHwZoomRef.floatValue = z
                    runCatching { camCtrl?.setZoomRatio(z) }
                    if (t >= 1f) break
                }
            }
        }

        // Complementary Passive Visual Residual Loop during ALIGN_CAMERA:
        // Runs YOLO11n + KalmanByteTracker every 90ms on Dispatchers.Default ONLY for discrete
        // subjects (never open sky/landscape). Feeds rock-solid (confidence >= 0.84f) visual
        // measurements to AiOverlay's Kalman innovation gate so walking sideways or moving subjects
        // stay tracked smoothly WITHOUT ever resetting the master Game Gyro anchor!
        LaunchedEffect(aiFramingState.stage, aiFramingState.result) {
            val activeRes = aiFramingState.result
            if (aiFramingState.stage != AiFlowStage.ALIGN_CAMERA || activeRes == null) {
                return@LaunchedEffect
            }
            val subBox = activeRes.activeAngle.box
            val isOpenScenic = (subBox.width > 0.68f && subBox.height > 0.68f) ||
                activeRes.sceneCategory == SceneCategory.SKY ||
                activeRes.sceneCategory == SceneCategory.LANDSCAPE
            if (isOpenScenic) return@LaunchedEffect

            var prevTrackYaw = latestLevelForMotion.yawDegrees
            var prevTrackPitch = latestLevelForMotion.pitchDegrees
            while (true) {
                kotlinx.coroutines.delay(90)
                val liveSnap = snapshotProviderRef.value?.invoke() ?: continue
                val curTrackLvl = latestLevelForMotion
                var dYaw = curTrackLvl.yawDegrees - prevTrackYaw
                while (dYaw > 180f) dYaw -= 360f
                while (dYaw < -180f) dYaw += 360f
                val dPitch = curTrackLvl.pitchDegrees - prevTrackPitch
                prevTrackYaw = curTrackLvl.yawDegrees
                prevTrackPitch = curTrackLvl.pitchDegrees
                val activeZoomForGyro = currentHwZoomRef.floatValue.coerceAtLeast(1f)
                val approxHfov = (62f / activeZoomForGyro).coerceIn(8f, 105f)
                val approxVfov = (approxHfov * 4f / 3f).coerceIn(10f, 120f)
                val gyroDx = (-dYaw / approxHfov).coerceIn(-0.30f, 0.30f)
                val gyroDy = (dPitch / approxVfov).coerceIn(-0.30f, 0.30f)
                val tracked = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    runCatching { subjectTracker.track(liveSnap, gyroDx, gyroDy) }.getOrNull()
                }
                if (tracked != null && tracked.confidence >= 0.84f) {
                    aiFramingState = aiFramingState.copy(
                        trackedCenterX = tracked.centerX,
                        trackedCenterY = tracked.centerY,
                        trackedWidth = tracked.boxWidth,
                        trackedHeight = tracked.boxHeight
                    )
                }
            }
        }

        // Freeze-frame cover for manual ZoomBox hardware-zoom capture (hoisted above hazeSource
        // so both the viewfinder Box and the shutter button handler share the same state).
        var showFeatureHubSheet by remember { mutableStateOf(false) }
        var showPresetPicker by remember { mutableStateOf(false) }
        var manualZoomFreezeCover by remember { mutableStateOf<ImageBitmap?>(null) }
        LaunchedEffect(manualZoomFreezeCover) {
            if (manualZoomFreezeCover != null) {
                kotlinx.coroutines.delay(2200L)
                manualZoomFreezeCover = null
            }
        }

        // Haze blur source: everything the floating bubble floats over
        // (background + live preview + dim/grid chrome + toast). This must
        // stay a SIBLING of the bubble — never an ancestor of it — per the
        // Haze camera pattern: the effect cannot live inside its own source
        // subtree. Inner box is full-size so all alignment math is unchanged.
        Box(modifier = Modifier.fillMaxSize().hazeSource(hazeState)) {

        // 1. Black background
        Box(modifier = Modifier.fillMaxSize().background(Color.Black))

        // 2. Camera Viewfinder — 4:3 box at top with rounded corners
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = vfTop)
                .width(vfWidth)
                .height(vfHeight)
                .clip(RoundedCornerShape(16.dp))
        ) {
        // Live Ambient Auto-Filter Engine: automatically adapts film LUT to live lighting
        // (golden hour, low-light moody, backlit sunlit spill, cool daylight, lush foliage)
        // with 2-reading hysteresis so the preview smoothly crossfades without flickering.
        LaunchedEffect(
            aiFramingState.autoFilterMode,
            aiFramingState.stage,
            selectedPhoto,
            showPresetPicker,
            showFeatureHubSheet
        ) {
            if (selectedPhoto != null || showPresetPicker || showFeatureHubSheet) return@LaunchedEffect
            var pendingLook: String? = null
            var pendingStreak = 0
            var lastScoutYaw = Float.NaN
            var lastScoutPitch = Float.NaN
            var lastScoutMs = 0L
            var scoutCycleIdx = 0
            var lastCycleBumpMs = 0L
            kotlinx.coroutines.delay(650L)
            while (true) {
                val nowMs = System.currentTimeMillis()
                val curLvl = latestLevelForMotion
                val yawMoved = if (lastScoutYaw.isNaN()) 99f else {
                    var d = curLvl.yawDegrees - lastScoutYaw
                    while (d > 180f) d -= 360f
                    while (d < -180f) d += 360f
                    kotlin.math.abs(d)
                }
                val pitchMoved = if (lastScoutPitch.isNaN()) 99f else kotlin.math.abs(curLvl.pitchDegrees - lastScoutPitch)
                val cameraAimChanged = (yawMoved + pitchMoved) >= 5.5f
                val dueForRefresh = cameraAimChanged || (nowMs - lastScoutMs) >= 1650L

                if (dueForRefresh) {
                    if (cameraAimChanged) {
                        scoutCycleIdx = 0
                        lastCycleBumpMs = nowMs
                    } else if ((nowMs - lastCycleBumpMs) >= 3400L) {
                        scoutCycleIdx = (scoutCycleIdx + 1) % 2
                        lastCycleBumpMs = nowMs
                    }
                    lastScoutYaw = curLvl.yawDegrees
                    lastScoutPitch = curLvl.pitchDegrees
                    lastScoutMs = nowMs

                    val snap = withContext(Dispatchers.Main) { snapshotProviderRef.value?.invoke() }
                    if (snap != null) {
                        val luma = withContext(Dispatchers.Default) {
                            VisionAdvisorClient.measureAverageLuma(snap)
                        }
                        liveAmbientLuma = luma
                        if (aiFramingState.liveScoutEnabled && aiFramingState.stage == AiFlowStage.IDLE) {
                            val isIdScout = AppLanguage.getCurrent(aiContext) == AppLanguage.INDONESIAN
                            val sharpness = withContext(Dispatchers.Default) {
                                VisionAdvisorClient.measureSharpnessScore(snap)
                            }
                            // v4.4.0 Sharpness Gate: skip heavily motion-blurred frames so Live Scout never jitters
                            val spotted = if (sharpness < 0.0012f && !cameraAimChanged) null else withContext(Dispatchers.Default) {
                                VisionAdvisorClient.scoutLiveFrameOffline(
                                    bitmap = snap,
                                    context = aiContext,
                                    isIndonesian = isIdScout,
                                    directorPreset = aiFramingState.directorPreset,
                                    cycleSlot = scoutCycleIdx
                                )
                            }
                            aiFramingState = aiFramingState.copy(scoutCandidate = spotted)
                            withContext(Dispatchers.Default) {
                                scoutBuffer.updateFromPreview(snap, curLvl.yawDegrees, curLvl.pitchDegrees)
                            }
                        }
                        if (aiFramingState.autoFilterMode == AutoFilterMode.ALWAYS_ON &&
                            aiFramingState.stage == AiFlowStage.IDLE
                        ) {
                            val (recLookId, _) = withContext(Dispatchers.Default) {
                                VisionAdvisorClient.analyzeAndRecommendLiveLook(snap)
                            }
                            if (recLookId == pendingLook) {
                                pendingStreak++
                            } else {
                                pendingLook = recLookId
                                pendingStreak = 1
                            }
                            if (pendingStreak >= 2 && viewModel.activeLookId.value != recLookId) {
                                runCatching { viewModel.setLook(recLookId) }
                            }
                        }
                    }
                }
                kotlinx.coroutines.delay(450L)
            }
        }

        // Live preview leaf (collects exposure/temperature/tint in its own
        // scope so slider ticks don't recompose this screen — see NOTE on the
        // removed collects above).
        LiveViewfinderPreview(
            viewModel = viewModel,
            activeLookId = activeLookId,
            selectedLensRole = selectedLensRole,
            flashMode = flashMode,
            isFrontCamera = isFrontCamera,
            activeExtension = activeExtension,
            // RAW drives the rear Camera2 path. Never keep it armed on the
            // front camera: the persisted setting may still say on, and that
            // would release the selfie preview and route the shot to a rear
            // camera that is not bound.
            isRawCapturing = isCapturing && rawModeEnabled && !isFrontCamera,
            previewPausedBase = previewPaused,
            photoViewerOpen = selectedPhoto != null,
            flingEnabled = selectedPhoto == null && !showExpSlider && !showTempSlider,
            // Digital zoom is primary-lens-only (CameraViewModel.setZoom), so
            // the gesture is disabled elsewhere entirely — which is also what
            // silences its tick haptic on ultra-wide/tele/front, where the
            // pinch used to buzz with no visible effect.
            zoomEnabled = !(showExpSlider || showTempSlider) &&
                !isFrontCamera && selectedLensRole == LensRole.PRIMARY,
            tapToMeterEnabled = aiFramingState.stage != AiFlowStage.SELECT_SUBJECT &&
                aiFramingState.stage != AiFlowStage.PICK_SUBJECT &&
                aiFramingState.stage != AiFlowStage.ALIGN_CAMERA &&
                aiFramingState.stage != AiFlowStage.SCANNING &&
                aiFramingState.stage != AiFlowStage.DRAW_YOUR_FRAME &&
                !showExpSlider && !showTempSlider && !showPresetPicker && selectedPhoto == null,
            evRangeLimit = hardwareProfile.evSliderRangeLimit,
            activeLut = previewLut,
            onImageCapture = { activeImageCapture = it },
            onCameraReady = { activeCamera = it },
            onFlingFired = { direction ->
                if (aiFramingState.autoFilterMode == AutoFilterMode.ALWAYS_ON) {
                    viewModel.setAutoFilterMode(AutoFilterMode.OFF)
                    aiFramingState = aiFramingState.copy(autoFilterMode = AutoFilterMode.OFF)
                }
                viewModel.cycleLook(direction)
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                toastLookIdSnapshot = viewModel.activeLookId.value
                showToast = true
                toastEpoch++
            },
            onZoomTick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            },
            onZoomOvershoot = { zoomOvershoot.value = it },
            onSnapshotProviderReady = { snapshotProviderRef.value = it }
        )

        // Low-Light Hand-Stability Warning (triggers only when dim + shaking, disappears immediately when steady)
        val showLowLightWarning = selectedPhoto == null &&
            !showPresetPicker &&
            !showFeatureHubSheet &&
            liveAmbientLuma < 0.24f &&
            (!levelState.isHandSteady || levelState.shakeLevel > hardwareProfile.lowLightSteadyThreshold)
        AnimatedVisibility(
            visible = showLowLightWarning,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(260)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 12.dp)
        ) {
            val isIdLow = AppLanguage.getCurrent(aiContext) == AppLanguage.INDONESIAN
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xCC1C1406))
                    .border(1.dp, Color(0xAAFBBF24), RoundedCornerShape(999.dp))
                    .padding(horizontal = 12.dp, vertical = 5.dp)
            ) {
                Text(
                    text = if (isIdLow) "🌙 Cahaya rendah — tahan stabil" else "🌙 Low light — hold steady",
                    color = Color(0xFFFDE68A),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }

        // AI Live Scout runs 100% silently in the background (v5.0.6) — no visible viewfinder pill.

        // Seamless 1.0x freeze-frame cover during manual ZoomBox hardware-zoom capture
        manualZoomFreezeCover?.let { frozen ->
            androidx.compose.foundation.Image(
                bitmap = frozen,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Countdown timer overlay
        if (timerCountdown > 0) {
            Box(
                modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.timer_countdown, timerCountdown),
                    color = Color(0xFFFBBF24),
                    fontSize = 80.sp,
                    fontWeight = FontWeight.Bold,
                    // Tabular at display size: proportional 3/2/1 swap width
                    // and the whole countdown visibly jitters each second.
                    fontFamily = FontFamily.Monospace
                )
            }
        }
        } // end viewfinder Box

        // ─────────────────────────────────────────────────────────────────
        // Preset-change toast (display + auto-dismiss timer)
        // ─────────────────────────────────────────────────────────────────
        // State vars are hoisted above the viewfinder Box so the
        // `CameraPreviewView` modifier chain can mutate them on a
        // horizontal-fling fire. The LaunchedEffect drives `showToast`
        // back to false after 900 ms and leaves `toastPresetSnapshot`
        // intact so the AnimatedVisibility exit animation has a stable
        // value to read while fading out.
        LaunchedEffect(toastEpoch) {
            if (toastEpoch == 0) return@LaunchedEffect
            kotlinx.coroutines.delay(900.milliseconds)
            showToast = false
            // Intentionally leaves `toastPresetSnapshot` intact.
        }
        // NOTE: the toast itself is declared BELOW `ZoomBoxOverlay`. Box
        // children paint in declaration order, so while it lived here the
        // overlay's dim mask (a full-screen `drawRect` clipped to
        // Difference) painted straight over the name whenever the zoom box was
        // zoomed in far enough to cover the viewfinder's top band.

        // Zoom-box framing overlay lives in its own leaf (ZoomBoxOverlay) so
        // the spring animation ticks (~60fps) and the box/grid Canvas work
        // recompose only that leaf — not this whole screen. Same spec pixels.
        ZoomBoxOverlay(
            boxScaleFlow = viewModel.boxScale,
            overshootZoomFlow = zoomOvershoot,
            selectedLensRole = selectedLensRole,
            effectiveFocalLength = effectiveFocalLength,
            vfX = vfX,
            vfTop = vfTop,
            vfWidth = vfWidth,
            vfHeight = vfHeight,
            aspectRatio = aspectRatio,
            showFocalLabel = aiFramingState.stage == AiFlowStage.IDLE && aiFramingState.successToast == null,
            suppressZoomBox = isZoomingOutAfterAi || (aiFramingState.stage == AiFlowStage.LOCKED && aiFramingState.showBoxOverlay && aiFramingState.autoZoomEnabled),
            gridAlpha = gridAlpha,
            parentWidth = totalWidth,
            parentHeight = totalHeight,
            controlAngle = animatedControlAngle,
            onAnimatedFraction = { captureBoxFraction.floatValue = it }
        )

        // Preset-change toast, anchored to the VIEWFINDER (not the zoom box):
        // it is a camera-wide status chip, so it tracks the viewfinder's frame
        // while the zoom box grows and shrinks underneath it. Declared after
        // `ZoomBoxOverlay` so it paints over the dim mask rather than under it.
        //
        // Same rotation treatment as the focal-length label — [edgeLabelAnchor]
        // pushes the chip along the viewer's up vector and `.rotate` keeps the
        // name upright — so a sideways-held phone sees it at the top of the
        // viewfinder, exactly where it sits in portrait. At θ = 0 the anchor
        // degenerates to the old `align(TopCenter)` + `vfTop + 14.dp` slot.
        //
        // The offset lives on an outer Box rather than on the
        // `AnimatedVisibility` itself: `scaleIn`/`scaleOut` scale around their
        // own node's centre, so animating a node that already carries a large
        // offset would scale the chip *toward the screen centre* instead of
        // toward its final resting place.
        var toastHeightPx by remember { mutableIntStateOf(0) }
        val toastHalfHeight = with(density) { (toastHeightPx / 2).toDp() }
        val toastAnchor = edgeLabelAnchor(
            rectLeft = vfX,
            rectTop = vfTop,
            rectWidth = vfWidth,
            rectHeight = vfHeight,
            labelHalfHeight = toastHalfHeight,
            controlAngle = animatedControlAngle,
            screenWidth = totalWidth,
            screenHeight = totalHeight,
            // Negative gap: the chip's outer edge lands 14dp INSIDE the
            // viewfinder boundary, reproducing the portrait position this
            // replaced. Expressed as a signed gap so portrait stays the θ = 0
            // degenerate of the shared formula.
            gap = (-14).dp
        )
        Box(
            modifier = Modifier
                // Centre-anchored (not TopCenter) so one offset can express
                // both anchors; measured from the screen centre, as in
                // ZoomBoxOverlay.
                .align(Alignment.Center)
                .offset(
                    x = toastAnchor.x - totalWidth / 2f,
                    y = toastAnchor.y - totalHeight / 2f
                )
                .rotate(animatedControlAngle)
                .onSizeChanged { toastHeightPx = it.height }
        ) {
            AnimatedVisibility(
                visible = showToast,
                enter = fadeIn(tween(280, easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f))) +
                    scaleIn(tween(380, easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)), initialScale = 0.88f),
                exit = fadeOut(tween(260, easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f))) +
                    scaleOut(tween(320, easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)), targetScale = 0.90f)
            ) {
                // Snapshot always names a look (see invariant above), so a plain
                // read is safe across both enter and exit recompositions.
                LookToastChip(
                    lookId = toastLookIdSnapshot,
                    displayName = lookDisplayName(viewModel, toastLookIdSnapshot)
                )
            }
        }
        } // end haze blur source (background + preview + chrome)


        // Ghost Hologram overlay (Framed-style semi-transparent reference)
        if (ghostState.bitmap != null) {
            GhostHologramLayer(
                ghostState = ghostState,
                modifier = Modifier
                    .offset(x = vfX, y = vfTop)
                    .size(width = vfWidth, height = vfHeight),
                onTransform = { newScale, newOffset ->
                    ghostState = ghostState.copy(scale = newScale, offset = newOffset)
                }
            )
        }

        // Live Pose Guide vector overlay inside viewfinder (0 APK bloat, rear & front/selfie)
        if (aiFramingState.activePoseIndex >= 0) {
            AiPoseGuideCanvas(
                poseIndex = aiFramingState.activePoseIndex,
                isFrontCamera = isFrontCamera,
                modifier = Modifier
                    .offset(x = vfX, y = vfTop)
                    .size(width = vfWidth, height = vfHeight)
            )
        }

        // ── Framed-Style Minimalist Top Bar (3:4 v on left; Flash, Film Look, ••• on right) ──
        // showFeatureHubSheet & showPresetPicker hoisted above viewfinder Box
        val activeLookIdTop by viewModel.activeLookId.collectAsState()
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .height(48.dp)
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: Clean Aspect Ratio selector (3:4 v)
            val ratioDisplay = when (aspectRatio) {
                AspectRatio.RATIO_4_3 -> "3:4"
                AspectRatio.RATIO_3_2 -> "2:3"
                AspectRatio.RATIO_16_9 -> "9:16"
                AspectRatio.RATIO_1_1 -> "1:1"
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        val entries = AspectRatio.entries
                        val nextIdx = (entries.indexOf(aspectRatio) + 1) % entries.size
                        viewModel.setAspectRatio(entries[nextIdx])
                    }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.AspectRatio,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.88f),
                    modifier = Modifier.size(16.dp).rotate(animatedControlAngle)
                )
                Text(
                    text = ratioDisplay,
                    color = Color.White,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.65f),
                    modifier = Modifier.size(15.dp)
                )
            }

            // Right: 4 ultra-clean icons — Grid 3x3, Flash, Film Look, and ••• Feature Hub
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.toggleGridLines()
                    },
                    modifier = Modifier.size(36.dp).testTag("grid_overlay_button")
                ) {
                    Icon(
                        imageVector = if (showGridLines) Icons.Rounded.GridOn else Icons.Rounded.GridOff,
                        contentDescription = stringResource(R.string.grid_label),
                        tint = if (showGridLines) Color(0xFFFFD60A) else Color.White.copy(alpha = 0.84f),
                        modifier = Modifier.size(20.dp).rotate(animatedControlAngle)
                    )
                }

                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        viewModel.toggleFlash()
                    },
                    modifier = Modifier.size(38.dp).testTag("flash_toggle_button")
                ) {
                    Icon(
                        imageVector = when (flashMode) {
                            0 -> Icons.Rounded.FlashAuto
                            1 -> Icons.Rounded.FlashOn
                            else -> Icons.Rounded.FlashOff
                        },
                        contentDescription = stringResource(R.string.flash_label),
                        tint = if (flashMode == 2) Color.White.copy(alpha = 0.88f) else Color(0xFFFFD60A),
                        modifier = Modifier.size(21.dp).rotate(animatedControlAngle)
                    )
                }

                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        showPresetPicker = true
                    },
                    modifier = Modifier.size(38.dp).testTag("preset_picker_button")
                ) {
                    val hasCustomLook = activeLookIdTop != "normal" && activeLookIdTop != "standard"
                    Icon(
                        imageVector = Icons.Rounded.FilterVintage,
                        contentDescription = "Film Look",
                        tint = if (hasCustomLook) Color(0xFFFFD60A) else Color.White.copy(alpha = 0.88f),
                        modifier = Modifier.size(21.dp).rotate(animatedControlAngle)
                    )
                }

                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        showFeatureHubSheet = true
                    },
                    modifier = Modifier.size(38.dp).testTag("feature_hub_button")
                ) {
                    val hasActiveProTool = aiFramingState.autoShutterEnabled ||
                        ghostState.bitmap != null ||
                        showTempSlider ||
                        showExpSlider
                    Icon(
                        imageVector = Icons.Rounded.MoreHoriz,
                        contentDescription = "Fitur & Pro",
                        tint = if (hasActiveProTool) Color(0xFFFFD60A) else Color.White,
                        modifier = Modifier.size(23.dp).rotate(animatedControlAngle)
                    )
                }
            }
        }

        // Interactive 4-stage Kapi-inspired Square AI Overlay
        AiViewfinderOverlay(
            aiState = aiFramingState,
            levelState = levelState,
            showLeveler = aiFramingState.stage != AiFlowStage.IDLE,
            modifier = Modifier
                .offset(x = vfX, y = vfTop)
                .size(width = vfWidth, height = vfHeight),
            onSelectSubject = { subIdx ->
                val cur = aiFramingState.result ?: return@AiViewfinderOverlay
                val safeSub = subIdx.coerceIn(0, cur.subjects.lastIndex)
                if (safeSub == cur.selectedSubjectIndex && aiFramingState.stage == AiFlowStage.LOCKED) {
                    return@AiViewfinderOverlay
                }
                val prevSubName = cur.subjects.getOrNull(cur.selectedSubjectIndex)?.name
                val nextSubName = cur.subjects.getOrNull(safeSub)?.name
                if (!nextSubName.isNullOrBlank() && nextSubName != prevSubName) {
                    AiLearningMemory.recordSubjectChoice(aiContext, acceptedLabel = nextSubName, rejectedLabel = prevSubName)
                }
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                subjectTracker.reset()
                if (!isFrontCamera && selectedLensRole == LensRole.PRIMARY) {
                    runCatching { viewModel.setZoom(1.0f) }
                }
                if (aiFramingState.autoEvApplied != null) {
                    runCatching { viewModel.setExposure(0f) }
                }
                // Preserve original 3D world-space anchor (anchorYaw/Pitch/Rotation) so returning
                // to ALIGN_CAMERA immediately projects the Yellow Tracking Box + '+' guidance arrow
                // straight toward the newly selected object's real-world direction!
                val updated = cur.copy(
                    selectedSubjectIndex = safeSub,
                    selectedAngleIndex = 0
                )
                aiFramingState = aiFramingState.copy(
                    stage = AiFlowStage.ALIGN_CAMERA,
                    result = updated,
                    showBoxOverlay = false,
                    trackedCenterX = null,
                    trackedCenterY = null,
                    trackedWidth = null,
                    trackedHeight = null,
                    autoShutterProgress = 0f,
                    autoEvApplied = null
                )
            },
            onAlignedLock = {
                val cur = aiFramingState.result ?: return@AiViewfinderOverlay
                applyAiRecommendation(cur)
            },
            onSwitchAlignSubject = { subIdx ->
                val cur = aiFramingState.result ?: return@AiViewfinderOverlay
                val safeSub = subIdx.coerceIn(0, cur.subjects.lastIndex)
                if (safeSub != cur.selectedSubjectIndex) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    subjectTracker.reset()
                    val updated = cur.copy(
                        selectedSubjectIndex = safeSub,
                        selectedAngleIndex = 0
                    )
                    aiFramingState = aiFramingState.copy(
                        result = updated,
                        trackedCenterX = null,
                        trackedCenterY = null,
                        trackedWidth = null,
                        trackedHeight = null
                    )
                }
            },
            onLockSubject = { subIdx ->
                val cur = aiFramingState.result ?: return@AiViewfinderOverlay
                val safeSub = subIdx.coerceIn(0, cur.subjects.lastIndex)
                val updated = cur.copy(
                    selectedSubjectIndex = safeSub,
                    selectedAngleIndex = 0
                )
                applyAiRecommendation(updated)
            },
            nativeFocalMm = viewModel.getCurrentLensProfile()?.equivFocalMm ?: viewModel.lensCatalogResult?.primary?.equivFocalMm ?: 24f,
            onApplyEvNudge = { delta ->
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                val curEv = viewModel.exposure.value
                runCatching { viewModel.setExposure((curEv + delta).coerceIn(-2.0f, 2.0f)) }
            },
            onSelectAngle = { idx ->
                val cur = aiFramingState.result ?: return@AiViewfinderOverlay
                val safeIdx = idx.coerceIn(0, cur.angles.lastIndex)
                val updated = cur.copy(selectedAngleIndex = safeIdx)
                aiFramingState = aiFramingState.copy(result = updated)
                if (!isFrontCamera && selectedLensRole == LensRole.PRIMARY) {
                    runCatching { viewModel.setZoom(updated.suggestedZoom.coerceIn(1.25f, 5f)) }
                }
            },
            onUndoZoom = { prevZoom ->
                if (!isFrontCamera && selectedLensRole == LensRole.PRIMARY) {
                    runCatching { viewModel.setZoom(prevZoom.coerceIn(1f, 5f)) }
                }
            },
            onDismissBox = {
                val dismissedRes = aiFramingState.result
                if (dismissedRes != null && (aiFramingState.stage == AiFlowStage.ALIGN_CAMERA || aiFramingState.stage == AiFlowStage.LOCKED)) {
                    val elapsedMs = if (aiResultShownAtMs > 0L) (System.currentTimeMillis() - aiResultShownAtMs).coerceAtLeast(0L) else 0L
                    AiLearningMemory.recordDismissFeedback(
                        context = aiContext,
                        subjectLabel = dismissedRes.subject,
                        box = dismissedRes.box,
                        yawDeg = latestLevelForMotion.yawDegrees,
                        pitchDeg = latestLevelForMotion.pitchDegrees,
                        shownDurationMs = elapsedMs,
                        didLockOrCapture = aiLockedInSession
                    )
                }
                aiResultShownAtMs = 0L
                aiLockedInSession = false
                subjectTracker.reset()
                if (!isFrontCamera && selectedLensRole == LensRole.PRIMARY) {
                    runCatching { viewModel.setZoom(1.0f) }
                }
                if (aiFramingState.autoEvApplied != null) {
                    runCatching { viewModel.setExposure(0f) }
                }
                aiFramingState = aiFramingState.copy(
                    stage = AiFlowStage.IDLE,
                    showBoxOverlay = false,
                    tappedPoint = null,
                    autoShutterProgress = 0f,
                    autoEvApplied = null
                )
            },
            activeLensRole = selectedLensRole,
            onSwitchLens = { targetRole ->
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                runCatching { viewModel.selectLensRole(targetRole, 1.0f) }
            },
            onOpenInfo = {
                aiFramingState = aiFramingState.copy(showInfoDialog = true)
            },
            onTapPickSubject = { normPt ->
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                runAiAnalyze(normPt)
            },
            onApplyAiFilter = { lookId ->
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                val prev = aiFramingState.previousLookId ?: activeLookId
                runCatching { viewModel.setLook(lookId) }
                aiFramingState = aiFramingState.copy(
                    appliedLookId = lookId,
                    previousLookId = prev
                )
            },
            onUndoAiFilter = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                val prev = aiFramingState.previousLookId ?: "normal"
                runCatching { viewModel.setLook(prev) }
                aiFramingState = aiFramingState.copy(appliedLookId = null)
            },
            onZoomInMore = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                if (!isFrontCamera && selectedLensRole == LensRole.PRIMARY) {
                    val nextZoom = (viewModel.digitalZoomRatio.value + 0.5f).coerceIn(1f, 5f)
                    runCatching { viewModel.setZoom(nextZoom) }
                }
            },
            onYourFrameDrawn = { drawnBox ->
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                val isId = AppLanguage.getCurrent(aiContext) == AppLanguage.INDONESIAN
                val currentZoomNow = viewModel.digitalZoomRatio.value
                val snapYaw = levelState.yawDegrees
                val snapPitch = levelState.pitchDegrees
                val snapOrient = levelState.orientationSnapDeg
                val snapRot = levelState.rotationMatrix
                aiScope.launch {
                    val snap = snapshotProviderRef.value?.invoke()
                    val customResult = VisionAdvisorClient.buildYourFrameResult(
                        bitmap = snap,
                        drawnBox = drawnBox,
                        currentZoom = currentZoomNow,
                        anchorYaw = snapYaw,
                        anchorPitch = snapPitch,
                        orientationSnapDeg = snapOrient,
                        isIndonesian = isId
                    ).copy(anchorRotation = snapRot)
                    if (snap != null) {
                        runCatching { subjectTracker.initialize(snap, customResult.box) }
                    }
                    aiFramingState = aiFramingState.copy(
                        stage = AiFlowStage.ALIGN_CAMERA,
                        result = customResult,
                        error = null,
                        showBoxOverlay = true,
                        tappedPoint = null,
                        trackedCenterX = customResult.box.centerX,
                        trackedCenterY = customResult.box.centerY,
                        trackedWidth = customResult.box.width,
                        trackedHeight = customResult.box.height
                    )
                }
            }
        )

        // Floating Ghost opacity + silhouette cutout bar
        GhostControlsBar(
            ghostState = ghostState,
            modifier = Modifier
                .offset(x = vfX, y = vfTop + 52.dp)
                .width(vfWidth),
            onOpacityChange = { ghostState = ghostState.copy(opacity = it) },
            onCutoutClick = {
                val bmp = ghostState.bitmap ?: return@GhostControlsBar
                ghostState = ghostState.copy(isCuttingOut = true)
                aiScope.launch {
                    val cut = VisionAdvisorClient.removeBackgroundForGhost(bmp)
                    ghostState = cut.fold(
                        onSuccess = { ghostState.copy(bitmap = it, isCuttingOut = false) },
                        onFailure = { ghostState.copy(isCuttingOut = false) }
                    )
                }
            },
            onReplaceClick = {
                launchGhostPicker()
            },
            onClearClick = {
                ghostState = GhostOverlayState()
            }
        )

        // Clean Framed-style viewfinder: AI controls now live cleanly in the black top/bottom bars!

        // Post-Capture AI Review, Before/After Compare & Polaroid EXIF Frame Dialog
        if (aiFramingState.showReviewDialog && capturedPhotos.isNotEmpty()) {
            val deviceLabel = remember {
                val m = android.os.Build.MODEL.orEmpty().trim()
                if (m.isNotBlank()) m else "TerasFrame"
            }
            AiPostCaptureReviewDialog(
                session = AiReviewSession(
                    beforeBitmap = beforeScanBitmap,
                    afterFile = capturedPhotos.firstOrNull(),
                    framing = aiFramingState.result,
                    activeLookName = lookDisplayName(viewModel, activeLookId),
                    cameraModel = deviceLabel
                ),
                onDismiss = {
                    aiFramingState = aiFramingState.copy(showReviewDialog = false)
                }
            )
        }

        // AI explanation dialog when tapping the circular (i) button
        if (aiFramingState.showInfoDialog) {
            var learningRefreshTick by remember { mutableStateOf(0) }
            val isIdDialog = AppLanguage.getCurrent(aiContext) == AppLanguage.INDONESIAN
            val learnedSummaryText = remember(learningRefreshTick, aiFramingState.result) {
                AiLearningMemory.getSummaryLabel(aiContext, isIdDialog)
            }
            AiInfoDialog(
                aiState = aiFramingState,
                levelState = levelState,
                learnedSummary = learnedSummaryText,
                onToggleAutoZoom = { enabled ->
                    aiFramingState = aiFramingState.copy(autoZoomEnabled = enabled)
                },
                onToggleSoundFx = { enabled ->
                    aiFramingState = aiFramingState.copy(soundFxEnabled = enabled)
                },
                onSelectAngle = { idx ->
                    val cur = aiFramingState.result ?: return@AiInfoDialog
                    val safeIdx = idx.coerceIn(0, cur.angles.lastIndex)
                    val updated = cur.copy(selectedAngleIndex = safeIdx)
                    aiFramingState = aiFramingState.copy(result = updated)
                    viewModel.setZoom(updated.suggestedZoom.coerceIn(1.25f, 5f))
                },
                onApplyLook = { lookId ->
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    runCatching { viewModel.setLook(lookId) }
                },
                onApplyExposure = { ev ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    runCatching { viewModel.setExposure(ev.coerceIn(-2.0f, 2.0f)) }
                },
                onUseReferenceAsGhost = { refBmp ->
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    ghostState = ghostState.copy(
                        bitmap = refBmp,
                        opacity = 0.38f,
                        scale = 1.0f,
                        offset = androidx.compose.ui.geometry.Offset.Zero,
                        showControls = true
                    )
                },
                onResetLearning = {
                    AiLearningMemory.reset(aiContext)
                    learningRefreshTick++
                },
                onReanalyze = triggerAiAnalyze,
                onDismiss = {
                    aiFramingState = aiFramingState.copy(showInfoDialog = false)
                }
            )
        }

        // Three-point settings menu button in the top-right corner of the viewfinder
        // Opens a full-screen Settings page; the actual page surface + back navigation
        // lives in SettingsScreen at the top of CameraUi() (sibling swap, not overlay).
        // Anchored to the viewfinder's top-right corner so it stays put inside
        // the corner even as the viewfinder recenters between the top inset
        // and the bottom deck.
        // Settings button moved cleanly into AiTopStatusBar in the black top header!

        // Transparent overlay for full-screen swipe when a slider panel is
        // open. Placed BEFORE the floating control surface so the panel
        // sits on top and its buttons (presets, close) receive touch events
        // first without interception. The overlay handles taps outside the
        // panel area and full-screen swipes over the viewfinder.
        if (showExpSlider || showTempSlider) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(showExpSlider, showTempSlider) {
                        awaitEachGesture {
                            val first = awaitPointerEvent(PointerEventPass.Main)
                            val down = first.changes.firstOrNull { it.changedToDown() && it.pressed }
                                    ?: return@awaitEachGesture
                            val track = TrackedPointer(
                                start = down.position,
                                // Read live (NOT the collected composition
                                // snapshot): pointerInput doesn't restart per
                                // tick, so the snapshot goes stale after the
                                // first set and every later comparison
                                // misfires. .value is always fresh and adds
                                // no composition subscription.
                                initialExposure = viewModel.exposure.value,
                                initialTemp = viewModel.temperature.value,
                                initialTint = viewModel.tint.value
                            )
                            var consumedByChild = false
                            do {
                                val event = awaitPointerEvent(PointerEventPass.Final)
                                val ch = event.changes.firstOrNull { it.id == down.id } ?: break
                                consumedByChild = consumedByChild || ch.isConsumed
                                if (!ch.isConsumed && ch.pressed) {
                                    val dx = ch.position.x - track.start.x
                                    val dy = ch.position.y - track.start.y

                                    if (showExpSlider && kotlin.math.abs(dx) > 10f) {
                                        track.moved = true
                                        val raw = track.initialExposure + (dx / size.width.toFloat()) * 6f
                                        val s = (kotlin.math.round(raw / 0.1f) * 0.1f).coerceIn(-3f, 3f)
                                        if (s != viewModel.exposure.value) {
                                            viewModel.setExposure(s)
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                        ch.consume()
                                    }

                                    if (showTempSlider && (kotlin.math.abs(dx) > 10f || kotlin.math.abs(dy) > 10f)) {
                                        track.moved = true
                                        val rt = track.initialTemp + (dx / size.width.toFloat()) * 4f
                                        val rti = track.initialTint - (dy / size.height.toFloat()) * 4f
                                        val st = (kotlin.math.round(rt / 0.1f) * 0.1f).coerceIn(-2f, 2f)
                                        val sti = (kotlin.math.round(rti / 0.1f) * 0.1f).coerceIn(-2f, 2f)
                                        if (st != viewModel.temperature.value || sti != viewModel.tint.value) {
                                            viewModel.setTemperature(st)
                                            viewModel.setTint(sti)
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                        ch.consume()
                                    }
                                }
                            } while (ch.pressed)

                            // Close on tap (no value adjusted)
                            if (!consumedByChild &&
                                track.initialExposure == viewModel.exposure.value &&
                                track.initialTemp == viewModel.temperature.value &&
                                track.initialTint == viewModel.tint.value
                            ) {
                                viewModel.closeSliders()
                            }
                        }
                    }
            )
        }

        // Floating Control Surface — the bubble and the color/exposure panels
        // share the same composable slot at the bottom of the viewfinder and
        // morph in place via AnimatedContent. Anchor the bottom edge of the
        // rendered content to (vfTop + vfHeight - spec offset) so the bubble
        // sits ~10dp above the viewfinder bottom edge per the Figma
        // `control-bubble` block (top 61.38%, bottom reserve 31.69%).
        // Framed-style sleek zoom pill inside bottom of viewfinder (or WB/EV pro slider when opened from •••)
        val morphDensity = LocalDensity.current
        val vfBottomPx = with(morphDensity) { (vfTop + vfHeight).roundToPx() }
        val hideZoomPillForAi = aiFramingState.stage in setOf(
            AiFlowStage.SCANNING,
            AiFlowStage.SELECT_SUBJECT,
            AiFlowStage.ALIGN_CAMERA,
            AiFlowStage.LOCKED,
            AiFlowStage.DRAW_YOUR_FRAME
        )
        Box(
            modifier = Modifier
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    layout(constraints.maxWidth, placeable.height) {
                        val centerX = (constraints.maxWidth - placeable.width) / 2
                        val marginPx = with(morphDensity) { 12.dp.roundToPx() }
                        val yPos = (vfBottomPx - placeable.height - marginPx).coerceAtLeast(0)
                        placeable.place(x = centerX, y = yPos)
                    }
                },
            contentAlignment = Alignment.BottomCenter
        ) {
            when {
                showTempSlider -> LiveColorPanel(viewModel = viewModel, hazeState = hazeState)
                showExpSlider -> LiveExposurePanel(viewModel = viewModel, hazeState = hazeState)
                !hideZoomPillForAi -> FramedZoomPillBar(
                    viewModel = viewModel,
                    selectedLensRole = selectedLensRole,
                    isFrontCamera = isFrontCamera,
                    hasUltraWide = viewModel.lensCatalogResult?.ultraWide != null,
                    controlAngle = animatedControlAngle,
                    onFlipCamera = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        viewModel.toggleCamera()
                    }
                )
            }
        }

        // 5. White flash overlay — scoped to the viewfinder rect so only the
        // captured frame flashes, not the whole screen chrome. Same geometry
        // (top-center, vfTop offset, vfWidth × vfHeight, 16dp corners) as the
        // viewfinder box itself.
        AnimatedVisibility(
            visible = flashFlashActive,
            enter = fadeIn(animationSpec = tween(75, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))),
            exit = fadeOut(animationSpec = tween(260, easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f))),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = vfTop)
                .width(vfWidth)
                .height(vfHeight)
                .clip(RoundedCornerShape(16.dp))
        ) {
            Box(modifier = Modifier.fillMaxSize().background(Color.White))
        }

        // 6. Bottom Deck Controls (two-row Dazz-cam style)
        val activeLookId by viewModel.activeLookId.collectAsState()
        val lookCatalog by viewModel.lookCatalog.collectAsState()
        val selfTimerMode by viewModel.selfTimerMode.collectAsState()

        // Rotation-safe pending delete lives in the ViewModel (a local
        // remember used to drop the dialog on rotation).
        val pendingDelete by viewModel.pendingDelete.collectAsState()

        // Lambda that executes the actual capture. `showFlashAnimation` is
        // false when the front screen flash already lit the scene, so the
        // small viewfinder burst does not flash twice. `beginCapture()` is
        // called immediately before the hardware call (NOT at the top of this
        // lambda) so a missing `captureDevice` or null `currentLens` doesn't
        // strand `captureInFlight` in the "pressed" state. `endCapture()` is
        // called in the JPEG `onCaptureError` branch to release the press if
        // CameraX reports a failure — the capture flow for the success path is
        // covered by `processAndSavePhoto`'s top, which calls `endCapture()`
        // the moment OnImageSavedCallback fires.
        val doCapture: (Boolean) -> Unit = { showFlashAnimation ->
            viewModel.playShutterSound()
            if (showFlashAnimation) flashFlashActive = true
            val currentLens = viewModel.getCurrentLensProfile()
            val nativeFocalForCrop = if (selectedLensRole == LensRole.PRIMARY)
                viewModel.lensCatalogResult?.primary?.equivFocalMm else null
            // Selfies always use CameraX JPEG. A RAW route here would open
            // the rear Camera2 device while the front camera is bound, so the
            // shot would never reach the gallery.
            if (rawModeEnabled && !isFrontCamera && currentLens != null) {
                viewModel.beginCapture()
                viewModel.captureAndSaveRaw(
                    context = context,
                    logicalCameraId = currentLens.logicalCameraId,
                    physicalCameraId = currentLens.physicalCameraId,
                    focalLengthMm = effectiveFocalLength,
                    boxWidthFraction = captureBoxFraction.floatValue,
                    screenWidth = totalWidth.value,
                    screenHeight = totalHeight.value,
                    captureLensNativeFocalMm = nativeFocalForCrop
                )
            } else {
                val captureDevice = activeImageCapture
                if (captureDevice != null) {
                    viewModel.beginCapture()
                    val hwCam = activeCamera
                    val desiredHwZoom = (effectiveFocalLength.toFloat() / (nativeFocalForCrop ?: 23f)).coerceAtLeast(1.0f)
                    val maxHwZoom = hwCam?.cameraInfo?.zoomState?.value?.maxZoomRatio ?: 1.0f
                    val appliedHwZoom = desiredHwZoom.coerceIn(1.0f, maxHwZoom.coerceAtLeast(1.0f))
                    val useHardwareZoom = !isFrontCamera &&
                        selectedLensRole == LensRole.PRIMARY &&
                        hwCam != null &&
                        desiredHwZoom > 1.06f &&
                        appliedHwZoom > 1.06f
                    val opticalTeleThreshold = hardwareProfile.opticalTeleZoomRatio
                    val engagesOpticalTele = opticalTeleThreshold != null && appliedHwZoom >= opticalTeleThreshold * 0.92f
                    val capturedBoxFrac = captureBoxFraction.floatValue
                    val capturedFocal = effectiveFocalLength
                    val capturedScreenW = totalWidth.value
                    val capturedScreenH = totalHeight.value
                    val capturedRot = viewModel.physicalRotation.value

                    val fireCapture: (Boolean) -> Unit = { hwZoomed ->
                        val wasAiAtShutter = aiFramingState.stage == AiFlowStage.LOCKED ||
                            aiFramingState.stage == AiFlowStage.ALIGN_CAMERA ||
                            aiFramingState.showBoxOverlay
                        val flashWillFire = screenFlashActive ||
                            flashMode == 1 ||
                            (flashMode == 0 && liveAmbientLuma < 0.32f)
                        val runNightHdrFusion = nightHdrFusionEnabled &&
                            !flashWillFire &&
                            liveAmbientLuma < 0.24f &&
                            !rawModeEnabled &&
                            !viewModel.doubleExposureActive.value
                        val runBestShotBurst = !runNightHdrFusion &&
                            !flashWillFire &&
                            wasAiAtShutter &&
                            aiBestShotEnabled &&
                            !rawModeEnabled &&
                            !viewModel.doubleExposureActive.value &&
                            hardwareProfile.totalRamGb >= 6
                        val finalizeCapturedFile: (java.io.File) -> Unit = { rawFile ->
                                val wasAiActive = aiFramingState.stage == AiFlowStage.LOCKED ||
                                    aiFramingState.stage == AiFlowStage.ALIGN_CAMERA ||
                                    aiFramingState.showBoxOverlay
                                // Zero-blink post-capture zoom-out: for AI Compose shots set isZoomingOutAfterAi=true
                                // synchronously BEFORE stage -> IDLE (eliminating any 1-frame white-box flash!).
                                // For manual ZoomBox hwZoomed shots, snap hardware zoom straight back to 1.0x
                                // underneath the 1.0x freeze-frame cover, wait ~110ms for 1.0x frames to settle,
                                // then lift the cover so the user sees ZERO unwanted zoom jump!
                                if (wasAiActive && currentHwZoomRef.floatValue > 1.01f) {
                                    isZoomingOutAfterAi = true
                                } else if (hwZoomed && !wasAiActive) {
                                    runCatching { hwCam?.cameraControl?.setZoomRatio(1.0f) }
                                    aiScope.launch {
                                        kotlinx.coroutines.delay(110L)
                                        manualZoomFreezeCover = null
                                    }
                                } else {
                                    manualZoomFreezeCover = null
                                }
                                viewModel.processAndSavePhoto(
                                    context = context,
                                    rawFile = rawFile,
                                    boxWidthFraction = capturedBoxFrac,
                                    screenWidth = capturedScreenW,
                                    screenHeight = capturedScreenH,
                                    captureFocalLength = capturedFocal,
                                    captureLensNativeFocalMm = nativeFocalForCrop,
                                    hardwareZoomApplied = hwZoomed,
                                    appliedHardwareZoomRatio = if (hwZoomed) appliedHwZoom else 1.0f
                                )
                                if (wasAiActive) {
                                    subjectTracker.reset()
                                    if (!isFrontCamera && selectedLensRole == LensRole.PRIMARY) {
                                        runCatching { viewModel.setZoom(1.0f) }
                                    }
                                    if (kotlin.math.abs(aiFramingState.result?.suggestedEv ?: 0f) >= 0.2f) {
                                        runCatching { viewModel.setExposure(0f) }
                                    }
                                    aiFramingState = aiFramingState.copy(
                                        stage = AiFlowStage.IDLE,
                                        showBoxOverlay = false,
                                        tappedPoint = null,
                                        trackedCenterX = null,
                                        trackedCenterY = null,
                                        trackedWidth = null,
                                        trackedHeight = null,
                                        autoShutterProgress = 0f,
                                        autoEvApplied = null
                                    )
                                }
                        }
                        val onCapErr: (androidx.camera.core.ImageCaptureException) -> Unit = { exc ->
                            if (hwZoomed) {
                                runCatching { hwCam?.cameraControl?.setZoomRatio(1.0f) }
                            }
                            manualZoomFreezeCover = null
                            Log.e("CameraActiveScreen", "Capture failed", exc)
                            viewModel.endCapture()
                        }
                        if (runNightHdrFusion) {
                            // On-Device Night / HDR 3-Frame Fusion (Mertens weighting, low-RAM row-streaming)
                            triggerImageCapture(
                                context = context,
                                imageCapture = captureDevice,
                                executor = mainExecutor,
                                targetRotation = capturedRot,
                                onCaptured = { f1 ->
                                    aiScope.launch {
                                        kotlinx.coroutines.delay(70L)
                                        triggerImageCapture(
                                            context = context,
                                            imageCapture = captureDevice,
                                            executor = mainExecutor,
                                            targetRotation = capturedRot,
                                            onCaptured = { f2 ->
                                                aiScope.launch {
                                                    kotlinx.coroutines.delay(70L)
                                                    triggerImageCapture(
                                                        context = context,
                                                        imageCapture = captureDevice,
                                                        executor = mainExecutor,
                                                        targetRotation = capturedRot,
                                                        onCaptured = { f3 ->
                                                            aiScope.launch {
                                                                val fused = withContext(Dispatchers.Default) {
                                                                    eu.indukto.zoombox.color.AiNightHdrFusion.fuseFramesAndClean(
                                                                        listOf(f1, f2, f3),
                                                                        hardwareProfile.totalRamGb
                                                                    )
                                                                }
                                                                finalizeCapturedFile(fused)
                                                            }
                                                        },
                                                        onCaptureError = { _ ->
                                                            aiScope.launch {
                                                                val fused2 = withContext(Dispatchers.Default) {
                                                                    eu.indukto.zoombox.color.AiNightHdrFusion.fuseFramesAndClean(
                                                                        listOf(f1, f2),
                                                                        hardwareProfile.totalRamGb
                                                                    )
                                                                }
                                                                finalizeCapturedFile(fused2)
                                                            }
                                                        }
                                                    )
                                                }
                                            },
                                            onCaptureError = { _ -> finalizeCapturedFile(f1) }
                                        )
                                    }
                                },
                                onCaptureError = onCapErr
                            )
                        } else if (runBestShotBurst) {
                            triggerImageCapture(
                                context = context,
                                imageCapture = captureDevice,
                                executor = mainExecutor,
                                targetRotation = capturedRot,
                                onCaptured = { frame1 ->
                                    aiScope.launch {
                                        kotlinx.coroutines.delay(95L)
                                        triggerImageCapture(
                                            context = context,
                                            imageCapture = captureDevice,
                                            executor = mainExecutor,
                                            targetRotation = capturedRot,
                                            onCaptured = { frame2 ->
                                                aiScope.launch {
                                                    val winner = withContext(Dispatchers.Default) {
                                                        AiBestShotSelector.pickSharpestAndClean(listOf(frame1, frame2))
                                                    }
                                                    finalizeCapturedFile(winner)
                                                }
                                            },
                                            onCaptureError = { _ -> finalizeCapturedFile(frame1) }
                                        )
                                    }
                                },
                                onCaptureError = onCapErr
                            )
                        } else {
                            triggerImageCapture(
                                context = context,
                                imageCapture = captureDevice,
                                executor = mainExecutor,
                                targetRotation = capturedRot,
                                onCaptured = finalizeCapturedFile,
                                onCaptureError = onCapErr
                            )
                        }
                    }

                    val isAiShotNow = aiFramingState.stage == AiFlowStage.LOCKED ||
                        aiFramingState.stage == AiFlowStage.ALIGN_CAMERA ||
                        aiFramingState.showBoxOverlay
                    if (useHardwareZoom) {
                        // Engage true hardware in-sensor zoom + multi-frame ISP HDR right at shutter press
                        // so 2x-5x shots capture FULL 12MP (4000x3000) hardware detail instead of a tiny 1MP crop!
                        // For manual ZoomBox shots, freeze the live 1.0x preview underneath the white ZoomBox
                        // so the viewfinder NEVER visibly zooms in/out while hardware capture runs silently.
                        aiScope.launch {
                            if (!isAiShotNow) {
                                val bmpSnapshot = runCatching { snapshotProviderRef.value?.invoke() }.getOrNull()
                                manualZoomFreezeCover = bmpSnapshot?.asImageBitmap()
                                if (manualZoomFreezeCover != null) {
                                    withFrameNanos { _: Long -> }
                                }
                            }
                            val zoomedOk = runCatching {
                                hwCam?.cameraControl?.setZoomRatio(appliedHwZoom)
                                true
                            }.getOrDefault(false)
                            if (zoomedOk) {
                                kotlinx.coroutines.delay(if (engagesOpticalTele) 240L else 160L)
                            }
                            fireCapture(zoomedOk)
                        }
                    } else {
                        fireCapture(false)
                    }
                }
            }
        }

        // Front screen flash: full white screen, a short AE settle, capture,
        // then hold the light while the sensor reads out. The rear camera and
        // front Off use the normal viewfinder burst only.
        val requestCapture: () -> Unit = capture@{
            if (screenFlashActive) return@capture
            val useScreenFlash = ScreenFlashPolicy.shouldUse(
                isFrontCamera = isFrontCamera,
                flashMode = flashMode,
                ambientLux = ambientLuxState.value
            )
            if (!useScreenFlash) {
                doCapture(true)
                return@capture
            }
            screenFlashActive = true
            coroutineScope.launch {
                val activity = context.findActivity()
                val oldBrightness = activity?.window?.attributes?.screenBrightness ?: -1f
                fun applyBrightness(value: Float) {
                    activity?.window?.let { window ->
                        window.attributes = window.attributes.apply { screenBrightness = value }
                    }
                }
                try {
                    runCatching { applyBrightness(1f) }
                    delay(SCREEN_FLASH_LEAD_MS.milliseconds)
                    doCapture(false)
                    delay(SCREEN_FLASH_HOLD_MS.milliseconds)
                } finally {
                    screenFlashActive = false
                    // -1 restores the system brightness.
                    runCatching { applyBrightness(oldBrightness) }
                }
            }
        }

        // ── Volume-button shutter ───────────────────────────────────────
        // The hardware volume keys fire the shutter while the camera is the
        // active surface — the single most-requested camera-app affordance
        // and pure muscle memory (same gesture as the system Camera app).
        // Consuming the events also stops the play/pause-style volume HUD
        // from popping over the viewfinder mid-shot.
        //
        // Only DOWN events trigger, matching the system camera so half-press
        // semantics could later hook KEYCODE_VOLUME_DOWN without a double
        // fire. Released/long-press repeats are ignored. Gated on the same
        // conditions as the on-screen shutter button (capture in flight,
        // countdown running, gallery open, settings open) so both entry
        // points can never disagree about when a shot is allowed.
        // `currentRequestCapture` is a rememberUpdatedState-stable read of the
        // latest capture lambda: the Interceptor's lambda is created once per
        // composition of the `View` — WITHOUT the stable reference it would
        // capture a stale `requestCapture` closure (and stale flash/RAW state).
        // ── Volume-button shutter wiring ────────────────────────────────
        // The interceptor lambda is registered on the Activity (see
        // MainActivity.installVolumeShutterDispatcher) and consults LIVE
        // state at key-time via rememberUpdatedState: a stale closure would
        // capture an old `requestCapture` (and stale flash/RAW mode). Gated on
        // the same conditions as the on-screen shutter button so both entry
        // points can never disagree about when a shot is allowed.
        val currentRequestCapture by rememberUpdatedState(requestCapture)
        DisposableEffect(Unit) {
            val activity = context as? MainActivity
            if (activity != null) {
                activity.installVolumeShutterDispatcher { _ ->
                    val cameraInteractive = selectedPhoto == null &&
                            !showExpSlider && !showTempSlider &&
                            timerCountdown < 0 && !screenFlashActive
                    if (cameraInteractive && !captureInFlight) {
                        currentRequestCapture()
                    }
                    true // Consume volume keys while the camera is foreground.
                }
            }
            onDispose { activity?.uninstallVolumeShutterDispatcher() }
        }

        // Bottom-deck Column anchored to the bottom of the screen, full width,
        // opaque black background + 40 dp bottom padding for the gesture area.
        // navigationBarsPadding comes first so the deck clears the 3-button
        // bar and the gesture pill on edge-to-edge devices (API 35+ enforces
        // edge-to-edge); it is a no-op where insets are zero.
        // Spec `bottom-deck`: top 72.77%; `deck-surface` top 78.4% (both black).
        // Smart Auto-Shutter: when AI is LOCKED, Auto-Shutter is ON, and hand is steady for ~900ms,
        // animate a clean progress arc around the shutter button and capture automatically once!
        var autoShutterFiredForResult by remember(aiFramingState.result, aiFramingState.stage) {
            mutableStateOf(false)
        }
        androidx.compose.runtime.LaunchedEffect(
            aiFramingState.stage,
            aiFramingState.autoShutterEnabled,
            aiFramingState.result?.selectedAngleIndex,
            levelState.isHandSteady,
            captureInFlight,
            timerCountdown,
            screenFlashActive
        ) {
            if (aiFramingState.stage == AiFlowStage.LOCKED &&
                aiFramingState.autoShutterEnabled &&
                !autoShutterFiredForResult &&
                levelState.isHandSteady &&
                !captureInFlight &&
                timerCountdown < 0 &&
                !screenFlashActive
            ) {
                // 1. Wait until the AI zoom animation fully reaches its target focal length (max 1.2s)
                val targetZoom = (aiFramingState.result?.activeAngle?.zoom ?: viewModel.digitalZoomRatio.value)
                    .coerceIn(1.0f, 8.0f)
                var waitedMs = 0L
                while (waitedMs < 1200L) {
                    val liveZoom = viewModel.digitalZoomRatio.value
                    if (kotlin.math.abs(liveZoom - targetZoom) <= 0.08f && waitedMs >= 420L) break
                    kotlinx.coroutines.delay(40L)
                    waitedMs += 40L
                }
                // 2. Allow camera AF/AE & LOCKED card reveal to settle, then verify Peak Moment (no passerby crossing)
                kotlinx.coroutines.delay(450L)
                val isIdMom = AppLanguage.getCurrent(aiContext) == AppLanguage.INDONESIAN
                var momentWaitMs = 0L
                while (momentWaitMs < 2400L) {
                    val mSnap = snapshotProviderRef.value?.invoke()
                    if (mSnap != null) {
                        val mStat = withContext(Dispatchers.Default) {
                            momentAnticipator.evaluateFrame(mSnap, latestLevelForMotion.isHandSteady, isIdMom)
                        }
                        aiFramingState = aiFramingState.copy(momentStatus = mStat)
                        if (mStat.isPeakMoment) break
                    }
                    kotlinx.coroutines.delay(140L)
                    momentWaitMs += 140L
                }
                // 3. Smooth 1.0s circular countdown arc around shutter button
                val steps = 20
                for (step in 1..steps) {
                    kotlinx.coroutines.delay(50L)
                    aiFramingState = aiFramingState.copy(autoShutterProgress = step.toFloat() / steps.toFloat())
                }
                autoShutterFiredForResult = true
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                aiFramingState = aiFramingState.copy(autoShutterProgress = 0f)
                requestCapture()
            } else if (aiFramingState.autoShutterProgress > 0f) {
                aiFramingState = aiFramingState.copy(autoShutterProgress = 0f)
            }
        }

        // ── Framed-Style Serene Minimalist Bottom Deck ─────────────────────────────
        // Anchors directly below the viewfinder so tall 20:9 screens never show an awkward empty black void,
        // keeping the hint text close to the viewfinder and lifting controls into the natural thumb zone.
        val deckSpaceBelowVf = (totalHeight - (vfTop + vfHeight)).coerceAtLeast(190.dp)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(deckSpaceBelowVf)
                .background(Color.Black)
                .navigationBarsPadding()
                .padding(top = 12.dp, bottom = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceEvenly
        ) {
            // Optional Pose Selector Strip (only visible when user taps Pose icon)
            if (aiFramingState.showPoseStrip) {
                AiPoseSelectorStrip(
                    activePoseIndex = aiFramingState.activePoseIndex,
                    isIndonesian = AppLanguage.getCurrent(aiContext) == AppLanguage.INDONESIAN,
                    onSelectPose = { idx ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        aiFramingState = aiFramingState.copy(activePoseIndex = idx)
                    },
                    onClose = {
                        aiFramingState = aiFramingState.copy(showPoseStrip = false)
                    }
                )
            }

            // 1. Subtle micro hint line (Framed style)
            val isIdHint = AppLanguage.getCurrent(aiContext) == AppLanguage.INDONESIAN
            val (hintText, hintColor) = when (aiFramingState.stage) {
                AiFlowStage.SCANNING -> (if (isIdHint) "Menganalisis adegan..." else "Finding your shot...") to Color(0xFFFFD60A)
                AiFlowStage.ALIGN_CAMERA -> (if (isIdHint) "Arahkan + ke dalam kotak kuning" else "Move + into the yellow frame") to Color(0xFFFFD60A)
                AiFlowStage.LOCKED -> (if (isIdHint) "Bidikan siap — jepret sekarang" else "Shot framed — ready to capture") to Color(0xFF34C759)
                AiFlowStage.DRAW_YOUR_FRAME -> (if (isIdHint) "Tarik kotak pada objek di layar" else "Draw a frame around your subject") to Color(0xFFFFD60A)
                AiFlowStage.PICK_SUBJECT -> (if (isIdHint) "Ketuk objek yang ingin difoto" else "Tap the subject to frame") to Color(0xFFFFD60A)
                else -> (if (isIdHint) "Ketuk ✨ untuk bidikan AI" else "Tap ✨ to scan a new scene") to Color.White.copy(alpha = 0.56f)
            }
            Text(
                text = hintText,
                color = hintColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )

            // 2. Thumb-Zone Ergonomic Utility Row:
            //    Left: Auto Jepret | Center Capsule: [Timer • Pose • Your Frame] | Right: Pilih Objek
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 34.dp),
                contentAlignment = Alignment.Center
            ) {
                // Far Left (above Gallery): Auto Jepret quick toggle
                val autoOn = aiFramingState.autoShutterEnabled
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(if (autoOn) Color(0xFFFFD60A).copy(alpha = 0.18f) else Color(0xFF161619))
                        .border(
                            width = 1.dp,
                            color = if (autoOn) Color(0xFFFFD60A).copy(alpha = 0.55f) else Color.White.copy(alpha = 0.12f),
                            shape = CircleShape
                        )
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            aiFramingState = aiFramingState.copy(
                                autoShutterEnabled = !aiFramingState.autoShutterEnabled,
                                autoShutterProgress = 0f
                            )
                        }
                        .testTag("auto_shutter_quick_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bolt,
                        contentDescription = "Auto Jepret",
                        tint = if (autoOn) Color(0xFFFFD60A) else Color.White.copy(alpha = 0.86f),
                        modifier = Modifier.size(20.dp).rotate(animatedControlAngle)
                    )
                }

                // Center Capsule (above Shutter): Timer + Pose + Your Frame
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color(0xFF161619))
                        .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(22.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Timer
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(if (selfTimerMode != 0) Color(0xFFFFD60A).copy(alpha = 0.18f) else Color.Transparent)
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                viewModel.cycleSelfTimer()
                            }
                            .testTag("self_timer_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        if (selfTimerMode == 0) {
                            Icon(
                                imageVector = Icons.Rounded.Timer,
                                contentDescription = stringResource(R.string.timer_off_label),
                                tint = Color.White.copy(alpha = 0.86f),
                                modifier = Modifier.size(19.dp).rotate(animatedControlAngle)
                            )
                        } else {
                            Text(
                                text = "${selfTimerMode}s",
                                color = Color(0xFFFFD60A),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // Pose Guide
                    val poseActive = aiFramingState.showPoseStrip || aiFramingState.activePoseIndex >= 0
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(if (poseActive) Color(0xFFFFD60A).copy(alpha = 0.18f) else Color.Transparent)
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                val opening = !aiFramingState.showPoseStrip
                                aiFramingState = aiFramingState.copy(
                                    showPoseStrip = opening,
                                    activePoseIndex = if (opening && aiFramingState.activePoseIndex < 0) {
                                        if (isFrontCamera) 10 else 0
                                    } else aiFramingState.activePoseIndex
                                )
                            }
                            .testTag("pose_guide_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AccessibilityNew,
                            contentDescription = "Pose",
                            tint = if (poseActive) Color(0xFFFFD60A) else Color.White.copy(alpha = 0.86f),
                            modifier = Modifier.size(20.dp).rotate(animatedControlAngle)
                        )
                    }

                    // Your Frame (draw custom frame)
                    val yourFrameActive = aiFramingState.stage == AiFlowStage.DRAW_YOUR_FRAME
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(if (yourFrameActive) Color(0xFFFFD60A).copy(alpha = 0.18f) else Color.Transparent)
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                val nextStage = if (yourFrameActive) AiFlowStage.IDLE else AiFlowStage.DRAW_YOUR_FRAME
                                aiFramingState = aiFramingState.copy(stage = nextStage, showPoseStrip = false)
                            }
                            .testTag("your_frame_quick_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CropFree,
                            contentDescription = "Your Frame",
                            tint = if (yourFrameActive) Color(0xFFFFD60A) else Color.White.copy(alpha = 0.86f),
                            modifier = Modifier.size(19.dp).rotate(animatedControlAngle)
                        )
                    }
                }

                // Far Right (above ✨ AI): Pilih Objek quick toggle
                val pickActive = aiFramingState.stage == AiFlowStage.PICK_SUBJECT
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(if (pickActive) Color(0xFFFFD60A).copy(alpha = 0.18f) else Color(0xFF161619))
                        .border(
                            width = 1.dp,
                            color = if (pickActive) Color(0xFFFFD60A).copy(alpha = 0.55f) else Color.White.copy(alpha = 0.12f),
                            shape = CircleShape
                        )
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            val nextStage = if (pickActive) AiFlowStage.IDLE else AiFlowStage.PICK_SUBJECT
                            aiFramingState = aiFramingState.copy(stage = nextStage, showPoseStrip = false)
                        }
                        .testTag("pick_subject_quick_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CenterFocusStrong,
                        contentDescription = "Pilih Objek",
                        tint = if (pickActive) Color(0xFFFFD60A) else Color.White.copy(alpha = 0.86f),
                        modifier = Modifier.size(20.dp).rotate(animatedControlAngle)
                    )
                }
            }

            // 3. Spacious Primary Row: Gallery (left), White Double-Ring Shutter (center), Gold ✨ AI (right)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                // Left: Clean rounded-square Gallery thumbnail
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .size(50.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF18181B))
                        .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(12.dp))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            if (capturedPhotos.isNotEmpty()) viewModel.setSelectedPhoto(capturedPhotos.first())
                        }
                        .testTag("gallery_button"),
                    contentAlignment = Alignment.Center
                ) {
                    if (capturedPhotos.isNotEmpty()) {
                        Image(
                            painter = rememberAsyncImagePainter(model = capturedPhotos.first()),
                            contentDescription = stringResource(R.string.last_photo_label),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .rotate(animatedControlAngle)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.PhotoLibrary,
                            contentDescription = stringResource(R.string.no_photos_label),
                            tint = Color.White.copy(alpha = 0.45f),
                            modifier = Modifier.size(21.dp).rotate(animatedControlAngle)
                        )
                    }
                }

                // Center: Iconic Pure-White Double-Ring Shutter (turns warm gold on AI Lock)
                val isAiLockedShutter = aiFramingState.stage == AiFlowStage.LOCKED && aiFramingState.showBoxOverlay
                val shutterRingColor by animateColorAsState(
                    targetValue = if (isAiLockedShutter) Color(0xFFFFD60A) else Color.White,
                    animationSpec = tween(durationMillis = 240),
                    label = "shutter_ring_color"
                )
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .background(Color.Black, CircleShape)
                        .border(if (isAiLockedShutter) 4.dp else 3.5.dp, shutterRingColor, CircleShape)
                        .padding(5.dp)
                        .testTag("shutter_button")
                        .clickable(enabled = !captureInFlight && timerCountdown < 0 && !screenFlashActive) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            if (selfTimerMode == 0) {
                                requestCapture()
                            } else {
                                coroutineScope.launch {
                                    try {
                                        timerCountdown = selfTimerMode
                                        repeat(selfTimerMode) {
                                            kotlinx.coroutines.delay(1000.milliseconds)
                                            timerCountdown--
                                        }
                                        requestCapture()
                                    } finally {
                                        timerCountdown = -1
                                    }
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    val s by animateFloatAsState(
                        targetValue = if (captureInFlight) 0.84f else 1.0f,
                        animationSpec = tween(durationMillis = 200, easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)),
                        label = "shutter_scale"
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .scale(s)
                            .background(
                                if (isAiLockedShutter) Color(0xFFFFD60A) else Color.White,
                                CircleShape
                            )
                    )
                    if (aiFramingState.autoShutterProgress > 0f) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawArc(
                                color = Color(0xFF111111),
                                startAngle = -90f,
                                sweepAngle = 360f * aiFramingState.autoShutterProgress.coerceIn(0f, 1f),
                                useCenter = false,
                                style = androidx.compose.ui.graphics.drawscope.Stroke(
                                    width = 3.5.dp.toPx(),
                                    cap = androidx.compose.ui.graphics.StrokeCap.Round
                                )
                            )
                        }
                    }
                }

                // Right: Iconic Framed Golden ✨ AI Button (switches to clean ✕ exit while AI is active)
                val isAiActiveBtn = aiFramingState.stage != AiFlowStage.IDLE
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(
                            if (isAiActiveBtn) Color(0xFF1F1F23) else Color(0xFF282008)
                        )
                        .border(
                            width = 1.2.dp,
                            color = if (isAiActiveBtn) Color.White.copy(alpha = 0.22f) else Color(0xFFFFD60A).copy(alpha = 0.45f),
                            shape = CircleShape
                        )
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            if (isAiActiveBtn) {
                                aiFramingState = aiFramingState.copy(
                                    stage = AiFlowStage.IDLE,
                                    result = null,
                                    showBoxOverlay = false,
                                    trackedCenterX = null,
                                    trackedCenterY = null,
                                    autoShutterProgress = 0f
                                )
                                if (!isFrontCamera && selectedLensRole == LensRole.PRIMARY) {
                                    runCatching { viewModel.setZoom(1.0f) }
                                }
                            } else {
                                triggerAiAnalyze()
                            }
                        }
                        .testTag("ai_sparkle_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isAiActiveBtn) Icons.Rounded.Close else Icons.Rounded.AutoAwesome,
                        contentDescription = if (isAiActiveBtn) "Keluar AI" else "AI Frame",
                        tint = if (isAiActiveBtn) Color.White else Color(0xFFFFD60A),
                        modifier = Modifier.size(24.dp).rotate(animatedControlAngle)
                    )
                }
            }
        }

        // ── Frosted Dark-Glass "•••" Feature Hub Bottom Sheet (Fitur & Pro) ────────
        if (showFeatureHubSheet) {
            val isIdHub = AppLanguage.getCurrent(aiContext) == AppLanguage.INDONESIAN
            ModalBottomSheet(
                onDismissRequest = { showFeatureHubSheet = false },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = Color(0xFF151518).copy(alpha = 0.96f),
                contentColor = Color.White
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 8.dp)
                        .padding(bottom = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = if (isIdHub) "Fitur & Pro" else "Features & Pro",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )

                    // Section 1: ALAT AI TAMBAHAN (fitur utama sudah ada langsung di jangkauan ibu jari)
                    Text(
                        text = if (isIdHub) "ALAT AI" else "AI TOOLS",
                        color = Color.White.copy(alpha = 0.48f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.sp
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            FeatureHubTile(
                                label = "Ghost",
                                icon = Icons.Rounded.Layers,
                                active = ghostState.bitmap != null,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    showFeatureHubSheet = false
                                    if (ghostState.bitmap != null) {
                                        ghostState = ghostState.copy(showControls = !ghostState.showControls)
                                    } else {
                                        launchGhostPicker()
                                    }
                                }
                            )
                            FeatureHubTile(
                                label = if (isIdHub) "Review AI" else "AI Review",
                                icon = Icons.Rounded.RateReview,
                                active = false,
                                enabled = capturedPhotos.isNotEmpty(),
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    showFeatureHubSheet = false
                                    aiFramingState = aiFramingState.copy(showReviewDialog = true)
                                }
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            FeatureHubTile(
                                label = if (isIdHub) "Info AI" else "AI Info",
                                icon = Icons.Rounded.Info,
                                active = false,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    showFeatureHubSheet = false
                                    aiFramingState = aiFramingState.copy(showInfoDialog = true)
                                }
                            )
                            val intentText = if (isIdHub) "Mode: ${aiFramingState.intent.labelId}" else "Mode: ${aiFramingState.intent.labelEn}"
                            FeatureHubTile(
                                label = intentText,
                                icon = Icons.Rounded.Tune,
                                active = aiFramingState.intent != AiCompositionIntent.AUTO,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    val next = when (aiFramingState.intent) {
                                        AiCompositionIntent.AUTO -> AiCompositionIntent.PERSON
                                        AiCompositionIntent.PERSON -> AiCompositionIntent.BACKGROUND
                                        AiCompositionIntent.BACKGROUND -> AiCompositionIntent.AUTO
                                    }
                                    aiFramingState = aiFramingState.copy(intent = next)
                                }
                            )
                        }
                    }

                    // Section 2: KAMERA PRO
                    Text(
                        text = if (isIdHub) "KAMERA PRO" else "PRO CAMERA",
                        color = Color.White.copy(alpha = 0.48f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.sp
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            FeatureHubTile(
                                label = if (isIdHub) "Suhu WB" else "White Balance",
                                icon = Icons.Rounded.Thermostat,
                                active = showTempSlider,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    showFeatureHubSheet = false
                                    viewModel.toggleTemperatureSlider()
                                }
                            )
                            FeatureHubTile(
                                label = if (isIdHub) "Eksposur EV" else "Exposure EV",
                                icon = Icons.Rounded.WbSunny,
                                active = showExpSlider,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    showFeatureHubSheet = false
                                    viewModel.toggleExposureSlider()
                                }
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            AiDirectorPreset.entries.forEach { preset ->
                                val sel = aiFramingState.directorPreset == preset
                                Box(
                                    modifier = Modifier
                                        .height(30.dp)
                                        .clip(RoundedCornerShape(15.dp))
                                        .background(if (sel) Color(0xFFEAB308) else Color(0xFF1F222A))
                                        .border(
                                            1.dp,
                                            if (sel) Color(0xFFFDE047) else Color.White.copy(alpha = 0.16f),
                                            RoundedCornerShape(15.dp)
                                        )
                                        .clickable {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            aiFramingState = aiFramingState.copy(directorPreset = preset)
                                        }
                                        .padding(horizontal = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (isIdHub) preset.labelId else preset.labelEn,
                                        color = if (sel) Color(0xFF141106) else Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            FeatureHubTile(
                                label = "AI Live Scout",
                                icon = Icons.Rounded.AutoAwesome,
                                active = aiFramingState.liveScoutEnabled,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    val next = !aiFramingState.liveScoutEnabled
                                    aiFramingState = aiFramingState.copy(
                                        liveScoutEnabled = next,
                                        scoutCandidate = if (next) aiFramingState.scoutCandidate else null
                                    )
                                }
                            )
                            FeatureHubTile(
                                label = if (isIdHub) {
                                    "Filter: ${aiFramingState.autoFilterMode.labelId}"
                                } else {
                                    "Filter: ${aiFramingState.autoFilterMode.labelEn}"
                                },
                                icon = Icons.Rounded.AutoAwesome,
                                active = aiFramingState.autoFilterMode != AutoFilterMode.OFF,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    val nextMode = viewModel.cycleAutoFilterMode()
                                    aiFramingState = aiFramingState.copy(autoFilterMode = nextMode)
                                }
                            )
                            FeatureHubTile(
                                label = if (isIdHub) "Pengaturan" else "Settings",
                                icon = Icons.Rounded.Settings,
                                active = false,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    showFeatureHubSheet = false
                                    onOpenSettings()
                                }
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            FeatureHubTile(
                                label = "3D LUT DNA",
                                icon = Icons.Rounded.AutoAwesome,
                                active = false,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    showFeatureHubSheet = false
                                    colorDnaPickerLauncher.launch("image/*")
                                }
                            )
                            FeatureHubTile(
                                label = "Clutter Radar",
                                icon = Icons.Rounded.AutoAwesome,
                                active = aiFramingState.clutterRadarEnabled,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    val next = !aiFramingState.clutterRadarEnabled
                                    aiFramingState = aiFramingState.copy(
                                        clutterRadarEnabled = next,
                                        clutterAlert = if (next) aiFramingState.clutterAlert else eu.indukto.zoombox.ai.AiClutterAlert()
                                    )
                                }
                            )
                            FeatureHubTile(
                                label = "Night Fusion",
                                icon = Icons.Rounded.AutoAwesome,
                                active = nightHdrFusionEnabled,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.toggleNightHdrFusion()
                                }
                            )
                        }
                    }
                }
            }
        }

        // Front screen flash overlay. It covers the camera chrome but sits
        // below the sheet, dialogs and look editor. The tap sink stops the
        // white cover from pressing controls underneath.
        if (screenFlashActive) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.White)
                    .pointerInput(Unit) { detectTapGestures { } }
                    .testTag("front_screen_flash")
            )
        }

        // Preset Picker Bottom Sheet — 3-column liquid-glass grid.
        // Tap applies instantly and closes; the active style carries a
        // white top-left-lit rim + check badge. No scroll bookkeeping:
        // the whole catalog fits in a short scrollable grid.
        if (showPresetPicker) {
            ModalBottomSheet(
                onDismissRequest = { showPresetPicker = false },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = Color(0xFF141416).copy(alpha = 0.94f),
                contentColor = Color.White
            ) {
                FilmLooksPickerSheet(
                    looks = lookCatalog,
                    activeLookId = activeLookId,
                    onSelectLook = { lookId ->
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        if (aiFramingState.autoFilterMode == AutoFilterMode.ALWAYS_ON) {
                            viewModel.setAutoFilterMode(AutoFilterMode.OFF)
                            aiFramingState = aiFramingState.copy(autoFilterMode = AutoFilterMode.OFF)
                        }
                        viewModel.setLook(lookId)
                        showPresetPicker = false
                    },
                    // Both editor entries close the sheet before changing state:
                    // the deck renders on the camera screen, and leaving the
                    // sheet up would park its scrim over the deck it just
                    // opened. beginLookDraft(null) starts blank; a look id
                    // opens that look in place under its own id.
                    onNewLook = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        showPresetPicker = false
                        viewModel.beginLookDraft(null)
                    },
                    onEditLook = { lookId ->
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        showPresetPicker = false
                        viewModel.beginLookDraft(lookId)
                    }
                )
            }
        }

        // Delete confirmation dialog. Intercepted before the PhotoViewerOverlay
        // callback reaches viewModel.deletePhoto() so an accidental tap on the
        // trash icon doesn't nuke the file. The dialog lives at this scope
        // (above the photo viewer) so back-press / scrim tap dismisses the
        // dialog first, not the viewer underneath.
        pendingDelete?.let { fileToDelete ->
            AlertDialog(
                onDismissRequest = { viewModel.cancelDelete() },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = null,
                            tint = Color(0xFFEF4444),
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            stringResource(R.string.delete_photo_title),
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                    }
                },
                text = {
                    Text(
                        stringResource(R.string.delete_photo_message),
                        color = Color(0xFF9CA3AF),
                        fontSize = 14.sp
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            // Order matters: kick off the (async, IO-bound) delete
                            // first, then close the dialog. Flipping these two
                            // would dismiss the dialog before the file is gone
                            // and leave the user wondering if the tap registered.
                            // Bytes are staged for undo inside the ViewModel.
                            viewModel.confirmDelete(context, fileToDelete)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFEF4444),
                            contentColor = Color.White
                        ),
                        modifier = Modifier.testTag("confirm_delete_button")
                    ) {
                        Text(stringResource(R.string.delete), fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { viewModel.cancelDelete() }) {
                        Text(stringResource(R.string.cancel), color = Color.White)
                    }
                },
                containerColor = Color(0xFF1E1E1E),
                tonalElevation = 0.dp
            )
        }


        // 6b. Look editor deck. Rendered after the control deck so it floats
        // above it, and outside the viewfinder so the live grade stays visible
        // while the sliders move. It renders nothing while no draft is open.
        // Full-size so its scrim catches taps outside the deck to close it.
        LookEditorPanelHost(
            viewModel = viewModel,
            modifier = Modifier.fillMaxSize()
        )

        // 7. Photo Viewer Overlay
        AnimatedVisibility(
            visible = selectedPhoto != null,
            enter = fadeIn(tween(380, easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f))) +
                slideInVertically(tween(440, easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)), initialOffsetY = { it }),
            exit = fadeOut(tween(300, easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f))) +
                slideOutVertically(tween(340, easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)), targetOffsetY = { it })
        ) {
            val activePhoto = selectedPhoto
            if (activePhoto != null) {
                PhotoViewerOverlay(
                    initialPhotoIndex = capturedPhotos.indexOf(activePhoto).coerceAtLeast(0),
                    allPhotos = capturedPhotos,
                    viewModel = viewModel,
                    onClose = { viewModel.setSelectedPhoto(null) },
                    onDelete = { file -> viewModel.requestDelete(file) },
                    onSelectPhoto = { viewModel.setSelectedPhoto(it) }
                )
            }
        }
    }
}

/**
 * The film-look picker's body: the grid you pick a grade from, plus the tiles
 * that start or reopen an edit.
 *
 * It is the whole look surface now: the manager page it used to hand off to is
 * gone, because this grid already lists every look and the editor deck already
 * owns deleting one.
 *
 * Creating and editing live here, not in Settings, because this is the only
 * screen where the looks themselves are on display; a Settings row made users
 * leave the thing they were choosing between to go edit one. The full-width
 * button below the grid reopens the active look in place — bundled edits save
 * as a user override shadowing the shipped grade, and the editor offers
 * a restore-to-original instead of a delete — and the
 * create tile closes the grid.
 *
 * Separate from the [ModalBottomSheet] that hosts it — and reports taps instead
 * of applying them — so the grid, the active-look rim and the edit targets can
 * be driven headlessly, with no camera session behind them.
 */
@Composable
internal fun FilmLooksPickerSheet(
    looks: List<LookEntry>,
    activeLookId: String,
    onSelectLook: (String) -> Unit,
    onNewLook: () -> Unit,
    onEditLook: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(R.string.film_style),
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            letterSpacing = (-0.5).sp,
            modifier = Modifier.padding(bottom = 2.dp)
        )
        Text(
            text = stringResource(R.string.film_style_count, looks.size),
            color = Color.White.copy(alpha = 0.55f),
            fontSize = 13.sp,
            modifier = Modifier.padding(bottom = 12.dp)
        )
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier
                .fillMaxWidth()
                // Capped so the sheet never covers the whole viewfinder. With
                // sixteen tiles (fifteen looks + the create tile) the grid
                // scrolls, and the cap is what keeps that scroll inside a band
                // the live preview stays visible above.
                .heightIn(max = 430.dp)
                .testTag("film_style_grid"),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(looks, key = { it.id }) { look ->
                val selected = look.id == activeLookId
                val base = filmPresetColor(look.id)
                val dark = Color(
                    red = base.red * 0.45f,
                    green = base.green * 0.45f,
                    blue = base.blue * 0.45f
                )
                Box(
                    modifier = Modifier
                        .aspectRatio(0.86f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    base,
                                    dark
                                ),
                                start = Offset.Zero,
                                end = Offset.Infinite
                            ),
                            shape = RoundedCornerShape(16.dp)
                        )
                        .border(
                            if (selected) 2.dp else 1.dp,
                            if (selected) SolidColor(Color.White)
                            else deckGlassBorder(),
                            RoundedCornerShape(16.dp)
                        )
                        .clickable { onSelectLook(look.id) }
                        .testTag("film_style_card_${look.id}"),
                    contentAlignment = Alignment.BottomStart
                ) {
                    // Bottom scrim so the name stays legible on
                    // the lightest styles (Golden, Sunlit Spill, …).
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        Color.Black.copy(alpha = 0.45f)
                                    )
                                )
                            )
                    )
                    if (selected) {
                        // Top-start: non-interactive, so it stays clear of the
                        // tile tap that applies the look.
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(6.dp)
                                .size(22.dp)
                                .background(Color.White, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = Color.Black,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                    // The silhouette sits straight on the tile gradient — no plate, no
                    // swatch wash. It is an illustration with its own palette,
                    // and the camera reads at a glance without a backing
                    // rectangle competing with it. Top-centred so the bottom
                    // scrim keeps the name legible where it already was.
                    Image(
                        painter = painterResource(filmPresetIcon(look.id)),
                        contentDescription = null,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 12.dp)
                            .size(64.dp)
                    )
                    // Tiles only apply looks now: editing lives in the
                    // full-width button below the grid, so no tile carries a
                    // second tap target in its corner that a thumb can miss.
                    Text(
                        text = look.displayName,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                        maxLines = 2,
                        lineHeight = 16.sp,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            // The create tile closes the grid rather than leading it: the
            // catalog keeps the order it ships in, and "add" reads as the step
            // after the last look. It is reached by scrolling, which is the
            // price of not shifting every existing tile one cell along.
            item(key = "new_look_tile") {
                Box(
                    modifier = Modifier
                        .aspectRatio(0.86f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White.copy(alpha = 0.07f))
                        .border(1.dp, deckGlassBorder(), RoundedCornerShape(16.dp))
                        .clickable { onNewLook() }
                        .testTag("film_style_card_new"),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .background(Color.White.copy(alpha = 0.14f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.film_style_new),
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
        // The one way into the editor: a thumb-sized full-width row, 54dp
        // tall and far from any tile that would apply a look instead.
        val activeLook = looks.firstOrNull { it.id == activeLookId }
        if (activeLook != null) {
            Button(
                onClick = { onEditLook(activeLook.id) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.White.copy(alpha = 0.12f),
                    contentColor = Color.White
                ),
                contentPadding = PaddingValues(horizontal = 20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp)
                    .height(54.dp)
                    .testTag("film_style_edit_active")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(
                        R.string.film_style_edit_desc,
                        activeLook.displayName
                    ),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
fun PhotoViewerOverlay(
    initialPhotoIndex: Int,
    allPhotos: List<File>,
    viewModel: CameraViewModel,
    onClose: () -> Unit,
    onDelete: (File) -> Unit,
    onSelectPhoto: (File) -> Unit
) {
    // Redesigned gallery lives in GalleryScreen.kt (counter/date header,
    // EXIF chip, pinch-zoom + swipe-dismiss, grid overview, multi-select,
    // MIME-correct share, undo). The legacy callbacks are kept so existing
    // call sites keep compiling; delete + selection route through the
    // ViewModel inside GalleryViewer now.
    GalleryViewer(
        photos = allPhotos,
        initialIndex = initialPhotoIndex,
        viewModel = viewModel,
        onClose = onClose
    )
}


@Composable
private fun FramedZoomPillBar(
    viewModel: CameraViewModel,
    selectedLensRole: LensRole,
    isFrontCamera: Boolean,
    hasUltraWide: Boolean,
    controlAngle: Float,
    onFlipCamera: () -> Unit
) {
    val zoomRatio by viewModel.digitalZoomRatio.collectAsState()
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(22.dp))
            .background(Color.Black.copy(alpha = 0.56f))
            .border(0.8.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(22.dp))
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        if (!isFrontCamera) {
            if (hasUltraWide) {
                val isUw = selectedLensRole == LensRole.ULTRA_WIDE
                FramedZoomChip(
                    label = ".5x",
                    selected = isUw,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.selectLensRole(LensRole.ULTRA_WIDE, 1.0f)
                    }
                )
            }
            val stops = listOf(1.0f to "1x", 2.0f to "2x", 3.0f to "3x", 5.0f to "5x")
            val closestStop = stops.minByOrNull { kotlin.math.abs(it.first - zoomRatio) }?.first ?: 1.0f
            stops.forEach { (ratio, label) ->
                val isSelected = selectedLensRole == LensRole.PRIMARY && closestStop == ratio
                FramedZoomChip(
                    label = label,
                    selected = isSelected,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.selectLensRole(LensRole.PRIMARY, ratio)
                    }
                )
            }
            Box(
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .width(1.dp)
                    .height(16.dp)
                    .background(Color.White.copy(alpha = 0.18f))
            )
        }
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .clickable(onClick = onFlipCamera)
                .testTag("camera_flip_button"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.FlipCameraAndroid,
                contentDescription = stringResource(R.string.flip_camera_label),
                tint = Color.White.copy(alpha = 0.90f),
                modifier = Modifier.size(16.dp).rotate(controlAngle)
            )
        }
    }
}

@Composable
private fun FramedZoomChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) Color(0xFFFFD60A).copy(alpha = 0.18f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) Color(0xFFFFD60A) else Color.White.copy(alpha = 0.80f),
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
private fun FeatureHubTile(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    active: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val bg = when {
        !enabled -> Color(0xFF1B1B1F).copy(alpha = 0.55f)
        active -> Color(0xFFFFD60A).copy(alpha = 0.16f)
        else -> Color(0xFF222227)
    }
    val borderCol = when {
        !enabled -> Color.White.copy(alpha = 0.05f)
        active -> Color(0xFFFFD60A).copy(alpha = 0.55f)
        else -> Color.White.copy(alpha = 0.09f)
    }
    val contentCol = when {
        !enabled -> Color.White.copy(alpha = 0.32f)
        active -> Color(0xFFFFD60A)
        else -> Color.White.copy(alpha = 0.92f)
    }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(1.dp, borderCol, RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentCol,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = label,
            color = contentCol,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}


/**
 * Lightweight in-RAM holder for the previous Live Scout preview frame (<= 320px, never written to disk)
 * used by TerasFrame v4.2.1 Dual-Frame Comparative AI.
 */
private class ScoutPrevFrameHolder {
    @Volatile
    private var bitmap: android.graphics.Bitmap? = null
    @Volatile
    private var yawDeg: Float = 0f
    @Volatile
    private var pitchDeg: Float = 0f
    @Volatile
    private var timestampMs: Long = 0L

    @Synchronized
    fun updateFromPreview(src: android.graphics.Bitmap, yaw: Float, pitch: Float) {
        if (src.isRecycled || src.width < 32 || src.height < 32) return
        val maxEdge = maxOf(src.width, src.height)
        val scale = (320f / maxEdge.toFloat()).coerceAtMost(1f)
        val tw = (src.width * scale).toInt().coerceAtLeast(32)
        val th = (src.height * scale).toInt().coerceAtLeast(32)
        val small = runCatching { android.graphics.Bitmap.createScaledBitmap(src, tw, th, true) }.getOrNull() ?: return
        val old = bitmap
        bitmap = small
        yawDeg = yaw
        pitchDeg = pitch
        timestampMs = System.currentTimeMillis()
        if (old != null && old !== small && !old.isRecycled) {
            runCatching { old.recycle() }
        }
    }

    @Synchronized
    fun snapshotCopyIfFresh(nowMs: Long, curYaw: Float, curPitch: Float, maxAgeMs: Long): Pair<android.graphics.Bitmap, Float>? {
        val bmp = bitmap ?: return null
        if (bmp.isRecycled || (nowMs - timestampMs) > maxAgeMs) return null
        val cfg = bmp.config ?: android.graphics.Bitmap.Config.ARGB_8888
        val copy = runCatching { bmp.copy(cfg, false) }.getOrNull() ?: return null
        var dy = curYaw - yawDeg
        while (dy > 180f) dy -= 360f
        while (dy < -180f) dy += 360f
        val dp = curPitch - pitchDeg
        val deltaDeg = kotlin.math.hypot(dy.toDouble(), dp.toDouble()).toFloat()
        return copy to deltaDeg
    }

    @Synchronized
    fun clear() {
        val old = bitmap
        bitmap = null
        timestampMs = 0L
        if (old != null && !old.isRecycled) {
            runCatching { old.recycle() }
        }
    }
}
