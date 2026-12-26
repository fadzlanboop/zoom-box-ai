package eu.indukto.zoombox.ai

import android.content.Context

/**
 * Lightweight on-device adaptive learning memory for Zoom Box AI Director.
 * Tracks the user's real accepted focal lengths, composition rules, and film looks
 * across sessions and feeds a compact learned preference hint into Vision AI prompts.
 */
object AiLearningMemory {
    private const val PREFS_NAME = "zoombox_ai_learning_v1"
    private const val KEY_TOTAL_SHOTS = "total_shots"
    private const val PREFIX_MM = "mm_"
    private const val PREFIX_RULE = "rule_"
    private const val PREFIX_LOOK = "look_"

    private fun focalBucket(mm: Int): String = when {
        mm <= 25 -> "23mm"
        mm <= 31 -> "28mm"
        mm <= 42 -> "35mm"
        mm <= 56 -> "50mm"
        else -> "65mm"
    }

    fun recordPreference(
        context: Context,
        rule: CompositionRule,
        mm: Int,
        lookId: String? = null
    ) {
        runCatching {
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
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().clear().apply()
        }
    }
}
