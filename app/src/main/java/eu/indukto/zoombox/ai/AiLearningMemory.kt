package eu.indukto.zoombox.ai

import android.content.Context
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Lightweight 100% background adaptive learning memory for TerasFrame AI Director (v4.5.2).
 * Combines:
 * 1. Positive taste memory (focal lengths, composition rules, film looks, accepted subjects)
 * 2. Context-aware dismiss/cancel negative feedback (Hard Reject on quick X <5s, Soft Reject 5-14s,
 *    zero penalty if user already locked/captured a shot)
 * 3. Short-Term Spatial Skip (45s RAM cache at same camera angle so re-scanning immediately skips
 *    the dismissed object & bounding box)
 * 4. Automatic 5-day Long-Term Time Decay so AI never holds permanent grudges.
 */
object AiLearningMemory {
    private const val PREFS_NAME = "zoombox_ai_learning_v1"
    private const val KEY_TOTAL_SHOTS = "total_shots"
    private const val KEY_LAST_DECAY_MS = "last_decay_ms"
    private const val PREFIX_MM = "mm_"
    private const val PREFIX_RULE = "rule_"
    private const val PREFIX_LOOK = "look_"
    private const val PREFIX_SUBJ_OK = "subj_ok_"
    private const val PREFIX_SUBJ_NO = "subj_no_"
    private const val DECAY_INTERVAL_MS = 5L * 24L * 60L * 60L * 1000L // 5 days
    private const val SHORT_TERM_TTL_MS = 45_000L

    private data class RejectedBoxEntry(
        val normKey: String,
        val rawLabel: String,
        val box: AiNormalizedBox?,
        val yawDeg: Float,
        val pitchDeg: Float,
        val timestampMs: Long
    )

    private val recentRejects = mutableListOf<RejectedBoxEntry>()

    private fun focalBucket(mm: Int): String = when {
        mm <= 25 -> "23mm"
        mm <= 31 -> "28mm"
        mm <= 42 -> "35mm"
        mm <= 56 -> "50mm"
        else -> "65mm"
    }

    private fun normalizeSubjectKey(label: String): String =
        label.lowercase()
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(28)

    private fun angleDelta(a: Float, b: Float): Float {
        if (a.isNaN() || b.isNaN()) return 999f
        var d = a - b
        while (d > 180f) d -= 360f
        while (d < -180f) d += 360f
        return abs(d)
    }

    private fun boxIoU(a: AiNormalizedBox, b: AiNormalizedBox): Float {
        val interL = max(a.left, b.left)
        val interT = max(a.top, b.top)
        val interR = min(a.right, b.right)
        val interB = min(a.bottom, b.bottom)
        val iw = (interR - interL).coerceAtLeast(0f)
        val ih = (interB - interT).coerceAtLeast(0f)
        val inter = iw * ih
        if (inter <= 0f) return 0f
        val union = (a.width * a.height + b.width * b.height - inter).coerceAtLeast(1e-5f)
        return inter / union
    }

    private fun pruneRecentLocked(nowMs: Long) {
        recentRejects.removeAll { nowMs - it.timestampMs > SHORT_TERM_TTL_MS }
    }

    private fun applyTimeDecayIfDue(context: Context) {
        runCatching {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()
            val last = prefs.getLong(KEY_LAST_DECAY_MS, 0L)
            if (last == 0L) {
                prefs.edit().putLong(KEY_LAST_DECAY_MS, now).apply()
                return
            }
            if (now - last < DECAY_INTERVAL_MS) return
            val ed = prefs.edit().putLong(KEY_LAST_DECAY_MS, now)
            for ((k, v) in prefs.all) {
                if ((k.startsWith(PREFIX_SUBJ_OK) || k.startsWith(PREFIX_SUBJ_NO)) && v is Int && v > 0) {
                    ed.putInt(k, (v - 1).coerceAtLeast(0))
                }
            }
            ed.apply()
        }
    }

    fun recordPreference(
        context: Context,
        rule: CompositionRule,
        mm: Int,
        lookId: String? = null
    ) {
        runCatching {
            applyTimeDecayIfDue(context)
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val total = prefs.getInt(KEY_TOTAL_SHOTS, 0) + 1
            val bucket = focalBucket(mm)
            val mmKey = "$PREFIX_MM$bucket"
            val ruleKey = "$PREFIX_RULE${rule.name}"
            val ed = prefs.edit()
                .putInt(KEY_TOTAL_SHOTS, total)
                .putInt(mmKey, prefs.getInt(mmKey, 0) + 1)
                .putInt(ruleKey, prefs.getInt(ruleKey, 0) + 1)
            if (!lookId.isNullOrBlank()) {
                val lookKey = "$PREFIX_LOOK$lookId"
                ed.putInt(lookKey, prefs.getInt(lookKey, 0) + 1)
            }
            ed.apply()
        }
    }

    fun recordSubjectChoice(
        context: Context,
        acceptedLabel: String?,
        rejectedLabel: String? = null
    ) {
        runCatching {
            applyTimeDecayIfDue(context)
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val ed = prefs.edit()
            val accKey = acceptedLabel?.let { normalizeSubjectKey(it) }.orEmpty()
            val rejKey = rejectedLabel?.let { normalizeSubjectKey(it) }.orEmpty()
            if (accKey.isNotBlank() && accKey != rejKey) {
                val k = "$PREFIX_SUBJ_OK$accKey"
                ed.putInt(k, (prefs.getInt(k, 0) + 1).coerceAtMost(25))
                synchronized(recentRejects) { recentRejects.removeAll { it.normKey == accKey } }
            }
            if (rejKey.isNotBlank() && rejKey != accKey) {
                val k = "$PREFIX_SUBJ_NO$rejKey"
                ed.putInt(k, (prefs.getInt(k, 0) + 1).coerceAtMost(25))
            }
            ed.apply()
        }
    }

    /**
     * Context-aware background feedback when user taps X / closes AI mode (v4.5.2):
     * - didLockOrCapture == true -> Positive (+2), zero rejection penalty
     * - Quick cancel (<5s) without locking -> Hard Reject (-2) + 45s Short-Term Spatial Skip
     * - Medium cancel (5..14s) without locking -> Soft Reject (-1) + 45s Short-Term Spatial Skip
     * - Idle cancel (>14s) -> Zero penalty
     */
    fun recordDismissFeedback(
        context: Context,
        subjectLabel: String?,
        box: AiNormalizedBox?,
        yawDeg: Float,
        pitchDeg: Float,
        shownDurationMs: Long,
        didLockOrCapture: Boolean
    ) {
        val raw = subjectLabel?.trim().orEmpty()
        if (raw.isBlank()) return
        val key = normalizeSubjectKey(raw)
        if (key.isBlank()) return

        runCatching {
            applyTimeDecayIfDue(context)
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            if (didLockOrCapture) {
                val okK = "$PREFIX_SUBJ_OK$key"
                prefs.edit().putInt(okK, (prefs.getInt(okK, 0) + 2).coerceAtMost(25)).apply()
                synchronized(recentRejects) { recentRejects.removeAll { it.normKey == key } }
                return
            }

            val penalty = when {
                shownDurationMs in 0L..5_000L -> 2 // Hard reject: user quickly hit X
                shownDurationMs in 5_001L..14_000L -> 1 // Soft reject
                else -> 0 // Idle close
            }
            if (penalty > 0) {
                val noK = "$PREFIX_SUBJ_NO$key"
                prefs.edit().putInt(noK, (prefs.getInt(noK, 0) + penalty).coerceAtMost(25)).apply()
                val now = System.currentTimeMillis()
                synchronized(recentRejects) {
                    pruneRecentLocked(now)
                    recentRejects.add(
                        RejectedBoxEntry(
                            normKey = key,
                            rawLabel = raw.take(32),
                            box = box,
                            yawDeg = yawDeg,
                            pitchDeg = pitchDeg,
                            timestampMs = now
                        )
                    )
                    if (recentRejects.size > 4) recentRejects.removeAt(0)
                }
            }
        }
    }

    /**
     * Returns an offline ranking multiplier combining Long-Term Decayed Taste [0.60..1.35]
     * and Short-Term Spatial Skip (0.28x when re-scanning the same angle within 45s).
     */
    fun getOfflineSubjectMultiplier(
        context: Context?,
        label: String,
        box: AiNormalizedBox? = null,
        currentYaw: Float = Float.NaN,
        currentPitch: Float = Float.NaN
    ): Float {
        if (label.isBlank()) return 1.0f
        val key = normalizeSubjectKey(label)
        var longTerm = 1.0f
        if (context != null && key.isNotBlank()) {
            longTerm = runCatching {
                val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val ok = prefs.getInt("$PREFIX_SUBJ_OK$key", 0)
                val no = prefs.getInt("$PREFIX_SUBJ_NO$key", 0)
                val net = (ok - no).coerceIn(-6, 6)
                (1.0f + net * 0.06f).coerceIn(0.60f, 1.35f)
            }.getOrDefault(1.0f)
        }

        var shortTerm = 1.0f
        val now = System.currentTimeMillis()
        synchronized(recentRejects) {
            pruneRecentLocked(now)
            for (r in recentRejects) {
                val sameAngle = if (!currentYaw.isNaN() && !currentPitch.isNaN()) {
                    (angleDelta(currentYaw, r.yawDeg) + abs(currentPitch - r.pitchDeg)) <= 18f
                } else {
                    (now - r.timestampMs) <= 18_000L
                }
                if (!sameAngle) continue
                val sameLabel = key.isNotBlank() && key == r.normKey
                val sameSpot = box != null && r.box != null && boxIoU(box, r.box) >= 0.40f
                if (sameLabel || sameSpot) {
                    shortTerm = 0.28f
                    break
                }
            }
        }
        return (longTerm * shortTerm).coerceIn(0.20f, 1.35f)
    }

    /**
     * Builds a concise background directive for Online Vision AI whenever the user just dismissed
     * an unwanted object at this same camera angle (within 35s).
     */
    fun buildAvoidRejectedPromptCue(currentYaw: Float, currentPitch: Float): String {
        val now = System.currentTimeMillis()
        val labels = synchronized(recentRejects) {
            pruneRecentLocked(now)
            recentRejects
                .filter { r ->
                    (now - r.timestampMs) <= 35_000L &&
                        (angleDelta(currentYaw, r.yawDeg) + abs(currentPitch - r.pitchDeg)) <= 18f
                }
                .map { it.rawLabel }
                .distinct()
                .take(3)
        }
        if (labels.isEmpty()) return ""
        return "AVOID_RECENTLY_REJECTED: User just dismissed ${labels.joinToString(", ")} at this exact angle — pick a DIFFERENT standalone object instead."
    }

    fun getTotalSessions(context: Context): Int = runCatching {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getInt(KEY_TOTAL_SHOTS, 0)
    }.getOrDefault(0)

    fun buildPromptStyleHint(context: Context): String = runCatching {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val total = prefs.getInt(KEY_TOTAL_SHOTS, 0)
        if (total < 2) return@runCatching ""
        val all = prefs.all
        val topMm = all.entries
            .filter { it.key.startsWith(PREFIX_MM) && it.value is Int }
            .maxByOrNull { it.value as Int }
            ?.key?.removePrefix(PREFIX_MM)
        val topRule = all.entries
            .filter { it.key.startsWith(PREFIX_RULE) && it.value is Int }
            .maxByOrNull { it.value as Int }
            ?.key?.removePrefix(PREFIX_RULE)
        val topLook = all.entries
            .filter { it.key.startsWith(PREFIX_LOOK) && it.value is Int }
            .maxByOrNull { it.value as Int }
            ?.key?.removePrefix(PREFIX_LOOK)
        val parts = buildList {
            if (!topMm.isNullOrBlank()) add("favors $topMm")
            if (!topRule.isNullOrBlank()) add("likes $topRule")
            if (!topLook.isNullOrBlank() && topLook != "normal") add("prefers $topLook tone")
        }
        if (parts.isEmpty()) "" else "User learned taste ($total shots): ${parts.joinToString(", ")}."
    }.getOrDefault("")

    fun getSummaryLabel(context: Context, isIndonesian: Boolean): String = runCatching {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val total = prefs.getInt(KEY_TOTAL_SHOTS, 0)
        if (total == 0) {
            return@runCatching if (isIndonesian) {
                "Otomatis belajar dari gaya fotomu"
            } else {
                "Auto-learns from your framing choices"
            }
        }
        val all = prefs.all
        val topMm = all.entries
            .filter { it.key.startsWith(PREFIX_MM) && it.value is Int }
            .maxByOrNull { it.value as Int }
            ?.key?.removePrefix(PREFIX_MM)
        val topRuleName = all.entries
            .filter { it.key.startsWith(PREFIX_RULE) && it.value is Int }
            .maxByOrNull { it.value as Int }
            ?.key?.removePrefix(PREFIX_RULE)
        val topRuleLabel = runCatching {
            val r = CompositionRule.valueOf(topRuleName ?: "")
            if (isIndonesian) r.labelId else r.labelEn
        }.getOrNull()
        val fav = listOfNotNull(topMm, topRuleLabel).joinToString(" • ")
        if (isIndonesian) {
            "$total sesi${if (fav.isNotBlank()) " • Favorit $fav" else ""}"
        } else {
            "$total shots${if (fav.isNotBlank()) " • Fav $fav" else ""}"
        }
    }.getOrDefault("")

    fun recordFavoritePhoto(
        context: Context,
        focalMm: Int,
        lookId: String? = null
    ) {
        runCatching {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val total = prefs.getInt(KEY_TOTAL_SHOTS, 0) + 1
            val bucket = focalBucket(focalMm.coerceIn(14, 150))
            val mmKey = "$PREFIX_MM$bucket"
            val ed = prefs.edit()
                .putInt(KEY_TOTAL_SHOTS, total)
                .putInt(mmKey, prefs.getInt(mmKey, 0) + 2)
            if (!lookId.isNullOrBlank()) {
                val lookKey = "$PREFIX_LOOK$lookId"
                ed.putInt(lookKey, prefs.getInt(lookKey, 0) + 2)
            }
            ed.apply()
        }
    }

    fun getPreferredLookId(context: Context): String? = runCatching {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getInt(KEY_TOTAL_SHOTS, 0) < 3) return@runCatching null
        prefs.all.entries
            .filter { it.key.startsWith(PREFIX_LOOK) && it.value is Int && (it.value as Int) >= 3 }
            .maxByOrNull { it.value as Int }
            ?.key?.removePrefix(PREFIX_LOOK)
    }.getOrNull()

    fun reset(context: Context) {
        runCatching {
            synchronized(recentRejects) { recentRejects.clear() }
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().clear().apply()
        }
    }
}
