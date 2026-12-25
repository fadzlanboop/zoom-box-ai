package eu.indukto.zoombox.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class AiCoachAdvice(
    val modelLabel: String,
    val adviceText: String
)

/**
 * 5-Model Live-Verified AI Text Ensemble on apiii-xrina.my.id with automatic per-model cooldown failover:
 *  1. /ai/notegpt        (Gemini 3.1 Flash-Lite — fastest ~1.6s)
 *  2. /ai/gemini2.5-pro  (Gemini 2.5 Pro — deep photography reasoning)
 *  3. /ai/blackbox-ai    (Blackbox AI — fast backup ~1.9s)
 *  4. /ai/gpt            (GPT — reliable structured JSON backup)
 *  5. /ai/grockai        (Grok AI — 5th tier failover)
 *
 * Powers two real workflows:
 *  A) Hybrid Vision-to-Director Fallback: upgrades /ai-image/imagetoprompt descriptions into
 *     full structured Indonesian photography JSON if /ai/chatgpt Vision is busy.
 *  B) On-demand "Saran Pro Lanjutan" (3-point live photography coaching) inside the (i) Info Dialog.
 */
object AiEnsembleClient {
    private const val XRINA_BASE = "https://apiii-xrina.my.id"
    private const val TIMEOUT_MS = 10_000
    private const val COOLDOWN_MS = 5 * 60 * 1000L

    private data class ModelEndpoint(val path: String, val label: String)

    private val MODELS = listOf(
        ModelEndpoint("/ai/notegpt", "Gemini 3.1 Flash"),
        ModelEndpoint("/ai/gemini2.5-pro", "Gemini 2.5 Pro"),
        ModelEndpoint("/ai/blackbox-ai", "Blackbox AI"),
        ModelEndpoint("/ai/gpt", "GPT"),
        ModelEndpoint("/ai/grockai", "Grok AI")
    )

    private val cooldownUntil = ConcurrentHashMap<String, Long>()

    suspend fun askEnsemble(prompt: String): Pair<String, String>? = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val encoded = URLEncoder.encode(prompt, "UTF-8")
        for (model in MODELS) {
            val blockedUntil = cooldownUntil[model.path] ?: 0L
            if (now < blockedUntil) continue
            val reply = runCatching {
                val body = httpGetString("$XRINA_BASE${model.path}?text=$encoded")
                val root = JSONObject(body)
                if (!root.optBoolean("status", false)) error("status=false")
                val dataObj = root.optJSONObject("data")
                val text = dataObj?.optString("response")?.takeIf { it.isNotBlank() }
                    ?: dataObj?.optString("answer")?.takeIf { it.isNotBlank() }
                    ?: dataObj?.optString("output")?.takeIf { it.isNotBlank() }
                    ?: dataObj?.optString("result")?.takeIf { it.isNotBlank() }
                    ?: root.optString("result").takeIf { it.isNotBlank() }
                    ?: error("empty response")
                text.trim()
            }.onFailure {
                cooldownUntil[model.path] = System.currentTimeMillis() + COOLDOWN_MS
            }.getOrNull()
            if (!reply.isNullOrBlank()) {
                return@withContext model.label to reply
            }
        }
        null
    }

    /**
     * Role A: Converts a detailed visual scene description (from /ai-image/imagetoprompt)
     * into full minified JSON framing recommendations using our 5-model LLM failover chain.
     */
    suspend fun directJsonFromDescription(
        sceneDescription: String,
        currentZoom: Float,
        isIndonesian: Boolean,
        learnedStyleHint: String = ""
    ): String? {
        val lang = if (isIndonesian) "Bahasa Indonesia" else "English"
        val cleanDesc = sceneDescription.replace("\n", " ").take(420)
        val zStr = String.format(Locale.US, "%.1f", currentZoom)
        val taste = if (learnedStyleHint.isNotBlank()) " $learnedStyleHint" else ""
        val prompt = "Master editorial photographer director (zoom ${zStr}x, base 23mm).$taste " +
            "Camera scene description: \"$cleanDesc\". " +
            "Identify ONLY the 1 single strongest main subject, best dynamic focal length (1.0=23mm wide/scenic, 1.3=30mm environmental, 1.5=35mm thirds, 2.2=50mm hero/frame, 2.8=65mm detail), concrete camera move tip, and rule from (NEGATIVE_SPACE, RULE_OF_THIRDS, GOLDEN_RATIO, HORIZON_LOW_SKY, NATURAL_FRAME, SYMMETRY_LEADING, PORTRAIT_EYE_LINE, TRIANGLE_PYRAMID, DIAGONAL_DYNAMIC, SILHOUETTE_BACKLIGHT, FLAT_LAY_OVERHEAD, LOW_ANGLE_HERO, CENTER_DOMINANT). " +
            "DO NOT always center the subject! For person+scenery, travel, or minimalist shots, place subject OFF-CENTER (targetX=0.33 or 0.67, targetY=0.58-0.66) so scenery dominates 2/3 of frame. Use center (0.5) ONLY for symmetry, frame-in-frame, flat-lay, or tight hero detail. " +
            "Reply ONLY minified JSON in $lang: " +
            """{"lightingNote":"short tip","subjects":[{"name":"Exact Name","sceneCategory":"OBJECT|PORTRAIT|LANDSCAPE|TREE_ARCH|SKY|COMBINED","box":[0.2,0.2,0.8,0.8],"angleTip":"concrete camera move","zoomReason":"why this mm","angles":[{"label":"<Style> <mm>mm","zoom":1.3,"rule":"NEGATIVE_SPACE","targetX":0.33,"targetY":0.62,"box":[0.2,0.2,0.8,0.8],"composition":"<Rule>","tip":"short move"},{"label":"<Alt> <mm>mm","zoom":2.1,"rule":"RULE_OF_THIRDS","targetX":0.67,"targetY":0.38,"box":[0.2,0.2,0.8,0.8],"composition":"Rule of Thirds","tip":"short tip"}]}]}"""
        return askEnsemble(prompt)?.second
    }

    /**
     * Role B: On-demand 3-point Pro Photography Coach inside the (i) Info Dialog.
     */
    suspend fun fetchProCoaching(
        result: AiFramingResult,
        learnedSummary: String,
        isIndonesian: Boolean
    ): AiCoachAdvice? {
        val mm = (23f * result.suggestedZoom + 0.5f).toInt().coerceAtLeast(23)
        val ruleName = if (isIndonesian) result.rule.labelId else result.rule.labelEn
        val prompt = if (isIndonesian) {
            "Kamu fotografer editorial pro. Subjek: ${result.subject}, komposisi: $ruleName, fokal: ${mm}mm, cahaya: ${result.lightingNote}. " +
                (if (learnedSummary.isNotBlank()) "Gaya user: $learnedSummary. " else "") +
                "Berikan TEPAT 3 poin singkat (maks 1 kalimat per poin, tanpa markdown **): " +
                "1. Sudut & posisi terbaik: ... " +
                "2. Trik cahaya & warna: ... " +
                "3. Kesalahan yang wajib dihindari: ..."
        } else {
            "You are a pro editorial photographer. Subject: ${result.subject}, rule: $ruleName, focal: ${mm}mm, light: ${result.lightingNote}. " +
                "Give EXACTLY 3 ultra-short bullet tips (1 sentence each, no markdown **): " +
                "1. Best angle & stance: ... 2. Light & color trick: ... 3. Mistake to avoid: ..."
        }
        val (modelLabel, raw) = askEnsemble(prompt) ?: return null
        val cleaned = raw.replace("**", "").trim()
        return AiCoachAdvice(modelLabel = modelLabel, adviceText = cleaned)
    }

    private fun httpGetString(urlStr: String): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            setRequestProperty("User-Agent", "ZoomBoxCamera/3.2")
        }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
            if (code !in 200..299) error("HTTP $code")
            text
        } finally {
            conn.disconnect()
        }
    }
}
