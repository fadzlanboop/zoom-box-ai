package eu.indukto.zoombox.ai

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import java.io.File
import java.io.FileOutputStream
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.rememberAsyncImagePainter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private val ReviewYellow = Color(0xFFFFC83D)
private val ReviewGreen = Color(0xFF4ADE80)

/**
 * Post-Capture GudoCam-inspired AI Review, Before/After Compare & Polaroid EXIF Frame Exporter.
 */
@Composable
fun AiPostCaptureReviewDialog(
    session: AiReviewSession,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isIndonesian = Locale.getDefault().language.let { it == "in" || it == "id" }

    var showBefore by remember { mutableStateOf(false) }
    var showPolaroidFrame by remember { mutableStateOf(false) }
    var isSavingFrame by remember { mutableStateOf(false) }
    var savedMessage by remember { mutableStateOf<String?>(null) }
    var isAutoFixing by remember { mutableStateOf(false) }
    var autoFixedFile by remember { mutableStateOf<File?>(null) }

    val framing = session.framing
    val compositionLabel = framing?.let { if (isIndonesian) it.rule.labelId else it.rule.labelEn }
        ?: if (isIndonesian) "Komposisi Bebas" else "Free Framing"
    val score = framing?.compositionScore ?: 88
    val mm = framing?.let { (23f * it.suggestedZoom + 0.5f).toInt().coerceAtLeast(23) } ?: 23
    val hasBefore = session.beforeBitmap != null && !session.beforeBitmap.isRecycled

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0D0D0F))
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = ReviewYellow,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (isIndonesian) "AI Review & Bingkai EXIF" else "AI Review & EXIF Frame",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (showPolaroidFrame) ReviewYellow else Color(0xFF232328))
                            .clickable { showPolaroidFrame = !showPolaroidFrame }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = if (isIndonesian) "Bingkai" else "Frame",
                            color = if (showPolaroidFrame) Color(0xFF14120B) else Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF232328))
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Tutup",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Photo preview container (supports Polaroid EXIF Frame & Before/After Compare)
            if (showPolaroidFrame) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFFAF9F6))
                        .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(3f / 4f)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0xFF18181B))
                    ) {
                        ReviewPhotoImage(session = session, showBefore = showBefore)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        ExifMetaColumn(
                            label = "CAMERA",
                            value = session.cameraModel
                        )
                        ExifMetaColumn(
                            label = "COMPOSITION",
                            value = compositionLabel,
                            align = Alignment.CenterHorizontally
                        )
                        ExifMetaColumn(
                            label = "FILTER",
                            value = session.activeLookName,
                            align = Alignment.End
                        )
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(3f / 4f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF18181B))
                ) {
                    ReviewPhotoImage(session = session, showBefore = showBefore)

                    // Before / After badge top-right
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xB8000000))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = if (showBefore) {
                                if (isIndonesian) "Sebelum AI" else "Before"
                            } else {
                                if (isIndonesian) "Sesudah AI" else "After"
                            },
                            color = if (showBefore) Color.White else ReviewYellow,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    // Compare toggle pill bottom-left
                    if (hasBefore) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(10.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color(0xCC16161A))
                                .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(16.dp))
                                .clickable { showBefore = !showBefore }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Compare,
                                contentDescription = null,
                                tint = ReviewYellow,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = if (isIndonesian) "Bandingkan" else "Compare",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            // Metadata bar (CAMERA / COMPOSITION / FILTER)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF17171B))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                DarkMetaColumn("CAMERA", session.cameraModel)
                DarkMetaColumn("COMPOSITION", compositionLabel, Alignment.CenterHorizontally)
                DarkMetaColumn("FILTER", session.activeLookName, Alignment.End)
            }

            // AI Review Score & Critique Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF17171B))
                    .border(1.dp, ReviewYellow.copy(alpha = 0.28f), RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (isIndonesian) "Penilaian AI Fotografi" else "AI Composition Review",
                        color = ReviewYellow,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(ReviewGreen.copy(alpha = 0.18f))
                            .padding(horizontal = 9.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "$score / 100 • ${mm}mm",
                            color = ReviewGreen,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }

                val summaryText = framing?.let {
                    val tip = it.angleTip.ifBlank { it.tip }
                    val light = it.lightingNote
                    buildString {
                        append(if (isIndonesian) "Subjek: ${it.subject}. " else "Subject: ${it.subject}. ")
                        if (tip.isNotBlank()) append("$tip ")
                        if (light.isNotBlank()) append(light)
                    }.trim()
                } ?: if (isIndonesian) {
                    "Eksposur dan framing seimbang. Aktifkan AI Guide sebelum memotret untuk analisis komposisi & perbandingan Sebelum/Sesudah."
                } else {
                    "Balanced framing and exposure. Run AI Guide before shooting to unlock Before/After comparison and custom framing feedback."
                }

                Text(
                    text = summaryText,
                    color = Color.White.copy(alpha = 0.90f),
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
            }

            // Export Polaroid EXIF Frame CTA button
            val saveLabel = when {
                isSavingFrame -> if (isIndonesian) "Menyimpan Bingkai EXIF..." else "Saving EXIF Frame..."
                savedMessage != null -> savedMessage!!
                else -> if (isIndonesian) "Simpan Bingkai EXIF ke Galeri" else "Save Polaroid EXIF Frame"
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (savedMessage != null) ReviewGreen else ReviewYellow)
                    .clickable(enabled = !isSavingFrame && session.afterFile != null) {
                        val file = session.afterFile ?: return@clickable
                        isSavingFrame = true
                        scope.launch {
                            val ok = savePolaroidExifFrame(
                                context = context,
                                sourceFile = file,
                                cameraLabel = session.cameraModel,
                                compositionLabel = compositionLabel,
                                filterLabel = session.activeLookName
                            )
                            isSavingFrame = false
                            savedMessage = if (ok) {
                                if (isIndonesian) "Tersimpan di Galeri (Pictures/TerasFrame) ✓" else "Saved to Gallery ✓"
                            } else {
                                if (isIndonesian) "Gagal menyimpan bingkai" else "Failed to save frame"
                            }
                        }
                    }
                    .padding(vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = if (savedMessage != null) Icons.Rounded.CheckCircle else Icons.Rounded.Download,
                    contentDescription = null,
                    tint = Color(0xFF14120B),
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.size(8.dp))
                Text(
                    text = saveLabel,
                    color = Color(0xFF14120B),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }

            if (session.afterFile != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (autoFixedFile != null) Color(0xFF143322) else Color(0xFF1E222B))
                        .border(
                            1.dp,
                            if (autoFixedFile != null) ReviewGreen else ReviewYellow.copy(alpha = 0.55f),
                            RoundedCornerShape(14.dp)
                        )
                        .clickable(enabled = !isAutoFixing) {
                            val src = session.afterFile
                            isAutoFixing = true
                            scope.launch {
                                val fixed = withContext(Dispatchers.Default) {
                                    autoFixCapturedPhoto(context, src)
                                }
                                isAutoFixing = false
                                if (fixed != null) {
                                    autoFixedFile = fixed
                                    savedMessage = if (isIndonesian) {
                                        "✨ Foto dirapikan (Auto-Straighten & Smart Crop) dan disimpan!"
                                    } else {
                                        "✨ Photo auto-fixed (Straighten & Smart Crop) and saved!"
                                    }
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = when {
                            isAutoFixing -> if (isIndonesian) "Merapikan komposisi..." else "Auto-fixing composition..."
                            autoFixedFile != null -> if (isIndonesian) "✓ Sudah Dirapikan (Tersimpan di Galeri)" else "✓ Auto-Fixed (Saved to Gallery)"
                            else -> if (isIndonesian) "✨ 1-Ketuk Rapikan (Luruskan & Smart Crop)" else "✨ 1-Tap Auto-Fix (Straighten & Smart Crop)"
                        },
                        color = if (autoFixedFile != null) ReviewGreen else ReviewYellow,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

private fun autoFixCapturedPhoto(context: Context, sourceFile: File): File? = runCatching {
    if (!sourceFile.exists()) return@runCatching null
    val src = BitmapFactory.decodeFile(sourceFile.absolutePath) ?: return@runCatching null
    try {
        val w = src.width
        val h = src.height
        val stepX = (w / 48).coerceAtLeast(2)
        val stepY = (h / 48).coerceAtLeast(2)
        var sin2 = 0.0; var cos2 = 0.0
        for (y in (h / 5) until (h * 4 / 5) step stepY) {
            for (x in (w / 6) until (w * 5 / 6) step stepX) {
                val pL = src.getPixel((x - 1).coerceAtLeast(0), y)
                val pR = src.getPixel((x + 1).coerceAtMost(w - 1), y)
                val pU = src.getPixel(x, (y - 1).coerceAtLeast(0))
                val pD = src.getPixel(x, (y + 1).coerceAtMost(h - 1))
                val gx = ((pR shr 16) and 0xFF) - ((pL shr 16) and 0xFF)
                val gy = ((pD shr 16) and 0xFF) - ((pU shr 16) and 0xFF)
                val mag = kotlin.math.hypot(gx.toDouble(), gy.toDouble())
                if (mag > 28.0 && kotlin.math.abs(gy) > kotlin.math.abs(gx) * 2.5) {
                    val ang = kotlin.math.atan2(gx.toDouble(), gy.toDouble())
                    if (kotlin.math.abs(ang) < Math.toRadians(6.0)) {
                        sin2 += kotlin.math.sin(2.0 * ang) * mag
                        cos2 += kotlin.math.cos(2.0 * ang) * mag
                    }
                }
            }
        }
        val tiltDeg = if (kotlin.math.hypot(sin2, cos2) > 500.0) {
            Math.toDegrees(0.5 * kotlin.math.atan2(sin2, cos2)).toFloat().coerceIn(-3.5f, 3.5f)
        } else 0f

        val rotated = if (kotlin.math.abs(tiltDeg) >= 0.45f) {
            val m = Matrix().apply { postRotate(-tiltDeg) }
            Bitmap.createBitmap(src, 0, 0, w, h, m, true)
        } else src

        val cropScale = if (kotlin.math.abs(tiltDeg) >= 0.45f) 0.90f else 0.94f
        val cw = (rotated.width * cropScale).toInt().coerceAtLeast(64)
        val ch = (rotated.height * cropScale).toInt().coerceAtLeast(64)
        val cx = ((rotated.width - cw) / 2).coerceAtLeast(0)
        val cy = ((rotated.height - ch) / 2).coerceAtLeast(0)
        val fixed = Bitmap.createBitmap(rotated, cx, cy, cw, ch)
        if (rotated !== src) rotated.recycle()

        val outFile = File(sourceFile.parentFile, sourceFile.nameWithoutExtension + "_FIXED.jpg")
        FileOutputStream(outFile).use { fos ->
            fixed.compress(Bitmap.CompressFormat.JPEG, 96, fos)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val cv = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, outFile.name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/TerasFrame")
            }
            context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv)?.let { uri ->
                context.contentResolver.openOutputStream(uri)?.use { os ->
                    fixed.compress(Bitmap.CompressFormat.JPEG, 96, os)
                }
            }
        }
        fixed.recycle()
        outFile
    } finally {
        src.recycle()
    }
}.getOrNull()

@Composable
private fun ReviewPhotoImage(
    session: AiReviewSession,
    showBefore: Boolean
) {
    if (showBefore && session.beforeBitmap != null && !session.beforeBitmap.isRecycled) {
        Image(
            bitmap = session.beforeBitmap.asImageBitmap(),
            contentDescription = "Before AI",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    } else if (session.afterFile != null) {
        Image(
            painter = rememberAsyncImagePainter(model = session.afterFile),
            contentDescription = "After AI",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    } else {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Rounded.PhotoCamera,
                contentDescription = null,
                tint = Color.Gray,
                modifier = Modifier.size(40.dp)
            )
        }
    }
}

@Composable
private fun ExifMetaColumn(
    label: String,
    value: String,
    align: Alignment.Horizontal = Alignment.Start
) {
    Column(horizontalAlignment = align) {
        Text(
            text = label,
            color = Color(0xFF8A8A8E),
            fontSize = 8.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp
        )
        Text(
            text = value,
            color = Color(0xFF1C1C1E),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun DarkMetaColumn(
    label: String,
    value: String,
    align: Alignment.Horizontal = Alignment.Start
) {
    Column(horizontalAlignment = align) {
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.50f),
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.6.sp
        )
        Text(
            text = value,
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Renders a GudoCam-style crisp white gallery Polaroid EXIF mat around the captured photo
 * and saves it directly into the user's Gallery (Pictures/TerasFrame).
 */
suspend fun savePolaroidExifFrame(
    context: Context,
    sourceFile: File,
    cameraLabel: String,
    compositionLabel: String,
    filterLabel: String
): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        val rawBmp = BitmapFactory.decodeFile(sourceFile.absolutePath)
            ?: return@runCatching false

        // Keep high quality while capping width to 2048px to avoid OOM on budget devices
        val maxW = 2048
        val srcBmp = if (rawBmp.width > maxW) {
            val scale = maxW.toFloat() / rawBmp.width.toFloat()
            val scaled = Bitmap.createScaledBitmap(rawBmp, maxW, (rawBmp.height * scale).toInt(), true)
            rawBmp.recycle()
            scaled
        } else {
            rawBmp
        }

        val pad = (srcBmp.width * 0.06f).toInt().coerceAtLeast(36)
        val footerH = (srcBmp.width * 0.17f).toInt().coerceAtLeast(130)
        val outW = srcBmp.width + pad * 2
        val outH = srcBmp.height + pad + footerH

        val outBmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(outBmp)
        canvas.drawColor(android.graphics.Color.rgb(250, 249, 246))

        val destRect = RectF(pad.toFloat(), pad.toFloat(), (pad + srcBmp.width).toFloat(), (pad + srcBmp.height).toFloat())
        canvas.drawBitmap(srcBmp, Rect(0, 0, srcBmp.width, srcBmp.height), destRect, Paint(Paint.FILTER_BITMAP_FLAG))

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.rgb(138, 138, 142)
            textSize = (outW * 0.018f).coerceIn(18f, 34f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            letterSpacing = 0.08f
        }
        val valPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.rgb(24, 24, 27)
            textSize = (outW * 0.024f).coerceIn(24f, 44f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }

        val baseY = pad + srcBmp.height + footerH * 0.42f
        val valY = baseY + valPaint.textSize * 1.32f

        // Left: CAMERA
        labelPaint.textAlign = Paint.Align.LEFT
        valPaint.textAlign = Paint.Align.LEFT
        canvas.drawText("CAMERA", pad.toFloat(), baseY, labelPaint)
        canvas.drawText(cameraLabel.take(22), pad.toFloat(), valY, valPaint)

        // Center: COMPOSITION
        labelPaint.textAlign = Paint.Align.CENTER
        valPaint.textAlign = Paint.Align.CENTER
        canvas.drawText("COMPOSITION", outW / 2f, baseY, labelPaint)
        canvas.drawText(compositionLabel.take(24), outW / 2f, valY, valPaint)

        // Right: FILTER
        labelPaint.textAlign = Paint.Align.RIGHT
        valPaint.textAlign = Paint.Align.RIGHT
        canvas.drawText("FILTER", (outW - pad).toFloat(), baseY, labelPaint)
        canvas.drawText(filterLabel.take(20), (outW - pad).toFloat(), valY, valPaint)

        val filename = "TerasFrame_EXIF_${System.currentTimeMillis()}.jpg"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, filename)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/ZoomBox")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: return@runCatching false

        resolver.openOutputStream(uri)?.use { out ->
            outBmp.compress(Bitmap.CompressFormat.JPEG, 94, out)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
        srcBmp.recycle()
        outBmp.recycle()
        true
    }.getOrDefault(false)
}
