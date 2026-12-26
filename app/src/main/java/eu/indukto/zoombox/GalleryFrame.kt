package eu.indukto.zoombox

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class PolaroidFrameStyle(val labelId: String, val labelEn: String) {
    CLASSIC_CREAM("Krem Klasik", "Classic Cream"),
    DARK_MATTE("Gelap Matte", "Dark Matte"),
    MINIMAL_WHITE("Putih Minimal", "Minimal White"),
    VINTAGE_FILM("Film Vintage", "Vintage Film");

    companion object {
        fun fromKey(key: String?): PolaroidFrameStyle =
            key?.let { name -> runCatching { valueOf(name) }.getOrNull() } ?: CLASSIC_CREAM
    }
}

/**
 * Draw the customizable Polaroid EXIF frame onto a photo so it ships inside
 * the saved JPEG (visible in every gallery app). Supports 4 curated styles:
 * Classic Cream, Dark Matte, Minimal White, and Vintage Film (with date stamp).
 */
internal fun bakeGalleryFrame(
    photo: Bitmap,
    focalLength: Int,
    exposureTime: Double,
    iso: Int,
    style: PolaroidFrameStyle = PolaroidFrameStyle.CLASSIC_CREAM
): Bitmap {
    val scale = photo.width / 360f
    val pad = when (style) {
        PolaroidFrameStyle.MINIMAL_WHITE -> (10f * scale).toInt().coerceAtLeast(1)
        PolaroidFrameStyle.VINTAGE_FILM -> (14f * scale).toInt().coerceAtLeast(1)
        else -> (12f * scale).toInt().coerceAtLeast(1)
    }
    val spacer = when (style) {
        PolaroidFrameStyle.VINTAGE_FILM -> (18f * scale).toInt().coerceAtLeast(1)
        else -> (14f * scale).toInt().coerceAtLeast(1)
    }
    val textSize = (12f * scale).toInt().coerceAtLeast(1)

    val bgColor = when (style) {
        PolaroidFrameStyle.CLASSIC_CREAM -> 0xFFF9FAF9.toInt()
        PolaroidFrameStyle.DARK_MATTE -> 0xFF141518.toInt()
        PolaroidFrameStyle.MINIMAL_WHITE -> 0xFFFFFFFF.toInt()
        PolaroidFrameStyle.VINTAGE_FILM -> 0xFFF4EDE0.toInt()
    }
    val primaryTextColor = when (style) {
        PolaroidFrameStyle.CLASSIC_CREAM -> 0x8C000000.toInt()
        PolaroidFrameStyle.DARK_MATTE -> 0xCCE8EAED.toInt()
        PolaroidFrameStyle.MINIMAL_WHITE -> 0xA6111111.toInt()
        PolaroidFrameStyle.VINTAGE_FILM -> 0xB32C2418.toInt()
    }
    val typeface = when (style) {
        PolaroidFrameStyle.CLASSIC_CREAM -> Typeface.create(Typeface.SERIF, Typeface.NORMAL)
        PolaroidFrameStyle.DARK_MATTE -> Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        PolaroidFrameStyle.MINIMAL_WHITE -> Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        PolaroidFrameStyle.VINTAGE_FILM -> Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
    }

    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.textSize = textSize.toFloat()
        color = primaryTextColor
        this.typeface = typeface
    }
    val fm = textPaint.fontMetrics
    val textHeight = (fm.descent - fm.ascent).toInt()
    val bottomExtra = if (style == PolaroidFrameStyle.VINTAGE_FILM) (8f * scale).toInt() else 0

    val frameW = photo.width + 2 * pad
    val frameH = pad + photo.height + spacer + textHeight + pad + bottomExtra

    val frame = Bitmap.createBitmap(frameW, frameH, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(frame)
    canvas.drawColor(bgColor)
    canvas.drawBitmap(photo, pad.toFloat(), pad.toFloat(), null)

    if (style == PolaroidFrameStyle.MINIMAL_WHITE || style == PolaroidFrameStyle.DARK_MATTE) {
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = (0.75f * scale).coerceAtLeast(1f)
            color = if (style == PolaroidFrameStyle.DARK_MATTE) 0x33FFFFFF else 0x22000000
        }
        canvas.drawRect(
            pad.toFloat(),
            pad.toFloat(),
            (pad + photo.width).toFloat(),
            (pad + photo.height).toFloat(),
            borderPaint
        )
    }

    val baseline = pad + photo.height + spacer - fm.ascent

    val leftLabel = when (style) {
        PolaroidFrameStyle.DARK_MATTE -> "${Build.MODEL}  •  TerasFrame"
        PolaroidFrameStyle.VINTAGE_FILM -> {
            val dateStamp = SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date())
            "${Build.MODEL}  $dateStamp"
        }
        else -> Build.MODEL
    }
    canvas.drawText(leftLabel, pad.toFloat(), baseline, textPaint)

    val shutterSpeed = if (exposureTime > 0.0) {
        if (exposureTime < 1.0) {
            val denom = kotlin.math.round(1.0 / exposureTime).toInt().coerceAtLeast(1)
            "1/${denom}s"
        } else {
            "${kotlin.math.round(exposureTime).toInt()}s"
        }
    } else "--"
    val isoText = if (iso > 0) "ISO $iso" else "--"
    val metaText = "${focalLength}mm  $shutterSpeed  $isoText"
    val metaWidth = textPaint.measureText(metaText)
    canvas.drawText(metaText, frameW - pad - metaWidth, baseline, textPaint)

    return frame
}
