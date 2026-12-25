package eu.indukto.zoombox.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Multi-tier resilient Vision AI Interactive Subject & Angle Hunter:
 * - Upload chain: uguu.se -> tmpfiles.org -> litterbox.catbox.moe (plus lower-res retry)
 * - Framing chain:
 *   1. Primary: Xrina `/ai/notrack-ai` (multi-subject + multi-angle JSON)
 *   2. Backup 1: Xrina `/ai-image/imagetoprompt` + on-device salience box (`Backup AI`)
 *   3. Backup 2: Pure on-device edge/contrast salience analyzer (`Offline`) — works with 0 internet
 * - Ghost cutout chain:
 *   1. Primary: Xrina `/tools/removebg`
 *   2. Backup: On-device soft radial silhouette mask so Ghost Hologram stays usable offline
 */
object VisionAdvisorClient {

    private const val XRINA_BASE = "https://apiii-xrina.my.id"
    private const val MAX_DIM_PX = 512
    private const val JPEG_QUALITY = 82
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 24_000

    private fun buildFramingPrompt(currentZoom: Float, isIndonesian: Boolean): String {
        val zoomStr = String.format(Locale.US, "%.1f", currentZoom)
        val langName = if (isIndonesian) "Indonesian" else "English"
        return "You are an interactive AI camera director analyzing a full 1.0x wide sensor preview (current user zoom: ${zoomStr}x). " +
            "Identify 1 to 3 distinct main subjects the user might want to photograph. " +
            "For EACH subject, provide its bounding box AND 2 curated framing angles (index 0 = #1 strongest pick, which may zoom in 1.5x-3.5x for a hidden micro-angle OR pull back to 1.0x wide if ${zoomStr}x is too tight; index 1 = contrasting Wide/Detail option). " +
            "Write all names, reasons, and tips in concise $langName. Return ONLY valid JSON (no markdown): " +
            "{\"subjects\":[{" +
            "\"name\":\"short subject name (1-2 words)\"," +
            "\"box\":[ymin,xmin,ymax,xmax]," +
            "\"zoom_reason\":\"1 short sentence explaining zoom in or pull back to 1.0x\"," +
            "\"angle_tip\":\"1 short sentence on camera tilt/pan direction\"," +
            "\"angles\":[" +
            "{\"label\":\"Detail\",\"box\":[ymin,xmin,ymax,xmax],\"zoom\":2.0,\"composition\":\"Rule of Thirds\",\"tip\":\"1 short framing tip\"}," +
            "{\"label\":\"Wide\",\"box\":[ymin,xmin,ymax,xmax],\"zoom\":1.0,\"composition\":\"Full Frame\",\"tip\":\"1 short wide tip\"}" +
            "]}]}. " +
            "All box coordinates must be integers 0 to 1000."
    }

    suspend fun analyzeFrame(
        bitmap: Bitmap,
        currentZoom: Float = 1.0f,
        anchorYaw: Float = 0f,
        anchorPitch: Float = 0f,
        isIndonesian: Boolean = true
    ): Result<AiFramingResult> = withContext(Dispatchers.IO) {
        runCatching {
            val jpegBytes = compressForUpload(bitmap)
            var publicUrl = uploadTemporaryImage(jpegBytes)
            // Retry upload once with smaller payload if network is slow/restricted
            if (publicUrl == null) {
                val tinyJpeg = compressForUpload(bitmap, maxDim = 360, quality = 70)
                publicUrl = uploadTemporaryImage(tinyJpeg)
            }

            if (publicUrl != null) {
                // Tier 1: Primary Vision AI (/ai/notrack-ai)
                val primary = runCatching {
                    val encodedPrompt = URLEncoder.encode(buildFramingPrompt(currentZoom, isIndonesian), "UTF-8")
                    val encodedImage = URLEncoder.encode(publicUrl, "UTF-8")
                    val url = "$XRINA_BASE/ai/notrack-ai?text=$encodedPrompt&image=$encodedImage&style=concise"
                    val body = httpGetString(url)
                    val root = JSONObject(body)
                    if (!root.optBoolean("status", false)) {
                        error(root.optString("message", "Vision AI busy"))
                    }
                    val rawResponse = root.optJSONObject("data")?.optString("response").orEmpty()
                    parseFramingJson(rawResponse, currentZoom, anchorYaw, anchorPitch, isIndonesian, sourceMode = "AI")
                }.getOrNull()
                if (primary != null) return@runCatching primary

                // Tier 2: Backup Vision AI (/ai-image/imagetoprompt) + on-device salience framing
                val backupAi = runCatching {
                    val encodedImage = URLEncoder.encode(publicUrl, "UTF-8")
                    val body = httpGetString("$XRINA_BASE/ai-image/imagetoprompt?url=$encodedImage")
                    val root = JSONObject(body)
                    if (!root.optBoolean("status", false)) error("imagetoprompt failed")
                    val desc = root.optJSONObject("data")?.optString("prompt")
                        ?: root.optString("result")
                        ?: ""
                    val subjectLabel = extractShortSubjectFromDescription(desc, isIndonesian)
                    buildOnDeviceFramingResult(
                        bitmap = bitmap,
                        subjectName = subjectLabel,
                        currentZoom = currentZoom,
                        anchorYaw = anchorYaw,
                        anchorPitch = anchorPitch,
                        isIndonesian = isIndonesian,
                        sourceMode = "Backup AI"
                    )
                }.getOrNull()
                if (backupAi != null) return@runCatching backupAi
            }

            // Tier 3: Zero-internet On-Device Offline Salience Framing Analyzer
            buildOnDeviceFramingResult(
                bitmap = bitmap,
                subjectName = if (isIndonesian) "Subjek Utama" else "Main Subject",
                currentZoom = currentZoom,
                anchorYaw = anchorYaw,
                anchorPitch = anchorPitch,
                isIndonesian = isIndonesian,
                sourceMode = "Offline"
            )
        }
    }

    suspend fun removeBackgroundForGhost(bitmap: Bitmap): Result<Bitmap> = withContext(Dispatchers.IO) {
        runCatching {
            val onlineCutout = runCatching {
                val jpegBytes = compressForUpload(bitmap, maxDim = 720, quality = 85)
                val publicUrl = uploadTemporaryImage(jpegBytes) ?: return@runCatching null
                val encodedUrl = URLEncoder.encode(publicUrl, "UTF-8")
                val bytes = httpGetBytes("$XRINA_BASE/tools/removebg?url=$encodedUrl")
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }.getOrNull()

            // Backup: local soft radial silhouette mask so Ghost Hologram still works offline
            onlineCutout ?: createLocalSilhouetteFallback(bitmap)
        }
    }

    /**
     * Pure-Kotlin on-device salience & edge-contrast analyzer (zero network, zero ML dependency).
     * Computes gradient energy on a 16x16 grid to locate the highest-detail focal region.
     */
    internal fun buildOnDeviceFramingResult(
        bitmap: Bitmap,
        subjectName: String,
        currentZoom: Float,
        anchorYaw: Float,
        anchorPitch: Float,
        isIndonesian: Boolean,
        sourceMode: String
    ): AiFramingResult {
        val grid = 16
        val small = Bitmap.createScaledBitmap(bitmap, grid, grid, true)
        val lum = Array(grid) { FloatArray(grid) }
        for (y in 0 until grid) {
            for (x in 0 until grid) {
                val px = small.getPixel(x, y)
                lum[y][x] = 0.299f * Color.red(px) + 0.587f * Color.green(px) + 0.114f * Color.blue(px)
            }
        }
        if (small !== bitmap) small.recycle()

        var weightedX = 0f
        var weightedY = 0f
        var totalWeight = 0f
        for (y in 1 until grid - 1) {
            for (x in 1 until grid - 1) {
                val gx = abs(lum[y][x + 1] - lum[y][x - 1])
                val gy = abs(lum[y + 1][x] - lum[y - 1][x])
                val edge = gx + gy
                // Gentle center bias so distant corners don't dominate
                val cx = (x + 0.5f) / grid
                val cy = (y + 0.5f) / grid
                val centerBias = 1.15f - (abs(cx - 0.5f) + abs(cy - 0.5f)) * 0.45f
                val w = (edge * centerBias).coerceAtLeast(1f)
                weightedX += cx * w
                weightedY += cy * w
                totalWeight += w
            }
        }

        val focalX = if (totalWeight > 0f) (weightedX / totalWeight).coerceIn(0.22f, 0.78f) else 0.5f
        val focalY = if (totalWeight > 0f) (weightedY / totalWeight).coerceIn(0.22f, 0.78f) else 0.48f

        val halfW = 0.26f
        val halfH = 0.26f
        val detailBox = AiNormalizedBox(
            top = (focalY - halfH).coerceIn(0.06f, 0.48f),
            left = (focalX - halfW).coerceIn(0.06f, 0.48f),
            bottom = (focalY + halfH).coerceIn(0.52f, 0.94f),
            right = (focalX + halfW).coerceIn(0.52f, 0.94f)
        ).clamped()

        val wideBox = AiNormalizedBox(0.08f, 0.08f, 0.92f, 0.92f)
        val smartDetailZoom = if (currentZoom >= 1.8f) 1.0f else 1.8f
        val altZoom = if (smartDetailZoom <= 1.1f) 2.0f else 1.0f

        val detailTip = if (isIndonesian) {
            "Posisikan area fokus utama di dalam kotak kuning (Rule of Thirds)."
        } else {
            "Place the main focal area inside the yellow frame (Rule of Thirds)."
        }
        val wideTip = if (isIndonesian) {
            "Sudut 1.0× lega agar lingkungan sekitar subjek ikut terekam utuh."
        } else {
            "Wide 1.0× framing to capture the subject with full surrounding context."
        }
        val angleTip = if (isIndonesian) {
            "Geser HP perlahan hingga kotak indikator menyatu ke kotak target."
        } else {
            "Move your phone gently until the live guide locks into the target square."
        }

        val angles = listOf(
            AiAngleOption(
                label = if (smartDetailZoom <= 1.1f) "Wide" else "Detail",
                box = if (smartDetailZoom <= 1.1f) wideBox else detailBox,
                zoom = smartDetailZoom,
                composition = if (smartDetailZoom <= 1.1f) "Full Frame" else "Rule of Thirds",
                tip = if (smartDetailZoom <= 1.1f) wideTip else detailTip
            ),
            AiAngleOption(
                label = if (altZoom <= 1.1f) "Wide" else "Detail",
                box = if (altZoom <= 1.1f) wideBox else detailBox,
                zoom = altZoom,
                composition = if (altZoom <= 1.1f) "Full Frame" else "Detail Crop",
                tip = if (altZoom <= 1.1f) wideTip else detailTip
            )
        )

        val subject = AiDetectedSubject(
            name = subjectName,
            box = detailBox,
            angles = angles,
            angleTip = angleTip,
            zoomReason = defaultZoomReason(currentZoom, smartDetailZoom, isIndonesian)
        )

        return AiFramingResult(
            subjects = listOf(subject),
            selectedSubjectIndex = 0,
            selectedAngleIndex = 0,
            previousZoom = currentZoom,
            anchorYaw = anchorYaw,
            anchorPitch = anchorPitch,
            sourceMode = sourceMode
        )
    }

    private fun extractShortSubjectFromDescription(desc: String, isIndonesian: Boolean): String {
        val cleaned = desc.trim()
        if (cleaned.isBlank()) return if (isIndonesian) "Subjek Utama" else "Main Subject"
        val words = cleaned.replace(Regex("[^a-zA-Z0-9\\s]"), " ")
            .split(Regex("\\s+"))
            .filter { it.length > 2 && it.lowercase(Locale.US) !in setOf("the", "and", "with", "from", "photo", "image", "close", "shot", "view") }
        return words.take(2).joinToString(" ").ifBlank {
            if (isIndonesian) "Subjek Utama" else "Main Subject"
        }
    }

    /**
     * Offline fallback for Ghost Hologram cutout: applies a smooth radial transparency
     * vignette so the center subject floats over the live viewfinder even without internet.
     */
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
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        canvas.drawBitmap(base, 0f, 0f, paint)

        val cx = base.width * 0.5f
        val cy = base.height * 0.5f
        val radius = min(base.width, base.height) * 0.52f
        val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            shader = RadialGradient(
                cx, cy, radius.coerceAtLeast(1f),
                intArrayOf(0xFFFFFFFF.toInt(), 0xEEFFFFFF.toInt(), 0x00FFFFFF),
                floatArrayOf(0f, 0.65f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, base.width.toFloat(), base.height.toFloat(), maskPaint)
        if (base !== source) base.recycle()
        return out
    }

    internal fun parseFramingJson(
        raw: String,
        previousZoom: Float,
        anchorYaw: Float = 0f,
        anchorPitch: Float = 0f,
        isIndonesian: Boolean = true,
        sourceMode: String = "AI"
    ): AiFramingResult {
        val cleaned = raw
            .replace("```json", "", ignoreCase = true)
            .replace("```", "")
            .trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start == -1 || end <= start) {
            error("Respons AI belum berbentuk JSON valid.")
        }
        val json = JSONObject(cleaned.substring(start, end + 1))
        val subjects = mutableListOf<AiDetectedSubject>()
        val defaultAngleTip = if (isIndonesian) {
            "Geser HP perlahan hingga kotak indikator masuk pas ke bingkai target."
        } else {
            "Move your phone gently until the live guide locks into the target square."
        }

        val subArr = json.optJSONArray("subjects")
        if (subArr != null) {
            for (i in 0 until minOf(subArr.length(), 3)) {
                val item = subArr.optJSONObject(i) ?: continue
                val fallbackName = if (isIndonesian) "Subjek ${i + 1}" else "Subject ${i + 1}"
                val name = item.optString("name", fallbackName).ifBlank { fallbackName }
                val sBox = parseBox(item.optJSONArray("box"))
                val angles = parseAngles(item.optJSONArray("angles"), sBox, isIndonesian = isIndonesian)
                val primaryZoom = angles.first().zoom
                val zoomReason = item.optString("zoom_reason", defaultZoomReason(previousZoom, primaryZoom, isIndonesian))
                    .ifBlank { defaultZoomReason(previousZoom, primaryZoom, isIndonesian) }
                val angleTip = item.optString("angle_tip", defaultAngleTip).ifBlank { defaultAngleTip }
                subjects.add(AiDetectedSubject(name, sBox, angles, angleTip, zoomReason))
            }
        }

        if (subjects.isEmpty()) {
            val fallbackName = if (isIndonesian) "Subjek utama" else "Main subject"
            val name = json.optString("subject", fallbackName).ifBlank { fallbackName }
            val box = parseBox(json.optJSONArray("box"))
            val angles = parseAngles(json.optJSONArray("angles"), box, json.optDouble("zoom", 1.6).toFloat(), isIndonesian)
            val primaryZoom = angles.first().zoom
            val zoomReason = json.optString("zoom_reason", defaultZoomReason(previousZoom, primaryZoom, isIndonesian))
                .ifBlank { defaultZoomReason(previousZoom, primaryZoom, isIndonesian) }
            val angleTip = json.optString("angle_tip", defaultAngleTip).ifBlank { defaultAngleTip }
            subjects.add(AiDetectedSubject(name, box, angles, angleTip, zoomReason))
        }

        return AiFramingResult(
            subjects = subjects,
            selectedSubjectIndex = 0,
            selectedAngleIndex = 0,
            previousZoom = previousZoom,
            anchorYaw = anchorYaw,
            anchorPitch = anchorPitch,
            sourceMode = sourceMode
        )
    }

    private fun parseAngles(
        anglesArr: JSONArray?,
        fallbackBox: AiNormalizedBox,
        fallbackZoom: Float = 1.6f,
        isIndonesian: Boolean = true
    ): List<AiAngleOption> {
        val list = mutableListOf<AiAngleOption>()
        val defaultTip = if (isIndonesian) {
            "Posisikan subjek di dalam kotak kuning agar seimbang."
        } else {
            "Place the subject inside the yellow frame for balanced composition."
        }
        val defaultWideTip = if (isIndonesian) {
            "Tarik mundur ke 1.0× untuk sudut pandang lebih luas."
        } else {
            "Pull back to 1.0× for a wider perspective."
        }
        if (anglesArr != null) {
            for (i in 0 until minOf(anglesArr.length(), 3)) {
                val obj = anglesArr.optJSONObject(i) ?: continue
                val box = parseBox(obj.optJSONArray("box"), fallbackBox)
                val zoom = obj.optDouble("zoom", fallbackZoom.toDouble()).toFloat().coerceIn(1.0f, 5.0f)
                val label = obj.optString("label", if (zoom <= 1.05f) "Wide" else "Detail")
                    .ifBlank { if (zoom <= 1.05f) "Wide" else "Detail" }
                val comp = obj.optString("composition", "Rule of Thirds").ifBlank { "Rule of Thirds" }
                val tip = obj.optString("tip", defaultTip).ifBlank { defaultTip }
                list.add(AiAngleOption(label, box, zoom, comp, tip))
            }
        }
        if (list.isEmpty()) {
            val z = fallbackZoom.coerceIn(1.0f, 5.0f)
            list.add(AiAngleOption(if (z <= 1.05f) "Wide" else "Detail", fallbackBox, z, "Rule of Thirds", defaultTip))
            if (z > 1.25f) {
                list.add(AiAngleOption("Wide", AiNormalizedBox(0.05f, 0.05f, 0.95f, 0.95f), 1.0f, "Full Frame", defaultWideTip))
            }
        }
        return list
    }

    private fun defaultZoomReason(prev: Float, target: Float, isIndonesian: Boolean): String = if (isIndonesian) {
        when {
            target < prev - 0.15f -> String.format(Locale.US, "Tarik mundur %.1f× → %.1f× agar angle wide lebih lega.", prev, target)
            target > prev + 0.15f -> String.format(Locale.US, "Zoom masuk %.1f× → %.1f× untuk isolasi detail terbaik.", prev, target)
            else -> String.format(Locale.US, "Zoom %.1f× sudah pas untuk adegan ini.", target)
        }
    } else {
        when {
            target < prev - 0.15f -> String.format(Locale.US, "Pulling back %.1f× → %.1f× for a cleaner wide angle.", prev, target)
            target > prev + 0.15f -> String.format(Locale.US, "Zooming in %.1f× → %.1f× to isolate the best detail.", prev, target)
            else -> String.format(Locale.US, "Zoom %.1f× is already ideal for this scene.", target)
        }
    }

    private fun parseBox(
        boxArr: JSONArray?,
        fallback: AiNormalizedBox = AiNormalizedBox(0.18f, 0.18f, 0.82f, 0.82f)
    ): AiNormalizedBox {
        return if (boxArr != null && boxArr.length() == 4) {
            AiNormalizedBox(
                top = (boxArr.optDouble(0, fallback.top * 1000.0) / 1000.0).toFloat(),
                left = (boxArr.optDouble(1, fallback.left * 1000.0) / 1000.0).toFloat(),
                bottom = (boxArr.optDouble(2, fallback.bottom * 1000.0) / 1000.0).toFloat(),
                right = (boxArr.optDouble(3, fallback.right * 1000.0) / 1000.0).toFloat()
            ).clamped()
        } else {
            fallback
        }
    }

    private fun compressForUpload(
        bitmap: Bitmap,
        maxDim: Int = MAX_DIM_PX,
        quality: Int = JPEG_QUALITY
    ): ByteArray {
        val largest = max(bitmap.width, bitmap.height)
        val scaled = if (largest > maxDim) {
            val factor = maxDim.toFloat() / largest.toFloat()
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * factor).toInt().coerceAtLeast(1),
                (bitmap.height * factor).toInt().coerceAtLeast(1),
                true
            )
        } else {
            bitmap
        }
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
        if (scaled !== bitmap) scaled.recycle()
        return out.toByteArray()
    }

    /** 3-tier resilient temporary image uploader: uguu.se -> tmpfiles.org -> litterbox.catbox.moe */
    private fun uploadTemporaryImage(jpegBytes: ByteArray): String? {
        return tryUploadUguu(jpegBytes)
            ?: tryUploadTmpFiles(jpegBytes)
            ?: tryUploadLitterbox(jpegBytes)
    }

    private fun tryUploadUguu(bytes: ByteArray): String? = runCatching {
        val resp = httpPostMultipart("https://uguu.se/upload", "files[]", "frame.jpg", "image/jpeg", bytes)
        val url = JSONObject(resp).optJSONArray("files")?.optJSONObject(0)?.optString("url")
        url?.takeIf { it.startsWith("http") }
    }.getOrNull()

    private fun tryUploadTmpFiles(bytes: ByteArray): String? = runCatching {
        val resp = httpPostMultipart("https://tmpfiles.org/api/v1/upload", "file", "frame.jpg", "image/jpeg", bytes)
        val rawUrl = JSONObject(resp).optJSONObject("data")?.optString("url") ?: return@runCatching null
        if (rawUrl.startsWith("https://tmpfiles.org/") && !rawUrl.contains("/dl/")) {
            rawUrl.replace("https://tmpfiles.org/", "https://tmpfiles.org/dl/")
        } else {
            rawUrl
        }
    }.getOrNull()

    private fun tryUploadLitterbox(bytes: ByteArray): String? = runCatching {
        val resp = httpPostMultipart(
            urlStr = "https://litterbox.catbox.moe/resources/internals/api.php",
            fieldName = "fileToUpload",
            filename = "frame.jpg",
            mimeType = "image/jpeg",
            fileBytes = bytes,
            extraFields = mapOf("reqtype" to "fileupload", "time" to "1h")
        ).trim()
        resp.takeIf { it.startsWith("https://") }
    }.getOrNull()

    private fun httpGetString(urlStr: String): String = httpGetBytes(urlStr).toString(Charsets.UTF_8)

    private fun httpGetBytes(urlStr: String): ByteArray {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("User-Agent", "ZoomBoxCamera-AI/1.9")
        }
        return try {
            val code = conn.responseCode
            val stream: InputStream = if (code in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
            val data = stream.readBytes()
            if (code !in 200..299) error("HTTP $code: ${data.toString(Charsets.UTF_8).take(160)}")
            data
        } finally {
            conn.disconnect()
        }
    }

    private fun httpPostMultipart(
        urlStr: String,
        fieldName: String,
        filename: String,
        mimeType: String,
        fileBytes: ByteArray,
        extraFields: Map<String, String> = emptyMap()
    ): String {
        val boundary = "----ZoomBoxBoundary${System.currentTimeMillis()}"
        val lineEnd = "\r\n"
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("User-Agent", "ZoomBoxCamera-AI/1.9")
            setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        }
        return try {
            BufferedOutputStream(conn.outputStream).use { out ->
                extraFields.forEach { (k, v) ->
                    val part = buildString {
                        append("--").append(boundary).append(lineEnd)
                        append("Content-Disposition: form-data; name=\"").append(k).append("\"").append(lineEnd)
                        append(lineEnd)
                        append(v).append(lineEnd)
                    }
                    out.write(part.toByteArray(Charsets.UTF_8))
                }
                val header = buildString {
                    append("--").append(boundary).append(lineEnd)
                    append("Content-Disposition: form-data; name=\"").append(fieldName)
                    append("\"; filename=\"").append(filename).append("\"").append(lineEnd)
                    append("Content-Type: ").append(mimeType).append(lineEnd).append(lineEnd)
                }
                out.write(header.toByteArray(Charsets.UTF_8))
                out.write(fileBytes)
                out.write(lineEnd.toByteArray(Charsets.UTF_8))
                out.write("--$boundary--$lineEnd".toByteArray(Charsets.UTF_8))
                out.flush()
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
            val text = stream.readBytes().toString(Charsets.UTF_8)
            if (code !in 200..299) error("Upload HTTP $code")
            text
        } finally {
            conn.disconnect()
        }
    }
}
