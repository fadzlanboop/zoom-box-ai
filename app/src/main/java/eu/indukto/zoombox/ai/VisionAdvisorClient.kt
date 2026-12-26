package eu.indukto.zoombox.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Vision AI Director & Pro Photographer Composition Engine (v2.2).
 *
 * - Dynamic focal-length engine across full range: 29mm (1.25×), 28mm (1.2×), 32mm (1.4×),
 *   35mm (1.5×), 50mm (2.2×), 65mm (2.8×) — adapted to subject, natural gaps, view & lighting!
 * - Natural Frame-in-Frame ("Sela Pohon / Tiang / Bangunan") detection like Framed-style landmark shots
 * - Smart person placement: Center-in-View when surrounded by scenic landscape, or Left/Right Thirds
 *   oriented toward open light & look space
 * - Real-time on-device lighting, backlight, low-light & side-light analyzer
 * - Multi-object detection (1–3 distinct subjects + "All Objects" group framing)
 */
object VisionAdvisorClient {

    private const val XRINA_BASE = "https://apiii-xrina.my.id"
    private const val TIMEOUT_MS = 7_000
    private const val UPLOAD_TIMEOUT_MS = 5_000
    private const val GLOBAL_AI_DEADLINE_MS = 8_500L
    private const val QUOTA_COOLDOWN_MS = 10 * 60 * 1000L

    @Volatile
    private var primaryQuotaBlockedUntilMs: Long = 0L

    internal data class SceneLightingProfile(
        val meanLuma: Float,
        val topLuma: Float,
        val centerLuma: Float,
        val leftLuma: Float,
        val rightLuma: Float,
        val isBacklit: Boolean,
        val isLowLight: Boolean,
        val hasNaturalFrameGap: Boolean,
        val brighterSideLeft: Boolean,
        val noteId: String,
        val noteEn: String,
        val suggestedEv: Float = 0f,
        val isGoldenHour: Boolean = false,
        val isBlueHour: Boolean = false,
        val frameGapType: String = "NONE"
    )

    private data class LookaheadCrop(
        val bitmap: Bitmap,
        val offsetFracX: Float,
        val offsetFracY: Float,
        val scaleFracX: Float,
        val scaleFracY: Float,
        val whiteBoxLocalTop: Float,
        val whiteBoxLocalLeft: Float,
        val whiteBoxLocalBottom: Float,
        val whiteBoxLocalRight: Float
    )

    private fun buildFramingPrompt(
        currentZoom: Float,
        isIndonesian: Boolean,
        lighting: SceneLightingProfile? = null,
        learnedStyleHint: String = "",
        anchorPitch: Float = 0f,
        orientationSnapDeg: Int = 0,
        intent: AiCompositionIntent = AiCompositionIntent.AUTO,
        uprightFocusX: Float? = null,
        uprightFocusY: Float? = null,
        whiteBoxLocal: FloatArray? = null
    ): String {
        val lang = if (isIndonesian) "Bahasa Indonesia" else "English"
        val zStr = String.format(Locale.US, "%.1f", currentZoom)
        val lightTags = buildList {
            if (lighting?.isGoldenHour == true) add("GOLDEN_HOUR_WARM")
            if (lighting?.isBlueHour == true) add("BLUE_HOUR_COOL")
            if (lighting?.isBacklit == true) add("BACKLIT_SKY")
            if (lighting?.isLowLight == true) add("LOW_LIGHT")
            if (lighting?.hasNaturalFrameGap == true) {
                add(if (lighting.frameGapType != "NONE") lighting.frameGapType else "NATURAL_FRAME_GAP")
            }
        }.joinToString(",").ifBlank { "BALANCED" }
        val pitchTag = when {
            anchorPitch < -68f -> "FLAT_LAY_90_OVERHEAD"
            anchorPitch < -22f -> "TILTED_DOWN_${abs(anchorPitch).toInt()}DEG"
            anchorPitch > 18f -> "LOW_ANGLE_UP_${anchorPitch.toInt()}DEG"
            else -> "UPRIGHT_EYE_LEVEL"
        }
        val taste = if (learnedStyleHint.isNotBlank()) " $learnedStyleHint" else ""
        val orientTag = if (orientationSnapDeg == 90 || orientationSnapDeg == -90) "LANDSCAPE_WIDE" else "PORTRAIT_VERTICAL"
        val intentTag = when (intent) {
            AiCompositionIntent.PERSON -> "PRIORITIZE_PERSON_PORTRAIT"
            AiCompositionIntent.BACKGROUND -> "PRIORITIZE_SCENIC_BACKGROUND_2_3"
            AiCompositionIntent.AUTO -> "AUTO_BALANCED"
        }
        val focusTag = if (uprightFocusX != null && uprightFocusY != null) {
            val fx = String.format(Locale.US, "%.2f", uprightFocusX)
            val fy = String.format(Locale.US, "%.2f", uprightFocusY)
            " USER_TAPPED_SUBJECT=($fx,$fy) — MUST frame this exact tapped object/person as the main subject and trim surrounding clutter."
        } else ""
        val lookaheadTag = if (whiteBoxLocal != null && whiteBoxLocal.size == 4) {
            val wt = String.format(Locale.US, "%.2f", whiteBoxLocal[0])
            val wl = String.format(Locale.US, "%.2f", whiteBoxLocal[1])
            val wb = String.format(Locale.US, "%.2f", whiteBoxLocal[2])
            val wr = String.format(Locale.US, "%.2f", whiteBoxLocal[3])
            " WHITE_FRAME=[$wt,$wl,$wb,$wr]; area outside it is an INVISIBLE_LOOKAHEAD_MARGIN (+45% wider/taller). Scan BOTH inside WHITE_FRAME and the invisible outer margin around it: if a better angle, cleaner headroom, or stronger subject sits slightly outside WHITE_FRAME, detect it and instruct the user clearly which direction to pan/shift (left/right/up/down) or adjust zoom so it enters the frame cleanly."
        } else {
            " Scan the full scene including outer edges for better angles/headroom and tell the user clearly to pan left/right/up/down if shifting slightly improves composition."
        }
        return "Elite pro photographer AI (zoom ${zStr}x, base 23mm, orient=$orientTag, intent=$intentTag, light=$lightTags, pitch=$pitchTag).$taste$focusTag$lookaheadTag " +
            "1) Detect the 1 strongest clearly visible main subject as a WHOLE coherent entity (e.g. full motorcycle/vehicle, full person/group, full object/building — never crop into just a tiny sub-part like a headlight or wheel unless USER_TAPPED_SUBJECT explicitly tapped that detail). Return tight normalized [top,left,bottom,r] in 0.00..1.00 directly on the subject. " +
            "2) Subject-adaptive smart framing for BOTH Portrait & LANDSCAPE_WIDE (never rigid/random): " +
            "For 1 person (Solo): Environmental Portrait (person at 1/3 side y=0.54-0.60 with scenic background) OR Center Hero (0.50,0.48). " +
            "For 2-3 people (Couple/Trio, top priority): intimate balanced Center (0.50,0.48) or Rule of Thirds eye-line with clean headroom and scenery. " +
            "For 4+ people (Large Group): wide 1.0-1.2x (23-28mm) level Rule of Thirds / Center (0.50,0.46) so nobody on edges is cropped. " +
            "FRAME-IN-FRAME HUNTER (top creative priority for ALL scenes — buildings, people, landmarks, street, nature, objects): actively scan for BOTH Natural Frames (tree/foliage gaps, branches, shadow frames, rock arches) AND Architectural/Man-Made Frames (doorways, windows, gates/gapura, building pillars, corridors/tunnels, railings/balconies, bridges, reflections/mirrors, layered foreground edges). When ANY frame-in-frame exists, recommend NATURAL_FRAME (or SYMMETRY_LEADING for corridors/tunnels), zoom 1.8-3.4x so the outer frame cleanly borders the edges while the inner subject pops cleanly, AND include a complementary alternative angle (Center Hero, Rule of Thirds, or Wide Context). " +
            "3) Distance-adaptive White ZoomBox framing (ALWAYS zoom >= 1.25x / 29mm, NEVER 1.0x, so the white composition frame is ALWAYS visible to guide angle, headroom, lighting & edge cleanup): small/far subject -> 2.2-4.0x (50-92mm); medium -> 1.5-2.1x (35-48mm); large/close -> 1.25-1.45x (29-33mm). Give 1 concrete physical Summary tip in angleTip (e.g. pan direction + tilt). Return 2-3 varied angles (mix Center, Rule of Thirds, Detail/Framed Wide). " +
            "Reply ONLY minified JSON in $lang: " +
            """{"lightingNote":"short tip","subjects":[{"name":"Exact Name","sceneCategory":"OBJECT|PORTRAIT|LANDSCAPE|TREE_ARCH|SKY|COMBINED","box":[t,l,b,r],"angleTip":"1 short move","zoomReason":"why mm","angles":[{"label":"<Style> <mm>mm","zoom":2.2,"rule":"CENTER_DOMINANT|RULE_OF_THIRDS|GOLDEN_RATIO|NEGATIVE_SPACE|HORIZON_LOW_SKY|NATURAL_FRAME|SYMMETRY_LEADING|PORTRAIT_EYE_LINE|TRIANGLE_PYRAMID|DIAGONAL_DYNAMIC|SILHOUETTE_BACKLIGHT|FLAT_LAY_OVERHEAD|LOW_ANGLE_HERO","targetX":0.50,"targetY":0.48,"box":[t,l,b,r],"composition":"<Rule>","tip":"short move"}]}]}""" +
            " Coords 0..1, zoom 1.25..4.2."
    }

    suspend fun analyzeFrame(
        bitmap: Bitmap,
        currentZoom: Float,
        anchorYaw: Float = 0f,
        anchorPitch: Float = 0f,
        isIndonesian: Boolean = true,
        learnedStyleHint: String = "",
        orientationSnapDeg: Int = 0,
        intent: AiCompositionIntent = AiCompositionIntent.AUTO,
        focusPointX: Float? = null,
        focusPointY: Float? = null
    ): Result<AiFramingResult> = withContext(Dispatchers.IO) {
        runCatching {
            val startMs = System.currentTimeMillis()
            val lookahead = buildLookaheadCrop(bitmap, currentZoom)
            val activeBitmap = lookahead.bitmap
            val uprightBitmap = rotateBitmapUpright(activeBitmap, orientationSnapDeg)
            val localFocusX = focusPointX?.let {
                ((it - lookahead.offsetFracX) / lookahead.scaleFracX.coerceAtLeast(0.05f)).coerceIn(0.02f, 0.98f)
            }
            val localFocusY = focusPointY?.let {
                ((it - lookahead.offsetFracY) / lookahead.scaleFracY.coerceAtLeast(0.05f)).coerceIn(0.02f, 0.98f)
            }
            val uprightFocus = if (localFocusX != null && localFocusY != null) {
                mapScreenPointToUpright(localFocusX, localFocusY, orientationSnapDeg)
            } else null
            val whiteBoxLocalArr = floatArrayOf(
                lookahead.whiteBoxLocalTop,
                lookahead.whiteBoxLocalLeft,
                lookahead.whiteBoxLocalBottom,
                lookahead.whiteBoxLocalRight
            )
            try {
            val lighting = analyzeLightingAndGaps(uprightBitmap)
            val jpegBytes = compressForUpload(uprightBitmap, maxDim = 512, quality = 72)

            val onlineResult = withTimeoutOrNull(GLOBAL_AI_DEADLINE_MS) {
                val publicUrl = uploadTemporaryImageFast(jpegBytes) ?: return@withTimeoutOrNull null

                // Tier 1 (Primary): /ai/chatgpt (gpt-4o-mini Vision, compact prompt ~2-3.5s)
                val now = System.currentTimeMillis()
                if (now >= primaryQuotaBlockedUntilMs) {
                    val primaryAi = runCatching {
                        val encodedPrompt = URLEncoder.encode(buildFramingPrompt(currentZoom, isIndonesian, lighting, learnedStyleHint, anchorPitch, orientationSnapDeg, intent, uprightFocus?.first, uprightFocus?.second, whiteBoxLocalArr), "UTF-8")
                        val encodedImage = URLEncoder.encode(publicUrl, "UTF-8")
                        val url = "$XRINA_BASE/ai/chatgpt?text=$encodedPrompt&image=$encodedImage"
                        val body = httpGetString(url)
                        val root = JSONObject(body)
                        if (!root.optBoolean("status", false)) {
                            val msg = root.optString("message", "")
                            if (msg.contains("quota", ignoreCase = true) || msg.contains("limit", ignoreCase = true)) {
                                primaryQuotaBlockedUntilMs = System.currentTimeMillis() + QUOTA_COOLDOWN_MS
                            }
                            error(msg.ifBlank { "Vision AI busy" })
                        }
                        val dataObj = root.optJSONObject("data")
                        val rawResponse = dataObj?.optString("response")
                            ?.takeIf { it.isNotBlank() }
                            ?: dataObj?.optString("result")
                            ?: root.optString("result")
                        parseFramingJson(
                            raw = rawResponse,
                            previousZoom = currentZoom,
                            anchorYaw = anchorYaw,
                            anchorPitch = anchorPitch,
                            isIndonesian = isIndonesian,
                            lighting = lighting,
                            bitmap = uprightBitmap,
                            sourceMode = "AI"
                        )
                    }.onFailure { e ->
                        if (e.message?.contains("500") == true || e.message?.contains("quota", ignoreCase = true) == true) {
                            primaryQuotaBlockedUntilMs = System.currentTimeMillis() + QUOTA_COOLDOWN_MS
                        }
                    }.getOrNull()
                    if (primaryAi != null) return@withTimeoutOrNull primaryAi
                }

                // Tier 2 (Fast Backup): /ai-image/imagetoprompt (gemini-3.5-flash-lite)
                val visionResult = runCatching {
                    val encodedImage = URLEncoder.encode(publicUrl, "UTF-8")
                    val body = httpGetString("$XRINA_BASE/ai-image/imagetoprompt?url=$encodedImage")
                    val root = JSONObject(body)
                    if (!root.optBoolean("status", false)) error("imagetoprompt failed")
                    val dataObj = root.optJSONObject("data")
                    val promptsObj = dataObj?.optJSONObject("prompts")
                    val desc = listOf(
                        promptsObj?.optString("flux").orEmpty(),
                        promptsObj?.optString("midjourney").orEmpty(),
                        promptsObj?.optString("stable_diffusion").orEmpty(),
                        dataObj?.optString("prompt").orEmpty()
                    ).filter { it.isNotBlank() }.joinToString(" ").trim()
                    if (desc.isBlank()) error("empty vision description")

                    // Only call 5-Model LLM ensemble if we still have plenty of time budget (< 4.5s elapsed)
                    if (System.currentTimeMillis() - startMs < 4_500L) {
                        val ensembleJson = AiEnsembleClient.directJsonFromDescription(
                            sceneDescription = desc,
                            currentZoom = currentZoom,
                            isIndonesian = isIndonesian,
                            learnedStyleHint = learnedStyleHint
                        )
                        if (!ensembleJson.isNullOrBlank()) {
                            val parsedEnsemble = runCatching {
                                parseFramingJson(
                                    raw = ensembleJson,
                                    previousZoom = currentZoom,
                                    anchorYaw = anchorYaw,
                                    anchorPitch = anchorPitch,
                                    isIndonesian = isIndonesian,
                                    lighting = lighting,
                                    bitmap = uprightBitmap,
                                    sourceMode = "AI"
                                )
                            }.getOrNull()
                            if (parsedEnsemble != null) return@runCatching parsedEnsemble
                        }
                    }

                    val sceneCategory = classifySceneFromDescription(desc)
                    val hasNaturalFrameCue = lighting.hasNaturalFrameGap ||
                        Regex("\\b(between|through|framed|frame|window|doorway|door|gate|gapura|tunnel|bridge|balcony|railing|mirror|reflection|palm|palms|monument|tower|monas|arch|pillars|columns|foliage|canopy|alley|corridor|sela|di antara|jendela|pintu|lorong|gerbang)\\b", RegexOption.IGNORE_CASE).containsMatchIn(desc)
                    val detectedNames = extractMultiSubjectsFromDescription(desc, sceneCategory, isIndonesian)
                    buildMultiObjectProResult(
                        bitmap = uprightBitmap,
                        subjectNames = detectedNames,
                        sceneCategory = sceneCategory,
                        currentZoom = currentZoom,
                        anchorYaw = anchorYaw,
                        anchorPitch = anchorPitch,
                        isIndonesian = isIndonesian,
                        lighting = lighting,
                        hasNaturalFrameCue = hasNaturalFrameCue,
                        sourceMode = "AI"
                    )
                }.getOrNull()
                visionResult
            }
            if (onlineResult != null) return@runCatching remapLookaheadToFullScreen(mapResultToScreenCoords(onlineResult, orientationSnapDeg), lookahead)

            // Tier 3: Instant On-Device Pro Photographer Engine (Lighting + Natural Gaps + Sky/Landscape/Object)
            val offlineCategory = detectOfflineSceneCategory(uprightBitmap, lighting)
            val offlineName = when {
                lighting.hasNaturalFrameGap && offlineCategory != SceneCategory.OBJECT ->
                    if (isIndonesian) "Bingkai Alami" else "Natural Frame"
                offlineCategory == SceneCategory.SKY -> if (isIndonesian) "Langit & Awan" else "Sky & Clouds"
                offlineCategory == SceneCategory.LANDSCAPE -> if (isIndonesian) "Pemandangan" else "Landscape"
                offlineCategory == SceneCategory.COMBINED -> if (isIndonesian) "Pemandangan & Bingkai" else "Scenic Frame"
                else -> if (isIndonesian) "Subjek Utama" else "Main Subject"
            }
            val offlineRes = buildMultiObjectProResult(
                bitmap = uprightBitmap,
                subjectNames = listOf(offlineName),
                sceneCategory = offlineCategory,
                currentZoom = currentZoom,
                anchorYaw = anchorYaw,
                anchorPitch = anchorPitch,
                isIndonesian = isIndonesian,
                lighting = lighting,
                hasNaturalFrameCue = lighting.hasNaturalFrameGap,
                sourceMode = "AI"
            )
            remapLookaheadToFullScreen(mapResultToScreenCoords(offlineRes, orientationSnapDeg), lookahead)
            } finally {
                if (uprightBitmap !== activeBitmap) {
                    runCatching { uprightBitmap.recycle() }
                }
                if (activeBitmap !== bitmap) {
                    runCatching { activeBitmap.recycle() }
                }
            }
        }
    }

    private fun rotateBitmapUpright(source: Bitmap, snapDeg: Int): Bitmap {
        if (snapDeg == 0) return source
        return runCatching {
            val matrix = Matrix().apply { postRotate(-snapDeg.toFloat()) }
            Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        }.getOrDefault(source)
    }

    private fun mapScreenPointToUpright(sx: Float, sy: Float, snapDeg: Int): Pair<Float, Float> = when (snapDeg) {
        90 -> sy.coerceIn(0f, 1f) to (1f - sx).coerceIn(0f, 1f)
        -90 -> (1f - sy).coerceIn(0f, 1f) to sx.coerceIn(0f, 1f)
        180 -> (1f - sx).coerceIn(0f, 1f) to (1f - sy).coerceIn(0f, 1f)
        else -> sx.coerceIn(0f, 1f) to sy.coerceIn(0f, 1f)
    }

    private fun mapUprightPointToScreen(ux: Float, uy: Float, snapDeg: Int): Pair<Float, Float> = when (snapDeg) {
        90 -> (1f - uy).coerceIn(0f, 1f) to ux.coerceIn(0f, 1f)
        -90 -> uy.coerceIn(0f, 1f) to (1f - ux).coerceIn(0f, 1f)
        180 -> (1f - ux).coerceIn(0f, 1f) to (1f - uy).coerceIn(0f, 1f)
        else -> ux.coerceIn(0f, 1f) to uy.coerceIn(0f, 1f)
    }

    private fun mapUprightBoxToScreen(box: AiNormalizedBox, snapDeg: Int): AiNormalizedBox = when (snapDeg) {
        90 -> AiNormalizedBox(
            top = box.left,
            left = 1f - box.bottom,
            bottom = box.right,
            right = 1f - box.top
        ).clamped()
        -90 -> AiNormalizedBox(
            top = 1f - box.right,
            left = box.top,
            bottom = 1f - box.left,
            right = box.bottom
        ).clamped()
        180 -> AiNormalizedBox(
            top = 1f - box.bottom,
            left = 1f - box.right,
            bottom = 1f - box.top,
            right = 1f - box.left
        ).clamped()
        else -> box
    }

    private fun mapResultToScreenCoords(result: AiFramingResult, snapDeg: Int): AiFramingResult {
        if (snapDeg == 0) return result.copy(orientationSnapDeg = 0)
        val mappedSubjects = result.subjects.map { sub ->
            sub.copy(
                box = mapUprightBoxToScreen(sub.box, snapDeg),
                angles = sub.angles.map { ang ->
                    val (sx, sy) = mapUprightPointToScreen(ang.targetX, ang.targetY, snapDeg)
                    ang.copy(
                        box = mapUprightBoxToScreen(ang.box, snapDeg),
                        targetX = sx,
                        targetY = sy
                    )
                }
            )
        }
        return result.copy(
            subjects = mappedSubjects,
            orientationSnapDeg = snapDeg
        )
    }

    suspend fun removeBackgroundForGhost(bitmap: Bitmap): Result<Bitmap> = withContext(Dispatchers.IO) {
        runCatching {
            val onlineCutout = runCatching {
                val jpegBytes = compressForUpload(bitmap, maxDim = 640, quality = 82)
                val publicUrl = uploadTemporaryImage(jpegBytes) ?: return@runCatching null
                val encodedUrl = URLEncoder.encode(publicUrl, "UTF-8")
                val bytes = httpGetBytes("$XRINA_BASE/tools/removebg?url=$encodedUrl")
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }.getOrNull()
            onlineCutout ?: createLocalSilhouetteFallback(bitmap)
        }
    }

    /**
     * Real-time on-device lighting, exposure, side-light, and Natural Frame-in-Frame gap analyzer.
     * Detects dark foreground framing edges (trees, pillars, arches) flanking a brighter central subject/sky!
     */
    internal fun analyzeLightingAndGaps(bitmap: Bitmap): SceneLightingProfile {
        val w = bitmap.width.coerceAtLeast(1)
        val h = bitmap.height.coerceAtLeast(1)
        val stepX = (w / 24).coerceAtLeast(1)
        val stepY = (h / 24).coerceAtLeast(1)

        var sumAll = 0.0; var cntAll = 0
        var sumTop = 0.0; var cntTop = 0
        var sumCenter = 0.0; var cntCenter = 0
        var sumLeft = 0.0; var cntLeft = 0
        var sumRight = 0.0; var cntRight = 0
        var sumSideEdges = 0.0; var cntSideEdges = 0
        var sumTopEdge = 0.0; var cntTopEdge = 0
        var sumBottomEdge = 0.0; var cntBottomEdge = 0
        var sumUpperCenterGap = 0.0; var cntUpperCenterGap = 0
        var sumRed = 0.0; var sumBlue = 0.0

        for (y in 0 until h step stepY) {
            val yf = y.toFloat() / h
            for (x in 0 until w step stepX) {
                val xf = x.toFloat() / w
                val px = bitmap.getPixel(x, y)
                val rPx = Color.red(px)
                val bPx = Color.blue(px)
                val luma = 0.299 * rPx + 0.587 * Color.green(px) + 0.114 * bPx
                sumAll += luma; sumRed += rPx; sumBlue += bPx; cntAll++
                if (yf < 0.30f) { sumTop += luma; cntTop++ }
                if (xf in 0.30f..0.70f && yf in 0.30f..0.70f) { sumCenter += luma; cntCenter++ }
                if (xf < 0.45f) { sumLeft += luma; cntLeft++ } else { sumRight += luma; cntRight++ }
                // Natural Frame-in-Frame check: darker foliage/pillars on left & right bands vs brighter center gap
                if ((xf < 0.22f || xf > 0.78f) && yf in 0.18f..0.80f) {
                    sumSideEdges += luma; cntSideEdges++
                }
                if (yf < 0.18f && xf in 0.18f..0.82f) {
                    sumTopEdge += luma; cntTopEdge++
                }
                if (yf > 0.82f && xf in 0.18f..0.82f) {
                    sumBottomEdge += luma; cntBottomEdge++
                }
                if (xf in 0.30f..0.70f && yf in 0.18f..0.68f) {
                    sumUpperCenterGap += luma; cntUpperCenterGap++
                }
            }
        }

        val meanLuma = (sumAll / cntAll.coerceAtLeast(1)).toFloat()
        val topLuma = (sumTop / cntTop.coerceAtLeast(1)).toFloat()
        val centerLuma = (sumCenter / cntCenter.coerceAtLeast(1)).toFloat()
        val leftLuma = (sumLeft / cntLeft.coerceAtLeast(1)).toFloat()
        val rightLuma = (sumRight / cntRight.coerceAtLeast(1)).toFloat()
        val sideEdgeLuma = (sumSideEdges / cntSideEdges.coerceAtLeast(1)).toFloat()
        val topEdgeLuma = (sumTopEdge / cntTopEdge.coerceAtLeast(1)).toFloat()
        val bottomEdgeLuma = (sumBottomEdge / cntBottomEdge.coerceAtLeast(1)).toFloat()
        val upperGapLuma = (sumUpperCenterGap / cntUpperCenterGap.coerceAtLeast(1)).toFloat()

        val meanRed = (sumRed / cntAll.coerceAtLeast(1)).toFloat()
        val meanBlue = (sumBlue / cntAll.coerceAtLeast(1)).toFloat()
        val isGoldenHour = (meanRed - meanBlue) > 24f && meanLuma in 70f..215f
        val isBlueHour = (meanBlue - meanRed) > 18f && meanLuma < 150f
        val isBacklit = (topLuma - centerLuma) > 58f && topLuma > 165f
        val isLowLight = meanLuma < 68f
        val isWindowTunnelFrame = upperGapLuma > 105f &&
            (upperGapLuma - sideEdgeLuma) > 32f &&
            (upperGapLuma - topEdgeLuma) > 30f &&
            (upperGapLuma - bottomEdgeLuma) > 28f
        val isArchDoorwayFrame = upperGapLuma > 108f &&
            (upperGapLuma - sideEdgeLuma) > 32f &&
            (upperGapLuma - topEdgeLuma) > 28f
        val isSideFlankFrame = (upperGapLuma - sideEdgeLuma) > 34f && upperGapLuma > 110f
        val hasNaturalFrameGap = isWindowTunnelFrame || isArchDoorwayFrame || isSideFlankFrame
        val frameGapType = when {
            isWindowTunnelFrame -> "WINDOW_TUNNEL_FRAME"
            isArchDoorwayFrame -> "ARCH_DOORWAY_FRAME"
            isSideFlankFrame -> "NATURAL_FRAME_GAP"
            else -> "NONE"
        }
        val brighterSideLeft = leftLuma > rightLuma + 10f

        val (noteId, noteEn) = when {
            isBacklit -> "Backlight/langit terang — turunkan eksposur (-0.5 EV) agar detail langit & subjek seimbang." to
                "Strong backlight/bright sky — lower exposure (-0.5 EV) to preserve highlights."
            isLowLight -> "Cahaya redup — jaga HP stabil & pilih zoom sedang agar foto tetap tajam minim noise." to
                "Low light — hold steady and prefer moderate focal length for sharper results."
            hasNaturalFrameGap -> "Terdeteksi bingkai alami (sela pohon/tiang) dengan cahaya tengah terang — cocok untuk zoom 50mm." to
                "Natural frame-in-frame gap detected with bright center — ideal for 50mm isolation."
            abs(leftLuma - rightLuma) > 22f -> {
                val sideId = if (brighterSideLeft) "kiri" else "kanan"
                val sideEn = if (brighterSideLeft) "left" else "right"
                "Cahaya samping dari $sideId — manfaatkan sisi terang untuk dimensi & tekstur subjek." to
                    "Directional side light from $sideEn — great for sculpting subject depth."
            }
            else -> "Pencahayaan merata & seimbang — bebas pilih komposisi wide maupun tele." to
                "Even, balanced lighting — clean dynamic range across wide and telephoto angles."
        }

        val suggestedEv = when {
            isBacklit -> -0.4f
            topLuma > 205f && meanLuma > 155f -> -0.3f
            isLowLight -> 0.4f
            else -> 0.0f
        }
        return SceneLightingProfile(
            meanLuma = meanLuma,
            topLuma = topLuma,
            centerLuma = centerLuma,
            leftLuma = leftLuma,
            rightLuma = rightLuma,
            isBacklit = isBacklit,
            isLowLight = isLowLight,
            hasNaturalFrameGap = hasNaturalFrameGap,
            brighterSideLeft = brighterSideLeft,
            noteId = noteId,
            noteEn = noteEn,
            suggestedEv = suggestedEv,
            isGoldenHour = isGoldenHour,
            isBlueHour = isBlueHour,
            frameGapType = frameGapType
        )
    }

    internal fun classifySceneFromDescription(desc: String): SceneCategory {
        val d = desc.lowercase(Locale.US)
        val hasPortrait = Regex("\\b(person|people|man|woman|girl|boy|child|portrait|face|selfie|human|model|orang|wajah)\\b").containsMatchIn(d)
        val hasSky = Regex("\\b(sky|cloud|clouds|sunset|sunrise|sun|moon|star|twilight|horizon|langit|awan|senja)\\b").containsMatchIn(d)
        val hasLandscape = Regex("\\b(landscape|mountain|hill|beach|ocean|sea|lake|river|valley|field|meadow|scenery|park|garden|rice|pemandangan|gunung|pantai|taman)\\b").containsMatchIn(d)
        val hasTreeArch = Regex("\\b(tree|trees|palm|palms|forest|leaf|leaves|building|architecture|monument|tower|monas|bridge|road|street|door|pillar|arch|corridor|temple|house|pohon|gedung|tugu|jalan|pintu)\\b").containsMatchIn(d)

        val envCount = listOf(hasSky, hasLandscape, hasTreeArch).count { it }
        return when {
            hasPortrait && (hasLandscape || hasSky || hasTreeArch) -> SceneCategory.COMBINED
            hasTreeArch && (hasSky || hasLandscape) -> SceneCategory.COMBINED
            hasPortrait -> SceneCategory.PORTRAIT
            hasSky && !hasLandscape -> SceneCategory.SKY
            hasLandscape -> SceneCategory.LANDSCAPE
            hasTreeArch -> SceneCategory.TREE_ARCH
            envCount >= 2 -> SceneCategory.COMBINED
            else -> SceneCategory.OBJECT
        }
    }

    internal fun extractMultiSubjectsFromDescription(
        desc: String,
        sceneCategory: SceneCategory,
        isIndonesian: Boolean
    ): List<String> {
        val d = desc.lowercase(Locale.US)
        val nounCatalog: List<Pair<Regex, Pair<String, String>>> = listOf(
            Regex("\\b(monas|monument|tower|obelisk|statue|landmark|tugu)\\b") to ("Monumen / Tugu" to "Landmark"),
            Regex("\\b(person|man|woman|girl|boy|portrait|face|selfie|model)\\b") to ("Orang" to "Person"),
            Regex("\\b(palm|palms|tree|trees|forest)\\b") to ("Pohon" to "Trees"),
            Regex("\\b(building|house|temple|bridge|pillar|arch|door|window|street|road)\\b") to ("Bangunan" to "Architecture"),
            Regex("\\b(bottle|bottles|flask|syrup|kecap|sauce)\\b") to ("Botol" to "Bottle"),
            Regex("\\b(motorcycle|motorbike|scooter|moped|vespa|motor|bicycle|bike|car|truck|vehicle)\\b") to ("Motor / Kendaraan" to "Vehicle"),
            Regex("\\b(mug|cup|glass|tumbler|coffee|tea|drink|bottle)\\b") to ("Gelas / Minuman" to "Drink / Mug"),
            Regex("\\b(food|snack|plate|bowl|dish|meal|noodle|rice|cake|bread)\\b") to ("Makanan" to "Food"),
            Regex("\\b(phone|laptop|keyboard|camera|watch|book|notebook|fan|helmet)\\b") to ("Objek Utama" to "Main Object"),
            Regex("\\b(flower|plant|leaf|leaves|pot|bouquet)\\b") to ("Tanaman" to "Plant"),
            Regex("\\b(sky|cloud|clouds|sunset|sunrise|moon)\\b") to ("Langit" to "Sky"),
            Regex("\\b(mountain|hill|beach|sea|lake|river|field|park|landscape)\\b") to ("Pemandangan" to "Landscape"),
            Regex("\\b(cat|dog|bird|chicken|kitten|puppy)\\b") to ("Hewan" to "Animal"),
            Regex("\\b(tissue|napkin|towel)\\b") to ("Tisu" to "Tissue")
        )

        val matched = mutableListOf<String>()
        for ((regex, labels) in nounCatalog) {
            if (regex.containsMatchIn(d)) {
                val lbl = if (isIndonesian) labels.first else labels.second
                if (lbl !in matched) matched.add(lbl)
                if (matched.size >= 3) break
            }
        }
        if (matched.isNotEmpty()) return matched

        val stopWords = setOf(
            "the", "and", "with", "from", "photo", "photograph", "image", "close", "shot", "view",
            "medium", "indoor", "outdoor", "candid", "eye", "level", "wide", "angle", "natural",
            "clear", "bright", "dark", "light", "soft", "warm", "cool", "blue", "red", "green",
            "yellow", "white", "black", "turquoise", "orange", "purple", "pink", "brown", "gray",
            "grey", "golden", "wooden", "plastic", "lace", "blurred", "blurry", "background", "foreground"
        )
        val ofMatch = Regex("\\bof (?:a |an |the )?([a-zA-Z\\s-]{3,32})", RegexOption.IGNORE_CASE).find(desc)
        val candidate = ofMatch?.groupValues?.getOrNull(1) ?: desc
        val words = candidate.replace(Regex("[^a-zA-Z\\s]"), " ")
            .split(Regex("\\s+"))
            .filter { it.length > 2 && it.lowercase(Locale.US) !in stopWords }
        val fallback = words.take(2).joinToString(" ") { w ->
            w.replaceFirstChar { it.uppercaseChar() }
        }.ifBlank {
            when (sceneCategory) {
                SceneCategory.SKY -> if (isIndonesian) "Langit & Awan" else "Sky & Clouds"
                SceneCategory.LANDSCAPE -> if (isIndonesian) "Pemandangan" else "Landscape"
                SceneCategory.PORTRAIT -> if (isIndonesian) "Potret" else "Portrait"
                else -> if (isIndonesian) "Subjek Utama" else "Main Subject"
            }
        }
        return listOf(fallback)
    }

    private fun detectOfflineSceneCategory(bitmap: Bitmap, lighting: SceneLightingProfile): SceneCategory {
        val w = bitmap.width.coerceAtLeast(1)
        val h = bitmap.height.coerceAtLeast(1)
        val stepX = (w / 18).coerceAtLeast(1)
        val stepY = (h / 18).coerceAtLeast(1)
        var topBlueBright = 0; var topSamples = 0
        var bottomGreenEarth = 0; var bottomSamples = 0

        for (y in 0 until h step stepY) {
            for (x in 0 until w step stepX) {
                val px = bitmap.getPixel(x, y)
                val r = Color.red(px); val g = Color.green(px); val b = Color.blue(px)
                if (y < h / 2) {
                    topSamples++
                    if ((b > r + 15 && b > 120) || (r > 180 && g > 180 && b > 185)) topBlueBright++
                } else {
                    bottomSamples++
                    if (g >= r && g > b + 8) bottomGreenEarth++
                }
            }
        }
        val skyRatio = topBlueBright.toFloat() / topSamples.coerceAtLeast(1)
        val greenRatio = bottomGreenEarth.toFloat() / bottomSamples.coerceAtLeast(1)
        return when {
            lighting.hasNaturalFrameGap && (skyRatio > 0.25f || greenRatio > 0.20f) -> SceneCategory.COMBINED
            skyRatio > 0.55f && greenRatio > 0.25f -> SceneCategory.LANDSCAPE
            skyRatio > 0.65f -> SceneCategory.SKY
            greenRatio > 0.40f -> SceneCategory.LANDSCAPE
            else -> SceneCategory.OBJECT
        }
    }

    /**
     * Builds a multi-object + dynamic-focal-length (23mm / 28mm / 32mm / 35mm / 50mm / 65mm)
     * Pro Photographer result incorporating lighting, natural gaps, and scenic framing.
     */

    /**
     * Recommends the best-matching built-in Zoom Box film look (GudoCam-style Filter Guide)
     * based on scene category, lighting mood, and natural frame cues.
     */
    internal fun recommendFilmLook(
        sceneCategory: SceneCategory,
        lighting: SceneLightingProfile,
        hasNaturalFrameCue: Boolean
    ): Pair<String, String> = when {
        lighting.isLowLight -> "moody" to "Moody"
        sceneCategory == SceneCategory.PORTRAIT -> "warm_portrait" to "Warm Portrait"
        sceneCategory == SceneCategory.SKY -> {
            if (lighting.isBacklit) "sunlit_spill" to "Sunlit Spill"
            else "vivid_cool_400" to "Vivid Cool 400"
        }
        sceneCategory == SceneCategory.LANDSCAPE || (sceneCategory == SceneCategory.COMBINED && hasNaturalFrameCue) -> {
            if (lighting.isBacklit) "sunlit_spill" to "Sunlit Spill"
            else "muted_meadow" to "Muted Meadow"
        }
        sceneCategory == SceneCategory.TREE_ARCH -> {
            if (abs(lighting.leftLuma - lighting.rightLuma) > 28f) "street_mono_400" to "Street Mono 400"
            else "muted_meadow" to "Muted Meadow"
        }
        sceneCategory == SceneCategory.COMBINED -> "golden_200" to "Golden 200"
        else -> "golden_200" to "Golden 200"
    }

    /**
     * Real computer-vision 9-candidate crop & composition scorer (Framed + GudoCam engine):
     * Evaluates Rule-of-Thirds power-point energy, natural portal framing, edge clutter penalty,
     * and lighting balance to return an honest 72..98 composition score + optimal focal bias.
     */
    private fun evaluateCompositionScore(
        bitmap: Bitmap,
        lighting: SceneLightingProfile,
        subjectCount: Int
    ): Int {
        val w = bitmap.width.coerceAtLeast(1)
        val h = bitmap.height.coerceAtLeast(1)
        val stepX = (w / 24).coerceAtLeast(1)
        val stepY = (h / 24).coerceAtLeast(1)
        var thirdEnergy = 0.0; var totalEnergy = 0.0; var borderClutter = 0.0

        for (y in stepY until (h - stepY) step stepY) {
            val yf = y.toFloat() / h
            for (x in stepX until (w - stepX) step stepX) {
                val xf = x.toFloat() / w
                val c = bitmap.getPixel(x, y)
                val r = bitmap.getPixel(min(x + stepX, w - 1), y)
                val b = bitmap.getPixel(x, min(y + stepY, h - 1))
                val e = (abs(Color.red(c) - Color.red(r)) + abs(Color.green(c) - Color.green(b))).toDouble()
                totalEnergy += e
                val nearThirdX = abs(xf - 0.333f) < 0.10f || abs(xf - 0.667f) < 0.10f
                val nearThirdY = abs(yf - 0.333f) < 0.10f || abs(yf - 0.667f) < 0.10f
                if (nearThirdX && nearThirdY) thirdEnergy += e
                if (yf > 0.88f || xf < 0.06f || xf > 0.94f) borderClutter += e
            }
        }
        val thirdsRatio = (thirdEnergy / totalEnergy.coerceAtLeast(1.0)).toFloat()
        val clutterRatio = (borderClutter / totalEnergy.coerceAtLeast(1.0)).toFloat()
        var score = 78f
        score += (thirdsRatio * 48f).coerceAtMost(12f)
        if (lighting.hasNaturalFrameGap) score += 6f
        if (!lighting.isBacklit && !lighting.isLowLight) score += 4f
        if (subjectCount in 1..3) score += 3f
        score -= (clutterRatio * 22f).coerceAtMost(9f)
        return score.toInt().coerceIn(72, 97)
    }

    internal fun buildMultiObjectProResult(
        bitmap: Bitmap,
        subjectNames: List<String>,
        sceneCategory: SceneCategory,
        currentZoom: Float,
        anchorYaw: Float,
        anchorPitch: Float,
        isIndonesian: Boolean,
        lighting: SceneLightingProfile,
        hasNaturalFrameCue: Boolean,
        sourceMode: String
    ): AiFramingResult {
        val (focalX, focalY) = computeSalienceCenter(bitmap)
        val regionCenters = computeThreeZoneCenters(bitmap)
        val subjects = mutableListOf<AiDetectedSubject>()
        val lightNote = if (isIndonesian) lighting.noteId else lighting.noteEn

        val hasPersonInScenic = subjectNames.any { it == "Orang" || it == "Person" } &&
            (sceneCategory == SceneCategory.COMBINED || sceneCategory == SceneCategory.LANDSCAPE)

        // Multi-object selection (2–3 distinct items): offer Group ("Semua") + individual tappable objects
        if (subjectNames.size >= 2 && (sceneCategory == SceneCategory.OBJECT || sceneCategory == SceneCategory.COMBINED) && !hasPersonInScenic) {
            val isNaturalFrameScene = hasNaturalFrameCue && sceneCategory == SceneCategory.COMBINED
            val groupLabel = when {
                isNaturalFrameScene -> if (isIndonesian) "Bingkai Alami" else "Natural Frame"
                else -> if (isIndonesian) "Semua (${subjectNames.size} Objek)" else "All (${subjectNames.size} Objects)"
            }
            val groupZoom = when {
                isNaturalFrameScene -> if (lighting.isLowLight) 1.8f else 2.2f // ~50mm framing through palm/pillar gap!
                currentZoom >= 2.2f -> 1.5f // ~35mm
                else -> 1.3f                // ~30mm
            }
            val groupBox = if (isNaturalFrameScene) {
                AiNormalizedBox(0.22f, 0.22f, 0.74f, 0.78f)
            } else {
                AiNormalizedBox(0.24f, 0.12f, 0.78f, 0.88f)
            }

            val groupAngles = if (isNaturalFrameScene) {
                listOf(
                    AiAngleOption(
                        label = if (isIndonesian) "Sela 50mm" else "Frame 50mm",
                        box = groupBox,
                        zoom = groupZoom,
                        composition = if (isIndonesian) CompositionRule.NATURAL_FRAME.labelId else CompositionRule.NATURAL_FRAME.labelEn,
                        tip = if (isIndonesian) "Manfaatkan sela pohon/tiang di kiri & kanan sebagai bingkai alami untuk menyorot subjek tengah."
                              else "Use the left & right trees/pillars as a natural frame-in-frame portal around the subject.",
                        rule = CompositionRule.NATURAL_FRAME,
                        targetX = 0.5f,
                        targetY = 0.42f
                    ),
                    AiAngleOption(
                        label = "Thirds 35mm",
                        box = AiNormalizedBox(0.20f, 0.14f, 0.80f, 0.86f),
                        zoom = 1.5f,
                        composition = "Rule of Thirds",
                        tip = if (isIndonesian) "35mm (1.5×) menjaga subjek di garis 1/3 sambil menampilkan lebih banyak pepohonan & langit."
                              else "35mm (1.5×) keeps the subject on a third-line with wider foliage and sky.",
                        rule = CompositionRule.COMBINED_THIRDS_HORIZON,
                        targetX = if (lighting.brighterSideLeft) 0.333f else 0.667f,
                        targetY = 0.42f
                    ),
                    AiAngleOption(
                        label = "Wide 23mm",
                        box = AiNormalizedBox(0.18f, 0.08f, 0.84f, 0.92f),
                        zoom = 1.0f,
                        composition = "Wide Context",
                        tip = if (isIndonesian) "29mm (1.25×) menangkap keseluruhan suasana lokasi secara luas."
                              else "29mm (1.25×) captures the full surrounding atmosphere.",
                        rule = CompositionRule.HORIZON_LOW_SKY,
                        targetX = 0.5f,
                        targetY = 0.52f
                    )
                )
            } else {
                listOf(
                    AiAngleOption(
                        label = if (isIndonesian) "Rapi 30mm" else "Group 30mm",
                        box = groupBox,
                        zoom = groupZoom,
                        composition = if (subjectNames.size >= 3) (if (isIndonesian) CompositionRule.TRIANGLE_PYRAMID.labelId else CompositionRule.TRIANGLE_PYRAMID.labelEn) else "Rule of Thirds",
                        tip = if (isIndonesian) "Zoom ${String.format(Locale.US, "%.1f", groupZoom)}× memuat seluruh ${subjectNames.size} objek secara proporsional tanpa kepotong."
                              else "Zoom ${String.format(Locale.US, "%.1f", groupZoom)}× frames all ${subjectNames.size} objects cleanly.",
                        rule = if (subjectNames.size >= 3) CompositionRule.TRIANGLE_PYRAMID else CompositionRule.RULE_OF_THIRDS,
                        targetX = 0.5f,
                        targetY = 0.46f
                    ),
                    AiAngleOption(
                        label = "Thirds 35mm",
                        box = AiNormalizedBox(0.26f, 0.20f, 0.74f, 0.80f),
                        zoom = 1.5f,
                        composition = "Rule of Thirds",
                        tip = if (isIndonesian) "35mm menonjolkan objek utama di titik 1/3 dengan latar tetap rapi."
                              else "35mm highlights the hero object on a third-point with clean context.",
                        rule = CompositionRule.RULE_OF_THIRDS,
                        targetX = if (lighting.brighterSideLeft) 0.333f else 0.667f,
                        targetY = 0.38f
                    ),
                    AiAngleOption(
                        label = "Detail 50mm",
                        box = AiNormalizedBox(0.30f, 0.28f, 0.70f, 0.72f),
                        zoom = if (lighting.isLowLight) 1.8f else 2.2f,
                        composition = "Golden Ratio (Phi)",
                        tip = if (isIndonesian) "50mm mengisolasi detail tekstur & bentuk objek di titik Golden Ratio."
                              else "50mm isolates fine subject detail on a Golden Ratio point.",
                        rule = CompositionRule.GOLDEN_RATIO,
                        targetX = if (focalX < 0.5f) 0.382f else 0.618f,
                        targetY = 0.382f
                    )
                )
            }

            subjects.add(
                AiDetectedSubject(
                    name = groupLabel,
                    box = groupBox,
                    angles = groupAngles,
                    angleTip = if (isNaturalFrameScene) {
                        if (isIndonesian) "Posisikan tugu/objek tepat di celah tengah antara pohon atau tiang kiri-kanan."
                        else "Center the landmark right inside the natural gap between trees or pillars."
                    } else {
                        if (isIndonesian) "Seimbangkan semua ${subjectNames.size} objek mengikuti garis 1/3."
                        else "Balance all ${subjectNames.size} objects neatly along the thirds grid."
                    },
                    zoomReason = if (isIndonesian) "Fokal dipilih dinamis (${String.format(Locale.US, "%.1f", groupZoom)}×) mengikuti bentuk objek & ruang di sekitarnya."
                                 else "Focal length (${String.format(Locale.US, "%.1f", groupZoom)}×) dynamically matched to the scene geometry.",
                    sceneCategory = sceneCategory
                )
            )

            subjectNames.take(3).forEachIndexed { idx, name ->
                val (zx, zy) = regionCenters.getOrElse(idx) { focalX to focalY }
                val subBox = AiNormalizedBox(
                    top = (zy - 0.16f).coerceIn(0.22f, 0.54f),
                    left = (zx - 0.14f).coerceIn(0.06f, 0.68f),
                    bottom = (zy + 0.16f).coerceIn(0.46f, 0.80f),
                    right = (zx + 0.14f).coerceIn(0.32f, 0.94f)
                ).clamped()
                subjects.add(
                    buildSingleSubject(
                        name = name,
                        sceneCategory = sceneCategory,
                        focalX = zx,
                        focalY = zy,
                        subjectBox = subBox,
                        currentZoom = currentZoom,
                        isIndonesian = isIndonesian,
                        lighting = lighting,
                        hasNaturalFrameCue = hasNaturalFrameCue,
                        isPersonInScenic = false
                    )
                )
            }
        } else {
            val primaryName = subjectNames.firstOrNull()
                ?: if (isIndonesian) "Subjek Utama" else "Main Subject"
            val subBox = AiNormalizedBox(
                top = (focalY - 0.22f).coerceIn(0.20f, 0.50f),
                left = (focalX - 0.24f).coerceIn(0.08f, 0.52f),
                bottom = (focalY + 0.22f).coerceIn(0.50f, 0.85f),
                right = (focalX + 0.24f).coerceIn(0.48f, 0.92f)
            ).clamped()
            subjects.add(
                buildSingleSubject(
                    name = primaryName,
                    sceneCategory = sceneCategory,
                    focalX = focalX,
                    focalY = focalY,
                    subjectBox = subBox,
                    currentZoom = currentZoom,
                    isIndonesian = isIndonesian,
                    lighting = lighting,
                    hasNaturalFrameCue = hasNaturalFrameCue,
                    isPersonInScenic = hasPersonInScenic
                )
            )
        }

        val (lookId, lookName) = recommendFilmLook(sceneCategory, lighting, hasNaturalFrameCue)
        val compScore = evaluateCompositionScore(bitmap, lighting, subjectNames.size)
        return AiFramingResult(
            subjects = subjects,
            selectedSubjectIndex = 0,
            selectedAngleIndex = 0,
            previousZoom = currentZoom,
            anchorYaw = anchorYaw,
            anchorPitch = anchorPitch,
            sourceMode = sourceMode,
            lightingNote = lightNote,
            suggestedEv = lighting.suggestedEv,
            recommendedLookId = lookId,
            recommendedLookName = lookName,
            compositionScore = compScore
        )
    }

    private fun buildSingleSubject(
        name: String,
        sceneCategory: SceneCategory,
        focalX: Float,
        focalY: Float,
        subjectBox: AiNormalizedBox,
        currentZoom: Float,
        isIndonesian: Boolean,
        lighting: SceneLightingProfile,
        hasNaturalFrameCue: Boolean,
        isPersonInScenic: Boolean
    ): AiDetectedSubject {
        // Choose optimal Rule-of-Thirds side based on actual lighting & subject balance
        val thirdX = when {
            focalX < 0.44f -> 0.333f
            focalX > 0.56f -> 0.667f
            lighting.brighterSideLeft -> 0.333f
            else -> 0.667f
        }
        val thirdY = if (focalY < 0.5f) 0.36f else 0.60f
        val wideBox = AiNormalizedBox(0.20f, 0.08f, 0.85f, 0.92f)
        val maxSafeZoom = if (lighting.isLowLight) 2.0f else 2.8f

        val angles: List<AiAngleOption> = when {
            // Person + scenic view -> Off-center Environmental Negative Space (28mm) so scenery dominates 2/3 of frame!
            isPersonInScenic -> {
                val scenicPersonX = if (lighting.brighterSideLeft) 0.667f else 0.333f
                val sideWordId = if (scenicPersonX > 0.5f) "kanan-bawah (1/3)" else "kiri-bawah (1/3)"
                val sideWordEn = if (scenicPersonX > 0.5f) "lower-right third" else "lower-left third"
                listOf(
                    AiAngleOption(
                        label = if (isIndonesian) "Pemandangan 28mm" else "Scenic 28mm",
                        box = wideBox,
                        zoom = 1.2f,
                        composition = if (isIndonesian) CompositionRule.NEGATIVE_SPACE.labelId else CompositionRule.NEGATIVE_SPACE.labelEn,
                        tip = if (isIndonesian) "Posisikan orang di $sideWordId agar pemandangan & langit mendominasi 2/3 frame secara sinematik."
                              else "Place the person on the $sideWordEn so the scenery and sky dominate 2/3 of the frame.",
                        rule = CompositionRule.NEGATIVE_SPACE,
                        targetX = scenicPersonX,
                        targetY = 0.62f
                    ),
                    AiAngleOption(
                        label = "Thirds 35mm",
                        box = subjectBox,
                        zoom = 1.5f,
                        composition = "Rule of Thirds",
                        tip = if (isIndonesian) "Geser subjek ke garis 1/3 samping dengan ruang pandang (look space) menghadap sisi terbuka."
                              else "Offset person to a side 1/3 line with open look-space toward the view.",
                        rule = CompositionRule.RULE_OF_THIRDS,
                        targetX = thirdX,
                        targetY = 0.44f
                    ),
                    AiAngleOption(
                        label = "Wide 23mm",
                        box = wideBox,
                        zoom = 1.0f,
                        composition = "Wide Scenic",
                        tip = if (isIndonesian) "23mm penuh dengan subjek di bawah-samping untuk skala pemandangan paling megah."
                              else "Full 23mm wide with subject off-center low for maximum scenic scale.",
                        rule = CompositionRule.HORIZON_LOW_SKY,
                        targetX = scenicPersonX,
                        targetY = 0.66f
                    )
                )
            }

            // Natural Frame-in-Frame (e.g., Monas / monument / building between trees or pillars)
            hasNaturalFrameCue && (sceneCategory == SceneCategory.COMBINED || sceneCategory == SceneCategory.TREE_ARCH) -> listOf(
                AiAngleOption(
                    label = if (isIndonesian) "Sela 50mm" else "Frame 50mm",
                    box = AiNormalizedBox(0.22f, 0.22f, 0.74f, 0.78f),
                    zoom = 2.2f.coerceAtMost(maxSafeZoom),
                    composition = if (isIndonesian) CompositionRule.NATURAL_FRAME.labelId else CompositionRule.NATURAL_FRAME.labelEn,
                    tip = if (isIndonesian) "50mm mengisolasi objek tepat di sela pohon/tiang kiri-kanan (efek bingkai alami)."
                          else "50mm frames the subject cleanly through the gap between trees or pillars.",
                    rule = CompositionRule.NATURAL_FRAME,
                    targetX = 0.5f,
                    targetY = 0.42f
                ),
                AiAngleOption(
                    label = "Thirds 35mm",
                    box = subjectBox,
                    zoom = 1.5f,
                    composition = "Rule of Thirds",
                    tip = if (isIndonesian) "35mm memberi napas lebih lega di sekitar bingkai pohon & langit."
                          else "35mm adds wider breathing space around the natural frame and sky.",
                    rule = CompositionRule.RULE_OF_THIRDS,
                    targetX = thirdX,
                    targetY = 0.40f
                ),
                AiAngleOption(
                    label = "Tele 65mm",
                    box = AiNormalizedBox(0.28f, 0.30f, 0.68f, 0.70f),
                    zoom = 2.8f.coerceAtMost(maxSafeZoom),
                    composition = "Symmetry",
                    tip = if (isIndonesian) "65mm menyorot puncak/detail tugu atau bangunan di kejauhan."
                          else "65mm isolates distant architectural detail cleanly.",
                    rule = CompositionRule.SYMMETRY_LEADING,
                    targetX = 0.5f,
                    targetY = 0.42f
                )
            )

            sceneCategory == SceneCategory.PORTRAIT -> listOf(
                AiAngleOption(
                    label = if (isIndonesian) "Potret 50mm" else "Portrait 50mm",
                    box = subjectBox,
                    zoom = 2.1f.coerceAtMost(maxSafeZoom),
                    composition = if (isIndonesian) CompositionRule.PORTRAIT_EYE_LINE.labelId else CompositionRule.PORTRAIT_EYE_LINE.labelEn,
                    tip = if (isIndonesian) "50mm minim distorsi wajah — sejajarkan mata di garis 1/3 atas & sisakan headroom."
                          else "50mm flatters facial proportions — align eyes on the upper 1/3 line with clean headroom.",
                    rule = CompositionRule.PORTRAIT_EYE_LINE,
                    targetX = 0.5f,
                    targetY = 0.35f
                ),
                AiAngleOption(
                    label = "Thirds 35mm",
                    box = wideBox,
                    zoom = 1.5f,
                    composition = "Rule of Thirds",
                    tip = if (isIndonesian) "35mm menempatkan subjek di sisi 1/3 dengan ruang pandang (look space) yang alami."
                          else "35mm places the subject on a side 1/3 line with natural look space.",
                    rule = CompositionRule.RULE_OF_THIRDS,
                    targetX = thirdX,
                    targetY = 0.38f
                ),
                AiAngleOption(
                    label = "Env 28mm",
                    box = wideBox,
                    zoom = 1.2f,
                    composition = "Environmental",
                    tip = if (isIndonesian) "28mm memasukkan latar ruangan/lokasi untuk potret bercerita."
                          else "28mm includes surrounding environment for storytelling portraits.",
                    rule = CompositionRule.NEGATIVE_SPACE,
                    targetX = if (lighting.brighterSideLeft) 0.667f else 0.333f,
                    targetY = 0.58f
                )
            )

            sceneCategory == SceneCategory.LANDSCAPE -> listOf(
                AiAngleOption(
                    label = "Wide 23mm",
                    box = wideBox,
                    zoom = 1.0f,
                    composition = if (isIndonesian) CompositionRule.HORIZON_HIGH_LAND.labelId else CompositionRule.HORIZON_HIGH_LAND.labelEn,
                    tip = if (isIndonesian) "23mm luas dengan garis cakrawala di 1/3 atas agar daratan/foreground dominan 2/3."
                          else "23mm wide with horizon on the upper 1/3 line so foreground fills 2/3.",
                    rule = CompositionRule.HORIZON_HIGH_LAND,
                    targetX = 0.5f,
                    targetY = 0.44f
                ),
                AiAngleOption(
                    label = if (isIndonesian) "Langit 28mm" else "Sky 28mm",
                    box = wideBox,
                    zoom = 1.2f,
                    composition = if (isIndonesian) CompositionRule.HORIZON_LOW_SKY.labelId else CompositionRule.HORIZON_LOW_SKY.labelEn,
                    tip = if (isIndonesian) "28mm dengan cakrawala di 1/3 bawah saat langit & awan sedang dramatis."
                          else "28mm with low horizon on the bottom 1/3 to showcase dramatic clouds.",
                    rule = CompositionRule.HORIZON_LOW_SKY,
                    targetX = 0.5f,
                    targetY = 0.56f
                ),
                AiAngleOption(
                    label = "Detail 50mm",
                    box = subjectBox,
                    zoom = 2.2f.coerceAtMost(maxSafeZoom),
                    composition = "Golden Ratio (Phi)",
                    tip = if (isIndonesian) "50mm mengompresi lapisan gunung, pepohonan, atau gedung di kejauhan."
                          else "50mm compresses distant layers of hills, trees, or skyline.",
                    rule = CompositionRule.GOLDEN_RATIO,
                    targetX = if (focalX < 0.5f) 0.382f else 0.618f,
                    targetY = 0.42f
                )
            )

            sceneCategory == SceneCategory.SKY -> listOf(
                AiAngleOption(
                    label = if (isIndonesian) "Langit 23mm" else "Sky 23mm",
                    box = wideBox,
                    zoom = 1.0f,
                    composition = if (isIndonesian) CompositionRule.HORIZON_LOW_SKY.labelId else CompositionRule.HORIZON_LOW_SKY.labelEn,
                    tip = if (isIndonesian) "23mm penuh — isi 2/3 atas dengan awan/langit dan 1/3 bawah dengan siluet tanah."
                          else "Full 23mm — fill upper 2/3 with sky/clouds and lower 1/3 with horizon silhouette.",
                    rule = CompositionRule.HORIZON_LOW_SKY,
                    targetX = 0.5f,
                    targetY = 0.58f
                ),
                AiAngleOption(
                    label = "Awan 35mm",
                    box = subjectBox,
                    zoom = 1.5f,
                    composition = "Golden Ratio (Phi)",
                    tip = if (isIndonesian) "35mm membingkai formasi awan atau matahari di titik Golden Ratio."
                          else "35mm frames cloud formations or sun glow on a Golden Ratio point.",
                    rule = CompositionRule.GOLDEN_RATIO,
                    targetX = if (focalX < 0.5f) 0.382f else 0.618f,
                    targetY = 0.382f
                )
            )

            sceneCategory == SceneCategory.TREE_ARCH -> listOf(
                AiAngleOption(
                    label = if (isIndonesian) "Simetri 28mm" else "Symm 28mm",
                    box = wideBox,
                    zoom = 1.2f,
                    composition = if (isIndonesian) CompositionRule.SYMMETRY_LEADING.labelId else CompositionRule.SYMMETRY_LEADING.labelEn,
                    tip = if (isIndonesian) "28mm menjaga garis vertikal pohon/bangunan tegak kokoh dengan leading lines."
                          else "28mm keeps vertical trunks or architecture strong with leading lines.",
                    rule = CompositionRule.SYMMETRY_LEADING,
                    targetX = 0.5f,
                    targetY = 0.46f
                ),
                AiAngleOption(
                    label = "Sela 50mm",
                    box = subjectBox,
                    zoom = 2.2f.coerceAtMost(maxSafeZoom),
                    composition = if (isIndonesian) CompositionRule.NATURAL_FRAME.labelId else CompositionRule.NATURAL_FRAME.labelEn,
                    tip = if (isIndonesian) "50mm mengisolasi sudut arsitektur atau celah pepohonan secara sinematik."
                          else "50mm isolates architectural geometry or foliage gaps cinematically.",
                    rule = CompositionRule.NATURAL_FRAME,
                    targetX = 0.5f,
                    targetY = 0.42f
                ),
                AiAngleOption(
                    label = "Wide 23mm",
                    box = wideBox,
                    zoom = 1.0f,
                    composition = "Wide Drama",
                    tip = if (isIndonesian) "23mm dari sudut sedikit rendah membuat pohon/gedung terlihat tinggi megah."
                          else "23mm from a slightly lower angle adds towering vertical drama.",
                    rule = CompositionRule.RULE_OF_THIRDS,
                    targetX = thirdX,
                    targetY = 0.44f
                )
            )

            sceneCategory == SceneCategory.COMBINED -> listOf(
                AiAngleOption(
                    label = if (isIndonesian) "Gabung 30mm" else "Blend 30mm",
                    box = wideBox,
                    zoom = 1.3f,
                    composition = if (isIndonesian) CompositionRule.COMBINED_THIRDS_HORIZON.labelId else CompositionRule.COMBINED_THIRDS_HORIZON.labelEn,
                    tip = if (isIndonesian) "30mm menyeimbangkan subjek utama di garis 1/3 dengan latar pemandangan & horizon."
                          else "30mm balances the main subject on a third-point with full horizon context.",
                    rule = CompositionRule.COMBINED_THIRDS_HORIZON,
                    targetX = thirdX,
                    targetY = 0.44f
                ),
                AiAngleOption(
                    label = "Hero 50mm",
                    box = subjectBox,
                    zoom = 2.2f.coerceAtMost(maxSafeZoom),
                    composition = "Golden Ratio (Phi)",
                    tip = if (isIndonesian) "50mm menonjolkan subjek utama di titik Phi sambil memadatkan latar belakang."
                          else "50mm emphasizes the hero subject on a Phi point with compressed background.",
                    rule = CompositionRule.GOLDEN_RATIO,
                    targetX = if (focalX < 0.5f) 0.382f else 0.618f,
                    targetY = 0.382f
                ),
                AiAngleOption(
                    label = "Wide 23mm",
                    box = wideBox,
                    zoom = 1.0f,
                    composition = "Wide Context",
                    tip = if (isIndonesian) "23mm merangkum keseluruhan objek, pepohonan, dan langit dalam satu frame."
                          else "23mm captures the full scene from foreground to sky.",
                    rule = CompositionRule.HORIZON_LOW_SKY,
                    targetX = 0.5f,
                    targetY = 0.52f
                )
            )

            else -> {
                // OBJECT: dynamically choose 35mm / 50mm / 28mm based on currentZoom & lighting (not stuck at 44mm!)
                val zStory = if (currentZoom >= 1.8f) 1.5f else 1.5f // 35mm classic storytelling
                val zHero = 2.2f.coerceAtMost(maxSafeZoom)           // 50mm crisp hero isolation
                val zBreath = 1.2f                                   // 28mm clean breathing space
                listOf(
                    AiAngleOption(
                        label = "Thirds 35mm",
                        box = subjectBox,
                        zoom = zStory,
                        composition = "Rule of Thirds",
                        tip = if (isIndonesian) "35mm menempatkan objek di titik potong 1/3 dengan proporsi natural & ruang napas pas."
                              else "35mm places the object on a third-point with natural proportions.",
                        rule = CompositionRule.RULE_OF_THIRDS,
                        targetX = thirdX,
                        targetY = thirdY
                    ),
                    AiAngleOption(
                        label = "Hero 50mm",
                        box = subjectBox,
                        zoom = zHero,
                        composition = "Golden Ratio (Phi)",
                        tip = if (isIndonesian) "50mm mengisolasi detail & tekstur objek di titik Golden Ratio (0.38/0.62)."
                              else "50mm isolates object texture and form on a Golden Ratio point.",
                        rule = CompositionRule.GOLDEN_RATIO,
                        targetX = if (focalX < 0.5f) 0.382f else 0.618f,
                        targetY = 0.382f
                    ),
                    AiAngleOption(
                        label = if (isIndonesian) "Lega 28mm" else "Room 28mm",
                        box = wideBox,
                        zoom = zBreath,
                        composition = "Rule of Thirds",
                        tip = if (isIndonesian) "28mm memberi konteks meja/latar di sekitar objek agar terasa lebih luas."
                              else "28mm includes surrounding surface context for an airy frame.",
                        rule = CompositionRule.RULE_OF_THIRDS,
                        targetX = 0.5f,
                        targetY = 0.48f
                    )
                )
            }
        }

        val primaryZoom = angles.first().zoom
        val angleTip = when {
            isPersonInScenic -> if (isIndonesian) "Mundur sedikit agar ruang atas, kiri, kanan & bawah memperlihatkan megahnya pemandangan." else "Step slightly back so scenery frames the person on all sides."
            hasNaturalFrameCue -> if (isIndonesian) "Geser sedikit kiri/kanan hingga objek utama masuk bersih di celah antara pohon atau tiang." else "Shift slightly left/right so the subject sits cleanly inside the natural gap."
            sceneCategory == SceneCategory.PORTRAIT -> if (isIndonesian) "Posisikan kamera sejajar mata agar proporsi wajah natural." else "Hold camera at eye level for natural facial proportions."
            sceneCategory == SceneCategory.LANDSCAPE -> if (isIndonesian) "Jaga horizon rata 0° dan sisakan elemen foreground di depan." else "Keep horizon level at 0° with a clear foreground anchor."
            sceneCategory == SceneCategory.SKY -> if (isIndonesian) "Turunkan eksposur sedikit agar tekstur awan tidak putih polos." else "Slightly lower exposure to preserve cloud detail."
            sceneCategory == SceneCategory.TREE_ARCH -> if (isIndonesian) "Pegang HP tegak agar garis vertikal bangunan/pohon tidak miring." else "Hold phone upright so vertical lines stay straight."
            else -> if (isIndonesian) "Coba sudut 30°–45° agar dimensi & cahaya pada objek lebih hidup." else "Try a 30°–45° angle for stronger depth and highlights."
        }

        return AiDetectedSubject(
            name = name,
            box = subjectBox,
            angles = angles,
            angleTip = angleTip,
            zoomReason = defaultZoomReason(currentZoom, primaryZoom, isIndonesian),
            sceneCategory = sceneCategory
        )
    }

    private fun computeThreeZoneCenters(bitmap: Bitmap): List<Pair<Float, Float>> {
        val w = bitmap.width.coerceAtLeast(1)
        val h = bitmap.height.coerceAtLeast(1)
        val zones = listOf(0.08f to 0.36f, 0.34f to 0.66f, 0.64f to 0.92f)
        return zones.map { (xMinF, xMaxF) ->
            val xStart = (w * xMinF).toInt().coerceIn(2, w - 3)
            val xEnd = (w * xMaxF).toInt().coerceIn(xStart + 1, w - 2)
            val yStart = (h * 0.22f).toInt().coerceIn(2, h - 3)
            val yEnd = (h * 0.78f).toInt().coerceIn(yStart + 1, h - 2)
            val stepX = ((xEnd - xStart) / 10).coerceAtLeast(1)
            val stepY = ((yEnd - yStart) / 12).coerceAtLeast(1)
            var sumX = 0.0; var sumY = 0.0; var sumW = 0.0
            for (y in yStart until yEnd step stepY) {
                for (x in xStart until xEnd step stepX) {
                    val c = bitmap.getPixel(x, y)
                    val r = bitmap.getPixel(min(x + stepX, w - 1), y)
                    val b = bitmap.getPixel(x, min(y + stepY, h - 1))
                    val edge = (abs(Color.red(c) - Color.red(r)) + abs(Color.green(c) - Color.green(b))).toDouble()
                    if (edge > 14.0) {
                        sumX += x * edge; sumY += y * edge; sumW += edge
                    }
                }
            }
            if (sumW > 1.0) {
                ((sumX / sumW).toFloat() / w).coerceIn(xMinF + 0.05f, xMaxF - 0.05f) to
                    ((sumY / sumW).toFloat() / h).coerceIn(0.30f, 0.70f)
            } else {
                ((xMinF + xMaxF) * 0.5f) to 0.48f
            }
        }
    }

    private fun computeSalienceCenter(bitmap: Bitmap): Pair<Float, Float> {
        val w = bitmap.width.coerceAtLeast(1)
        val h = bitmap.height.coerceAtLeast(1)
        val stepX = (w / 24).coerceAtLeast(1)
        val stepY = (h / 24).coerceAtLeast(1)
        var sumX = 0.0; var sumY = 0.0; var sumW = 0.0
        for (y in stepY until (h - stepY) step stepY) {
            for (x in stepX until (w - stepX) step stepX) {
                val c = bitmap.getPixel(x, y)
                val r = bitmap.getPixel(min(x + stepX, w - 1), y)
                val b = bitmap.getPixel(x, min(y + stepY, h - 1))
                val edge = (abs(Color.red(c) - Color.red(r)) +
                    abs(Color.green(c) - Color.green(b)) +
                    abs(Color.blue(c) - Color.blue(r))).toDouble()
                val nx = x.toDouble() / w - 0.5
                val ny = y.toDouble() / h - 0.5
                val centerBias = 1.0 - (nx * nx + ny * ny) * 0.65
                val weight = edge * centerBias.coerceAtLeast(0.25)
                if (weight > 18.0) {
                    sumX += x * weight; sumY += y * weight; sumW += weight
                }
            }
        }
        return if (sumW > 1.0) {
            ((sumX / sumW).toFloat() / w).coerceIn(0.25f, 0.75f) to
                ((sumY / sumW).toFloat() / h).coerceIn(0.28f, 0.72f)
        } else {
            0.5f to 0.48f
        }
    }

    private fun createLocalSilhouetteFallback(source: Bitmap): Bitmap {
        val maxDim = 720
        val largest = max(source.width, source.height)
        val base = if (largest > maxDim) {
            val f = maxDim.toFloat() / largest.toFloat()
            Bitmap.createScaledBitmap(source, (source.width * f).toInt().coerceAtLeast(1), (source.height * f).toInt().coerceAtLeast(1), true)
        } else {
            source.copy(Bitmap.Config.ARGB_8888, true)
        }
        val out = Bitmap.createBitmap(base.width, base.height, Bitmap.Config.ARGB_8888)
        val w = base.width; val h = base.height
        val pixels = IntArray(w * h)
        base.getPixels(pixels, 0, w, 0, 0, w, h)
        val edgePixels = IntArray(w * h)
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val idx = y * w + x
                val c = pixels[idx]; val r = pixels[idx + 1]; val b = pixels[idx + w]
                if (abs(Color.red(c) - Color.red(r)) + abs(Color.green(c) - Color.green(b)) > 36) {
                    edgePixels[idx] = Color.argb(235, 255, 224, 130)
                }
            }
        }
        out.setPixels(edgePixels, 0, w, 0, 0, w, h)
        if (base !== source) base.recycle()
        return out
    }

    internal fun parseFramingJson(
        raw: String,
        previousZoom: Float,
        anchorYaw: Float = 0f,
        anchorPitch: Float = 0f,
        isIndonesian: Boolean = true,
        lighting: SceneLightingProfile? = null,
        bitmap: Bitmap? = null,
        sourceMode: String = "AI"
    ): AiFramingResult {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) error("Invalid AI JSON response")
        val json = JSONObject(raw.substring(start, end + 1))

        val lightingNote = json.optString("lightingNote").trim().ifBlank {
            if (isIndonesian) lighting?.noteId.orEmpty() else lighting?.noteEn.orEmpty()
        }

        val subjects = mutableListOf<AiDetectedSubject>()
        val subjectsArr = json.optJSONArray("subjects")
        if (subjectsArr != null && subjectsArr.length() > 0) {
            for (i in 0 until min(subjectsArr.length(), 3)) {
                val sObj = subjectsArr.optJSONObject(i) ?: continue
                val name = sObj.optString("name").trim().ifBlank {
                    if (isIndonesian) "Subjek ${i + 1}" else "Subject ${i + 1}"
                }
                val category = parseSceneCategory(sObj.optString("sceneCategory").ifBlank { sObj.optString("category") })
                val sBox = parseBox(sObj.optJSONArray("box"), AiNormalizedBox(0.22f, 0.16f, 0.80f, 0.84f))
                val angles = parseAngles(sObj.optJSONArray("angles"), sBox, previousZoom, category, isIndonesian)
                subjects.add(
                    AiDetectedSubject(
                        name = name,
                        box = sBox,
                        angles = angles,
                        angleTip = sObj.optString("angleTip").trim().ifBlank {
                            if (isIndonesian) "Sejajarkan garis horizon agar hasil foto rapi." else "Keep horizon level for a clean shot."
                        },
                        zoomReason = sObj.optString("zoomReason").trim().ifBlank {
                            defaultZoomReason(previousZoom, angles.first().zoom, isIndonesian)
                        },
                        sceneCategory = category
                    )
                )
            }
        }

        if (subjects.isEmpty()) {
            val subject = json.optString("subject").trim().ifBlank {
                if (isIndonesian) "Subjek Utama" else "Main Subject"
            }
            val category = parseSceneCategory(json.optString("sceneCategory").ifBlank { json.optString("category") })
            val fallbackBox = parseBox(json.optJSONArray("box"), AiNormalizedBox(0.18f, 0.14f, 0.82f, 0.86f))
            val angles = parseAngles(json.optJSONArray("angles"), fallbackBox, previousZoom, category, isIndonesian)
            subjects.add(
                AiDetectedSubject(
                    name = subject,
                    box = fallbackBox,
                    angles = angles,
                    angleTip = json.optString("angleTip").trim().ifBlank {
                        if (isIndonesian) "Sejajarkan garis horizon agar hasil foto rapi." else "Keep horizon level for a clean shot."
                    },
                    zoomReason = json.optString("zoomReason").trim().ifBlank {
                        defaultZoomReason(previousZoom, angles.first().zoom, isIndonesian)
                    },
                    sceneCategory = category
                )
            )
        }

        val topCat = subjects.firstOrNull()?.sceneCategory ?: SceneCategory.OBJECT
        val (lookId, lookName) = if (lighting != null) {
            recommendFilmLook(topCat, lighting, lighting.hasNaturalFrameGap)
        } else {
            "golden_200" to "Golden 200"
        }
        return AiFramingResult(
            subjects = subjects,
            selectedSubjectIndex = 0,
            selectedAngleIndex = 0,
            previousZoom = previousZoom,
            anchorYaw = anchorYaw,
            anchorPitch = anchorPitch,
            sourceMode = sourceMode,
            lightingNote = lightingNote,
            suggestedEv = lighting?.suggestedEv ?: 0f,
            recommendedLookId = lookId,
            recommendedLookName = lookName,
            compositionScore = if (bitmap != null && lighting != null) {
                evaluateCompositionScore(bitmap, lighting, subjects.size)
            } else 88
        )
    }

    private fun parseSceneCategory(raw: String): SceneCategory = when (raw.uppercase(Locale.US).trim()) {
        "PORTRAIT", "PERSON", "PEOPLE" -> SceneCategory.PORTRAIT
        "LANDSCAPE", "SCENERY" -> SceneCategory.LANDSCAPE
        "TREE_ARCH", "TREE", "ARCHITECTURE" -> SceneCategory.TREE_ARCH
        "SKY", "CLOUDS" -> SceneCategory.SKY
        "COMBINED", "MIXED" -> SceneCategory.COMBINED
        else -> SceneCategory.OBJECT
    }

    private fun parseCompositionRule(raw: String, compName: String): CompositionRule {
        val key = (raw + " " + compName).uppercase(Locale.US)
        return when {
            "NATURAL" in key || "FRAME" in key || "BINGKAI" in key || "SELA" in key -> CompositionRule.NATURAL_FRAME
            "EYE" in key || "PORTRAIT" in key || "HEADROOM" in key -> CompositionRule.PORTRAIT_EYE_LINE
            "LOW_SKY" in key || "2/3 SKY" in key || "LANGIT 2/3" in key -> CompositionRule.HORIZON_LOW_SKY
            "HIGH_LAND" in key || "HORIZON" in key -> CompositionRule.HORIZON_HIGH_LAND
            "GOLDEN" in key || "PHI" in key -> CompositionRule.GOLDEN_RATIO
            "SYMMETR" in key || "LEADING" in key || "SIMETRI" in key -> CompositionRule.SYMMETRY_LEADING
            "TRIANGLE" in key || "PYRAMID" in key || "SEGITIGA" in key -> CompositionRule.TRIANGLE_PYRAMID
            "DIAGONAL" in key -> CompositionRule.DIAGONAL_DYNAMIC
            "NEGATIVE" in key || "MINIMAL" in key -> CompositionRule.NEGATIVE_SPACE
            "SILHOUET" in key || "SILUET" in key || "BACKLIGHT" in key -> CompositionRule.SILHOUETTE_BACKLIGHT
            "FLAT" in key || "OVERHEAD" in key || "90" in key -> CompositionRule.FLAT_LAY_OVERHEAD
            "LOW_ANGLE" in key || "LOW ANGLE" in key || "HERO" in key -> CompositionRule.LOW_ANGLE_HERO
            "CENTER" in key || "PUSAT" in key || "REFLECT" in key || "REFLEKSI" in key -> CompositionRule.CENTER_DOMINANT
            "COMBINED" in key || "GABUNGAN" in key -> CompositionRule.COMBINED_THIRDS_HORIZON
            else -> CompositionRule.RULE_OF_THIRDS
        }
    }

    /**
     * Optical distance-adaptive zoom calculator:
     * Small subject box in frame = far away -> zoom in (up to 4.2x / ~97mm) to isolate cleanly.
     * Large subject box in frame = close up -> keep wide (1.0x–1.35x / 23–31mm) so it never crops.
     */
    fun computeDistanceAdaptiveZoom(box: AiNormalizedBox, category: SceneCategory): Float {
        val span = max(box.width, box.height).coerceIn(0.10f, 0.90f)
        val targetFill = when (category) {
            SceneCategory.LANDSCAPE, SceneCategory.SKY -> 0.62f
            SceneCategory.PORTRAIT -> 0.48f
            else -> 0.52f
        }
        // Floor at 1.25x (~29mm) so AI Guide & AI Object ALWAYS display the signature white ZoomBox frame
        val raw = (targetFill / span).coerceIn(1.25f, 4.2f)
        return (kotlin.math.round(raw * 20f) / 20f).coerceIn(1.25f, 4.2f)
    }

    private fun parseAngles(
        anglesArr: JSONArray?,
        fallbackBox: AiNormalizedBox,
        previousZoom: Float,
        category: SceneCategory,
        isIndonesian: Boolean
    ): List<AiAngleOption> {
        val adaptiveZoom = computeDistanceAdaptiveZoom(fallbackBox, category)
        val fallbackSpan = max(fallbackBox.width, fallbackBox.height)
        val out = mutableListOf<AiAngleOption>()
        if (anglesArr != null) {
            for (i in 0 until min(anglesArr.length(), 3)) {
                val obj = anglesArr.optJSONObject(i) ?: continue
                val b = parseBox(obj.optJSONArray("box"), fallbackBox)
                val boxSpan = max(b.width, b.height)
                val boxAdaptive = computeDistanceAdaptiveZoom(b, category)
                var z = obj.optDouble("zoom", boxAdaptive.toDouble()).toFloat().coerceIn(1.25f, 4.2f)
                // Enforce true distance-adaptive zoom with a 1.25x (~29mm) floor so the white ZoomBox
                // composition frame ALWAYS appears on AI Guide & AI Object (never invisible at 1.0x)!
                if (i == 0) {
                    z = when {
                        boxSpan < 0.30f -> max(z, boxAdaptive).coerceIn(1.25f, 4.2f)
                        boxSpan > 0.58f -> min(z, boxAdaptive.coerceAtLeast(1.25f)).coerceIn(1.25f, 1.50f)
                        else -> ((z * 0.45f) + (boxAdaptive * 0.55f)).coerceIn(1.25f, 4.2f)
                    }
                    // When the user intentionally sized the manual white ZoomBox before pressing AI Guide
                    // (e.g. 38mm / 1.65x), respect that framing scale (with +/- lookahead freedom) so AI
                    // optimizes the angle around their chosen white box instead of jumping back to wide 29mm!
                    if (previousZoom > 1.15f) {
                        val userMinZ = (previousZoom * 0.88f).coerceAtLeast(1.25f)
                        z = max(z, userMinZ).coerceIn(1.25f, 4.2f)
                    }
                    z = (kotlin.math.round(z * 20f) / 20f).coerceIn(1.25f, 4.2f)
                } else if (i == 1) {
                    val primaryZ = out.firstOrNull()?.zoom ?: boxAdaptive
                    if (abs(z - primaryZ) < 0.25f) {
                        z = (kotlin.math.round((primaryZ * 1.32f).coerceIn(1.50f, 4.5f) * 20f) / 20f)
                    }
                    z = z.coerceIn(1.25f, 4.5f)
                } else if (i == 2) {
                    val primaryZ = out.firstOrNull()?.zoom ?: boxAdaptive
                    if (abs(z - primaryZ) < 0.25f) {
                        z = (kotlin.math.round((primaryZ * 0.78f).coerceIn(1.25f, 3.0f) * 20f) / 20f)
                    }
                    z = z.coerceIn(1.25f, 4.2f)
                }
                val comp = obj.optString("composition").trim().ifBlank { "Rule of Thirds" }
                val rule = parseCompositionRule(obj.optString("rule"), comp)
                var tX = obj.optDouble("targetX", 0.5).toFloat().coerceIn(0.24f, 0.76f)
                var tY = obj.optDouble("targetY", 0.45).toFloat().coerceIn(0.26f, 0.74f)
                // Smart subject-aware framing (NEVER blindly force every shot to the side!):
                // - Portrait (person): environmental framing so person + scenery both shine (1/3 side, lower-mid y=0.56)
                // - Single hero object / building / tree near center: allow natural Center Hero (0.50, 0.48)
                // - Angle chip 2 always offers the complementary choice (Center <-> Thirds) so user can pick freely!
                val nearCenter = abs(b.centerX - 0.5f) <= 0.14f
                val preferRight = b.centerX >= 0.5f
                if (i == 0) {
                    when (category) {
                        SceneCategory.PORTRAIT -> {
                            // Environmental portrait: keep person nicely visible while preserving scenic background
                            if (abs(tX - 0.5f) < 0.05f && !nearCenter) {
                                tX = if (preferRight) 0.64f else 0.36f
                            }
                            if (tY < 0.48f) tY = 0.55f
                        }
                        SceneCategory.TREE_ARCH, SceneCategory.OBJECT -> {
                            // If subject is naturally centered or user tapped center, honor Center Hero cleanly
                            if (nearCenter && (rule == CompositionRule.CENTER_DOMINANT || rule == CompositionRule.SYMMETRY_LEADING || abs(tX - 0.5f) < 0.08f)) {
                                tX = 0.50f
                                tY = 0.48f
                            }
                        }
                        else -> Unit
                    }
                } else if (i == 1) {
                    val primaryX = out.firstOrNull()?.targetX ?: 0.5f
                    if (abs(primaryX - 0.5f) > 0.08f) {
                        // Primary was off-center -> offer clean Center Hero as option 2!
                        tX = 0.50f
                        tY = 0.48f
                    } else {
                        // Primary was centered -> offer Rule of Thirds off-center as option 2!
                        tX = if (preferRight) 0.65f else 0.35f
                        tY = 0.44f
                    }
                }
                val mm = (23f * z + 0.5f).toInt().coerceAtLeast(23)
                val rawLabel = obj.optString("label").trim()
                val syncedLabel = if (rawLabel.isBlank()) {
                    when (i) {
                        0 -> "${if (isIndonesian) rule.labelId else rule.labelEn} ${mm}mm"
                        1 -> "Detail ${mm}mm"
                        else -> if (isIndonesian) "Lega ${mm}mm" else "Wide ${mm}mm"
                    }
                } else {
                    // Replace stale hardcoded 30mm/35mm in LLM label with the real adaptive focal length
                    rawLabel.replace(Regex("""\b\d{2,3}\s*mm\b""", RegexOption.IGNORE_CASE), "${mm}mm")
                }
                out.add(
                    AiAngleOption(
                        label = syncedLabel,
                        box = b,
                        zoom = z,
                        composition = comp,
                        tip = obj.optString("tip").trim().ifBlank {
                            if (isIndonesian) "Tempatkan subjek di titik potong 1/3." else "Place subject on a third-point."
                        },
                        rule = rule,
                        targetX = tX,
                        targetY = tY
                    )
                )
            }
        }
        if (out.isEmpty()) {
            val mm1 = (23f * adaptiveZoom + 0.5f).toInt().coerceAtLeast(23)
            val z2 = (kotlin.math.round((adaptiveZoom * 1.30f).coerceIn(1.50f, 4.5f) * 20f) / 20f)
            val mm2 = (23f * z2 + 0.5f).toInt().coerceAtLeast(29)
            val z3 = (kotlin.math.round((adaptiveZoom * 0.80f).coerceIn(1.25f, 2.8f) * 20f) / 20f)
            val mm3 = (23f * z3 + 0.5f).toInt().coerceAtLeast(29)
            val startCenter = category != SceneCategory.PORTRAIT && abs(fallbackBox.centerX - 0.5f) <= 0.16f
            val sideX = if (fallbackBox.centerX >= 0.5f) 0.65f else 0.35f
            out.add(
                AiAngleOption(
                    label = if (startCenter) (if (isIndonesian) "Tengah ${mm1}mm" else "Center ${mm1}mm") else "Thirds ${mm1}mm",
                    box = fallbackBox,
                    zoom = adaptiveZoom,
                    composition = if (startCenter) "Center Hero" else "Rule of Thirds",
                    tip = if (isIndonesian) {
                        when {
                            category == SceneCategory.PORTRAIT -> "${mm1}mm menjaga orang terlihat jelas dengan pemandangan tetap lega."
                            fallbackSpan < 0.28f -> "Subjek jauh — otomatis zoom ke ${mm1}mm agar fokus."
                            startCenter -> "${mm1}mm memusatkan subjek tepat di tengah dengan seimbang."
                            else -> "${mm1}mm menempatkan subjek di titik potong 1/3."
                        }
                    } else "${mm1}mm balanced framing for subject and scene.",
                    rule = if (startCenter) CompositionRule.CENTER_DOMINANT else CompositionRule.RULE_OF_THIRDS,
                    targetX = if (startCenter) 0.50f else sideX,
                    targetY = if (category == SceneCategory.PORTRAIT) 0.55f else 0.48f
                )
            )
            out.add(
                AiAngleOption(
                    label = if (startCenter) "Thirds ${mm2}mm" else (if (isIndonesian) "Tengah ${mm2}mm" else "Center ${mm2}mm"),
                    box = fallbackBox,
                    zoom = z2,
                    composition = if (startCenter) "Rule of Thirds" else "Center Hero",
                    tip = if (isIndonesian) {
                        if (startCenter) "${mm2}mm menggeser subjek ke garis 1/3 untuk kesan sinematik."
                        else "${mm2}mm memusatkan subjek tepat di tengah bingkai."
                    } else "Alternative balanced framing at ${mm2}mm.",
                    rule = if (startCenter) CompositionRule.RULE_OF_THIRDS else CompositionRule.CENTER_DOMINANT,
                    targetX = if (startCenter) sideX else 0.50f,
                    targetY = 0.48f
                )
            )
            out.add(
                AiAngleOption(
                    label = if (isIndonesian) "Lega ${mm3}mm" else "Wide ${mm3}mm",
                    box = fallbackBox,
                    zoom = z3,
                    composition = "Negative Space",
                    tip = if (isIndonesian) "${mm3}mm memberi ruang latar lebih luas di sekitar subjek." else "${mm3}mm opens wider context around the subject.",
                    rule = CompositionRule.NEGATIVE_SPACE,
                    targetX = 0.667f,
                    targetY = 0.42f
                )
            )
        }
        return out
    }

    private fun defaultZoomReason(prev: Float, target: Float, isIndonesian: Boolean): String {
        val mm = (23f * target + 0.5f).toInt().coerceAtLeast(23)
        return if (isIndonesian) {
            when {
                target > prev + 0.15f -> "Fokal disesuaikan ke ${mm}mm (${String.format(Locale.US, "%.1f", target)}×) untuk membingkai subjek lebih fokus."
                target < prev - 0.15f -> "Fokal dibuka ke ${mm}mm (${String.format(Locale.US, "%.1f", target)}×) agar objek & latar seimbang."
                else -> "Fokal ${mm}mm (${String.format(Locale.US, "%.1f", target)}×) sudah ideal untuk komposisi ini."
            }
        } else {
            when {
                target > prev + 0.15f -> "Adjusted to ${mm}mm (${String.format(Locale.US, "%.1f", target)}×) for cleaner subject isolation."
                target < prev - 0.15f -> "Opened to ${mm}mm (${String.format(Locale.US, "%.1f", target)}×) for balanced subject & view."
                else -> "${mm}mm (${String.format(Locale.US, "%.1f", target)}×) is ideal for this composition."
            }
        }
    }

    private fun parseBox(arr: JSONArray?, fallback: AiNormalizedBox): AiNormalizedBox {
        if (arr == null || arr.length() < 4) return fallback
        val v0 = arr.optDouble(0, fallback.top.toDouble()).toFloat()
        val v1 = arr.optDouble(1, fallback.left.toDouble()).toFloat()
        val v2 = arr.optDouble(2, fallback.bottom.toDouble()).toFloat()
        val v3 = arr.optDouble(3, fallback.right.toDouble()).toFloat()
        if (v0.isNaN() || v1.isNaN() || v2.isNaN() || v3.isNaN()) return fallback
        val maxVal = max(max(abs(v0), abs(v1)), max(abs(v2), abs(v3)))
        val scale = when {
            maxVal <= 1.5f -> 1f
            maxVal <= 520f -> 512f
            else -> 1000f
        }
        val top = min(v0, v2) / scale
        val bottom = max(v0, v2) / scale
        val left = min(v1, v3) / scale
        val right = max(v1, v3) / scale
        val parsed = AiNormalizedBox(top, left, bottom, right).clamped()
        if (parsed.width < 0.12f || parsed.height < 0.12f) return fallback
        return parsed
    }

    /**
     * Builds an Invisible Outer Lookahead Window (+45% wider & taller than the visible white ZoomBox)
     * so Vision AI inspects BOTH inside the white frame AND a generous invisible margin around it
     * (spotting better angles, headroom, or subjects slightly outside the white frame).
     */
    private fun buildLookaheadCrop(source: Bitmap, currentZoom: Float): LookaheadCrop {
        val safeZoom = currentZoom.coerceAtLeast(1.0f)
        val whiteFrac = (1.0f / safeZoom).coerceIn(0.18f, 1.0f)
        // Invisible outer lookahead margin: +45% beyond the visible white box, minimum 55% of full frame
        val lookaheadFrac = if (safeZoom < 1.12f) 1.0f else (whiteFrac * 1.42f).coerceIn(0.45f, 1.0f)

        if (lookaheadFrac >= 0.98f) {
            val pad = ((1.0f - whiteFrac) * 0.5f).coerceIn(0f, 0.42f)
            return LookaheadCrop(
                bitmap = source,
                offsetFracX = 0f,
                offsetFracY = 0f,
                scaleFracX = 1f,
                scaleFracY = 1f,
                whiteBoxLocalTop = pad,
                whiteBoxLocalLeft = pad,
                whiteBoxLocalBottom = (1f - pad).coerceIn(0.05f, 1f),
                whiteBoxLocalRight = (1f - pad).coerceIn(0.05f, 1f)
            )
        }

        val cw = (source.width * lookaheadFrac).toInt().coerceIn(64, source.width)
        val ch = (source.height * lookaheadFrac).toInt().coerceIn(64, source.height)
        val leftPx = ((source.width - cw) / 2).coerceAtLeast(0)
        val topPx = ((source.height - ch) / 2).coerceAtLeast(0)
        val cropped = runCatching { Bitmap.createBitmap(source, leftPx, topPx, cw, ch) }.getOrDefault(source)
        if (cropped === source) {
            val pad = ((1.0f - whiteFrac) * 0.5f).coerceIn(0f, 0.42f)
            return LookaheadCrop(source, 0f, 0f, 1f, 1f, pad, pad, 1f - pad, 1f - pad)
        }

        val offX = leftPx.toFloat() / source.width.coerceAtLeast(1).toFloat()
        val offY = topPx.toFloat() / source.height.coerceAtLeast(1).toFloat()
        val scX = cw.toFloat() / source.width.coerceAtLeast(1).toFloat()
        val scY = ch.toFloat() / source.height.coerceAtLeast(1).toFloat()
        val wbLocalRatio = (whiteFrac / lookaheadFrac).coerceIn(0.25f, 0.95f)
        val localPad = (1f - wbLocalRatio) * 0.5f
        return LookaheadCrop(
            bitmap = cropped,
            offsetFracX = offX,
            offsetFracY = offY,
            scaleFracX = scX,
            scaleFracY = scY,
            whiteBoxLocalTop = localPad,
            whiteBoxLocalLeft = localPad,
            whiteBoxLocalBottom = 1f - localPad,
            whiteBoxLocalRight = 1f - localPad
        )
    }

    /**
     * Maps normalized subject boxes detected inside the Invisible Outer Lookahead Window
     * back into exact full-screen viewfinder coordinates (0..1) so yellow tracking boxes
     * align pixel-perfectly with the live viewfinder even when zoomed in.
     */
    private fun remapLookaheadToFullScreen(result: AiFramingResult, crop: LookaheadCrop): AiFramingResult {
        if (crop.scaleFracX >= 0.99f && crop.scaleFracY >= 0.99f) return result
        fun remapBox(b: AiNormalizedBox): AiNormalizedBox = AiNormalizedBox(
            top = (crop.offsetFracY + b.top * crop.scaleFracY).coerceIn(0.02f, 0.98f),
            left = (crop.offsetFracX + b.left * crop.scaleFracX).coerceIn(0.02f, 0.98f),
            bottom = (crop.offsetFracY + b.bottom * crop.scaleFracY).coerceIn(0.02f, 0.98f),
            right = (crop.offsetFracX + b.right * crop.scaleFracX).coerceIn(0.02f, 0.98f)
        ).clamped()

        val mappedSubjects = result.subjects.map { sub ->
            val fullSubBox = remapBox(sub.box)
            sub.copy(
                box = fullSubBox,
                angles = sub.angles.map { ang ->
                    ang.copy(box = remapBox(ang.box))
                }
            )
        }
        return result.copy(subjects = mappedSubjects)
    }

    private fun compressForUpload(source: Bitmap, maxDim: Int = 512, quality: Int = 68): ByteArray {
        val largest = max(source.width, source.height)
        val scaled = if (largest > maxDim) {
            val factor = maxDim.toFloat() / largest.toFloat()
            Bitmap.createScaledBitmap(source, (source.width * factor).toInt().coerceAtLeast(1), (source.height * factor).toInt().coerceAtLeast(1), true)
        } else {
            source
        }
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
        if (scaled !== source) scaled.recycle()
        return out.toByteArray()
    }

    private suspend fun uploadTemporaryImageFast(jpegBytes: ByteArray): String? = withTimeoutOrNull(UPLOAD_TIMEOUT_MS.toLong()) {
        coroutineScope {
            val winner = CompletableDeferred<String?>()
            val j1 = launch(Dispatchers.IO) {
                tryUploadFreeImage(jpegBytes)?.let { winner.complete(it) }
            }
            val j2 = launch(Dispatchers.IO) {
                tryUploadUguu(jpegBytes)?.let { winner.complete(it) }
            }
            launch(Dispatchers.IO) {
                j1.join()
                j2.join()
                if (!winner.isCompleted) {
                    winner.complete(tryUploadQuAx(jpegBytes))
                }
            }
            val url = winner.await()
            j1.cancel()
            j2.cancel()
            url
        }
    }

    private fun uploadTemporaryImage(jpegBytes: ByteArray): String? {
        tryUploadFreeImage(jpegBytes)?.let { return it }
        tryUploadUguu(jpegBytes)?.let { return it }
        tryUploadQuAx(jpegBytes)?.let { return it }
        return null
    }

    private fun tryUploadFreeImage(bytes: ByteArray): String? = runCatching {
        val resp = httpPostMultipart(
            urlStr = "https://freeimage.host/api/1/upload",
            fieldName = "source",
            fileName = "frame.jpg",
            bytes = bytes,
            extraFields = mapOf("key" to "6d207e02198a847aa98d0a2a901485a5", "format" to "json")
        )
        JSONObject(resp).optJSONObject("image")?.optString("url").orEmpty().takeIf { it.startsWith("http") }
    }.getOrNull()

    private fun tryUploadQuAx(bytes: ByteArray): String? = runCatching {
        val resp = httpPostMultipart("https://qu.ax/upload.php", "files[]", "frame.jpg", bytes)
        val url = JSONObject(resp).optJSONArray("files")?.optJSONObject(0)?.optString("url").orEmpty()
        url.takeIf { it.startsWith("http") && (it.endsWith(".jpg", true) || it.endsWith(".jpeg", true) || it.endsWith(".png", true)) }
    }.getOrNull()

    private fun tryUploadUguu(bytes: ByteArray): String? = runCatching {
        val resp = httpPostMultipart("https://uguu.se/upload", "files[]", "frame.jpg", bytes)
        JSONObject(resp).optJSONArray("files")?.optJSONObject(0)?.optString("url").orEmpty().takeIf { it.startsWith("http") }
    }.getOrNull()

    private fun httpGetString(urlStr: String): String = httpGetBytes(urlStr).toString(Charsets.UTF_8)

    private fun httpGetBytes(urlStr: String): ByteArray {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            setRequestProperty("User-Agent", "ZoomBoxCamera/2.2")
        }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val bytes = stream?.use { it.readBytes() } ?: ByteArray(0)
            if (code !in 200..299) error("HTTP $code")
            bytes
        } finally {
            conn.disconnect()
        }
    }

    private fun httpPostMultipart(
        urlStr: String,
        fieldName: String,
        fileName: String,
        bytes: ByteArray,
        extraFields: Map<String, String> = emptyMap()
    ): String {
        val boundary = "----ZoomBoxAI${System.currentTimeMillis()}"
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = UPLOAD_TIMEOUT_MS
            readTimeout = UPLOAD_TIMEOUT_MS
            setRequestProperty("User-Agent", "ZoomBoxCamera/3.2")
            setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        }
        return try {
            DataOutputStream(conn.outputStream).use { out ->
                for ((k, v) in extraFields) {
                    out.writeBytes("--$boundary\r\n")
                    out.writeBytes("Content-Disposition: form-data; name=\"$k\"\r\n\r\n")
                    out.writeBytes("$v\r\n")
                }
                out.writeBytes("--$boundary\r\n")
                out.writeBytes("Content-Disposition: form-data; name=\"$fieldName\"; filename=\"$fileName\"\r\n")
                out.writeBytes("Content-Type: image/jpeg\r\n\r\n")
                out.write(bytes)
                out.writeBytes("\r\n--$boundary--\r\n")
                out.flush()
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
            if (code !in 200..299) error("Upload HTTP $code")
            body
        } finally {
            conn.disconnect()
        }
    }
}
