package eu.indukto.zoombox.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

data class AiPhotoReference(
    val url: String,
    val bitmap: Bitmap,
    val query: String
)

/**
 * Extracted composition & color DNA from any gallery/Pinterest reference photo (v4.2.0).
 */
data class AiReferenceCloneStyle(
    val targetX: Float,
    val targetY: Float,
    val inferredRule: CompositionRule,
    val recommendedLookId: String,
    val summaryLabel: String
)

/**
 * Live Internet Photography Reference & Composition Inspiration Engine.
 * Fetches real curated photography examples (Rule of Thirds, Golden Hour, Leading Lines,
 * Natural Framing, Portrait, Street, etc.) via apiii-xrina.my.id/search/pinterest
 * and decodes memory-safe thumbnails so users can inspect or 1-tap apply them as Ghost Overlay.
 */
object AiReferenceClient {
    private const val XRINA_PINTEREST = "https://apiii-xrina.my.id/search/pinterest"
    private const val TIMEOUT_MS = 12_000

    fun buildQueryForResult(result: AiFramingResult?, preset: String? = null): String {
        if (!preset.isNullOrBlank()) {
            return when (preset) {
                "GOLDEN_HOUR" -> "golden hour photography rule of thirds"
                "RULE_OF_THIRDS" -> "rule of thirds photography composition"
                "GOLDEN_RATIO" -> "golden ratio spiral photography composition"
                "LEADING_LINES" -> "leading lines street photography composition"
                "NATURAL_FRAME" -> "frame within a frame doorway tree photography"
                "NEGATIVE_SPACE" -> "minimalist negative space photography"
                "SILHOUETTE" -> "backlight silhouette sunset photography"
                "FLAT_LAY" -> "flat lay overhead food product photography"
                "LOW_ANGLE" -> "low angle hero street architecture photography"
                "BLUE_HOUR" -> "blue hour night city photography"
                "PORTRAIT" -> "cinematic portrait eye line photography"
                else -> preset
            }
        }
        if (result == null) return "rule of thirds golden hour photography"

        val subj = translateCommonSubject(result.subject)
        val ruleTag = when (result.rule) {
            CompositionRule.NATURAL_FRAME -> "natural framing photography"
            CompositionRule.SYMMETRY_LEADING -> "leading lines symmetry photography"
            CompositionRule.PORTRAIT_EYE_LINE -> "portrait photography composition"
            CompositionRule.HORIZON_LOW_SKY -> "golden hour landscape photography"
            CompositionRule.GOLDEN_RATIO -> "golden ratio photography composition"
            CompositionRule.TRIANGLE_PYRAMID -> "product food photography composition"
            CompositionRule.DIAGONAL_DYNAMIC -> "dynamic angle street photography"
            CompositionRule.NEGATIVE_SPACE -> "minimalist negative space photography"
            CompositionRule.SILHOUETTE_BACKLIGHT -> "backlight silhouette photography"
            CompositionRule.FLAT_LAY_OVERHEAD -> "flat lay overhead photography"
            CompositionRule.LOW_ANGLE_HERO -> "low angle hero photography"
            CompositionRule.CENTER_DOMINANT -> "centered symmetry reflection photography"
            else -> "rule of thirds photography"
        }
        return "$subj $ruleTag".trim()
    }

    private fun translateCommonSubject(raw: String): String {
        val low = raw.lowercase(Locale.US)
        return when {
            Regex("motor|skuter|vespa|mobil|sepeda").containsMatchIn(low) -> "motorcycle vehicle"
            Regex("orang|wajah|manusia|cewek|cowok|anak|teman").containsMatchIn(low) -> "portrait person"
            Regex("kopi|makanan|minuman|kue|piring|gelas|meja").containsMatchIn(low) -> "coffee food"
            Regex("kucing|anjing|burung|hewan").containsMatchIn(low) -> "pet animal"
            Regex("pintu|jendela|ruang|kamar|gedung|bangunan|rumah|lorong").containsMatchIn(low) -> "architecture interior"
            Regex("langit|awan|senja|sunset|matahari|pantai|gunung").containsMatchIn(low) -> "golden hour landscape"
            Regex("pohon|bunga|tanaman|daun|taman").containsMatchIn(low) -> "nature foliage"
            Regex("jalan|lampu|kota|malam").containsMatchIn(low) -> "street urban"
            else -> "aesthetic"
        }
    }

    suspend fun fetchReferences(
        query: String,
        maxItems: Int = 4
    ): List<AiPhotoReference> = withContext(Dispatchers.IO) {
        val urls = runCatching {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val body = httpGetBytes("$XRINA_PINTEREST?q=$encoded&limit=5").toString(Charsets.UTF_8)
            val root = JSONObject(body)
            if (!root.optBoolean("status", false)) return@runCatching emptyList<String>()
            val arr = root.optJSONArray("data") ?: return@runCatching emptyList<String>()
            buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val type = item.optString("type", "image")
                    val u = item.optString("url", "")
                    if (type.equals("image", ignoreCase = true) && u.startsWith("http")) {
                        add(u)
                    }
                    if (size >= maxItems) break
                }
            }
        }.getOrDefault(emptyList())

        urls.mapNotNull { imgUrl ->
            runCatching {
                val bytes = httpGetBytes(imgUrl)
                val bmp = decodeDownsampled(bytes, maxDim = 480) ?: return@runCatching null
                AiPhotoReference(url = imgUrl, bitmap = bmp, query = query)
            }.getOrNull()
        }
    }

    private fun decodeDownsampled(bytes: ByteArray, maxDim: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val maxSide = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
        var sample = 1
        while (maxSide / sample > maxDim) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    private fun httpGetBytes(urlStr: String): ByteArray {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            setRequestProperty("User-Agent", "ZoomBoxCamera/3.2")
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

    fun extractReferenceStyle(bitmap: Bitmap, isIndonesian: Boolean): AiReferenceCloneStyle {
        val w = bitmap.width.coerceAtLeast(1)
        val h = bitmap.height.coerceAtLeast(1)
        val stepX = (w / 24).coerceAtLeast(1)
        val stepY = (h / 24).coerceAtLeast(1)
        var sumR = 0.0; var sumG = 0.0; var sumB = 0.0
        var sumLuma = 0.0; var sumSat = 0.0
        var topLuma = 0.0; var botLuma = 0.0
        var topCnt = 0; var botCnt = 0; var cnt = 0
        var wX = 0.0; var wY = 0.0; var wSum = 0.0

        for (y in stepY until h - stepY step stepY) {
            for (x in stepX until w - stepX step stepX) {
                val px = bitmap.getPixel(x, y)
                val r = ((px shr 16) and 0xFF) / 255.0
                val g = ((px shr 8) and 0xFF) / 255.0
                val b = (px and 0xFF) / 255.0
                val luma = 0.299 * r + 0.587 * g + 0.114 * b
                val mx = maxOf(r, maxOf(g, b))
                val mn = minOf(r, minOf(g, b))
                val sat = if (mx > 0.01) (mx - mn) / mx else 0.0
                sumR += r; sumG += g; sumB += b
                sumLuma += luma; sumSat += sat; cnt++
                if (y < h / 3) { topLuma += luma; topCnt++ }
                if (y > (h * 2) / 3) { botLuma += luma; botCnt++ }

                val pxR = bitmap.getPixel((x + stepX).coerceAtMost(w - 1), y)
                val lR = (0.299 * ((pxR shr 16) and 0xFF) + 0.587 * ((pxR shr 8) and 0xFF) + 0.114 * (pxR and 0xFF)) / 255.0
                val edge = kotlin.math.abs(luma - lR)
                val sal = edge * 2.2 + sat * 0.45
                wX += (x.toDouble() / w) * sal
                wY += (y.toDouble() / h) * sal
                wSum += sal
            }
        }
        val c = cnt.coerceAtLeast(1)
        val avgR = sumR / c; val avgG = sumG / c; val avgB = sumB / c
        val avgLuma = sumLuma / c; val avgSat = sumSat / c
        val warmth = avgR - avgB
        val tLuma = topLuma / topCnt.coerceAtLeast(1)
        val bLuma = botLuma / botCnt.coerceAtLeast(1)

        val targetX = if (wSum > 0.01) (wX / wSum).toFloat().coerceIn(0.30f, 0.70f) else 0.50f
        val targetY = if (wSum > 0.01) (wY / wSum).toFloat().coerceIn(0.32f, 0.68f) else 0.50f

        val rule = when {
            tLuma - bLuma > 0.22 -> CompositionRule.HORIZON_LOW_SKY
            bLuma - tLuma > 0.22 -> CompositionRule.HORIZON_HIGH_LAND
            kotlin.math.abs(targetX - 0.5f) < 0.07f && kotlin.math.abs(targetY - 0.5f) < 0.07f -> CompositionRule.CENTER_DOMINANT
            else -> CompositionRule.RULE_OF_THIRDS
        }
        val lookId = when {
            avgSat < 0.09 -> "street_mono_400"
            avgLuma < 0.34 -> "moody"
            warmth > 0.12 && avgLuma > 0.52 -> "golden_200"
            warmth > 0.07 -> "warm_portrait"
            avgG > avgR && avgG > avgB -> "muted_meadow"
            warmth < -0.06 -> "vivid_cool_400"
            else -> "sunlit_spill"
        }
        val label = if (isIndonesian) {
            "Klon Referensi • ${rule.labelId}"
        } else {
            "Reference Clone • ${rule.labelEn}"
        }
        return AiReferenceCloneStyle(
            targetX = targetX,
            targetY = targetY,
            inferredRule = rule,
            recommendedLookId = lookId,
            summaryLabel = label
        )
    }
}
