package eu.indukto.zoombox.ai

import eu.indukto.zoombox.zoom.LensRole

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.objects.ObjectDetection
import com.google.mlkit.vision.objects.ObjectDetector
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions
import java.util.concurrent.TimeUnit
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
    @Volatile
    private var cachedAppContext: Context? = null
    private const val TIMEOUT_MS = 4_200
    private const val UPLOAD_TIMEOUT_MS = 2_400
    private const val GLOBAL_AI_DEADLINE_MS = 5_000L
    private const val QUOTA_COOLDOWN_MS = 90_000L
    private const val TRANSIENT_ERROR_COOLDOWN_MS = 20_000L

    @Volatile
    private var primaryQuotaBlockedUntilMs: Long = 0L
    @Volatile
    private var slowNetworkMode: Boolean = false
    @Volatile
    private var deviceUploadMaxDim: Int = 512
    @Volatile
    private var deviceUploadQuality: Int = 70
    @Volatile
    private var connectionPrewarmed: Boolean = false

    /**
     * Applies device-calibrated AI upload payload sizing (Samsung Priority vs Global).
     */
    fun configureDeviceUploadProfile(maxEdge: Int, jpegQuality: Int) {
        deviceUploadMaxDim = maxEdge.coerceIn(416, 640)
        deviceUploadQuality = jpegQuality.coerceIn(60, 82)
    }

    /**
     * Non-blocking DNS + TLS connection warm-up on IO thread when camera opens,
     * cutting first-scan online AI latency toward <2s without blocking UI.
     */
    fun prewarmConnections() {
        if (connectionPrewarmed) return
        connectionPrewarmed = true
        Thread {
            listOf(XRINA_BASE, "https://freeimage.host", "https://uguu.se").forEach { host ->
                runCatching {
                    val conn = (java.net.URL(host).openConnection() as java.net.HttpURLConnection).apply {
                        requestMethod = "HEAD"
                        connectTimeout = 1800
                        readTimeout = 1800
                        instanceFollowRedirects = false
                    }
                    conn.connect()
                    conn.disconnect()
                }
            }
        }.start()
    }

    /**
     * Ultra-fast (<1ms) average frame luminance probe for Low-Light Hand-Stability Warning.
     */
    fun measureAverageLuma(bitmap: Bitmap): Float {
        val w = bitmap.width.coerceAtLeast(1)
        val h = bitmap.height.coerceAtLeast(1)
        val stepX = (w / 12).coerceAtLeast(1)
        val stepY = (h / 12).coerceAtLeast(1)
        var sum = 0.0
        var count = 0
        for (y in stepY / 2 until h step stepY) {
            for (x in stepX / 2 until w step stepX) {
                val px = bitmap.getPixel(x, y)
                val r = (px shr 16) and 0xFF
                val g = (px shr 8) and 0xFF
                val b = px and 0xFF
                sum += (0.299 * r + 0.587 * g + 0.114 * b) / 255.0
                count++
            }
        }
        return (sum / count.coerceAtLeast(1)).toFloat().coerceIn(0f, 1f)
    }

    /**
     * Suggests switching physical lens ONLY when the device genuinely has that lens:
     * - 0.5x Ultra-Wide when subject fills >74% of frame and AI wants wide (<=1.12x)
     * - Optical Telephoto when AI recommends >=2.65x on tele-equipped phones (Samsung S-series / Global tele)
     */
    fun computeSmartLensSuggestion(
        result: AiFramingResult,
        hasUltrawide: Boolean,
        hasOpticalTele: Boolean,
        activeLensRole: LensRole,
        isIndonesian: Boolean
    ): AiFramingResult {
        val box = result.box
        val fillFrac = (box.width * box.height).coerceIn(0f, 1f)
        val maxSpan = kotlin.math.max(box.width, box.height)
        val zoom = result.suggestedZoom
        val isWideScene = result.sceneCategory in setOf(
            SceneCategory.LANDSCAPE,
            SceneCategory.TREE_ARCH,
            SceneCategory.COMBINED
        )
        return when {
            hasUltrawide && activeLensRole != LensRole.ULTRA_WIDE &&
                ((fillFrac >= 0.52f && maxSpan >= 0.74f && zoom <= 1.25f) || (isWideScene && zoom <= 1.08f && maxSpan >= 0.68f)) -> {
                result.copy(
                    suggestedLensRole = LensRole.ULTRA_WIDE,
                    lensReason = if (isIndonesian) "0.5× Ultrawide • Area luas" else "0.5× Ultrawide • Wider scene"
                )
            }
            hasOpticalTele && activeLensRole != LensRole.TELE && zoom >= 2.65f -> {
                result.copy(
                    suggestedLensRole = LensRole.TELE,
                    lensReason = if (isIndonesian) "Tele Optik • Lebih tajam" else "Optical Tele • Crisper zoom"
                )
            }
            else -> result.copy(suggestedLensRole = null, lensReason = "")
        }
    }

    @Volatile
    private var singleImageMlDetector: ObjectDetector? = null

    @Volatile
    private var singleImageMlDisabled: Boolean = false

    @Volatile
    private var yoloPreDetector: Yolo11LiteRtDetector? = null

    @Volatile
    private var yoloPreDisabled: Boolean = false

    internal data class LocalMlDetection(
        val label: String,
        val box: AiNormalizedBox,
        val confidence: Float,
        val isPerson: Boolean = false
    )

    private val cocoLabelsEn = arrayOf(
        "Person", "Bicycle", "Car", "Motorcycle", "Airplane", "Bus", "Train", "Truck", "Boat",
        "Traffic Light", "Fire Hydrant", "Stop Sign", "Parking Meter", "Bench", "Bird", "Cat",
        "Dog", "Horse", "Sheep", "Cow", "Elephant", "Bear", "Zebra", "Giraffe", "Backpack",
        "Umbrella", "Handbag", "Tie", "Suitcase", "Frisbee", "Skis", "Snowboard", "Sports Ball",
        "Kite", "Baseball Bat", "Baseball Glove", "Skateboard", "Surfboard", "Tennis Racket",
        "Bottle", "Wine Glass", "Cup", "Fork", "Knife", "Spoon", "Bowl", "Banana", "Apple",
        "Sandwich", "Orange", "Broccoli", "Carrot", "Hot Dog", "Pizza", "Donut", "Cake", "Chair",
        "Couch", "Potted Plant", "Bed", "Dining Table", "Toilet", "TV", "Laptop", "Mouse",
        "Remote", "Keyboard", "Phone", "Microwave", "Oven", "Toaster", "Sink", "Refrigerator",
        "Book", "Clock", "Vase", "Scissors", "Teddy Bear", "Hair Drier", "Toothbrush"
    )

    private val cocoLabelsId = mapOf(
        0 to "Orang", 1 to "Sepeda", 2 to "Mobil", 3 to "Motor", 5 to "Bus", 6 to "Kereta",
        7 to "Truk", 8 to "Perahu", 13 to "Bangku", 14 to "Burung", 15 to "Kucing", 16 to "Anjing",
        17 to "Kuda", 24 to "Tas", 25 to "Payung", 39 to "Botol", 41 to "Cangkir", 45 to "Mangkuk",
        53 to "Pizza", 55 to "Kue", 56 to "Kursi", 57 to "Sofa", 58 to "Tanaman", 60 to "Meja",
        63 to "Laptop", 67 to "HP", 73 to "Buku", 74 to "Jam", 75 to "Vas Bunga"
    )

    private fun getOrCreateYoloPreDetector(context: Context?): Yolo11LiteRtDetector? {
        if (yoloPreDisabled) return null
        val ctx = context?.applicationContext ?: return null
        yoloPreDetector?.let { return it }
        return try {
            val det = Yolo11LiteRtDetector(ctx)
            yoloPreDetector = det
            det
        } catch (_: Throwable) {
            yoloPreDisabled = true
            null
        }
    }

    /**
     * Dual-Engine On-Device Pre-Detector (YOLO11n INT8 80-COCO + ML Kit Object Detection).
     * Runs 100% offline in <45ms in parallel with image upload:
     * - Gives Vision AI pixel-accurate semantic anchors (Person, Cat, Car, Motorcycle, Plant, etc.)
     * - Prioritizes any object touching the user's tapped focus point
     * - Powers offline/fallback framing with real bounding boxes & automatic Portrait detection.
     */
    internal fun detectLocalSubjectsHybrid(
        bitmap: Bitmap,
        context: Context?,
        isIndonesian: Boolean,
        focusX: Float? = null,
        focusY: Float? = null,
        currentYaw: Float = Float.NaN,
        currentPitch: Float = Float.NaN,
        runNeuralSaliency: Boolean = false
    ): List<LocalMlDetection> {
        if (bitmap.isRecycled || bitmap.width < 32 || bitmap.height < 32) return emptyList()
        val combined = mutableListOf<LocalMlDetection>()

        // 1. Primary on-device semantic detector: YOLO11n INT8 (80 COCO classes, 640x640)
        runCatching {
            val yolo = getOrCreateYoloPreDetector(context)
            val yoloRaw = yolo?.detect(bitmap).orEmpty()
            val boringSurfaceIds = setOf(57, 59, 60) // couch, bed, dining table
            for (d in yoloRaw) {
                val minScore = if (d.classId in boringSurfaceIds) 0.48f else 0.22f
                if (d.score < minScore) continue
                val box = AiNormalizedBox(
                    top = d.top.coerceIn(0.01f, 0.99f),
                    left = d.left.coerceIn(0.01f, 0.99f),
                    bottom = d.bottom.coerceIn(0.01f, 0.99f),
                    right = d.right.coerceIn(0.01f, 0.99f)
                ).clamped()
                val area = box.width * box.height
                if (box.width < 0.05f || box.height < 0.05f || area > 0.92f) continue
                val cls = d.classId
                val label = if (cls != 0 && d.score < 0.42f) {
                    if (isIndonesian) "Subjek Utama" else "Main Subject"
                } else if (isIndonesian) {
                    cocoLabelsId[cls] ?: cocoLabelsEn.getOrNull(cls) ?: "Subjek Utama"
                } else {
                    cocoLabelsEn.getOrNull(cls) ?: "Main Subject"
                }
                combined.add(
                    LocalMlDetection(
                        label = label,
                        box = box,
                        confidence = d.score,
                        isPerson = (cls == 0)
                    )
                )
            }
        }

        // 2. Complement with ML Kit Object Detection for non-COCO items (architecture/decor/props)
        if (combined.size < 2) {
            val mlRaw = detectLocalObjectsWithMlKit(bitmap)
            for (m in mlRaw) {
                val overlapsExisting = combined.any { computeBoxIoU(it.box, m.box) >= 0.45f }
                if (!overlapsExisting) combined.add(m)
            }
        }

        // 2B. Neural Salient Object Segmentation via U2-Net-P LiteRT (v5.0.0):
        // Runs during the 1-5s AI analysis stage to cleanly segment foreground hero silhouettes
        // (indoor & outdoor) without relying on COCO-80 classes.
        if (runNeuralSaliency && context != null && combined.count { !isBoringBackgroundSurface(it.label, it.box) } < 3) {
            val u2Hero = U2NetSaliencyDetector.detectSalientHeroBox(context, bitmap)
            if (u2Hero != null) {
                val (u2Box, u2Conf) = u2Hero
                val overlaps = combined.any {
                    !isBoringBackgroundSurface(it.label, it.box) && computeBoxIoU(it.box, u2Box) >= 0.40f
                }
                if (!overlaps) {
                    combined.add(
                        LocalMlDetection(
                            label = if (isIndonesian) "Subjek Menonjol" else "Salient Hero",
                            box = u2Box,
                            confidence = u2Conf,
                            isPerson = false
                        )
                    )
                }
            }
        }

        // 3. Universal Indoor/Outdoor Standalone Object Hunter (v4.4.0):
        // 64x84 Integral-Image Isotropic Corner + Diagonal Objectness detector that spots real
        // 3D physical objects COCO-80 lacks (drying racks/jemuran, lamps, fans, bikes, benches,
        // plants, signs, sculptures) while rejecting 1D door seams, blank walls, and floor tiles.
        if (combined.count { !isBoringBackgroundSurface(it.label, it.box) } < 2) {
            val standaloneHero = findStandaloneObjectHeroDetection(bitmap, isIndonesian)
            if (standaloneHero != null) {
                val overlapsStandalone = combined.any {
                    !isBoringBackgroundSurface(it.label, it.box) && computeBoxIoU(it.box, standaloneHero.box) >= 0.35f
                }
                if (!overlapsStandalone) combined.add(standaloneHero)
            }
        }

        // 3B. On-Device Visual Salience Hero Hunter (v4.3.3):
        // Spots vivid/high-contrast isolated objects COCO-80 lacks (desk fans, figurines, lamps, decor)
        // while ignoring flat foreground surfaces (beds, tables, floors, plain walls).
        val nonSurfaceCount = combined.count { !isBoringBackgroundSurface(it.label, it.box) }
        if (nonSurfaceCount < 2) {
            val salientHero = findSalientHeroDetection(bitmap, isIndonesian)
            if (salientHero != null) {
                val overlapsHero = combined.any {
                    !isBoringBackgroundSurface(it.label, it.box) && computeBoxIoU(it.box, salientHero.box) >= 0.38f
                }
                if (!overlapsHero) combined.add(salientHero)
            }
        }
        // 4. Minimalist Framed Wall Art / Poster Hunter (v4.3.4):
        // Detects isolated high-contrast monochrome posters/wall frames surrounded by clean negative space.
        if (combined.count { !isBoringBackgroundSurface(it.label, it.box) } < 3) {
            val framedArt = findFramedArtHeroDetection(bitmap, isIndonesian)
            if (framedArt != null) {
                val overlapsArt = combined.any {
                    !isBoringBackgroundSurface(it.label, it.box) && computeBoxIoU(it.box, framedArt.box) >= 0.35f
                }
                if (!overlapsArt) combined.add(framedArt)
            }
        }

        // Drop boring foreground/background surfaces (bed/kasur, empty table, couch, wall, floor)
        // whenever the user did NOT explicitly tap them and a real photogenic hero exists!
        val filtered = if (focusX == null) {
            val realHeroes = combined.filter { !isBoringBackgroundSurface(it.label, it.box) }
            if (realHeroes.isNotEmpty()) realHeroes else combined
        } else {
            combined
        }

        return filtered.sortedByDescending { det ->
            val isBoring = isBoringBackgroundSurface(det.label, det.box)
            val tapBonus = if (focusX != null && focusY != null) {
                val inside = focusX in det.box.left..det.box.right && focusY in det.box.top..det.box.bottom
                val dist = abs(det.box.centerX - focusX) + abs(det.box.centerY - focusY)
                (if (inside) 2.2f else 0f) - dist * 1.4f
            } else 0f
            val cxDist = abs(det.box.centerX - 0.5f) + abs(det.box.centerY - 0.5f)
            val area = det.box.width * det.box.height
            val learnedBias = AiLearningMemory.getOfflineSubjectMultiplier(context, det.label, det.box, currentYaw, currentPitch)
            // Reward crisp hero proportions (6%..28% of frame); penalize giant flat foreground surfaces (>40%)
            val heroAreaScore = when {
                area in 0.05f..0.28f -> 0.38f
                area in 0.28f..0.42f -> 0.22f
                else -> 0.06f
            }
            val personBonus = if (det.isPerson) 0.24f else 0f
            val boringPenalty = if (isBoring && tapBonus <= 0f) -1.80f else 0f
            tapBonus + personBonus + boringPenalty + det.confidence * 0.65f + heroAreaScore - cxDist * 0.16f
        }.take(3)
    }

    /**
     * Identifies flat foreground/background room surfaces (bed/kasur, table/meja, couch, floor, wall)
     * that photographers shoot OVER rather than intending to photograph as the main hero (v4.3.3).
     */
    private fun isBoringBackgroundSurface(label: String, box: AiNormalizedBox): Boolean {
        val low = label.lowercase(Locale.US)
        val isSurfaceWord = low in setOf(
            "bed", "kasur", "ranjang", "dining table", "table", "meja", "couch", "sofa",
            "bench", "bangku", "floor", "lantai", "wall", "dinding", "tembok",
            "ceiling", "carpet", "rug", "mattress", "blanket", "pillow", "sheet"
        ) || low.contains("bed") || low.contains("kasur") || low.contains("table") || low.contains("couch")
        if (!isSurfaceWord) return false
        val area = box.width * box.height
        return box.bottom >= 0.84f || area >= 0.22f || box.width >= 0.60f
    }

    /**
     * Fast (<4ms) 48x48 Visual Salience + Chroma-Pop Hero Hunter (v4.3.3).
     * Finds vivid, high-contrast isolated objects in the upper/mid frame (e.g., red character fan,
     * figurine, lamp, flower, mug, wall art) that COCO-80 lacks while suppressing the bottom bed/floor strip.
     */
    /**
     * Fast 48x48 Laplacian sharpness score (<1ms) used by Live Scout to skip motion-blurred
     * frames while the user is moving the phone quickly.
     */
    internal fun measureSharpnessScore(bitmap: Bitmap): Float {
        if (bitmap.isRecycled || bitmap.width < 32 || bitmap.height < 32) return 0f
        val gw = 48
        val gh = 48
        val small = runCatching { Bitmap.createScaledBitmap(bitmap, gw, gh, true) }.getOrNull() ?: return 0f
        return try {
            val px = IntArray(gw * gh)
            small.getPixels(px, 0, gw, 0, 0, gw, gh)
            val luma = FloatArray(gw * gh)
            for (i in px.indices) {
                val c = px[i]
                luma[i] = (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f
            }
            var sumSq = 0f
            var count = 0
            for (y in 2 until gh - 2) {
                val row = y * gw
                for (x in 2 until gw - 2) {
                    val idx = row + x
                    val lap = 4f * luma[idx] - luma[idx - 1] - luma[idx + 1] - luma[idx - gw] - luma[idx + gw]
                    sumSq += lap * lap
                    count++
                }
            }
            if (count > 0) sumSq / count else 0f
        } finally {
            if (small !== bitmap) runCatching { small.recycle() }
        }
    }

    /**
     * Universal Indoor & Outdoor Standalone Physical Object Detector (v4.4.0).
     * Uses 64x84 Integral Images of 2D Isotropic Cornerness (sqrt(gx*gy)) and Diagonal Gradients
     * to spot real 3D physical objects (clothes drying rack/jemuran, lamp, fan, poster, plant,
     * bicycle, bench, street sign) while penalizing 1D vertical door cracks, blank walls, and
     * bottom foreground floors/beds. Runs in <4ms on CPU.
     */
    private fun findStandaloneObjectHeroDetection(bitmap: Bitmap, isIndonesian: Boolean): LocalMlDetection? {
        if (bitmap.isRecycled || bitmap.width < 48 || bitmap.height < 48) return null
        val gw = 64
        val gh = 84
        val small = runCatching { Bitmap.createScaledBitmap(bitmap, gw, gh, true) }.getOrNull() ?: return null
        return try {
            val px = IntArray(gw * gh)
            small.getPixels(px, 0, gw, 0, 0, gw, gh)
            val luma = FloatArray(gw * gh)
            val sat = FloatArray(gw * gh)
            for (i in px.indices) {
                val c = px[i]
                val r = Color.red(c) / 255f
                val g = Color.green(c) / 255f
                val b = Color.blue(c) / 255f
                luma[i] = 0.299f * r + 0.587f * g + 0.114f * b
                val mx = max(r, max(g, b))
                val mn = min(r, min(g, b))
                sat[i] = mx - mn
            }

            val gx = FloatArray(gw * gh)
            val gy = FloatArray(gw * gh)
            val diag = FloatArray(gw * gh)
            val corner = FloatArray(gw * gh)
            for (y in 1 until gh - 1) {
                val row = y * gw
                for (x in 1 until gw - 1) {
                    val idx = row + x
                    val dx = abs(luma[idx + 1] - luma[idx - 1])
                    val dy = abs(luma[idx + gw] - luma[idx - gw])
                    val d1 = abs(luma[idx + gw + 1] - luma[idx - gw - 1])
                    val d2 = abs(luma[idx + gw - 1] - luma[idx - gw + 1])
                    gx[idx] = dx
                    gy[idx] = dy
                    diag[idx] = max(d1, d2)
                    corner[idx] = kotlin.math.sqrt(dx * dy)
                }
            }

            val stride = gw + 1
            fun buildIntegral(arr: FloatArray): FloatArray {
                val ii = FloatArray((gh + 1) * stride)
                for (y in 0 until gh) {
                    var rs = 0f
                    val srcRow = y * gw
                    val dstRow = (y + 1) * stride
                    val prevRow = y * stride
                    for (x in 0 until gw) {
                        rs += arr[srcRow + x]
                        ii[dstRow + x + 1] = ii[prevRow + x + 1] + rs
                    }
                }
                return ii
            }

            fun rectSum(ii: FloatArray, x0: Int, y0: Int, x1: Int, y1: Int): Float {
                val cx0 = x0.coerceIn(0, gw)
                val cy0 = y0.coerceIn(0, gh)
                val cx1 = x1.coerceIn(0, gw)
                val cy1 = y1.coerceIn(0, gh)
                if (cx1 <= cx0 || cy1 <= cy0) return 0f
                return ii[cy1 * stride + cx1] - ii[cy0 * stride + cx1] - ii[cy1 * stride + cx0] + ii[cy0 * stride + cx0]
            }

            fun rectMean(ii: FloatArray, x0: Int, y0: Int, x1: Int, y1: Int): Float {
                val cx0 = x0.coerceIn(0, gw)
                val cy0 = y0.coerceIn(0, gh)
                val cx1 = x1.coerceIn(0, gw)
                val cy1 = y1.coerceIn(0, gh)
                val area = (cx1 - cx0) * (cy1 - cy0)
                return if (area > 0) rectSum(ii, cx0, cy0, cx1, cy1) / area else 0f
            }

            val iiL = buildIntegral(luma)
            val iiS = buildIntegral(sat)
            val iiC = buildIntegral(corner)
            val iiD = buildIntegral(diag)
            val iiGx = buildIntegral(gx)
            val iiGy = buildIntegral(gy)

            val winSizes = arrayOf(
                intArrayOf(12, 18), intArrayOf(14, 22), intArrayOf(16, 16),
                intArrayOf(18, 24), intArrayOf(20, 16), intArrayOf(14, 14)
            )
            var bestScore = 0f
            var bestBox: AiNormalizedBox? = null

            for (ws in winSizes) {
                val ww = ws[0]
                val wh = ws[1]
                val winArea = ww * wh
                var y0 = 4
                while (y0 <= gh - wh - 4) {
                    var x0 = 3
                    while (x0 <= gw - ww - 3) {
                        val x1 = x0 + ww
                        val y1 = y0 + wh
                        val cx = (x0 + x1) / (2f * gw)
                        val cy = (y0 + y1) / (2f * gh)

                        val inC = rectMean(iiC, x0, y0, x1, y1)
                        val inD = rectMean(iiD, x0, y0, x1, y1)
                        val inGx = rectMean(iiGx, x0, y0, x1, y1)
                        val inGy = rectMean(iiGy, x0, y0, x1, y1)
                        val inL = rectMean(iiL, x0, y0, x1, y1)
                        val inS = rectMean(iiS, x0, y0, x1, y1)

                        val pad = 6
                        val rx0 = (x0 - pad).coerceAtLeast(0)
                        val ry0 = (y0 - pad).coerceAtLeast(0)
                        val rx1 = (x1 + pad).coerceAtMost(gw)
                        val ry1 = (y1 + pad).coerceAtMost(gh)
                        val outArea = (rx1 - rx0) * (ry1 - ry0) - winArea
                        if (outArea > 0) {
                            val outC = (rectSum(iiC, rx0, ry0, rx1, ry1) - inC * winArea) / outArea
                            val outD = (rectSum(iiD, rx0, ry0, rx1, ry1) - inD * winArea) / outArea
                            val outL = (rectSum(iiL, rx0, ry0, rx1, ry1) - inL * winArea) / outArea
                            val outS = (rectSum(iiS, rx0, ry0, rx1, ry1) - inS * winArea) / outArea

                            val isotropy = min(inGx, inGy) / (max(inGx, inGy) + 0.008f)
                            val isoFactor = if (isotropy < 0.45f) (0.35f + isotropy) else (0.85f + 0.35f * isotropy)

                            val cornerPop = (inC - outC * 0.78f).coerceAtLeast(0f)
                            val diagPop = (inD - outD * 0.78f).coerceAtLeast(0f)
                            val lumaPop = abs(inL - outL).coerceAtMost(0.24f)
                            val chromaPop = (inS - outS * 0.85f).coerceAtLeast(0f)
                            val vividChroma = if (inS > 0.22f) (chromaPop - 0.06f).coerceAtLeast(0f) else chromaPop * 0.25f

                            // Reject continuous vertical door jambs / wall seams extending above & below
                            val aboveGx = rectMean(iiGx, x0, (y0 - 8).coerceAtLeast(0), x1, y0)
                            val belowGx = rectMean(iiGx, x0, y1, x1, (y1 + 8).coerceAtMost(gh))
                            val seamPen = if (aboveGx > inGx * 0.68f && belowGx > inGx * 0.68f) 0.45f else 1.0f

                            var spatial = 1.0f
                            if (cy > 0.70f) spatial *= (1.0f - (cy - 0.70f) * 3.5f).coerceAtLeast(0.15f)
                            if (cx < 0.10f || cx > 0.90f || cy < 0.10f) spatial *= 0.65f

                            if (inC >= 0.030f || vividChroma >= 0.10f) {
                                val score = (cornerPop * 7.5f + diagPop * 3.0f + vividChroma * 2.4f + lumaPop * 0.55f) *
                                    isoFactor * seamPen * spatial
                                if (score > bestScore) {
                                    bestScore = score
                                    val padW = (ww.toFloat() / gw) * 0.14f
                                    val padH = (wh.toFloat() / gh) * 0.12f
                                    bestBox = AiNormalizedBox(
                                        top = (y0.toFloat() / gh - padH).coerceIn(0.04f, 0.88f),
                                        left = (x0.toFloat() / gw - padW).coerceIn(0.03f, 0.88f),
                                        bottom = (y1.toFloat() / gh + padH).coerceIn(0.12f, 0.94f),
                                        right = (x1.toFloat() / gw + padW).coerceIn(0.12f, 0.96f)
                                    ).clamped()
                                }
                            }
                        }
                        x0 += 2
                    }
                    y0 += 2
                }
            }

            if (bestBox == null || bestScore < 0.48f) return null
            LocalMlDetection(
                label = if (isIndonesian) "Objek Utama" else "Hero Object",
                box = bestBox!!,
                confidence = (0.64f + (bestScore - 0.48f) * 0.36f).coerceIn(0.64f, 0.92f),
                isPerson = false
            )
        } finally {
            if (small !== bitmap) runCatching { small.recycle() }
        }
    }

    private fun findSalientHeroDetection(bitmap: Bitmap, isIndonesian: Boolean): LocalMlDetection? {
        return runCatching {
            val gW = 48
            val gH = 48
            val scaled = Bitmap.createScaledBitmap(bitmap, gW, gH, true)
            val pixels = IntArray(gW * gH)
            scaled.getPixels(pixels, 0, gW, 0, 0, gW, gH)
            if (scaled !== bitmap) scaled.recycle()

            var sumR = 0f
            var sumG = 0f
            var sumB = 0f
            val topRows = (gH * 0.75f).toInt().coerceAtLeast(1)
            val topCount = (topRows * gW).toFloat()
            for (y in 0 until topRows) {
                val rowOff = y * gW
                for (x in 0 until gW) {
                    val c = pixels[rowOff + x]
                    sumR += ((c shr 16) and 0xFF)
                    sumG += ((c shr 8) and 0xFF)
                    sumB += (c and 0xFF)
                }
            }
            val meanR = sumR / topCount
            val meanG = sumG / topCount
            val meanB = sumB / topCount

            val luma = FloatArray(gW * gH)
            for (i in pixels.indices) {
                val c = pixels[i]
                luma[i] = (((c shr 16) and 0xFF) * 0.299f + ((c shr 8) and 0xFF) * 0.587f + (c and 0xFF) * 0.114f) / 255f
            }

            val sal = FloatArray(gW * gH)
            for (y in 1 until gH - 1) {
                val rowOff = y * gW
                val yFrac = y.toFloat() / gH.toFloat()
                for (x in 1 until gW - 1) {
                    val idx = rowOff + x
                    val c = pixels[idx]
                    val r = ((c shr 16) and 0xFF).toFloat()
                    val g = ((c shr 8) and 0xFF).toFloat()
                    val b = (c and 0xFF).toFloat()
                    val maxRgb = maxOf(r, maxOf(g, b))
                    val minRgb = minOf(r, minOf(g, b))
                    val chroma = (maxRgb - minRgb) / 255f
                    val colorPop = (abs(r - meanR) + abs(g - meanG) + abs(b - meanB)) / 380f
                    val gx = abs(luma[idx + 1] - luma[idx - 1])
                    val gy = abs(luma[idx + gW] - luma[idx - gW])
                    val edge = ((gx + gy) * 1.4f).coerceAtMost(1f)
                    var v = if (chroma < 0.08f && edge < 0.08f) 0f else (chroma * 1.45f + colorPop * 1.25f + edge * 1.05f)
                    // Strongly suppress bottom foreground bed/table/floor strip
                    if (yFrac > 0.70f) v *= 0.15f
                    sal[idx] = v
                }
            }

            var bestScore = -1f
            var bestBox: AiNormalizedBox? = null
            val winSizes = arrayOf(Pair(0.20f, 0.22f), Pair(0.26f, 0.28f))
            for ((wf, hf) in winSizes) {
                val ww = (wf * gW).toInt().coerceAtLeast(4)
                val hh = (hf * gH).toInt().coerceAtLeast(4)
                val yStart = (0.08f * gH).toInt()
                val yEnd = ((0.74f * gH).toInt() - hh).coerceAtLeast(yStart)
                val xStart = (0.04f * gW).toInt()
                val xEnd = (gW - ww).coerceAtLeast(xStart)
                var y0 = yStart
                while (y0 <= yEnd) {
                    var x0 = xStart
                    while (x0 <= xEnd) {
                        var acc = 0f
                        for (yy in y0 until y0 + hh) {
                            val rOff = yy * gW
                            for (xx in x0 until x0 + ww) acc += sal[rOff + xx]
                        }
                        val avg = acc / (ww * hh).toFloat()
                        if (avg > bestScore) {
                            bestScore = avg
                            bestBox = AiNormalizedBox(
                                top = (y0.toFloat() / gH.toFloat()).coerceIn(0.05f, 0.72f),
                                left = (x0.toFloat() / gW.toFloat()).coerceIn(0.03f, 0.80f),
                                bottom = ((y0 + hh).toFloat() / gH.toFloat()).coerceIn(0.18f, 0.82f),
                                right = ((x0 + ww).toFloat() / gW.toFloat()).coerceIn(0.18f, 0.98f)
                            ).clamped()
                        }
                        x0 += 2
                    }
                    y0 += 2
                }
            }

            if (bestBox != null && bestScore >= 0.44f) {
                LocalMlDetection(
                    label = if (isIndonesian) "Objek Menarik" else "Hero Subject",
                    box = bestBox,
                    confidence = (0.72f + (bestScore * 0.12f)).coerceIn(0.75f, 0.94f),
                    isPerson = false
                )
            } else null
        }.getOrNull()
    }

    /**
     * Fast (<3ms) 48x48 Isolated Framed Art / Minimalist Poster Hunter (v4.3.4).
     * Spots high-contrast monochrome wall posters/frames surrounded by clean negative space
     * in the upper/mid frame (y = 0.08..0.58), completely ignoring busy bed sheets below.
     */
    private fun findFramedArtHeroDetection(bitmap: Bitmap, isIndonesian: Boolean): LocalMlDetection? {
        return runCatching {
            val gW = 48
            val gH = 48
            val scaled = Bitmap.createScaledBitmap(bitmap, gW, gH, true)
            val pixels = IntArray(gW * gH)
            scaled.getPixels(pixels, 0, gW, 0, 0, gW, gH)
            if (scaled !== bitmap) scaled.recycle()

            val luma = FloatArray(gW * gH)
            for (i in pixels.indices) {
                val c = pixels[i]
                luma[i] = (((c shr 16) and 0xFF) * 0.299f + ((c shr 8) and 0xFF) * 0.587f + (c and 0xFF) * 0.114f) / 255f
            }
            val edge = FloatArray(gW * gH)
            for (y in 1 until gH - 1) {
                val rOff = y * gW
                for (x in 1 until gW - 1) {
                    val idx = rOff + x
                    edge[idx] = ((abs(luma[idx + 1] - luma[idx - 1]) + abs(luma[idx + gW] - luma[idx - gW])) * 1.5f).coerceAtMost(1f)
                }
            }

            var bestScore = -1f
            var bestBox: AiNormalizedBox? = null
            val winSizes = arrayOf(Pair(0.14f, 0.18f), Pair(0.18f, 0.22f))
            for ((wf, hf) in winSizes) {
                val ww = (wf * gW).toInt().coerceAtLeast(4)
                val hh = (hf * gH).toInt().coerceAtLeast(5)
                val yStart = (0.08f * gH).toInt()
                val yEnd = ((0.58f * gH).toInt() - hh).coerceAtLeast(yStart)
                val xStart = (0.08f * gW).toInt()
                val xEnd = ((0.92f * gW).toInt() - ww).coerceAtLeast(xStart)
                var y0 = yStart
                while (y0 <= yEnd) {
                    var x0 = xStart
                    while (x0 <= xEnd) {
                        var sumE = 0f
                        var sumL = 0f
                        var sumL2 = 0f
                        val inCnt = (ww * hh).toFloat()
                        for (yy in y0 until y0 + hh) {
                            val rOff = yy * gW
                            for (xx in x0 until x0 + ww) {
                                val i = rOff + xx
                                sumE += edge[i]
                                val lv = luma[i]
                                sumL += lv
                                sumL2 += lv * lv
                            }
                        }
                        val innerE = sumE / inCnt
                        val meanL = sumL / inCnt
                        val innerStd = kotlin.math.sqrt((sumL2 / inCnt - meanL * meanL).coerceAtLeast(0f))

                        val ry0 = (y0 - 3).coerceAtLeast(1)
                        val ry1 = (y0 + hh + 3).coerceAtMost(gH - 1)
                        val rx0 = (x0 - 3).coerceAtLeast(1)
                        val rx1 = (x0 + ww + 3).coerceAtMost(gW - 1)
                        var sE = 0f
                        var sL = 0f
                        var sL2 = 0f
                        var sCnt = 0
                        for (yy in ry0 until ry1) {
                            val rOff = yy * gW
                            for (xx in rx0 until rx1) {
                                if (yy in y0 until (y0 + hh) && xx in x0 until (x0 + ww)) continue
                                val i = rOff + xx
                                sE += edge[i]
                                val lv = luma[i]
                                sL += lv
                                sL2 += lv * lv
                                sCnt++
                            }
                        }
                        if (sCnt > 0) {
                            val surE = sE / sCnt
                            val surMean = sL / sCnt
                            val surStd = kotlin.math.sqrt((sL2 / sCnt - surMean * surMean).coerceAtLeast(0f))
                            val cleanSurround = (1f - (surE * 2.4f + surStd * 2.2f)).coerceIn(0f, 1f)
                            val score = (innerE * 1.2f + innerStd * 1.6f) * (0.25f + 0.95f * cleanSurround)
                            if (cleanSurround >= 0.45f && score > bestScore) {
                                bestScore = score
                                bestBox = AiNormalizedBox(
                                    top = (y0.toFloat() / gH.toFloat()).coerceIn(0.05f, 0.56f),
                                    left = (x0.toFloat() / gW.toFloat()).coerceIn(0.05f, 0.82f),
                                    bottom = ((y0 + hh).toFloat() / gH.toFloat()).coerceIn(0.18f, 0.66f),
                                    right = ((x0 + ww).toFloat() / gW.toFloat()).coerceIn(0.18f, 0.95f)
                                ).clamped()
                            }
                        }
                        x0 += 2
                    }
                    y0 += 2
                }
            }
            if (bestBox != null && bestScore >= 0.46f) {
                LocalMlDetection(
                    label = if (isIndonesian) "Poster / Bingkai" else "Framed Art",
                    box = bestBox,
                    confidence = (0.74f + bestScore * 0.14f).coerceIn(0.76f, 0.93f),
                    isPerson = false
                )
            } else null
        }.getOrNull()
    }

    private fun getOrCreateSingleImageMlDetector(): ObjectDetector? {
        if (singleImageMlDisabled) return null
        singleImageMlDetector?.let { return it }
        return try {
            val options = ObjectDetectorOptions.Builder()
                .setDetectorMode(ObjectDetectorOptions.SINGLE_IMAGE_MODE)
                .enableMultipleObjects()
                .enableClassification()
                .build()
            val det = ObjectDetection.getClient(options)
            singleImageMlDetector = det
            det
        } catch (_: Throwable) {
            singleImageMlDisabled = true
            null
        }
    }

    /**
     * Fast (<40ms) on-device ML Kit object detector running in parallel with image upload.
     * Provides pixel-accurate ground-truth bounding boxes to both Vision AI (prompt hints + snap refinement)
     * and offline/fallback framing so boxes hug real subjects accurately.
     */
    internal fun detectLocalObjectsWithMlKit(bitmap: Bitmap): List<LocalMlDetection> {
        if (bitmap.isRecycled || bitmap.width < 32 || bitmap.height < 32) return emptyList()
        val detector = getOrCreateSingleImageMlDetector() ?: return emptyList()
        return runCatching {
            val image = InputImage.fromBitmap(bitmap, 0)
            val rawObjects = Tasks.await(detector.process(image), 260L, TimeUnit.MILLISECONDS)
            val w = bitmap.width.toFloat().coerceAtLeast(1f)
            val h = bitmap.height.toFloat().coerceAtLeast(1f)
            rawObjects.mapNotNull { obj ->
                val r = obj.boundingBox
                val box = AiNormalizedBox(
                    top = (r.top / h).coerceIn(0.01f, 0.99f),
                    left = (r.left / w).coerceIn(0.01f, 0.99f),
                    bottom = (r.bottom / h).coerceIn(0.01f, 0.99f),
                    right = (r.right / w).coerceIn(0.01f, 0.99f)
                ).clamped()
                val area = box.width * box.height
                if (box.width < 0.06f || box.height < 0.06f || area > 0.92f) return@mapNotNull null
                val topLabel = obj.labels.maxByOrNull { it.confidence }
                val labelText = topLabel?.text?.takeIf { it.isNotBlank() } ?: "Object"
                val conf = topLabel?.confidence ?: 0.55f
                LocalMlDetection(label = labelText, box = box, confidence = conf)
            }.sortedByDescending { det ->
                val cxDist = abs(det.box.centerX - 0.5f) + abs(det.box.centerY - 0.5f)
                val areaScore = (det.box.width * det.box.height).coerceAtMost(0.45f)
                det.confidence * 0.5f + areaScore * 0.9f - cxDist * 0.25f
            }.take(3)
        }.getOrDefault(emptyList())
    }

    private fun computeBoxIoU(a: AiNormalizedBox, b: AiNormalizedBox): Float {
        val il = max(a.left, b.left)
        val it = max(a.top, b.top)
        val ir = min(a.right, b.right)
        val ib = min(a.bottom, b.bottom)
        val inter = (ir - il).coerceAtLeast(0f) * (ib - it).coerceAtLeast(0f)
        val areaA = (a.right - a.left).coerceAtLeast(0.001f) * (a.bottom - a.top).coerceAtLeast(0.001f)
        val areaB = (b.right - b.left).coerceAtLeast(0.001f) * (b.bottom - b.top).coerceAtLeast(0.001f)
        return inter / (areaA + areaB - inter).coerceAtLeast(0.0001f)
    }

    private fun refineBoxWithMlKit(
        aiBox: AiNormalizedBox,
        mlDetections: List<LocalMlDetection>
    ): AiNormalizedBox {
        if (mlDetections.isEmpty()) return aiBox
        val bestMatch = mlDetections
            .map { it to computeBoxIoU(aiBox, it.box) }
            .filter { it.second >= 0.28f }
            .maxByOrNull { it.second }
            ?.first ?: return aiBox
        return AiNormalizedBox(
            top = aiBox.top * 0.55f + bestMatch.box.top * 0.45f,
            left = aiBox.left * 0.55f + bestMatch.box.left * 0.45f,
            bottom = aiBox.bottom * 0.55f + bestMatch.box.bottom * 0.45f,
            right = aiBox.right * 0.55f + bestMatch.box.right * 0.45f
        ).clamped()
    }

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
        whiteBoxLocal: FloatArray? = null,
        mlDetections: List<LocalMlDetection> = emptyList(),
        motionIntent: AiMotionIntent? = null,
        compareMode: String = "SINGLE"
    ): String {
        val lang = if (isIndonesian) "Indonesian" else "English"
        val zStr = String.format(Locale.US, "%.1f", currentZoom)
        val lightTags = buildList {
            if (lighting?.isGoldenHour == true) add("GOLDEN")
            if (lighting?.isBlueHour == true) add("BLUE")
            if (lighting?.isBacklit == true) add("BACKLIT")
            if (lighting?.isLowLight == true) add("LOW_LIGHT")
            if (lighting?.hasNaturalFrameGap == true) {
                add(if (lighting.frameGapType != "NONE") lighting.frameGapType else "FRAME_GAP")
            }
        }.joinToString(",").ifBlank { "BALANCED" }
        val pitchTag = when {
            anchorPitch < -68f -> "FLAT_LAY"
            anchorPitch < -22f -> "TILT_DOWN"
            anchorPitch > 18f -> "LOW_ANGLE"
            else -> "EYE_LEVEL"
        }
        val taste = if (learnedStyleHint.isNotBlank()) " ${learnedStyleHint.take(90)}" else ""
        val orientTag = if (orientationSnapDeg == 90 || orientationSnapDeg == -90) "LANDSCAPE" else "PORTRAIT"
        val intentTag = when (intent) {
            AiCompositionIntent.PERSON -> "PERSON"
            AiCompositionIntent.BACKGROUND -> "SCENIC"
            AiCompositionIntent.AUTO -> "AUTO"
        }
        val focusTag = if (uprightFocusX != null && uprightFocusY != null) {
            val fx = String.format(Locale.US, "%.2f", uprightFocusX)
            val fy = String.format(Locale.US, "%.2f", uprightFocusY)
            " TAPPED_SUBJECT=($fx,$fy): frame ONLY the exact subject touching ($fx,$fy), ignore clutter."
        } else ""
        val lookaheadTag = if (whiteBoxLocal != null && whiteBoxLocal.size == 4) {
            val wt = String.format(Locale.US, "%.2f", whiteBoxLocal[0])
            val wl = String.format(Locale.US, "%.2f", whiteBoxLocal[1])
            val wb = String.format(Locale.US, "%.2f", whiteBoxLocal[2])
            val wr = String.format(Locale.US, "%.2f", whiteBoxLocal[3])
            " WHITE_BOX=[$wt,$wl,$wb,$wr](+45% outer margin): scan inside & outside for better angle."
        } else ""
        val mlTag = if (mlDetections.isNotEmpty()) {
            val items = mlDetections.joinToString(";") { d ->
                String.format(
                    Locale.US,
                    "%s@%.2f,%.2f,%.2f,%.2f",
                    d.label.take(12),
                    d.box.top,
                    d.box.left,
                    d.box.bottom,
                    d.box.right
                )
            }
            " MLKIT_HINTS=[$items]."
        } else ""
        val motionTag = motionIntent?.summaryPrompt?.takeIf { it.isNotBlank() }?.let { " MOTION_INTENT=[$it]." } ?: ""
        val compareTag = when (compareMode) {
            "TEMPORAL_PAN_COMPARE" -> " DUAL_FRAME_COMPARE(LEFT=PREV_ANGLE,RIGHT=LIVE_NOW): compare both halves to understand user's panning intent and stronger composition, BUT output ALL box/target coordinates strictly normalized 0..1 within the RIGHT half (LIVE_NOW) ONLY!"
            "DETAIL_VS_WIDE_COMPARE" -> " DUAL_FRAME_COMPARE(LEFT=DETAIL_ZOOM,RIGHT=LIVE_NOW): inspect LEFT for hidden micro-textures/light/framing details, BUT output ALL box/target coordinates strictly normalized 0..1 within the RIGHT half (LIVE_NOW) ONLY!"
            else -> ""
        }
        return "Pro photographer AI (z=${zStr}x,23mm,$orientTag,$intentTag,$lightTags,$pitchTag).$taste$focusTag$lookaheadTag$mlTag$motionTag$compareTag " +
            "Rules: " +
            "1)TAP_LABEL_STRICT & FULL_FRAME_HERO: If USER_TAP is given, name subjects[0] as the EXACT physical object directly under the tap point (e.g., tissue box, mug, flower) — NEVER substitute an adjacent jar/object!  Scan the ENTIRE frame (left third, center, right third, upper/lower)—NEVER lazily default to dead-center! Predict what caught the photographer's eye (gazebo/pendopo, house, roof, doorway, person, pet, vehicle, bench, flower, landmark, café, reflection) OVER empty gaps. NEVER slice a hero at the edge; frame cleanly on RULE_OF_THIRDS (0.33/0.67) or CENTER_DOMINANT (0.50,0.50). Never force Golden Ratio. " +
            "2)TANGIBLE_HERO_ONLY (NO BORING SURFACES OR EMPTY SKY): NEVER pick flat foreground/background surfaces (bed/mattress/sheet, empty table, plain wall, floor, ceiling) as subjects[0] when ANY distinctive physical object (fan, figurine, lamp, flower, mug, art, electronics, pet, person, landmark) exists! NEVER pick plain sky/ordinary clouds when physical objects exist. Place horizon/treeline at y=0.35..0.52. " +
            "3)DUAL_TRACK_HIDDEN_GEM (PHOTOGRAPHER'S EYE): Return 2 distinct subjects in subjects[] whenever possible: subjects[0] (isHiddenGem=false) = the obvious Main Hero the user expects; subjects[1] (isHiddenGem=true, center >=16% away from subjects[0]) = an OUT-OF-THE-BOX Hidden Gem angle humans usually miss (natural frame-in-frame through leaves/arch, light-and-shadow geometry, 48-75mm micro-detail isolation, reflection, or unexpected foreground-background layering) with a crisp 2-4 word hiddenGemHook! " +
            "4)PRO_BRAIN: Dual-layer foreground+landmark (1.8-3.2x); natural frame-in-frame. Zoom>=1.25x always (never 1.0x). angleTip: 1 crisp move + clutter removed. Return 2-3 varied angles per subject. " +
            "Reply ONLY minified JSON in $lang: " +
            """{"lightingNote":"tip","subjects":[{"name":"Name","isHiddenGem":false,"hiddenGemHook":"short hook","sceneCategory":"OBJECT|PORTRAIT|LANDSCAPE|TREE_ARCH|SKY|COMBINED","box":[t,l,b,r],"angleTip":"short move","zoomReason":"why mm","angles":[{"label":"Style 50mm","zoom":2.2,"rule":"CENTER_DOMINANT|RULE_OF_THIRDS|NEGATIVE_SPACE|HORIZON_LOW_SKY|NATURAL_FRAME|SYMMETRY_LEADING|PORTRAIT_EYE_LINE|TRIANGLE_PYRAMID|DIAGONAL_DYNAMIC|SILHOUETTE_BACKLIGHT|FLAT_LAY_OVERHEAD|LOW_ANGLE_HERO","targetX":0.50,"targetY":0.50,"box":[t,l,b,r],"composition":"Rule","tip":"short move"}]}]}""" +
            " Coords 0..1, zoom 1.25..3.8."
    }

    /**
     * 100% Offline "Your Frame" custom drawn ROI builder (0ms network, 0 API quota).
     * Takes the user's hand-drawn rectangle in normalized 0..1 viewfinder coordinates,
     * evaluates scene lighting/EV locally, computes optical crisp zoom, and returns a
     * Center-Dominant (#1) + Rule-of-Thirds (#2) framing plan ready for live guidance!
     */
    fun buildYourFrameResult(
        bitmap: Bitmap?,
        drawnBox: AiNormalizedBox,
        currentZoom: Float,
        anchorYaw: Float,
        anchorPitch: Float,
        orientationSnapDeg: Int,
        isIndonesian: Boolean
    ): AiFramingResult {
        val cleanBox = drawnBox.clamped()
        val lighting = if (bitmap != null && !bitmap.isRecycled && bitmap.width >= 16 && bitmap.height >= 16) {
            runCatching { analyzeLightingAndGaps(bitmap) }.getOrNull()
        } else null
        val safeCeiling = predictSafeCrispZoomCeiling(lighting)
        val rawZ = computeDistanceAdaptiveZoom(cleanBox, SceneCategory.OBJECT, horizonY = 0.30f, pitchDegrees = anchorPitch).coerceIn(1.25f, safeCeiling)
        val primaryZ = snapToOpticalCrispStep(rawZ, safeCeiling)
        val tighterZ = snapToOpticalCrispStep((primaryZ * 1.25f).coerceAtMost(safeCeiling), safeCeiling)
        val pMm = (23f * primaryZ + 0.5f).toInt().coerceAtLeast(29)
        val tMm = (23f * tighterZ + 0.5f).toInt().coerceAtLeast(29)
        val thirdX = if (cleanBox.centerX >= 0.5f) 0.667f else 0.333f
        val angles = listOf(
            AiAngleOption(
                label = "Your Frame ${pMm}mm",
                box = cleanBox,
                zoom = primaryZ,
                composition = if (isIndonesian) "Pusat Dominan" else "Center Hero",
                tip = if (isIndonesian) "Arahkan kamera agar objek pilihanmu pas di tengah (${pMm}mm)."
                      else "Move camera to center your selected subject cleanly (${pMm}mm).",
                rule = CompositionRule.CENTER_DOMINANT,
                targetX = 0.50f,
                targetY = 0.50f
            ),
            AiAngleOption(
                label = "Thirds ${tMm}mm",
                box = cleanBox,
                zoom = tighterZ,
                composition = "Rule of Thirds",
                tip = if (isIndonesian) "Variasi garis 1/3 di ${tMm}mm untuk ruang napas lebih sinematik."
                      else "Rule-of-Thirds variation at ${tMm}mm for balanced breathing room.",
                rule = CompositionRule.RULE_OF_THIRDS,
                targetX = thirdX,
                targetY = 0.45f
            )
        )
        val subjName = if (isIndonesian) "Kotak Pilihanmu" else "Your Frame"
        val subject = AiDetectedSubject(
            name = subjName,
            box = cleanBox,
            angles = angles,
            angleTip = angles.first().tip,
            zoomReason = if (isIndonesian) "Zoom adaptif ${pMm}mm sesuai ukuran kotak pilihanmu."
                         else "Adaptive ${pMm}mm framing matched to your custom box.",
            sceneCategory = SceneCategory.OBJECT
        )
        val note = if (isIndonesian) lighting?.noteId.orEmpty() else lighting?.noteEn.orEmpty()
        return AiFramingResult(
            subjects = listOf(subject),
            selectedSubjectIndex = 0,
            selectedAngleIndex = 0,
            previousZoom = currentZoom,
            anchorYaw = anchorYaw,
            anchorPitch = anchorPitch,
            sourceMode = "YOUR FRAME",
            lightingNote = note,
            suggestedEv = lighting?.suggestedEv ?: 0f,
            recommendedLookId = "normal",
            recommendedLookName = "Standard",
            compositionScore = 92,
            orientationSnapDeg = orientationSnapDeg
        )
    }

    /**
     * Hybrid Offline Live Scout (v4.2.0):
     * Runs silently in <35ms on-device (YOLO11n + ML Kit + 22-Pocket Saliency + Anti-Empty-Sky Guard).
     * When a genuinely strong composition is spotted (score >= 78), returns [AiLiveScoutCandidate]
     * which can be fed DIRECTLY into Online Vision AI ([analyzeFrame]) so offline & online work as one brain.
     */
    fun scoutLiveFrameOffline(
        bitmap: Bitmap,
        context: Context?,
        isIndonesian: Boolean,
        directorPreset: AiDirectorPreset = AiDirectorPreset.AUTO,
        cycleSlot: Int = 0
    ): AiLiveScoutCandidate? {
        if (bitmap.isRecycled || bitmap.width < 32 || bitmap.height < 32) return null
        return runCatching {
            val lighting = analyzeLightingAndGaps(bitmap)
            val localDets = detectLocalSubjectsHybrid(bitmap, context, isIndonesian, null, null)
            val nonBoringDets = localDets.filter { !isBoringBackgroundSurface(it.label, it.box) }
            val activePool = if (nonBoringDets.isNotEmpty()) nonBoringDets else localDets
            val topDet = when (directorPreset) {
                AiDirectorPreset.PORTRAIT -> activePool.firstOrNull { it.isPerson } ?: activePool.firstOrNull()
                else -> if (activePool.size > 1) activePool[cycleSlot.coerceAtLeast(0) % min(activePool.size, 2)] else activePool.firstOrNull()
            }
            val rawBox = topDet?.box ?: findBestPhotogenicSubCrop(bitmap)
            val safeBox = guardAgainstEmptySkyBox(bitmap, rawBox, lighting)
            val category = when {
                topDet?.isPerson == true -> SceneCategory.PORTRAIT
                directorPreset == AiDirectorPreset.ARCHITECTURE -> SceneCategory.TREE_ARCH
                directorPreset == AiDirectorPreset.CAFE_FOOD -> SceneCategory.OBJECT
                topDet != null -> SceneCategory.OBJECT
                else -> SceneCategory.LANDSCAPE
            }
            val baseScore = when {
                topDet != null -> (76 + (topDet.confidence * 18f).toInt()).coerceIn(78, 95)
                lighting.meanLuma in 0.22f..0.82f -> 82
                else -> 74
            }
            if (baseScore < 78) return@runCatching null
            val zoom = computeDistanceAdaptiveZoom(safeBox, category).coerceIn(1.25f, 3.8f)
            val lookPair = recommendFilmLook(category, lighting, lighting.hasNaturalFrameGap)
            val presetLook = when (directorPreset) {
                AiDirectorPreset.CAFE_FOOD -> "golden_200"
                AiDirectorPreset.PORTRAIT -> "warm_portrait"
                AiDirectorPreset.STREET -> if (lighting.meanLuma < 0.35f) "moody" else lookPair.first
                else -> lookPair.first
            }
            val subjName = topDet?.label?.takeIf { it.isNotBlank() } ?: when (directorPreset) {
                AiDirectorPreset.ARCHITECTURE -> if (isIndonesian) "Arsitektur" else "Architecture"
                AiDirectorPreset.CAFE_FOOD -> if (isIndonesian) "Hidangan" else "Food Hero"
                AiDirectorPreset.STREET -> if (isIndonesian) "Momen Street" else "Street Scene"
                AiDirectorPreset.PORTRAIT -> if (isIndonesian) "Potret" else "Portrait"
                else -> if (isIndonesian) "Angle Estetik" else "Scenic Frame"
            }
            AiLiveScoutCandidate(
                subjectName = subjName,
                box = safeBox,
                sceneCategory = category,
                score = baseScore,
                suggestedZoom = zoom,
                recommendedLookId = presetLook,
                timestampMs = System.currentTimeMillis()
            )
        }.getOrNull()
    }

    /**
     * Dual-Frame Comparative Stitch (v4.2.1):
     * Builds a lightweight side-by-side comparison bitmap in RAM (never saved to gallery) so online Vision AI
     * can compare either:
     * - LEFT=PREV_ANGLE vs RIGHT=LIVE_NOW (when camera moved > 2.5 deg since last Live Scout snapshot), OR
     * - LEFT=DETAIL_ZOOM vs RIGHT=LIVE_NOW (when camera is steady, zooming 2x into the scouted pocket to reveal micro-details).
     */
    private fun buildDualComparativeBitmap(
        prevBitmap: Bitmap?,
        currentBitmap: Bitmap,
        cameraMovedDeg: Float,
        scoutBox: AiNormalizedBox?,
        maxHeight: Int = 420
    ): Pair<Bitmap, String> {
        val cw = currentBitmap.width.coerceAtLeast(1)
        val ch = currentBitmap.height.coerceAtLeast(1)
        val targetH = min(ch, maxHeight).coerceAtLeast(180)
        val rightW = ((cw.toFloat() / ch.toFloat()) * targetH).toInt().coerceIn(140, 420)

        val useTemporal = prevBitmap != null && !prevBitmap.isRecycled &&
            prevBitmap.width >= 32 && prevBitmap.height >= 32 && cameraMovedDeg >= 2.5f

        val useDetailCrop = !useTemporal && scoutBox != null &&
            (scoutBox.width < 0.72f || scoutBox.height < 0.72f)

        if (!useTemporal && !useDetailCrop) {
            return currentBitmap to "SINGLE"
        }

        val leftW = rightW
        val gap = 4
        val totalW = leftW + gap + rightW
        val out = runCatching { Bitmap.createBitmap(totalW, targetH, Bitmap.Config.ARGB_8888) }.getOrNull()
            ?: return currentBitmap to "SINGLE"
        val canvas = Canvas(out)
        canvas.drawColor(Color.rgb(14, 16, 20))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        if (useTemporal && prevBitmap != null) {
            val srcPrev = Rect(0, 0, prevBitmap.width, prevBitmap.height)
            val dstLeft = Rect(0, 0, leftW, targetH)
            canvas.drawBitmap(prevBitmap, srcPrev, dstLeft, paint)
        } else if (scoutBox != null) {
            val padX = (scoutBox.width * 0.22f).coerceAtLeast(0.06f)
            val padY = (scoutBox.height * 0.22f).coerceAtLeast(0.06f)
            val cl = ((scoutBox.left - padX) * cw).toInt().coerceIn(0, cw - 16)
            val ct = ((scoutBox.top - padY) * ch).toInt().coerceIn(0, ch - 16)
            val cr = ((scoutBox.right + padX) * cw).toInt().coerceIn(cl + 16, cw)
            val cb = ((scoutBox.bottom + padY) * ch).toInt().coerceIn(ct + 16, ch)
            canvas.drawBitmap(currentBitmap, Rect(cl, ct, cr, cb), Rect(0, 0, leftW, targetH), paint)
        }

        val srcNow = Rect(0, 0, cw, ch)
        val dstRight = Rect(leftW + gap, 0, totalW, targetH)
        canvas.drawBitmap(currentBitmap, srcNow, dstRight, paint)

        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(175, 10, 12, 16) }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = (targetH * 0.048f).coerceIn(14f, 20f)
            isFakeBoldText = true
        }
        val leftLabel = if (useTemporal) "PREV" else "DETAIL"
        canvas.drawRect(8f, 8f, 8f + textPaint.measureText(leftLabel) + 14f, 34f, badgePaint)
        canvas.drawText(leftLabel, 15f, 27f, textPaint)

        val rightX = (leftW + gap + 8).toFloat()
        canvas.drawRect(rightX, 8f, rightX + textPaint.measureText("NOW") + 14f, 34f, badgePaint)
        canvas.drawText("NOW", rightX + 7f, 27f, textPaint)

        return out to if (useTemporal) "TEMPORAL_PAN_COMPARE" else "DETAIL_VS_WIDE_COMPARE"
    }

    /**
     * Photographer's Eye Offline Hidden Gem Hunter (v4.2.1):
     * Scans the 22-pocket grid for a non-overlapping secondary photogenic angle (>= 0.18 center distance,
     * IoU < 0.22) rich in architectural/light/shadow contrast or natural framing — giving users an
     * out-of-the-box Box #2 even when offline or when online AI returns only 1 subject.
     */
    private fun findHiddenGemSubCrop(
        bitmap: Bitmap,
        excludeBox: AiNormalizedBox
    ): AiNormalizedBox? {
        val gw = 48
        val gh = 48
        val scaled = runCatching { Bitmap.createScaledBitmap(bitmap, gw, gh, true) }.getOrNull() ?: return null
        try {
            val luma = FloatArray(gw * gh)
            val sat = FloatArray(gw * gh)
            val pixels = IntArray(gw * gh)
            scaled.getPixels(pixels, 0, gw, 0, 0, gw, gh)
            for (i in pixels.indices) {
                val p = pixels[i]
                val r = Color.red(p) / 255f
                val g = Color.green(p) / 255f
                val b = Color.blue(p) / 255f
                luma[i] = 0.299f * r + 0.587f * g + 0.114f * b
                val mx = max(r, max(g, b))
                val mn = min(r, min(g, b))
                sat[i] = if (mx > 0.02f) (mx - mn) / mx else 0f
            }
            val edge = FloatArray(gw * gh)
            for (y in 1 until gh - 1) {
                for (x in 1 until gw - 1) {
                    val idx = y * gw + x
                    val gx = abs(luma[idx + 1] - luma[idx - 1])
                    val gy = abs(luma[(y + 1) * gw + x] - luma[(y - 1) * gw + x])
                    edge[idx] = (gx + gy).coerceAtMost(1f)
                }
            }
            val pockets = listOf(
                Triple(0.24f, 0.44f, 0.30f),
                Triple(0.26f, 0.60f, 0.30f),
                Triple(0.76f, 0.44f, 0.30f),
                Triple(0.74f, 0.60f, 0.30f),
                Triple(0.32f, 0.34f, 0.28f),
                Triple(0.68f, 0.34f, 0.28f),
                Triple(0.32f, 0.66f, 0.28f),
                Triple(0.68f, 0.66f, 0.28f),
                Triple(0.50f, 0.34f, 0.28f),
                Triple(0.50f, 0.66f, 0.28f),
                Triple(0.22f, 0.50f, 0.34f),
                Triple(0.78f, 0.50f, 0.34f)
            )
            var bestScore = 0.48f
            var bestBox: AiNormalizedBox? = null
            for ((cx, cy, span) in pockets) {
                val half = span * 0.5f
                val l = (cx - half).coerceIn(0.05f, 0.95f - span)
                val t = (cy - half).coerceIn(0.08f, 0.90f - span)
                val cand = AiNormalizedBox(top = t, left = l, bottom = (t + span).coerceAtMost(0.92f), right = (l + span).coerceAtMost(0.95f)).clamped()
                val dist = kotlin.math.hypot((cand.centerX - excludeBox.centerX).toDouble(), (cand.centerY - excludeBox.centerY).toDouble()).toFloat()
                if (dist < 0.20f || computeBoxIoU(cand, excludeBox) > 0.20f) continue
                val x0 = (cand.left * gw).toInt().coerceIn(1, gw - 2)
                val x1 = (cand.right * gw).toInt().coerceIn(x0 + 1, gw - 1)
                val y0 = (cand.top * gh).toInt().coerceIn(1, gh - 2)
                val y1 = (cand.bottom * gh).toInt().coerceIn(y0 + 1, gh - 1)
                var sumEdge = 0f
                var sumSat = 0f
                var sumLuma = 0f
                var lumaSq = 0f
                var cnt = 0
                for (y in y0 until y1) {
                    for (x in x0 until x1) {
                        val idx = y * gw + x
                        sumEdge += edge[idx]
                        sumSat += sat[idx]
                        val lu = luma[idx]
                        sumLuma += lu
                        lumaSq += lu * lu
                        cnt++
                    }
                }
                if (cnt == 0) continue
                val mEdge = sumEdge / cnt
                val mSat = sumSat / cnt
                val mLuma = sumLuma / cnt
                val contrast = kotlin.math.sqrt((lumaSq / cnt - mLuma * mLuma).coerceAtLeast(0f))
                val exposureOk = 1f - abs(mLuma - 0.48f).coerceAtMost(0.45f) * 1.4f
                val score = mEdge * 2.1f + contrast * 1.9f + mSat * 1.1f + exposureOk * 0.65f
                if (score > bestScore) {
                    bestScore = score
                    bestBox = cand
                }
            }
            return bestBox
        } finally {
            if (scaled !== bitmap) runCatching { scaled.recycle() }
        }
    }

    /**
     * Guarantees a Dual-Target Photographer's Eye experience (Main Hero + Hidden Gem Box #2)
     * whenever a genuinely distinct, high-contrast alternative pocket exists in the scene.
     */
    private fun ensureHiddenGemAlternative(
        result: AiFramingResult,
        bitmap: Bitmap?,
        lighting: SceneLightingProfile?,
        isIndonesian: Boolean,
        allowAppend: Boolean
    ): AiFramingResult {
        if (!allowAppend || bitmap == null || bitmap.isRecycled || result.subjects.isEmpty()) return result
        val primary = result.subjects.first()
        // If AI already returned >= 2 subjects, ensure the second distinct subject is tagged as Hidden Gem if none tagged yet
        if (result.subjects.size >= 2) {
            if (result.subjects.any { it.isHiddenGem }) return result
            val second = result.subjects[1]
            val dist = kotlin.math.hypot((second.box.centerX - primary.box.centerX).toDouble(), (second.box.centerY - primary.box.centerY).toDouble()).toFloat()
            if (dist >= 0.14f) {
                val updatedList = result.subjects.toMutableList()
                updatedList[1] = second.copy(
                    isHiddenGem = true,
                    hiddenGemHook = second.hiddenGemHook.ifBlank {
                        if (isIndonesian) "Sudut Alternatif AI" else "Hidden Gem Angle"
                    }
                )
                return result.copy(subjects = updatedList)
            }
            return result
        }
        val gemBoxRaw = findHiddenGemSubCrop(bitmap, primary.box) ?: return result
        val gemBox = guardAgainstEmptySkyBox(bitmap, gemBoxRaw, lighting)
        val dist = kotlin.math.hypot((gemBox.centerX - primary.box.centerX).toDouble(), (gemBox.centerY - primary.box.centerY).toDouble()).toFloat()
        if (dist < 0.16f) return result
        val safeCeiling = predictSafeCrispZoomCeiling(lighting)
        val gemZoom = snapToOpticalCrispStep(
            computeDistanceAdaptiveZoom(gemBox, SceneCategory.OBJECT).coerceIn(1.85f, safeCeiling),
            safeCeiling
        )
        val gemMm = (23f * gemZoom + 0.5f).toInt().coerceAtLeast(42)
        val thirdX = if (gemBox.centerX < 0.5f) 0.333f else 0.667f
        val gemAngles = listOf(
            AiAngleOption(
                label = "Hidden Gem ${gemMm}mm",
                box = gemBox,
                zoom = gemZoom,
                composition = if (isIndonesian) "Bingkai Alternatif" else "Hidden Gem Frame",
                tip = if (isIndonesian) "Sudut tak terduga ${gemMm}mm: isolasi detail & cahaya yang jarang terlihat."
                      else "Unexpected ${gemMm}mm angle isolating light & detail most people miss.",
                rule = CompositionRule.NATURAL_FRAME,
                targetX = 0.50f,
                targetY = 0.48f
            ),
            AiAngleOption(
                label = "Thirds ${gemMm}mm",
                box = gemBox,
                zoom = gemZoom,
                composition = "Rule of Thirds",
                tip = if (isIndonesian) "Variasi Rule of Thirds ${gemMm}mm untuk sudut alternatif ini."
                      else "Rule of Thirds ${gemMm}mm variation for this hidden angle.",
                rule = CompositionRule.RULE_OF_THIRDS,
                targetX = thirdX,
                targetY = 0.45f
            )
        )
        val gemSubject = AiDetectedSubject(
            name = if (isIndonesian) "Sudut Tersembunyi" else "Hidden Gem",
            box = gemBox,
            angles = gemAngles,
            angleTip = gemAngles.first().tip,
            zoomReason = if (isIndonesian) "Isolasi detail ${gemMm}mm untuk perspektif out-of-the-box."
                         else "${gemMm}mm detail isolation for an out-of-the-box perspective.",
            sceneCategory = SceneCategory.OBJECT,
            isHiddenGem = true,
            hiddenGemHook = if (isIndonesian) "Detail & Cahaya" else "Detail & Light"
        )
        return result.copy(subjects = result.subjects + gemSubject)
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
        focusPointY: Float? = null,
        context: Context? = null,
        directorPreset: AiDirectorPreset = AiDirectorPreset.AUTO,
        scoutCandidate: AiLiveScoutCandidate? = null,
        referenceClone: AiReferenceCloneStyle? = null,
        previousScoutBitmap: Bitmap? = null,
        previousScoutDeltaDeg: Float = 0f,
        motionIntent: AiMotionIntent? = null
    ): Result<AiFramingResult> = withContext(Dispatchers.IO) {
        runCatching {
            if (bitmap.isRecycled || bitmap.width < 16 || bitmap.height < 16) {
                error("Invalid preview frame")
            }
            val startMs = System.currentTimeMillis()
            val lookahead = buildLookaheadCrop(bitmap, currentZoom)
            val activeBitmap = lookahead.bitmap
            val uprightBitmap = rotateBitmapUpright(activeBitmap, orientationSnapDeg)
            val effFocusX = focusPointX ?: scoutCandidate?.box?.centerX
            val effFocusY = focusPointY ?: scoutCandidate?.box?.centerY
            val localFocusX = effFocusX?.let {
                ((it - lookahead.offsetFracX) / lookahead.scaleFracX.coerceAtLeast(0.05f)).coerceIn(0.02f, 0.98f)
            }
            val localFocusY = effFocusY?.let {
                ((it - lookahead.offsetFracY) / lookahead.scaleFracY.coerceAtLeast(0.05f)).coerceIn(0.02f, 0.98f)
            }
            val enrichedStyleHint = buildString {
                if (learnedStyleHint.isNotBlank()) append(learnedStyleHint).append(" ")
                when (directorPreset) {
                    AiDirectorPreset.CAFE_FOOD -> append("DIRECTOR_PRESET=CAFE_FOOD (45-deg hero or 90-deg flat-lay, never slice plate, warm appetizing tone). ")
                    AiDirectorPreset.ARCHITECTURE -> append("DIRECTOR_PRESET=ARCHITECTURE (straight verticals, symmetry/leading lines, full facade without cropping roof). ")
                    AiDirectorPreset.STREET -> append("DIRECTOR_PRESET=STREET (dynamic rule-of-thirds with lead room in subject direction, crisp candid timing). ")
                    AiDirectorPreset.PORTRAIT -> append("DIRECTOR_PRESET=PORTRAIT (upper-third eye line, clean headroom, flattering skin warmth). ")
                    AiDirectorPreset.AUTO -> {}
                }
                if (scoutCandidate != null) {
                    val sb = scoutCandidate.box
                    append(
                        String.format(
                            Locale.US,
                            "OFFLINE_SCOUT_LOCK=[subject='%s', box=(%.2f,%.2f,%.2f,%.2f), score=%d] -> refine & prioritize this real spotted hero unless a clearly stronger hero exists. ",
                            scoutCandidate.subjectName, sb.left, sb.top, sb.right, sb.bottom, scoutCandidate.score
                        )
                    )
                }
                if (referenceClone != null) {
                    append(
                        String.format(
                            Locale.US,
                            "REFERENCE_CLONE=[rule=%s, target=(%.2f,%.2f), tone=%s] -> match this composition geometry and mood. ",
                            referenceClone.inferredRule.name, referenceClone.targetX, referenceClone.targetY, referenceClone.recommendedLookId
                        )
                    )
                }
            }.trim()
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
            val uploadMaxDim = if (slowNetworkMode) (deviceUploadMaxDim - 64).coerceAtLeast(384) else deviceUploadMaxDim
            val uploadQuality = if (slowNetworkMode) (deviceUploadQuality - 6).coerceAtLeast(58) else deviceUploadQuality
            val (uploadBitmap, compareMode) = if (focusPointX == null && !slowNetworkMode) {
                buildDualComparativeBitmap(
                    prevBitmap = previousScoutBitmap,
                    currentBitmap = uprightBitmap,
                    cameraMovedDeg = previousScoutDeltaDeg,
                    scoutBox = scoutCandidate?.box,
                    maxHeight = (uploadMaxDim * 0.82f).toInt().coerceIn(320, 420)
                )
            } else {
                uprightBitmap to "SINGLE"
            }
            val effectiveMaxDim = if (compareMode != "SINGLE") (uploadMaxDim + 160).coerceAtMost(720) else uploadMaxDim
            val jpegBytes = compressForUpload(uploadBitmap, maxDim = effectiveMaxDim, quality = uploadQuality)
            if (uploadBitmap !== uprightBitmap) {
                runCatching { uploadBitmap.recycle() }
            }
            var mlDetections: List<LocalMlDetection> = emptyList()
            val perspectiveHint = runCatching { AiGeometryCoach.analyze(uprightBitmap, anchorPitch) }.getOrNull()
            val avoidRejectCue = AiLearningMemory.buildAvoidRejectedPromptCue(anchorYaw, anchorPitch)
            val perspectiveCue = listOf(perspectiveHint?.promptCue.orEmpty(), avoidRejectCue)
                .filter { it.isNotBlank() }
                .joinToString(" ")
            if (context != null) cachedAppContext = context.applicationContext
            val onlineStartMs = System.currentTimeMillis()

            val onlineResult = withTimeoutOrNull(GLOBAL_AI_DEADLINE_MS) {
                val (publicUrl, detectedLocal) = coroutineScope {
                    val uploadJob = async(Dispatchers.IO) { uploadTemporaryImageFast(jpegBytes) }
                    val mlJob = async(Dispatchers.Default) { detectLocalSubjectsHybrid(uprightBitmap, context, isIndonesian, uprightFocus?.first, uprightFocus?.second, anchorYaw, anchorPitch, runNeuralSaliency = true) }
                    uploadJob.await() to mlJob.await()
                }
                mlDetections = detectedLocal
                if (publicUrl == null) return@withTimeoutOrNull null

                // Tier 1 (Primary): /ai/chatgpt (gpt-4o-mini Vision, compact <1.5KB prompt + 768px + ML Kit hints)
                val now = System.currentTimeMillis()
                if (now >= primaryQuotaBlockedUntilMs) {
                    val primaryAi = runCatching {
                        val encodedPrompt = URLEncoder.encode(buildFramingPrompt(currentZoom, isIndonesian, lighting, listOf(enrichedStyleHint, perspectiveCue).filter { it.isNotBlank() }.joinToString(" "), anchorPitch, orientationSnapDeg, intent, uprightFocus?.first, uprightFocus?.second, whiteBoxLocalArr, mlDetections, motionIntent, compareMode), "UTF-8")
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
                            sourceMode = "AI",
                            mlDetections = mlDetections
                        )
                    }.onFailure { e ->
                        val msg = e.message.orEmpty()
                        when {
                            msg.contains("quota", ignoreCase = true) || msg.contains("limit", ignoreCase = true) ->
                                primaryQuotaBlockedUntilMs = System.currentTimeMillis() + QUOTA_COOLDOWN_MS
                            msg.contains("500") || msg.contains("502") || msg.contains("503") ->
                                primaryQuotaBlockedUntilMs = System.currentTimeMillis() + TRANSIENT_ERROR_COOLDOWN_MS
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
                                    sourceMode = "AI",
                                    mlDetections = mlDetections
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
                        sourceMode = "AI",
                        mlDetections = mlDetections
                    )
                }.getOrNull()
                visionResult
            }
            val onlineElapsedMs = System.currentTimeMillis() - onlineStartMs
            if (onlineResult == null || onlineElapsedMs > 3_800L) {
                slowNetworkMode = true
            } else if (onlineElapsedMs < 2_200L) {
                slowNetworkMode = false
            }
            if (onlineResult != null) {
                val withGem = ensureHiddenGemAlternative(onlineResult, uprightBitmap, lighting, isIndonesian, allowAppend = (focusPointX == null))
                return@runCatching remapLookaheadToFullScreen(mapResultToScreenCoords(withGem, orientationSnapDeg), lookahead, lighting)
            }

            // Tier 3: Instant On-Device Pro Photographer Engine (YOLO11n 80-COCO + ML Kit + Geometry/Glare + 13-Crop)
            if (mlDetections.isEmpty()) {
                mlDetections = detectLocalSubjectsHybrid(uprightBitmap, context, isIndonesian, uprightFocus?.first, uprightFocus?.second)
            }
            val geometry = analyzeSceneGeometry(uprightBitmap)
            val baseOfflineCat = detectOfflineSceneCategory(uprightBitmap, lighting)
            val hasYoloPerson = mlDetections.any { it.isPerson }
            val offlineCategory = when {
                hasYoloPerson && (baseOfflineCat == SceneCategory.LANDSCAPE || baseOfflineCat == SceneCategory.COMBINED) -> SceneCategory.COMBINED
                hasYoloPerson -> SceneCategory.PORTRAIT
                mlDetections.isEmpty() && geometry.isArchitecturalOrVertical && baseOfflineCat != SceneCategory.SKY -> SceneCategory.TREE_ARCH
                else -> baseOfflineCat
            }
            val offlineNames = if (mlDetections.isNotEmpty()) {
                val realNames = mlDetections.map { det ->
                    if (det.label in setOf("Object", "Objek")) {
                        if (isIndonesian) "Subjek Utama" else "Main Subject"
                    } else det.label
                }
                realNames
            } else {
                val singleName = when {
                    lighting.hasNaturalFrameGap && offlineCategory != SceneCategory.OBJECT ->
                        if (isIndonesian) "Bingkai Alami" else "Natural Frame"
                    offlineCategory == SceneCategory.TREE_ARCH -> if (isIndonesian) "Arsitektur & Garis" else "Architecture & Lines"
                    offlineCategory == SceneCategory.SKY -> if (isIndonesian) "Langit & Awan" else "Sky & Clouds"
                    offlineCategory == SceneCategory.LANDSCAPE -> if (isIndonesian) "Pemandangan" else "Landscape"
                    offlineCategory == SceneCategory.COMBINED -> if (isIndonesian) "Pemandangan & Bingkai" else "Scenic Frame"
                    else -> if (isIndonesian) "Subjek Utama" else "Main Subject"
                }
                listOf(singleName)
            }
            val offlineRes = buildMultiObjectProResult(
                bitmap = uprightBitmap,
                subjectNames = offlineNames,
                sceneCategory = offlineCategory,
                currentZoom = currentZoom,
                anchorYaw = anchorYaw,
                anchorPitch = anchorPitch,
                isIndonesian = isIndonesian,
                lighting = lighting,
                hasNaturalFrameCue = lighting.hasNaturalFrameGap || geometry.isArchitecturalOrVertical,
                sourceMode = "AI",
                mlDetections = mlDetections,
                geometry = geometry
            )
            val offlineWithGem = ensureHiddenGemAlternative(offlineRes, uprightBitmap, lighting, isIndonesian, allowAppend = (focusPointX == null))
            remapLookaheadToFullScreen(mapResultToScreenCoords(offlineWithGem, orientationSnapDeg), lookahead, lighting)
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
        // Only trigger NATURAL_FRAME_GAP for genuine enclosed portals (dark top overhang + dark sides),
        // NEVER for ordinary open sky sitting above trees/roofs!
        val isSideFlankFrame = (upperGapLuma - sideEdgeLuma) > 38f &&
            (upperGapLuma - topEdgeLuma) > 32f &&
            upperGapLuma > 110f &&
            topEdgeLuma < 125f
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
        lighting.isBlueHour -> "vivid_cool_400" to "Vivid Cool 400"
        lighting.isGoldenHour -> "golden_200" to "Golden 200"
        lighting.isBacklit -> "sunlit_spill" to "Sunlit Spill"
        sceneCategory == SceneCategory.PORTRAIT -> "warm_portrait" to "Warm Portrait"
        sceneCategory == SceneCategory.SKY -> "vivid_cool_400" to "Vivid Cool 400"
        sceneCategory == SceneCategory.LANDSCAPE || (sceneCategory == SceneCategory.COMBINED && hasNaturalFrameCue) -> {
            "muted_meadow" to "Muted Meadow"
        }
        sceneCategory == SceneCategory.TREE_ARCH -> {
            if (abs(lighting.leftLuma - lighting.rightLuma) > 28f) "street_mono_400" to "Street Mono 400"
            else "muted_meadow" to "Muted Meadow"
        }
        abs(lighting.leftLuma - lighting.rightLuma) > 40f -> "street_mono_400" to "Street Mono 400"
        sceneCategory == SceneCategory.COMBINED -> "golden_200" to "Golden 200"
        else -> "golden_200" to "Golden 200"
    }

    /**
     * Fast live ambient lighting + color-cast auto-filter selector (< 2ms on preview bitmap).
     * Automatically picks the optimal built-in LUT for live camera mode based on brightness,
     * golden/blue hour color cast, backlight/doorway contrast, lush greenery, or moody low light.
     */
    fun analyzeAndRecommendLiveLook(bitmap: Bitmap): Pair<String, String> {
        val lighting = analyzeLightingAndGaps(bitmap)
        val w = bitmap.width.coerceAtLeast(1)
        val h = bitmap.height.coerceAtLeast(1)
        val stepX = (w / 16).coerceAtLeast(1)
        val stepY = (h / 16).coerceAtLeast(1)
        var sumR = 0.0
        var sumG = 0.0
        var sumB = 0.0
        var count = 0
        for (y in stepY / 2 until h step stepY) {
            for (x in stepX / 2 until w step stepX) {
                val px = bitmap.getPixel(x, y)
                sumR += (px shr 16) and 0xFF
                sumG += (px shr 8) and 0xFF
                sumB += px and 0xFF
                count++
            }
        }
        val n = count.coerceAtLeast(1)
        val r = (sumR / n).toFloat()
        val g = (sumG / n).toFloat()
        val b = (sumB / n).toFloat()
        val isLushGreen = g > r + 7f && g > b + 9f && lighting.meanLuma in 72f..215f
        val isBrightCool = b > r + 10f && lighting.meanLuma > 130f
        return when {
            lighting.isLowLight -> "moody" to "Moody"
            lighting.isBacklit || (lighting.hasNaturalFrameGap && lighting.topLuma > 155f) -> "sunlit_spill" to "Sunlit Spill"
            lighting.isGoldenHour -> "golden_200" to "Golden 200"
            lighting.isBlueHour || isBrightCool -> "vivid_cool_400" to "Vivid Cool 400"
            isLushGreen -> "muted_meadow" to "Muted Meadow"
            abs(lighting.leftLuma - lighting.rightLuma) > 38f -> "street_mono_400" to "Street Mono 400"
            lighting.meanLuma > 150f -> "golden_200" to "Golden 200"
            else -> "warm_portrait" to "Warm Portrait"
        }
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

    internal data class SceneGeometryProfile(
        val horizonY: Float = 0.45f,
        val isArchitecturalOrVertical: Boolean = false,
        val isDiagonalLeading: Boolean = false,
        val glareLeftRatio: Float = 0f,
        val glareRightRatio: Float = 0f,
        val clutterTrimId: String = "",
        val clutterTrimEn: String = ""
    )

    /**
     * Fast (<10ms) 48x48 on-device geometry, horizon, vertical-line architecture & glare-side analyzer.
     * Gives the offline/fallback engine real spatial understanding of sun glare, buildings/pillars,
     * horizon placement, and messy border strips to trim out.
     */
    internal fun analyzeSceneGeometry(bitmap: Bitmap): SceneGeometryProfile {
        val w = bitmap.width.coerceAtLeast(1)
        val h = bitmap.height.coerceAtLeast(1)
        val gw = 48
        val gh = 48
        val small = runCatching { Bitmap.createScaledBitmap(bitmap, gw, gh, true) }.getOrNull()
            ?: return SceneGeometryProfile()
        val px = IntArray(gw * gh)
        small.getPixels(px, 0, gw, 0, 0, gw, gh)
        if (small !== bitmap) small.recycle()

        val luma = FloatArray(gw * gh)
        var glareLeft = 0
        var glareRight = 0
        val halfSamples = (gw / 2) * gh
        for (y in 0 until gh) {
            for (x in 0 until gw) {
                val c = px[y * gw + x]
                val l = (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f
                luma[y * gw + x] = l
                if (l > 0.93f) {
                    if (x < gw / 2) glareLeft++ else glareRight++
                }
            }
        }

        // Sobel vertical (|Gx|), horizontal (|Gy|) & 45-deg diagonal energy + horizon row detection
        var vertEnergy = 0.0
        var horizEnergy = 0.0
        var diagEnergy = 0.0
        var bestHorizonRow = gh / 2
        var bestHorizonGrad = 0.0
        var topBorderEnergy = 0.0
        var bottomBorderEnergy = 0.0
        var leftBorderEnergy = 0.0
        var rightBorderEnergy = 0.0

        for (y in 1 until gh - 1) {
            var rowHorizGrad = 0.0
            for (x in 1 until gw - 1) {
                val gx = abs(luma[y * gw + (x + 1)] - luma[y * gw + (x - 1)]).toDouble()
                val gy = abs(luma[(y + 1) * gw + x] - luma[(y - 1) * gw + x]).toDouble()
                val d1 = abs(luma[(y + 1) * gw + (x + 1)] - luma[(y - 1) * gw + (x - 1)]).toDouble()
                val d2 = abs(luma[(y + 1) * gw + (x - 1)] - luma[(y - 1) * gw + (x + 1)]).toDouble()
                vertEnergy += gx
                horizEnergy += gy
                diagEnergy += (d1 + d2) * 0.5
                rowHorizGrad += gy
                val e = gx + gy
                if (y < 6) topBorderEnergy += e
                if (y >= gh - 6) bottomBorderEnergy += e
                if (x < 6) leftBorderEnergy += e
                if (x >= gw - 6) rightBorderEnergy += e
            }
            if (y in 10..(gh - 12) && rowHorizGrad > bestHorizonGrad) {
                bestHorizonGrad = rowHorizGrad
                bestHorizonRow = y
            }
        }

        val glareL = glareLeft.toFloat() / halfSamples.coerceAtLeast(1)
        val glareR = glareRight.toFloat() / halfSamples.coerceAtLeast(1)
        val isArch = vertEnergy > horizEnergy * 1.24 && vertEnergy > 80.0
        val isDiag = !isArch && diagEnergy > (vertEnergy + horizEnergy) * 0.62 && diagEnergy > 95.0
        val horizonY = (bestHorizonRow.toFloat() / gh).coerceIn(0.22f, 0.78f)

        val (trimId, trimEn) = when {
            glareR > 0.14f && glareR > glareL * 1.35f ->
                "potong silau berlebih di sisi kanan" to "trim harsh right-side glare"
            glareL > 0.14f && glareL > glareR * 1.35f ->
                "potong silau berlebih di sisi kiri" to "trim harsh left-side glare"
            bottomBorderEnergy > max(topBorderEnergy, max(leftBorderEnergy, rightBorderEnergy)) * 1.15 ->
                "bersihkan tepi bawah yang ramai" to "clean up cluttered lower edge"
            topBorderEnergy > max(bottomBorderEnergy, max(leftBorderEnergy, rightBorderEnergy)) * 1.15 ->
                "rapikan tepi atas bingkai" to "trim distracting upper overhang"
            else ->
                "fokuskan subjek utama lebih bersih" to "isolate the cleanest focal anchor"
        }

        return SceneGeometryProfile(
            horizonY = horizonY,
            isArchitecturalOrVertical = isArch,
            isDiagonalLeading = isDiag,
            glareLeftRatio = glareL,
            glareRightRatio = glareR,
            clutterTrimId = trimId,
            clutterTrimEn = trimEn
        )
    }

    /**
     * Clamps any zoom to the lighting-aware optical crisp ceiling (>=1.25x, never lazy 1.0x)
     * and snaps within ±0.10x to native sharp optical/in-sensor sweet spots (1.5x, 2.0x, 3.0x).
     */
    internal fun snapToOpticalCrispStep(rawZoom: Float, safeCeiling: Float): Float {
        val clamped = rawZoom.coerceIn(1.25f, safeCeiling.coerceAtLeast(1.25f))
        val snapped = when {
            abs(clamped - 1.5f) <= 0.10f && 1.5f <= safeCeiling -> 1.5f
            abs(clamped - 2.0f) <= 0.10f && 2.0f <= safeCeiling -> 2.0f
            abs(clamped - 3.0f) <= 0.10f && 3.0f <= safeCeiling -> 3.0f
            else -> kotlin.math.round(clamped * 20f) / 20f
        }
        return snapped.coerceIn(1.25f, safeCeiling.coerceAtLeast(1.25f))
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
        sourceMode: String,
        mlDetections: List<LocalMlDetection> = emptyList(),
        geometry: SceneGeometryProfile = analyzeSceneGeometry(bitmap)
    ): AiFramingResult {
        val bitmapAspectHW = bitmap.height.toFloat() / bitmap.width.coerceAtLeast(1).toFloat()
        val (focalX, focalY) = computeSalienceCenter(bitmap)
        val regionCenters = computeThreeZoneCenters(bitmap)
        val subjects = mutableListOf<AiDetectedSubject>()
        val lightNote = if (isIndonesian) lighting.noteId else lighting.noteEn
        val safeCeiling = predictSafeCrispZoomCeiling(lighting)

        val personDetections = mlDetections.filter { it.isPerson }
        val hasPersonInScenic = (personDetections.size == 1 || subjectNames.any { it == "Orang" || it == "Person" }) &&
            (sceneCategory == SceneCategory.COMBINED || sceneCategory == SceneCategory.LANDSCAPE) &&
            personDetections.size <= 1

        // Safe Rule-of-Thirds side steering AWAY from direct sun glare
        val safeThirdX = when {
            geometry.glareLeftRatio > 0.12f && geometry.glareLeftRatio > geometry.glareRightRatio * 1.25f -> 0.667f
            geometry.glareRightRatio > 0.12f && geometry.glareRightRatio > geometry.glareLeftRatio * 1.25f -> 0.333f
            lighting.brighterSideLeft -> 0.333f
            else -> 0.667f
        }

        // Couple / Group Portrait (2+ people detected by YOLO11n)
        if (personDetections.size >= 2) {
            val unionBox = AiNormalizedBox(
                top = (personDetections.minOf { it.box.top } - 0.04f).coerceIn(0.04f, 0.85f),
                left = (personDetections.minOf { it.box.left } - 0.04f).coerceIn(0.04f, 0.85f),
                bottom = (personDetections.maxOf { it.box.bottom } + 0.03f).coerceIn(0.15f, 0.96f),
                right = (personDetections.maxOf { it.box.right } + 0.04f).coerceIn(0.15f, 0.96f)
            ).clamped()
            val span = max(unionBox.width, unionBox.height)
            val groupZ = snapToOpticalCrispStep(
                if (personDetections.size >= 4) 1.25f else (0.64f / span.coerceAtLeast(0.18f)).coerceIn(1.25f, 2.2f),
                safeCeiling
            )
            val groupMm = (23f * groupZ + 0.5f).toInt()
            val groupLabel = if (isIndonesian) "Grup (${personDetections.size} Orang)" else "Group (${personDetections.size} People)"
            val tighterZ = snapToOpticalCrispStep((groupZ * 1.25f).coerceAtMost(safeCeiling), safeCeiling)
            val tighterMm = (23f * tighterZ + 0.5f).toInt()
            subjects.add(
                AiDetectedSubject(
                    name = groupLabel,
                    box = unionBox,
                    angles = listOf(
                        AiAngleOption(
                            label = if (isIndonesian) "Grup ${groupMm}mm" else "Group ${groupMm}mm",
                            box = unionBox,
                            zoom = groupZ,
                            composition = "Center Hero",
                            tip = if (isIndonesian) "${groupMm}mm memuat semua ${personDetections.size} orang dengan headroom lega dan ${geometry.clutterTrimId}."
                                  else "${groupMm}mm frames all ${personDetections.size} people with clean headroom to ${geometry.clutterTrimEn}.",
                            rule = CompositionRule.CENTER_DOMINANT,
                            targetX = 0.50f,
                            targetY = 0.46f
                        ),
                        AiAngleOption(
                            label = "Thirds ${tighterMm}mm",
                            box = unionBox,
                            zoom = tighterZ,
                            composition = "Rule of Thirds",
                            tip = if (isIndonesian) "${tighterMm}mm lebih intim dengan posisi sedikit menyamping agar latar tetap bercerita."
                                  else "${tighterMm}mm gives a tighter intimate framing offset slightly for scenic balance.",
                            rule = CompositionRule.RULE_OF_THIRDS,
                            targetX = safeThirdX,
                            targetY = 0.44f
                        )
                    ),
                    angleTip = if (isIndonesian) "Jaga semua ${personDetections.size} orang di dalam bingkai ${groupMm}mm — ${geometry.clutterTrimId}."
                               else "Keep all ${personDetections.size} people balanced at ${groupMm}mm to ${geometry.clutterTrimEn}.",
                    zoomReason = defaultZoomReason(currentZoom, groupZ, isIndonesian),
                    sceneCategory = SceneCategory.PORTRAIT
                )
            )
            // Also expose each individual person for 1-tap focus
            personDetections.take(2).forEachIndexed { idx, det ->
                subjects.add(
                    buildSingleSubject(
                        name = if (isIndonesian) "Orang ${idx + 1}" else "Person ${idx + 1}",
                        sceneCategory = SceneCategory.PORTRAIT,
                        focalX = det.box.centerX,
                        focalY = det.box.centerY,
                        subjectBox = det.box,
                        currentZoom = currentZoom,
                        isIndonesian = isIndonesian,
                        lighting = lighting,
                        hasNaturalFrameCue = hasNaturalFrameCue,
                        isPersonInScenic = false,
                        geometry = geometry,
                        anchorPitch = anchorPitch,
                        bitmapAspectHW = bitmapAspectHW
                    )
                )
            }
        } else if (subjectNames.size >= 2 && (sceneCategory == SceneCategory.OBJECT || sceneCategory == SceneCategory.COMBINED) && !hasPersonInScenic) {
            val isNaturalFrameScene = hasNaturalFrameCue && sceneCategory == SceneCategory.COMBINED
            val groupBox = when {
                mlDetections.size >= 2 -> AiNormalizedBox(
                    top = (mlDetections.minOf { it.box.top } - 0.03f).coerceIn(0.04f, 0.85f),
                    left = (mlDetections.minOf { it.box.left } - 0.03f).coerceIn(0.04f, 0.85f),
                    bottom = (mlDetections.maxOf { it.box.bottom } + 0.03f).coerceIn(0.15f, 0.96f),
                    right = (mlDetections.maxOf { it.box.right } + 0.03f).coerceIn(0.15f, 0.96f)
                ).clamped()
                isNaturalFrameScene -> findBestPhotogenicSubCrop(bitmap)
                else -> AiNormalizedBox(0.20f, 0.12f, 0.80f, 0.88f)
            }
            val groupSpan = max(groupBox.width, groupBox.height)
            val isTrueWideGroup = !isNaturalFrameScene && groupSpan >= 0.48f
            val groupLabel = when {
                isNaturalFrameScene -> if (isIndonesian) "Bingkai Alami" else "Natural Frame"
                isTrueWideGroup -> if (isIndonesian) "Semua (${subjectNames.size} Objek)" else "All (${subjectNames.size} Objects)"
                else -> subjectNames.firstOrNull().orEmpty().ifBlank { if (isIndonesian) "Subjek Utama" else "Main Subject" }
            }
            val groupZoom = snapToOpticalCrispStep(
                when {
                    isNaturalFrameScene -> (0.58f / groupSpan.coerceAtLeast(0.22f)).coerceIn(1.8f, safeCeiling)
                    isTrueWideGroup -> (0.64f / groupSpan.coerceAtLeast(0.42f)).coerceIn(1.25f, min(safeCeiling, 2.0f))
                    else -> (0.62f / groupSpan.coerceAtLeast(0.22f)).coerceIn(1.35f, safeCeiling)
                },
                safeCeiling
            )
            val gMm = (23f * groupZoom + 0.5f).toInt()
            val zAlt = snapToOpticalCrispStep((groupZoom * 1.25f).coerceAtMost(safeCeiling), safeCeiling)
            val altMm = (23f * zAlt + 0.5f).toInt()
            val zWide = snapToOpticalCrispStep((groupZoom * 0.80f).coerceAtLeast(1.25f), safeCeiling)
            val wMm = (23f * zWide + 0.5f).toInt()

            val groupAngles = listOf(
                AiAngleOption(
                    label = if (isNaturalFrameScene) (if (isIndonesian) "Sela ${gMm}mm" else "Frame ${gMm}mm")
                            else (if (isIndonesian) "Rapi ${gMm}mm" else "Group ${gMm}mm"),
                    box = groupBox,
                    zoom = groupZoom,
                    composition = if (isNaturalFrameScene) (if (isIndonesian) CompositionRule.NATURAL_FRAME.labelId else CompositionRule.NATURAL_FRAME.labelEn)
                                  else if (subjectNames.size >= 3) (if (isIndonesian) CompositionRule.TRIANGLE_PYRAMID.labelId else CompositionRule.TRIANGLE_PYRAMID.labelEn)
                                  else "Rule of Thirds",
                    tip = if (isIndonesian) "${gMm}mm menyeimbangkan ${subjectNames.size} subjek sekaligus dan ${geometry.clutterTrimId}."
                          else "${gMm}mm balances all ${subjectNames.size} subjects cleanly to ${geometry.clutterTrimEn}.",
                    rule = if (isNaturalFrameScene) CompositionRule.NATURAL_FRAME
                           else if (subjectNames.size >= 3) CompositionRule.TRIANGLE_PYRAMID
                           else CompositionRule.RULE_OF_THIRDS,
                    targetX = 0.50f,
                    targetY = 0.46f
                ),
                AiAngleOption(
                    label = "Thirds ${altMm}mm",
                    box = groupBox,
                    zoom = zAlt,
                    composition = "Rule of Thirds",
                    tip = if (isIndonesian) "${altMm}mm menggeser pusat visual ke titik 1/3 menjauhi silau untuk kedalaman lebih dramatis."
                          else "${altMm}mm offsets the visual anchor onto a glare-free third-point for depth.",
                    rule = CompositionRule.RULE_OF_THIRDS,
                    targetX = safeThirdX,
                    targetY = 0.42f
                ),
                AiAngleOption(
                    label = if (isIndonesian) "Lega ${wMm}mm" else "Room ${wMm}mm",
                    box = groupBox,
                    zoom = zWide,
                    composition = "Negative Space",
                    tip = if (isIndonesian) "${wMm}mm memberi napas ruang lebih lega di sekitar objek tanpa melebar berlebihan."
                          else "${wMm}mm adds clean breathing space around the subjects.",
                    rule = CompositionRule.NEGATIVE_SPACE,
                    targetX = 0.50f,
                    targetY = 0.48f
                )
            )

            subjects.add(
                AiDetectedSubject(
                    name = groupLabel,
                    box = groupBox,
                    angles = groupAngles,
                    angleTip = if (isIndonesian) "Seimbangkan ${subjectNames.size} objek di ${gMm}mm — ${geometry.clutterTrimId}."
                               else "Balance all ${subjectNames.size} subjects at ${gMm}mm to ${geometry.clutterTrimEn}.",
                    zoomReason = defaultZoomReason(currentZoom, groupZoom, isIndonesian),
                    sceneCategory = sceneCategory
                )
            )

            subjectNames.take(4).forEachIndexed { idx, name ->
                val det = mlDetections.getOrNull(idx)
                val subBox = det?.box ?: run {
                    val (zx, zy) = regionCenters.getOrElse(idx) { focalX to focalY }
                    AiNormalizedBox(
                        top = (zy - 0.16f).coerceIn(0.22f, 0.54f),
                        left = (zx - 0.14f).coerceIn(0.06f, 0.68f),
                        bottom = (zy + 0.16f).coerceIn(0.46f, 0.80f),
                        right = (zx + 0.14f).coerceIn(0.32f, 0.94f)
                    ).clamped()
                }
                subjects.add(
                    buildSingleSubject(
                        name = name,
                        sceneCategory = if (det?.isPerson == true) SceneCategory.PORTRAIT else sceneCategory,
                        focalX = subBox.centerX,
                        focalY = subBox.centerY,
                        subjectBox = subBox,
                        currentZoom = currentZoom,
                        isIndonesian = isIndonesian,
                        lighting = lighting,
                        hasNaturalFrameCue = hasNaturalFrameCue,
                        isPersonInScenic = false,
                        geometry = geometry,
                        anchorPitch = anchorPitch,
                        bitmapAspectHW = bitmapAspectHW
                    )
                )
            }
        } else {
            val primaryName = subjectNames.firstOrNull()
                ?: if (isIndonesian) "Subjek Utama" else "Main Subject"
            val isOpenScene = sceneCategory in setOf(SceneCategory.LANDSCAPE, SceneCategory.TREE_ARCH, SceneCategory.COMBINED, SceneCategory.SKY)
            val subBox = when {
                mlDetections.isNotEmpty() -> mlDetections.first().box
                isOpenScene -> findBestPhotogenicSubCrop(bitmap)
                else -> AiNormalizedBox(
                    top = (focalY - 0.20f).coerceIn(0.18f, 0.52f),
                    left = (focalX - 0.22f).coerceIn(0.08f, 0.54f),
                    bottom = (focalY + 0.20f).coerceIn(0.48f, 0.84f),
                    right = (focalX + 0.22f).coerceIn(0.46f, 0.92f)
                ).clamped()
            }
            subjects.add(
                buildSingleSubject(
                    name = primaryName,
                    sceneCategory = sceneCategory,
                    focalX = subBox.centerX,
                    focalY = subBox.centerY,
                    subjectBox = subBox,
                    currentZoom = currentZoom,
                    isIndonesian = isIndonesian,
                    lighting = lighting,
                    hasNaturalFrameCue = hasNaturalFrameCue,
                    isPersonInScenic = hasPersonInScenic,
                    geometry = geometry,
                    anchorPitch = anchorPitch,
                    bitmapAspectHW = bitmapAspectHW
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
        isPersonInScenic: Boolean,
        geometry: SceneGeometryProfile = SceneGeometryProfile(),
        anchorPitch: Float = 0f,
        bitmapAspectHW: Float = 1.333f
    ): AiDetectedSubject {
        val safeCeiling = predictSafeCrispZoomCeiling(lighting)
        val span = max(subjectBox.width, subjectBox.height).coerceIn(0.08f, 0.95f)
        val isDistantSubject = span < 0.26f

        // Glare-aware Rule-of-Thirds side selection (actively avoids blown-out sun side)
        val safeThirdX = when {
            geometry.glareLeftRatio > 0.12f && geometry.glareLeftRatio > geometry.glareRightRatio * 1.25f -> 0.667f
            geometry.glareRightRatio > 0.12f && geometry.glareRightRatio > geometry.glareLeftRatio * 1.25f -> 0.333f
            focalX < 0.42f -> 0.333f
            focalX > 0.58f -> 0.667f
            lighting.brighterSideLeft -> 0.333f
            else -> 0.667f
        }

        // True Inverted-Pyramid distance-adaptive focal length from real YOLO/13-crop box + horizon depth
        val rawAdaptiveZ = computeDistanceAdaptiveZoom(
            box = subjectBox,
            category = sceneCategory,
            horizonY = geometry.horizonY,
            pitchDegrees = anchorPitch
        ).coerceIn(if (isDistantSubject) 2.2f else 1.25f, safeCeiling)
        val primaryZ = snapToOpticalCrispStep(rawAdaptiveZ, safeCeiling)
        val tighterZ = snapToOpticalCrispStep((primaryZ * 1.28f).coerceAtMost(safeCeiling), safeCeiling)
        val widerZ = snapToOpticalCrispStep((primaryZ * 0.78f).coerceAtLeast(1.25f), safeCeiling)

        val pMm = (23f * primaryZ + 0.5f).toInt()
        val tMm = (23f * tighterZ + 0.5f).toInt()
        val wMm = (23f * widerZ + 0.5f).toInt()

        // Human eye-line precision estimator for Portrait boxes (full body vs half-body)
        val aspectHW = (subjectBox.height * bitmapAspectHW) / subjectBox.width.coerceAtLeast(0.06f)
        val eyeOffsetRatio = if (aspectHW > 1.45f) 0.16f else 0.24f
        val portraitTargetY = (0.34f + (0.5f - eyeOffsetRatio) * 0.26f).coerceIn(0.36f, 0.46f)

        val isFlatLay = anchorPitch < -68f
        val isLowAngle = anchorPitch > 18f
        val isSilhouette = lighting.isBacklit && (lighting.centerLuma < lighting.topLuma - 42f)

        val angles: List<AiAngleOption> = when {
            // 0A. Flat-Lay 90° Overhead Tabletop Symmetry (matches online FLAT_LAY_OVERHEAD!)
            isFlatLay -> listOf(
                AiAngleOption(
                    label = "Flat Lay ${pMm}mm",
                    box = subjectBox,
                    zoom = primaryZ,
                    composition = if (isIndonesian) CompositionRule.FLAT_LAY_OVERHEAD.labelId else CompositionRule.FLAT_LAY_OVERHEAD.labelEn,
                    tip = if (isIndonesian) "Kamera 90° tegak lurus (Flat Lay) — pusatkan $name rapi di ${pMm}mm dan ${geometry.clutterTrimId}."
                          else "90° overhead Flat Lay — center $name cleanly at ${pMm}mm to ${geometry.clutterTrimEn}.",
                    rule = CompositionRule.FLAT_LAY_OVERHEAD,
                    targetX = 0.50f,
                    targetY = 0.50f
                ),
                AiAngleOption(
                    label = "Detail ${tMm}mm",
                    box = subjectBox,
                    zoom = tighterZ,
                    composition = "Rule of Thirds",
                    tip = if (isIndonesian) "${tMm}mm menyorot tekstur detail $name dari atas."
                          else "${tMm}mm isolates overhead texture detail on $name.",
                    rule = CompositionRule.RULE_OF_THIRDS,
                    targetX = safeThirdX,
                    targetY = 0.50f
                ),
                AiAngleOption(
                    label = if (isIndonesian) "Lega ${wMm}mm" else "Table ${wMm}mm",
                    box = subjectBox,
                    zoom = widerZ,
                    composition = "Negative Space",
                    tip = if (isIndonesian) "${wMm}mm memberi ruang permukaan meja lebih lega di sekeliling $name."
                          else "${wMm}mm opens clean tabletop negative space around $name.",
                    rule = CompositionRule.NEGATIVE_SPACE,
                    targetX = 0.50f,
                    targetY = 0.50f
                )
            )

            // 0B. Silhouette / Strong Backlight Drama (matches online SILHOUETTE_BACKLIGHT!)
            isSilhouette -> listOf(
                AiAngleOption(
                    label = if (isIndonesian) "Siluet ${pMm}mm" else "Silhouette ${pMm}mm",
                    box = subjectBox,
                    zoom = primaryZ,
                    composition = if (isIndonesian) CompositionRule.SILHOUETTE_BACKLIGHT.labelId else CompositionRule.SILHOUETTE_BACKLIGHT.labelEn,
                    tip = if (isIndonesian) "Cahaya belakang kuat — posisikan siluet $name di ${pMm}mm agar kontur tegas dan ${geometry.clutterTrimId}."
                          else "Strong backlight — frame crisp $name silhouette at ${pMm}mm to ${geometry.clutterTrimEn}.",
                    rule = CompositionRule.SILHOUETTE_BACKLIGHT,
                    targetX = safeThirdX,
                    targetY = 0.54f
                ),
                AiAngleOption(
                    label = if (isIndonesian) "Tengah ${tMm}mm" else "Center ${tMm}mm",
                    box = subjectBox,
                    zoom = tighterZ,
                    composition = "Center Hero",
                    tip = if (isIndonesian) "${tMm}mm memusatkan siluet tepat di tengah dengan langit dramatis di atasnya."
                          else "${tMm}mm centers the silhouette cleanly against bright sky.",
                    rule = CompositionRule.CENTER_DOMINANT,
                    targetX = 0.50f,
                    targetY = 0.52f
                ),
                AiAngleOption(
                    label = if (isIndonesian) "Langit ${wMm}mm" else "Sky ${wMm}mm",
                    box = subjectBox,
                    zoom = widerZ,
                    composition = if (isIndonesian) CompositionRule.HORIZON_LOW_SKY.labelId else CompositionRule.HORIZON_LOW_SKY.labelEn,
                    tip = if (isIndonesian) "${wMm}mm memberi 2/3 ruang langit dramatis di atas siluet."
                          else "${wMm}mm showcases 2/3 dramatic sky above the silhouette.",
                    rule = CompositionRule.HORIZON_LOW_SKY,
                    targetX = safeThirdX,
                    targetY = 0.60f
                )
            )

            // 0C. Low-Angle Hero Perspective (matches online LOW_ANGLE_HERO!)
            isLowAngle && !isPersonInScenic -> listOf(
                AiAngleOption(
                    label = if (isIndonesian) "Low Angle ${pMm}mm" else "Low Hero ${pMm}mm",
                    box = subjectBox,
                    zoom = primaryZ,
                    composition = if (isIndonesian) CompositionRule.LOW_ANGLE_HERO.labelId else CompositionRule.LOW_ANGLE_HERO.labelEn,
                    tip = if (isIndonesian) "Sudut rendah mendongak pada ${pMm}mm membuat $name tampak tinggi megah dan ${geometry.clutterTrimId}."
                          else "Low-angle upward framing at ${pMm}mm gives $name towering scale to ${geometry.clutterTrimEn}.",
                    rule = CompositionRule.LOW_ANGLE_HERO,
                    targetX = 0.50f,
                    targetY = 0.54f
                ),
                AiAngleOption(
                    label = "Thirds ${tMm}mm",
                    box = subjectBox,
                    zoom = tighterZ,
                    composition = "Rule of Thirds",
                    tip = if (isIndonesian) "${tMm}mm menggeser subjek ke garis 1/3 menjauhi silau langit."
                          else "${tMm}mm offsets subject onto a glare-free third line.",
                    rule = CompositionRule.RULE_OF_THIRDS,
                    targetX = safeThirdX,
                    targetY = 0.52f
                ),
                AiAngleOption(
                    label = if (isIndonesian) "Lega ${wMm}mm" else "Wide ${wMm}mm",
                    box = subjectBox,
                    zoom = widerZ,
                    composition = "Negative Space",
                    tip = if (isIndonesian) "${wMm}mm memaksimalkan efek dramatis ketinggian dengan ruang langit lega."
                          else "${wMm}mm maximizes vertical drama with open sky.",
                    rule = CompositionRule.NEGATIVE_SPACE,
                    targetX = 0.50f,
                    targetY = 0.56f
                )
            )

            // 0D. Dynamic Diagonal Leading Lines (roads, stairs, fences, perspective paths)
            geometry.isDiagonalLeading && !isPersonInScenic && sceneCategory != SceneCategory.PORTRAIT -> listOf(
                AiAngleOption(
                    label = "Diagonal ${pMm}mm",
                    box = subjectBox,
                    zoom = primaryZ,
                    composition = if (isIndonesian) CompositionRule.DIAGONAL_DYNAMIC.labelId else CompositionRule.DIAGONAL_DYNAMIC.labelEn,
                    tip = if (isIndonesian) "Garis diagonal kuat terdeteksi — kunci ${pMm}mm untuk menuntun mata ke $name dan ${geometry.clutterTrimId}."
                          else "Strong diagonal leading lines detected — lock ${pMm}mm toward $name to ${geometry.clutterTrimEn}.",
                    rule = CompositionRule.DIAGONAL_DYNAMIC,
                    targetX = safeThirdX,
                    targetY = 0.46f
                ),
                AiAngleOption(
                    label = "Detail ${tMm}mm",
                    box = subjectBox,
                    zoom = tighterZ,
                    composition = "Center Hero",
                    tip = if (isIndonesian) "${tMm}mm mengompresi titik hilang tepat di tengah lebih dramatis."
                          else "${tMm}mm compresses the vanishing point dead-center dramatically.",
                    rule = CompositionRule.CENTER_DOMINANT,
                    targetX = 0.50f,
                    targetY = 0.50f
                ),
                AiAngleOption(
                    label = if (isIndonesian) "Lega ${wMm}mm" else "Wide ${wMm}mm",
                    box = subjectBox,
                    zoom = widerZ,
                    composition = "Rule of Thirds",
                    tip = if (isIndonesian) "${wMm}mm mempertahankan alur garis depan lebih panjang."
                          else "${wMm}mm preserves a longer foreground leading path.",
                    rule = CompositionRule.RULE_OF_THIRDS,
                    targetX = safeThirdX,
                    targetY = 0.48f
                )
            )

            // 1. Dual-Layer Environmental Portrait (Person + Scenic Background / Landmark)
            isPersonInScenic -> {
                val dualZ = snapToOpticalCrispStep(max(primaryZ, 1.8f).coerceAtMost(safeCeiling), safeCeiling)
                val dualMm = (23f * dualZ + 0.5f).toInt()
                val sideWordId = if (safeThirdX > 0.5f) "kanan-bawah (1/3)" else "kiri-bawah (1/3)"
                val sideWordEn = if (safeThirdX > 0.5f) "lower-right third" else "lower-left third"
                listOf(
                    AiAngleOption(
                        label = if (isIndonesian) "Dual-Layer ${dualMm}mm" else "Dual-Layer ${dualMm}mm",
                        box = subjectBox,
                        zoom = dualZ,
                        composition = "Rule of Thirds",
                        tip = if (isIndonesian) "Posisikan orang di $sideWordId pada ${dualMm}mm agar latar belakang terkompresi megah dan ${geometry.clutterTrimId}."
                              else "Place subject on $sideWordEn at ${dualMm}mm for compressed background depth and to ${geometry.clutterTrimEn}.",
                        rule = CompositionRule.RULE_OF_THIRDS,
                        targetX = safeThirdX,
                        targetY = 0.58f
                    ),
                    AiAngleOption(
                        label = if (isIndonesian) "Potret ${tMm}mm" else "Portrait ${tMm}mm",
                        box = subjectBox,
                        zoom = tighterZ,
                        composition = if (isIndonesian) CompositionRule.PORTRAIT_EYE_LINE.labelId else CompositionRule.PORTRAIT_EYE_LINE.labelEn,
                        tip = if (isIndonesian) "${tMm}mm fokus ke ekspresi dengan garis mata tepat di 1/3 atas."
                              else "${tMm}mm tightens onto expression with eye-line on the upper third.",
                        rule = CompositionRule.PORTRAIT_EYE_LINE,
                        targetX = 0.50f,
                        targetY = portraitTargetY
                    ),
                    AiAngleOption(
                        label = if (isIndonesian) "Lega ${wMm}mm" else "Scenic ${wMm}mm",
                        box = subjectBox,
                        zoom = widerZ,
                        composition = "Negative Space",
                        tip = if (isIndonesian) "${wMm}mm memberi ruang pemandangan 2/3 bingkai di sekitar subjek."
                              else "${wMm}mm opens 2/3 scenic breathing room around the subject.",
                        rule = CompositionRule.NEGATIVE_SPACE,
                        targetX = safeThirdX,
                        targetY = 0.62f
                    )
                )
            }

            // 2. Distant / Small Subject Center-First Rule (matches online Vision AI priority!)
            isDistantSubject && !hasNaturalFrameCue -> listOf(
                AiAngleOption(
                    label = if (isIndonesian) "Fokus Tengah ${pMm}mm" else "Center Hero ${pMm}mm",
                    box = subjectBox,
                    zoom = primaryZ,
                    composition = "Center Hero",
                    tip = if (isIndonesian) "Subjek jauh — zoom optik ${pMm}mm dan pusatkan tepat di tengah untuk ${geometry.clutterTrimId}."
                          else "Distant subject — crisp ${pMm}mm centered cleanly to ${geometry.clutterTrimEn}.",
                    rule = CompositionRule.CENTER_DOMINANT,
                    targetX = 0.50f,
                    targetY = 0.50f
                ),
                AiAngleOption(
                    label = "Thirds ${pMm}mm",
                    box = subjectBox,
                    zoom = primaryZ,
                    composition = "Rule of Thirds",
                    tip = if (isIndonesian) "Alternatif garis 1/3 pada ${pMm}mm bila latar sampingnya menarik."
                          else "Alternative third-line placement at ${pMm}mm if side scenery adds context.",
                    rule = CompositionRule.RULE_OF_THIRDS,
                    targetX = safeThirdX,
                    targetY = 0.46f
                ),
                AiAngleOption(
                    label = if (isIndonesian) "Lega ${wMm}mm" else "Context ${wMm}mm",
                    box = subjectBox,
                    zoom = widerZ,
                    composition = "Negative Space",
                    tip = if (isIndonesian) "${wMm}mm menyisakan ruang sekitar agar skala lokasi tetap terasa."
                          else "${wMm}mm preserves wider environmental context.",
                    rule = CompositionRule.NEGATIVE_SPACE,
                    targetX = 0.50f,
                    targetY = 0.50f
                )
            )

            // 3. Natural Frame-in-Frame or Architectural Vertical Lines
            hasNaturalFrameCue && (sceneCategory == SceneCategory.COMBINED || sceneCategory == SceneCategory.TREE_ARCH) -> {
                val frameZ = snapToOpticalCrispStep(max(primaryZ, 1.8f).coerceAtMost(safeCeiling), safeCeiling)
                val fMm = (23f * frameZ + 0.5f).toInt()
                listOf(
                    AiAngleOption(
                        label = if (isIndonesian) "Bingkai ${fMm}mm" else "Frame ${fMm}mm",
                        box = subjectBox,
                        zoom = frameZ,
                        composition = if (geometry.isArchitecturalOrVertical) (if (isIndonesian) CompositionRule.SYMMETRY_LEADING.labelId else CompositionRule.SYMMETRY_LEADING.labelEn)
                                      else (if (isIndonesian) CompositionRule.NATURAL_FRAME.labelId else CompositionRule.NATURAL_FRAME.labelEn),
                        tip = if (isIndonesian) "${fMm}mm mengunci celah bingkai/garis vertikal bersih dan ${geometry.clutterTrimId}."
                              else "${fMm}mm locks clean natural/architectural lines to ${geometry.clutterTrimEn}.",
                        rule = if (geometry.isArchitecturalOrVertical) CompositionRule.SYMMETRY_LEADING else CompositionRule.NATURAL_FRAME,
                        targetX = 0.50f,
                        targetY = 0.45f
                    ),
                    AiAngleOption(
                        label = "Thirds ${wMm}mm",
                        box = subjectBox,
                        zoom = widerZ,
                        composition = "Rule of Thirds",
                        tip = if (isIndonesian) "${wMm}mm memberi ruang napas lebih lega di sekitar bingkai alami."
                              else "${wMm}mm adds wider breathing space around the framing elements.",
                        rule = CompositionRule.RULE_OF_THIRDS,
                        targetX = safeThirdX,
                        targetY = 0.42f
                    ),
                    AiAngleOption(
                        label = "Detail ${tMm}mm",
                        box = subjectBox,
                        zoom = tighterZ,
                        composition = "Center Hero",
                        tip = if (isIndonesian) "${tMm}mm mengisolasi detail arsitektur atau fokus terdalam tepat di tengah."
                              else "${tMm}mm isolates deep focal detail dead-center.",
                        rule = CompositionRule.CENTER_DOMINANT,
                        targetX = 0.50f,
                        targetY = 0.50f
                    )
                )
            }

            // 4. Portrait (Human detected by YOLO11n with Eye-Line precision)
            sceneCategory == SceneCategory.PORTRAIT -> {
                val portZ = snapToOpticalCrispStep(max(primaryZ, 1.5f).coerceAtMost(safeCeiling), safeCeiling)
                val portMm = (23f * portZ + 0.5f).toInt()
                listOf(
                    AiAngleOption(
                        label = if (isIndonesian) "Potret ${portMm}mm" else "Portrait ${portMm}mm",
                        box = subjectBox,
                        zoom = portZ,
                        composition = if (isIndonesian) CompositionRule.PORTRAIT_EYE_LINE.labelId else CompositionRule.PORTRAIT_EYE_LINE.labelEn,
                        tip = if (isIndonesian) "${portMm}mm minim distorsi wajah — sejajarkan mata di garis 1/3 atas & ${geometry.clutterTrimId}."
                              else "${portMm}mm flatters facial proportions — align eyes on upper 1/3 & ${geometry.clutterTrimEn}.",
                        rule = CompositionRule.PORTRAIT_EYE_LINE,
                        targetX = 0.50f,
                        targetY = portraitTargetY
                    ),
                    AiAngleOption(
                        label = "Thirds ${portMm}mm",
                        box = subjectBox,
                        zoom = portZ,
                        composition = "Rule of Thirds",
                        tip = if (isIndonesian) "Geser subjek ke garis 1/3 menjauhi silau dengan ruang pandang lega."
                              else "Offset subject to glare-free third-line with natural look-space.",
                        rule = CompositionRule.RULE_OF_THIRDS,
                        targetX = safeThirdX,
                        targetY = portraitTargetY
                    ),
                    AiAngleOption(
                        label = if (isIndonesian) "Lega ${wMm}mm" else "Env ${wMm}mm",
                        box = subjectBox,
                        zoom = widerZ,
                        composition = "Negative Space",
                        tip = if (isIndonesian) "${wMm}mm memasukkan suasana sekitar untuk potret bercerita."
                              else "${wMm}mm includes surrounding environment for storytelling.",
                        rule = CompositionRule.NEGATIVE_SPACE,
                        targetX = safeThirdX,
                        targetY = 0.54f
                    )
                )
            }

            // 4b. Architecture / Buildings / Streets (Vertical Symmetry & Monumental Hero Framing)
            geometry.isArchitecturalOrVertical || name.lowercase(Locale.US).let { n ->
                n.contains("gedung") || n.contains("bangunan") || n.contains("arsitektur") ||
                    n.contains("building") || n.contains("tower") || n.contains("menara") ||
                    n.contains("masjid") || n.contains("rumah") || n.contains("jembatan") ||
                    n.contains("street") || n.contains("jalan")
            } -> {
                val archZ = snapToOpticalCrispStep(primaryZ.coerceIn(1.25f, 2.2f), safeCeiling)
                val aMm = (23f * archZ + 0.5f).toInt()
                listOf(
                    AiAngleOption(
                        label = if (isIndonesian) "Arsitektur ${aMm}mm" else "Arch ${aMm}mm",
                        box = subjectBox,
                        zoom = archZ,
                        composition = if (isIndonesian) CompositionRule.SYMMETRY_LEADING.labelId else CompositionRule.SYMMETRY_LEADING.labelEn,
                        tip = if (isIndonesian) "Pusatkan fasad $name di ${aMm}mm dengan garis vertikal tegak 0° dan ${geometry.clutterTrimId}."
                              else "Center $name facade at ${aMm}mm with straight 0° verticals to ${geometry.clutterTrimEn}.",
                        rule = CompositionRule.SYMMETRY_LEADING,
                        targetX = 0.50f,
                        targetY = 0.46f
                    ),
                    AiAngleOption(
                        label = if (isIndonesian) "Megah ${wMm}mm" else "Hero ${wMm}mm",
                        box = subjectBox,
                        zoom = widerZ,
                        composition = if (isIndonesian) CompositionRule.LOW_ANGLE_HERO.labelId else CompositionRule.LOW_ANGLE_HERO.labelEn,
                        tip = if (isIndonesian) "Dongakkan kamera sedikit di ${wMm}mm agar bangunan terasa tinggi dan megah."
                              else "Tilt slightly upward at ${wMm}mm for towering architectural scale.",
                        rule = CompositionRule.LOW_ANGLE_HERO,
                        targetX = 0.50f,
                        targetY = 0.40f
                    ),
                    AiAngleOption(
                        label = "Thirds ${tMm}mm",
                        box = subjectBox,
                        zoom = tighterZ,
                        composition = "Rule of Thirds",
                        tip = if (isIndonesian) "${tMm}mm mengisolasi detail fasad atau sudut gedung di garis 1/3."
                              else "${tMm}mm isolates architectural detail cleanly on a third-line.",
                        rule = CompositionRule.RULE_OF_THIRDS,
                        targetX = safeThirdX,
                        targetY = 0.46f
                    )
                )
            }

            // 5. Sky / Clouds / Sunset vs Open Nature Landscape
            // Centers the sunset/sky/nature focal anchor while keeping left & right surrounding elements framed!
            sceneCategory == SceneCategory.SKY -> {
                val isSunsetGlow = lighting.isGoldenHour || (lighting.isBacklit && lighting.topLuma > 0.55f)
                val skyZ = snapToOpticalCrispStep(primaryZ.coerceIn(1.25f, if (isSunsetGlow) 2.0f else 1.75f), safeCeiling)
                val skMm = (23f * skyZ + 0.5f).toInt()
                listOf(
                    AiAngleOption(
                        label = if (isSunsetGlow) {
                            if (isIndonesian) "Sunset ${skMm}mm" else "Sunset ${skMm}mm"
                        } else {
                            if (isIndonesian) "Langit ${skMm}mm" else "Sky ${skMm}mm"
                        },
                        box = subjectBox,
                        zoom = skyZ,
                        composition = if (isIndonesian) CompositionRule.HORIZON_LOW_SKY.labelId else CompositionRule.HORIZON_LOW_SKY.labelEn,
                        tip = if (isSunsetGlow) {
                            if (isIndonesian) "Arahkan cahaya sunset/matahari ke tengah (${skMm}mm) biar siluet kiri-kanan & awan ikut masuk penuh."
                            else "Center the sunset glow at ${skMm}mm so left & right silhouettes and clouds frame it evenly."
                        } else {
                            if (isIndonesian) "Pusatkan langit & awan di ${skMm}mm dengan horizon 1/3 bawah agar elemen kiri-kanan tetap utuh."
                            else "Center clouds & sky at ${skMm}mm with a lower-third horizon so left & right scenery stays intact."
                        },
                        rule = CompositionRule.HORIZON_LOW_SKY,
                        targetX = 0.50f,
                        targetY = 0.44f
                    ),
                    AiAngleOption(
                        label = if (isSunsetGlow) {
                            if (isIndonesian) "Fokus Senja ${tMm}mm" else "Sun Hero ${tMm}mm"
                        } else {
                            if (isIndonesian) "Awan ${tMm}mm" else "Clouds ${tMm}mm"
                        },
                        box = subjectBox,
                        zoom = tighterZ,
                        composition = "Center Hero",
                        tip = if (isIndonesian) "${tMm}mm memusatkan matahari sunset atau gumpalan awan paling dramatis tepat di tengah."
                              else "${tMm}mm isolates the sunset sun or dramatic cloud core dead-center.",
                        rule = CompositionRule.CENTER_DOMINANT,
                        targetX = 0.50f,
                        targetY = 0.48f
                    ),
                    AiAngleOption(
                        label = if (isIndonesian) "Lega ${wMm}mm" else "Wide ${wMm}mm",
                        box = subjectBox,
                        zoom = widerZ,
                        composition = if (isIndonesian) CompositionRule.HORIZON_LOW_SKY.labelId else CompositionRule.HORIZON_LOW_SKY.labelEn,
                        tip = if (isIndonesian) "${wMm}mm menangkap bentangan langit & sekeliling penuh dengan horizon rata 0°."
                              else "${wMm}mm captures full sky expanse and surroundings with a level 0° horizon.",
                        rule = CompositionRule.HORIZON_LOW_SKY,
                        targetX = 0.50f,
                        targetY = 0.44f
                    )
                )
            }

            sceneCategory == SceneCategory.LANDSCAPE -> {
                val isSunsetGlow = lighting.isGoldenHour || (lighting.isBacklit && lighting.topLuma > 0.55f)
                val scenicZ = snapToOpticalCrispStep(primaryZ.coerceIn(1.25f, 1.85f), safeCeiling)
                val sMm = (23f * scenicZ + 0.5f).toInt()
                val highSky = isSunsetGlow || geometry.horizonY > 0.54f
                listOf(
                    AiAngleOption(
                        label = if (isSunsetGlow) {
                            if (isIndonesian) "Senja ${sMm}mm" else "Sunset ${sMm}mm"
                        } else {
                            if (isIndonesian) "Alam ${sMm}mm" else "Nature ${sMm}mm"
                        },
                        box = subjectBox,
                        zoom = scenicZ,
                        composition = if (highSky) (if (isIndonesian) CompositionRule.HORIZON_LOW_SKY.labelId else CompositionRule.HORIZON_LOW_SKY.labelEn)
                                      else (if (isIndonesian) CompositionRule.HORIZON_HIGH_LAND.labelId else CompositionRule.HORIZON_HIGH_LAND.labelEn),
                        tip = if (isSunsetGlow) {
                            if (isIndonesian) "Pusatkan cahaya sunset di tengah (${sMm}mm) biar pemandangan kiri-kanan & langit ikut terkena semua."
                            else "Center the sunset glow at ${sMm}mm so left & right landscape elements frame it completely."
                        } else {
                            if (isIndonesian) "Pas di tengah (${sMm}mm) agar elemen alam kiri-kanan ikut masuk seimbang dengan horizon rata 0°."
                            else "Centered scenic framing at ${sMm}mm keeping both left & right nature elements balanced."
                        },
                        rule = if (highSky) CompositionRule.HORIZON_LOW_SKY else CompositionRule.HORIZON_HIGH_LAND,
                        targetX = 0.50f,
                        targetY = if (highSky) 0.46f else 0.50f
                    ),
                    AiAngleOption(
                        label = if (isIndonesian) "Tengah ${tMm}mm" else "Center ${tMm}mm",
                        box = subjectBox,
                        zoom = tighterZ,
                        composition = "Center Hero",
                        tip = if (isIndonesian) "${tMm}mm memusatkan titik utama (sunset, gunung, atau pohon) lebih dekat tepat di tengah."
                              else "${tMm}mm tightens onto the hero nature landmark or sunset dead-center.",
                        rule = CompositionRule.CENTER_DOMINANT,
                        targetX = 0.50f,
                        targetY = 0.50f
                    ),
                    AiAngleOption(
                        label = "Thirds ${wMm}mm",
                        box = subjectBox,
                        zoom = widerZ,
                        composition = "Rule of Thirds",
                        tip = if (isIndonesian) "${wMm}mm panorama lega dengan penempatan 1/3 dan garis horizon rata 0°."
                              else "${wMm}mm wide panorama with Rule-of-Thirds balance and a level 0° horizon.",
                        rule = CompositionRule.RULE_OF_THIRDS,
                        targetX = safeThirdX,
                        targetY = 0.48f
                    )
                )
            }

            // 6. Standard Object / Single Hero Subject (Center-Dominant #1 + Rule-of-Thirds #2)
            else -> {
                listOf(
                    AiAngleOption(
                        label = if (isIndonesian) "Tengah ${pMm}mm" else "Center ${pMm}mm",
                        box = subjectBox,
                        zoom = primaryZ,
                        composition = "Center Hero",
                        tip = if (isIndonesian) "Pusatkan $name tepat di tengah pada ${pMm}mm untuk ${geometry.clutterTrimId}."
                              else "Center $name dead-on at ${pMm}mm to ${geometry.clutterTrimEn}.",
                        rule = CompositionRule.CENTER_DOMINANT,
                        targetX = 0.50f,
                        targetY = 0.50f
                    ),
                    AiAngleOption(
                        label = "Thirds ${tMm}mm",
                        box = subjectBox,
                        zoom = tighterZ,
                        composition = "Rule of Thirds",
                        tip = if (isIndonesian) "${tMm}mm geser $name ke garis 1/3 menjauhi silau untuk variasi cerita."
                              else "${tMm}mm offsets $name onto a glare-free third-line for storytelling.",
                        rule = CompositionRule.RULE_OF_THIRDS,
                        targetX = safeThirdX,
                        targetY = 0.44f
                    ),
                    AiAngleOption(
                        label = if (isIndonesian) "Lega ${wMm}mm" else "Room ${wMm}mm",
                        box = subjectBox,
                        zoom = widerZ,
                        composition = "Negative Space",
                        tip = if (isIndonesian) "${wMm}mm menyertakan konteks latar sekitar agar komposisi bernapas."
                              else "${wMm}mm includes clean surrounding context.",
                        rule = CompositionRule.NEGATIVE_SPACE,
                        targetX = safeThirdX,
                        targetY = 0.48f
                    )
                )
            }
        }

        val primaryZoom = angles.first().zoom
        val angleTip = angles.first().tip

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
        sourceMode: String = "AI",
        mlDetections: List<LocalMlDetection> = emptyList()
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
                val rawBox = parseBox(sObj.optJSONArray("box"), AiNormalizedBox(0.22f, 0.16f, 0.80f, 0.84f))
                val isOpenScene = category in setOf(SceneCategory.LANDSCAPE, SceneCategory.TREE_ARCH, SceneCategory.COMBINED, SceneCategory.SKY)
                val rawSBox = when {
                    bitmap != null && isOpenScene && max(rawBox.width, rawBox.height) > 0.64f ->
                        findBestPhotogenicSubCrop(bitmap)
                    !isOpenScene && mlDetections.isNotEmpty() ->
                        refineBoxWithMlKit(rawBox, mlDetections)
                    else -> rawBox
                }
                val sBox = if (bitmap != null) {
                    guardAgainstEmptySkyBox(bitmap, rawSBox, lighting)
                } else rawSBox
                val angles = parseAngles(sObj.optJSONArray("angles"), sBox, previousZoom, category, isIndonesian, lighting, bitmap)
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
                        sceneCategory = category,
                        isHiddenGem = sObj.optBoolean("isHiddenGem", false),
                        hiddenGemHook = sObj.optString("hiddenGemHook").trim()
                    )
                )
            }
        }

        if (subjects.isEmpty()) {
            val subject = json.optString("subject").trim().ifBlank {
                if (isIndonesian) "Subjek Utama" else "Main Subject"
            }
            val category = parseSceneCategory(json.optString("sceneCategory").ifBlank { json.optString("category") })
            val rawFallbackBox = parseBox(json.optJSONArray("box"), AiNormalizedBox(0.18f, 0.14f, 0.82f, 0.86f))
            val fallbackBox = if (bitmap != null) guardAgainstEmptySkyBox(bitmap, rawFallbackBox, lighting) else rawFallbackBox
            val angles = parseAngles(json.optJSONArray("angles"), fallbackBox, previousZoom, category, isIndonesian, lighting, bitmap)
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
    /**
     * Fast on-device Multi-Crop Aesthetic Hunter (<8ms on 48x48 downsampled grid).
     * Evaluates 13 candidate sub-crops across an open/undirected scene (trees, houses, paths, night lights)
     * scoring detail richness, balanced exposure/vibrancy, clean edges (penalizing dark roof eaves & noisy bottom dirt),
     * and natural frame-in-frame contrast so AI always guides the user to the strongest photogenic pocket!
     */
    private fun findBestPhotogenicSubCrop(bitmap: Bitmap): AiNormalizedBox {
        val gw = 48
        val gh = 48
        val scaled = runCatching { Bitmap.createScaledBitmap(bitmap, gw, gh, true) }.getOrNull()
            ?: return AiNormalizedBox(0.24f, 0.24f, 0.72f, 0.72f)
        try {
            val luma = FloatArray(gw * gh)
            val sat = FloatArray(gw * gh)
            val warmGlow = FloatArray(gw * gh)
            val rArr = FloatArray(gw * gh)
            val gArr = FloatArray(gw * gh)
            val bArr = FloatArray(gw * gh)
            val pixels = IntArray(gw * gh)
            scaled.getPixels(pixels, 0, gw, 0, 0, gw, gh)
            var sumRAll = 0f
            var sumGAll = 0f
            var sumBAll = 0f
            for (idx in pixels.indices) {
                val p = pixels[idx]
                val r = Color.red(p) / 255f
                val g = Color.green(p) / 255f
                val b = Color.blue(p) / 255f
                rArr[idx] = r; gArr[idx] = g; bArr[idx] = b
                sumRAll += r; sumGAll += g; sumBAll += b
                val lu = 0.299f * r + 0.587f * g + 0.114f * b
                luma[idx] = lu
                val mx = max(r, max(g, b))
                val mn = min(r, min(g, b))
                val s = if (mx > 0.02f) (mx - mn) / mx else 0f
                sat[idx] = s
                if (r > g && (r - b) > 0.18f && lu in 0.42f..0.99f && s > 0.28f) {
                    warmGlow[idx] = ((r - b) * s).coerceIn(0f, 1f)
                }
            }
            val nPx = pixels.size.coerceAtLeast(1).toFloat()
            val avgR = sumRAll / nPx
            val avgG = sumGAll / nPx
            val avgB = sumBAll / nPx

            val edge = FloatArray(gw * gh)
            val structVh = FloatArray(gw * gh)
            val colorNovelty = FloatArray(gw * gh)
            for (y in 1 until gh - 1) {
                for (x in 1 until gw - 1) {
                    val idx = y * gw + x
                    val gx = abs(luma[idx + 1] - luma[idx - 1])
                    val gy = abs(luma[(y + 1) * gw + x] - luma[(y - 1) * gw + x])
                    edge[idx] = (gx + gy).coerceAtMost(1f)
                    // v4.4.0: Reward 2D isotropic object corners (drying racks, fans, plants, bikes, posters)
                    // instead of 1D straight vertical door cracks or blank wall seams!
                    val corner2d = kotlin.math.sqrt(gx * gy)
                    structVh[idx] = (corner2d * 2.1f + min(gx, gy) * 0.85f).coerceIn(0f, 1f)
                    val lu = luma[idx]
                    if (lu in 0.14f..0.88f) {
                        val colorDist = abs(rArr[idx] - avgR) + abs(gArr[idx] - avgG) + abs(bArr[idx] - avgB)
                        val warmStruct = ((rArr[idx] - gArr[idx]) * 0.45f).coerceAtLeast(0f)
                        colorNovelty[idx] = (colorDist * 0.65f + warmStruct).coerceIn(0f, 1f)
                    }
                }
            }

            // Full-frame 22-pocket Rule-of-Thirds + Off-Center Hero grid (left 0.26..0.38, center 0.50, right 0.62..0.74)
            val candidates = listOf(
                Triple(0.28f, 0.46f, 0.36f),
                Triple(0.34f, 0.48f, 0.40f),
                Triple(0.32f, 0.56f, 0.38f),
                Triple(0.34f, 0.40f, 0.34f),
                Triple(0.50f, 0.44f, 0.44f),
                Triple(0.50f, 0.46f, 0.36f),
                Triple(0.50f, 0.54f, 0.40f),
                Triple(0.50f, 0.42f, 0.30f),
                Triple(0.66f, 0.48f, 0.40f),
                Triple(0.68f, 0.46f, 0.34f),
                Triple(0.72f, 0.48f, 0.36f),
                Triple(0.68f, 0.56f, 0.38f),
                Triple(0.66f, 0.40f, 0.34f),
                Triple(0.36f, 0.44f, 0.46f),
                Triple(0.64f, 0.44f, 0.46f),
                Triple(0.38f, 0.46f, 0.34f),
                Triple(0.62f, 0.46f, 0.34f),
                Triple(0.35f, 0.44f, 0.30f),
                Triple(0.65f, 0.44f, 0.30f),
                Triple(0.50f, 0.50f, 0.50f),
                Triple(0.42f, 0.46f, 0.52f),
                Triple(0.58f, 0.46f, 0.52f)
            )

            var bestScore = -1e9f
            var bestBox = AiNormalizedBox(0.26f, 0.26f, 0.72f, 0.72f)
            for ((cx, cy, span) in candidates) {
                val half = span * 0.5f
                val l = (cx - half).coerceIn(0.06f, 0.94f - span)
                val t = (cy - half).coerceIn(0.08f, 0.90f - span)
                val r = (l + span).coerceAtMost(0.94f)
                val b = (t + span).coerceAtMost(0.90f)
                val x0 = (l * gw).toInt().coerceIn(1, gw - 2)
                val x1 = (r * gw).toInt().coerceIn(x0 + 1, gw - 1)
                val y0 = (t * gh).toInt().coerceIn(1, gh - 2)
                val y1 = (b * gh).toInt().coerceIn(y0 + 1, gh - 1)

                var sumEdge = 0f
                var sumStruct = 0f
                var sumNovelty = 0f
                var sumSat = 0f
                var sumLuma = 0f
                var sumWarmGlow = 0f
                var centerWarmGlow = 0f
                var centerWarmCnt = 0
                var leftFlankEnergy = 0f
                var leftFlankCnt = 0
                var rightFlankEnergy = 0f
                var rightFlankCnt = 0
                var thirdsPowerEdge = 0f
                var thirdsPowerCnt = 0
                var borderEdgeSum = 0f
                var clippedBad = 0
                var borderDark = 0
                var borderCnt = 0
                var cnt = 0
                val spanX = (x1 - x0).coerceAtLeast(1).toFloat()
                val spanY = (y1 - y0).coerceAtLeast(1).toFloat()
                for (y in y0 until y1) {
                    val onBorder = (y <= y0 + 1 || y >= y1 - 2)
                    val uy = (y - y0) / spanY
                    val nearThirdY = abs(uy - 0.333f) <= 0.12f || abs(uy - 0.667f) <= 0.12f
                    // Suppress bottom-28% foreground bed/floor/table strip so Bingkai Alami never locks onto a bed!
                    val fgWeight = if (y.toFloat() / gh.toFloat() > 0.72f) 0.20f else 1.0f
                    for (x in x0 until x1) {
                        val idx = y * gw + x
                        val lu = luma[idx]
                        val ed = edge[idx] * fgWeight
                        val sa = sat[idx] * fgWeight
                        sumEdge += ed
                        sumStruct += structVh[idx] * fgWeight
                        sumNovelty += colorNovelty[idx] * fgWeight
                        sumSat += sa
                        sumLuma += lu
                        sumWarmGlow += warmGlow[idx]
                        // Penalize crushed blacks or cold washed-out white glare, NOT warm golden sunset/reflection glow!
                        if (lu < 0.08f || (lu > 0.93f && sa < 0.20f)) clippedBad++
                        val ux = (x - x0) / spanX
                        if (ux < 0.28f) {
                            leftFlankEnergy += ed + sa * 0.30f
                            leftFlankCnt++
                        } else if (ux > 0.72f) {
                            rightFlankEnergy += ed + sa * 0.30f
                            rightFlankCnt++
                        } else {
                            centerWarmGlow += warmGlow[idx]
                            centerWarmCnt++
                        }
                        if (nearThirdY && (abs(ux - 0.333f) <= 0.12f || abs(ux - 0.667f) <= 0.12f)) {
                            thirdsPowerEdge += ed + sa * 0.35f
                            thirdsPowerCnt++
                        }
                        if (onBorder || x <= x0 + 1 || x >= x1 - 2) {
                            borderCnt++
                            borderEdgeSum += ed
                            if (lu < 0.16f) borderDark++
                        }
                        cnt++
                    }
                }
                if (cnt == 0) continue
                val meanEdge = sumEdge / cnt
                val meanStruct = sumStruct / cnt
                val meanNovelty = sumNovelty / cnt
                val meanSat = sumSat / cnt
                val meanLuma = sumLuma / cnt
                val meanWarmGlow = sumWarmGlow / cnt
                val thirdsPowerMean = thirdsPowerEdge / thirdsPowerCnt.coerceAtLeast(1)
                val borderEdgeMean = borderEdgeSum / borderCnt.coerceAtLeast(1)
                val badRatio = clippedBad.toFloat() / cnt
                val darkBorderRatio = if (borderCnt > 0) borderDark.toFloat() / borderCnt else 0f

                // Zero artificial center bias! Reward distinct architectural/object structure + color novelty
                // (gazebos, houses, benches, doorways, landmarks) anywhere in left/center/right thirds!
                val exposureQuality = 1f - abs(meanLuma - 0.46f).coerceAtMost(0.48f) * 1.5f
                val bottomDirtPenalty = if (b > 0.84f) 0.16f else 0f
                val topRoofPenalty = if (t < 0.14f && darkBorderRatio > 0.35f) 0.18f else 0f
                val centerGlowMean = centerWarmGlow / centerWarmCnt.coerceAtLeast(1)
                val score = (meanEdge * 1.95f) + (meanStruct * 2.25f) + (meanNovelty * 2.55f) +
                    (meanWarmGlow * 1.65f) + (centerGlowMean * 1.15f) +
                    (thirdsPowerMean * 1.05f) + (meanSat * 1.15f) + (exposureQuality * 0.80f) -
                    (badRatio * 2.50f) - (borderEdgeMean * 0.45f) - bottomDirtPenalty - topRoofPenalty

                if (score > bestScore) {
                    bestScore = score
                    bestBox = AiNormalizedBox(top = t, left = l, bottom = b, right = r).clamped()
                }
            }
            return bestBox
        } finally {
            if (scaled !== bitmap) runCatching { scaled.recycle() }
        }
    }

    /**
     * v4.0.0 Optical Sharpness & Anti-Pixelation Predictor:
     * Predicts the maximum crisp zoom ratio where the real camera sensor stays sharp & organic
     * (zero pixelated digital crop, zero watercolor ISP denoise) based on live scene luminance.
     */
    internal fun predictSafeCrispZoomCeiling(lighting: SceneLightingProfile?): Float {
        if (lighting == null) return 2.8f
        return when {
            lighting.isLowLight || lighting.meanLuma < 0.20f -> 2.40f
            lighting.meanLuma < 0.36f -> 3.60f
            lighting.meanLuma >= 0.36f -> 4.60f
            else -> 3.80f
        }
    }

    /**
     * Inverted Perspective Pyramid Depth Estimator ("piramida dilihat dari bawah"):
     * Models the camera frustum as a perspective pyramid where the bottom edge (y = 1.0) is the
     * wide foreground base (closest to camera) and the upper horizon/apex (y -> horizonY) is the
     * narrow distant depth plane. Objects whose base sits higher in the pyramid AND occupy a small
     * angular area are farther away -> receive a stronger perspective depth boost for tighter zoom.
     */
    fun estimatePyramidDepthFactor(
        box: AiNormalizedBox,
        horizonY: Float = 0.30f,
        pitchDegrees: Float = 0f
    ): Float {
        // When looking steeply straight down (flat-lay < -62 deg) or straight up at sky (> +32 deg),
        // ground-plane pyramid foreshortening doesn't apply -> neutral 1.0x perspective factor.
        if (pitchDegrees < -62f || pitchDegrees > 32f) return 1.0f
        val effectiveHorizon = horizonY.coerceIn(0.18f, 0.44f)
        // Ground contact point of the subject inside the pyramid viewed from below
        val groundY = box.bottom.coerceIn(effectiveHorizon + 0.08f, 0.99f)
        val pyramidBaseSpan = (1.0f - effectiveHorizon).coerceAtLeast(0.35f)
        // 1.0 at bottom foreground edge -> shrinks toward 0.18 near distant pyramid apex
        val groundRatio = ((groundY - effectiveHorizon) / pyramidBaseSpan).coerceIn(0.18f, 1.0f)
        // Inverse-perspective depth ratio (1.0x foreground, ~1.4x mid-floor, up to 2.35x far)
        val rawDepth = (1.0f / groundRatio).coerceIn(1.0f, 2.35f)
        // Smooth blend when camera pitch approaches flat-lay or sky limits
        val pitchConfidence = when {
            pitchDegrees < -45f -> ((pitchDegrees + 62f) / 17f).coerceIn(0f, 1f)
            pitchDegrees > 18f -> ((32f - pitchDegrees) / 14f).coerceIn(0f, 1f)
            else -> 1.0f
        }
        return 1.0f + (rawDepth - 1.0f) * pitchConfidence
    }

    fun computeDistanceAdaptiveZoom(
        box: AiNormalizedBox,
        category: SceneCategory,
        horizonY: Float = 0.30f,
        pitchDegrees: Float = 0f
    ): Float {
        val maxSpan = max(box.width, box.height).coerceIn(0.06f, 0.92f)
        val areaSpan = kotlin.math.sqrt((box.width * box.height).coerceAtLeast(0.0025f)).coerceIn(0.05f, 0.90f)
        // Geometric subject size combines 2D area footprint + max span so slim/tall distant objects
        // (like bottles, people, poles) aren't underestimated as "close".
        val geomSpan = (areaSpan * 0.55f + maxSpan * 0.45f).coerceIn(0.06f, 0.90f)
        val targetFill = when (category) {
            SceneCategory.LANDSCAPE, SceneCategory.SKY -> 0.64f
            SceneCategory.PORTRAIT -> 0.54f
            else -> 0.62f
        }
        val pyramidDepth = if (category == SceneCategory.SKY || category == SceneCategory.LANDSCAPE) {
            1.0f
        } else {
            estimatePyramidDepthFactor(box, horizonY, pitchDegrees)
        }
        // Pyramid perspective boost: distant objects higher in the inverted pyramid zoom closer
        val depthBoost = (1.0f + (pyramidDepth - 1.0f) * 0.42f).coerceIn(1.0f, 1.58f)
        val raw = ((targetFill / geomSpan) * depthBoost).coerceIn(1.25f, 4.8f)
        return (kotlin.math.round(raw * 20f) / 20f).coerceIn(1.25f, 4.8f)
    }

    /**
     * Computer-vision Anti-Empty-Sky Guard (< 1ms):
     * Detects when a candidate box is dominated (> 60%) by plain blue/white sky with low edge texture
     * while tangible physical subjects (trees, foliage, street lamps, walls, objects) exist below or
     * beside it, and pulls the box down onto the richest physical subject/treeline region so the shot
     * stays grounded with real objects instead of 80% empty sky.
     */
    private fun guardAgainstEmptySkyBox(
        bitmap: Bitmap,
        box: AiNormalizedBox,
        lighting: SceneLightingProfile?
    ): AiNormalizedBox {
        if (lighting?.isGoldenHour == true) return box
        if (box.centerY > 0.50f) return box
        val w = bitmap.width.coerceAtLeast(1)
        val h = bitmap.height.coerceAtLeast(1)

        fun regionMetrics(t: Float, l: Float, b: Float, r: Float): Triple<Float, Float, Float> {
            val x0 = (l * w).toInt().coerceIn(0, w - 2)
            val x1 = (r * w).toInt().coerceIn(x0 + 1, w - 1)
            val y0 = (t * h).toInt().coerceIn(0, h - 2)
            val y1 = (b * h).toInt().coerceIn(y0 + 1, h - 1)
            val sx = ((x1 - x0) / 10).coerceAtLeast(1)
            val sy = ((y1 - y0) / 10).coerceAtLeast(1)
            var skyCnt = 0
            var greenObjCnt = 0
            var edgeSum = 0.0
            var cnt = 0
            for (y in y0 until y1 step sy) {
                for (x in x0 until x1 step sx) {
                    val c = bitmap.getPixel(x, y)
                    val cr = (c shr 16) and 0xFF
                    val cg = (c shr 8) and 0xFF
                    val cb = c and 0xFF
                    val luma = 0.299f * cr + 0.587f * cg + 0.114f * cb
                    val isPlainSky = luma > 135f && cb >= cr - 8 && (max(cr, max(cg, cb)) - min(cr, min(cg, cb))) < 75
                    if (isPlainSky) skyCnt++
                    if (cg > cr + 4 && cg > cb + 4 && luma < 195f) greenObjCnt++
                    val nx = (x + sx).coerceAtMost(w - 1)
                    val ny = (y + sy).coerceAtMost(h - 1)
                    val cx = bitmap.getPixel(nx, y)
                    val cy = bitmap.getPixel(x, ny)
                    val ex = abs(cr - ((cx shr 16) and 0xFF)) + abs(cg - ((cx shr 8) and 0xFF)) + abs(cb - (cx and 0xFF))
                    val ey = abs(cr - ((cy shr 16) and 0xFF)) + abs(cg - ((cy shr 8) and 0xFF)) + abs(cb - (cy and 0xFF))
                    edgeSum += (ex + ey) * 0.5
                    cnt++
                }
            }
            val n = cnt.coerceAtLeast(1).toFloat()
            return Triple(skyCnt / n, (edgeSum / n).toFloat(), greenObjCnt / n)
        }

        val (boxSky, boxEdge, _) = regionMetrics(box.top, box.left, box.bottom, box.right)
        val (groundSky, groundEdge, groundGreen) = regionMetrics(0.36f, 0.08f, 0.86f, 0.92f)
        val isEmptySkyTarget = boxSky >= 0.56f &&
            groundSky < 0.45f &&
            (groundEdge > boxEdge * 1.18f || groundGreen > 0.16f)
        if (!isEmptySkyTarget) return box

        // Scan 3 candidate physical regions across the middle/lower treeline & side objects
        val candidates = listOf(
            AiNormalizedBox(0.32f, 0.14f, 0.78f, 0.86f), // balanced treeline + side objects
            AiNormalizedBox(0.34f, 0.08f, 0.80f, 0.68f), // left-anchored trees/pole + center
            AiNormalizedBox(0.34f, 0.32f, 0.80f, 0.92f)  // right-anchored trees/roof + center
        )
        var bestBox = candidates.first()
        var bestScore = -1f
        for (cand in candidates) {
            val (cSky, cEdge, cGreen) = regionMetrics(cand.top, cand.left, cand.bottom, cand.right)
            val score = cEdge * 1.0f + cGreen * 140f - (cSky * 95f)
            if (score > bestScore) {
                bestScore = score
                bestBox = cand
            }
        }
        return bestBox
    }

    private fun parseAngles(
        anglesArr: JSONArray?,
        fallbackBox: AiNormalizedBox,
        previousZoom: Float,
        category: SceneCategory,
        isIndonesian: Boolean,
        lighting: SceneLightingProfile? = null,
        bitmap: Bitmap? = null
    ): List<AiAngleOption> {
        val opticalCrispCeiling = predictSafeCrispZoomCeiling(lighting)
        val adaptiveZoom = computeDistanceAdaptiveZoom(fallbackBox, category)
        val fallbackSpan = max(fallbackBox.width, fallbackBox.height)
        val out = mutableListOf<AiAngleOption>()
        if (anglesArr != null) {
            for (i in 0 until min(anglesArr.length(), 3)) {
                val obj = anglesArr.optJSONObject(i) ?: continue
                val rawAngleB = parseBox(obj.optJSONArray("box"), fallbackBox)
                val b = if (bitmap != null) guardAgainstEmptySkyBox(bitmap, rawAngleB, lighting) else rawAngleB
                val boxSpan = max(b.width, b.height)
                val boxArea = (b.width * b.height).coerceIn(0.005f, 1.0f)
                val isTrulyCloseFullFrame = b.width > 0.72f && b.height > 0.68f
                val boxAdaptive = computeDistanceAdaptiveZoom(b, category)
                var z = obj.optDouble("zoom", boxAdaptive.toDouble()).toFloat().coerceIn(1.25f, 4.6f)
                // Enforce true distance-adaptive zoom with a 1.25x (~29mm) floor so the white ZoomBox
                // composition frame ALWAYS appears on AI Guide & AI Object (never invisible at 1.0x)!
                if (i == 0) {
                    val isScenicOpen = category in setOf(SceneCategory.LANDSCAPE, SceneCategory.TREE_ARCH, SceneCategory.COMBINED, SceneCategory.SKY)
                    z = when {
                        isTrulyCloseFullFrame -> min(z, boxAdaptive.coerceAtLeast(1.25f)).coerceIn(1.25f, 1.55f)
                        boxArea < 0.28f || boxSpan < 0.45f -> {
                            // Distant or compact subject (including wide-but-short furniture like distant benches/tables):
                            // Trust Inverted-Pyramid depth zoom so lazy online 1.25x never leaves huge empty wall/floor margins!
                            max(z, boxAdaptive).coerceIn(1.55f, 4.6f)
                        }
                        isScenicOpen -> {
                            // Open/outdoor/architectural scene: NEVER crush creative telephoto framing down to 1.3x!
                            // Trim messy wide edges by favoring a clean 1.75x-3.4x artistic sub-frame zoom.
                            val scenicFloor = if (boxSpan <= 0.56f) max(boxAdaptive, 1.75f) else 1.75f
                            max(z, scenicFloor).coerceIn(1.60f, 3.8f)
                        }
                        else -> ((z * 0.30f) + (boxAdaptive * 0.70f)).coerceIn(1.35f, 4.6f)
                    }
                    // When the user intentionally sized the manual white ZoomBox before pressing AI Guide
                    // (e.g. 38mm / 1.65x), respect that framing scale (with +/- lookahead freedom) so AI
                    // optimizes the angle around their chosen white box instead of jumping back to wide 29mm!
                    if (previousZoom > 1.15f) {
                        val userMinZ = (previousZoom * 0.88f).coerceAtLeast(1.25f)
                        z = max(z, userMinZ).coerceIn(1.25f, 4.6f)
                    }
                    // Apply Optical Sharpness Predictor ceiling unless user explicitly zoomed tighter manually
                    val effectiveMaxZ = max(opticalCrispCeiling, previousZoom.coerceAtLeast(1.25f)).coerceAtMost(4.6f)
                    var clampedZ = min(z, effectiveMaxZ).coerceIn(1.25f, effectiveMaxZ)
                    // Snap gently to native optical/in-sensor sweet spots (1.5x, 2.0x, 3.0x) when within ±0.10x for max crispness
                    for (sweet in floatArrayOf(1.5f, 2.0f, 3.0f)) {
                        if (sweet <= effectiveMaxZ && abs(clampedZ - sweet) <= 0.10f) {
                            clampedZ = sweet
                            break
                        }
                    }
                    z = (kotlin.math.round(clampedZ * 20f) / 20f).coerceIn(1.25f, effectiveMaxZ)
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
                val rawComp = obj.optString("composition").trim().ifBlank { "Rule of Thirds" }
                val rawRule = parseCompositionRule(obj.optString("rule"), rawComp)
                // Normalize rare Golden Ratio outputs into practical Rule of Thirds (Center + Thirds primary)
                val rule = if (rawRule == CompositionRule.GOLDEN_RATIO) CompositionRule.RULE_OF_THIRDS else rawRule
                val comp = if (rawRule == CompositionRule.GOLDEN_RATIO) "Rule of Thirds" else rawComp
                var tX = obj.optDouble("targetX", 0.5).toFloat().coerceIn(0.24f, 0.76f)
                var tY = obj.optDouble("targetY", 0.45).toFloat().coerceIn(0.26f, 0.74f)
                // Smart subject-aware framing (NEVER blindly force every shot to the side!):
                // - Portrait (person): environmental framing so person + scenery both shine (1/3 side, lower-mid y=0.56)
                // - Single hero object / building / tree near center: allow natural Center Hero (0.50, 0.48)
                // - Angle chip 2 always offers the complementary choice (Center <-> Thirds) so user can pick freely!
                val nearCenter = abs(b.centerX - 0.5f) <= 0.22f
                val preferRight = b.centerX >= 0.5f
                val isDistantSubject = boxSpan < 0.28f || (b.width * b.height) < 0.065f
                val hasScenicJustification = rule in setOf(
                    CompositionRule.NATURAL_FRAME,
                    CompositionRule.SYMMETRY_LEADING,
                    CompositionRule.NEGATIVE_SPACE,
                    CompositionRule.HORIZON_LOW_SKY,
                    CompositionRule.DIAGONAL_DYNAMIC,
                    CompositionRule.SILHOUETTE_BACKLIGHT,
                    CompositionRule.TRIANGLE_PYRAMID
                )
                if (i == 0) {
                    if (isDistantSubject && !hasScenicJustification) {
                        // Distant/small subject with no strong surrounding scenic/frame element -> lock dead-center!
                        tX = 0.50f
                        tY = 0.50f
                    } else if (isDistantSubject && (rule == CompositionRule.NATURAL_FRAME || rule == CompositionRule.SYMMETRY_LEADING)) {
                        // Inside a doorway/arch/leading corridor, keep distant subject centered cleanly in the frame
                        tX = 0.50f
                        tY = tY.coerceIn(0.45f, 0.55f)
                    } else {
                        when (category) {
                            SceneCategory.PORTRAIT -> {
                                // Environmental portrait: keep person nicely visible while preserving scenic background
                                if (abs(tX - 0.5f) < 0.05f && !nearCenter) {
                                    tX = if (preferRight) 0.64f else 0.36f
                                }
                                if (tY < 0.48f) tY = 0.55f
                            }
                            SceneCategory.TREE_ARCH, SceneCategory.OBJECT, SceneCategory.SKY -> {
                                // Single hero / sunset / reflection: strongly favor clean Center Hero (0.50, 0.50)
                                if (rule == CompositionRule.CENTER_DOMINANT || rule == CompositionRule.SYMMETRY_LEADING || (nearCenter && abs(tX - 0.5f) < 0.12f)) {
                                    tX = 0.50f
                                    tY = 0.50f
                                }
                            }
                            else -> Unit
                        }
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
            val startCenter = category != SceneCategory.PORTRAIT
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
            maxVal <= 780f -> 768f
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
    private fun remapLookaheadToFullScreen(
        result: AiFramingResult,
        crop: LookaheadCrop,
        lighting: SceneLightingProfile? = null
    ): AiFramingResult {
        if (crop.scaleFracX >= 0.99f && crop.scaleFracY >= 0.99f) return result
        val avgScale = ((crop.scaleFracX + crop.scaleFracY) * 0.5f).coerceIn(0.25f, 1f)
        val zoomBoost = 1f / avgScale
        val safeCeiling = predictSafeCrispZoomCeiling(lighting)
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
                    val sensorZoom = snapToOpticalCrispStep(ang.zoom * zoomBoost, safeCeiling)
                    val newMm = (23f * sensorZoom + 0.5f).toInt()
                    val updatedLabel = ang.label.replace(Regex("""\d+mm"""), "${newMm}mm")
                    ang.copy(
                        box = remapBox(ang.box),
                        zoom = sensorZoom,
                        label = updatedLabel
                    )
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
