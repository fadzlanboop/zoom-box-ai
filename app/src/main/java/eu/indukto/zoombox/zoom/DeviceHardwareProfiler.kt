package eu.indukto.zoombox.zoom

import android.app.ActivityManager
import android.content.Context
import android.graphics.ImageFormat
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.os.Build
import android.util.Log
import androidx.compose.runtime.Stable
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Hardware capability tier automatically detected from real Camera2, sensor,
 * and memory telemetry — zero hardcoded brand lists, zero gimmicks.
 */
@Stable
enum class HardwareTier {
    FLAGSHIP,
    MIDRANGE,
    ENTRY
}

/**
 * Per-tier computational AI HDR & Super-Res tuning parameters.
 *
 * - FLAGSHIP: Light, surgical polish that respects native high-MP / optical-tele
 *   sensor purity, avoids over-sharpening, and skips heavy CPU loops on >22MP
 *   native unzoomed captures to prevent OOM or detail smearing.
 * - MIDRANGE: Balanced crisp HDR + Catmull-Rom 4x super-res + zoom denoise.
 * - ENTRY ("HP kentang"): Stronger shadow/highlight recovery, clean bilateral
 *   denoise for noisy budget sensors, and memory-safe 2560px upscale cap.
 */
@Stable
data class AdaptiveHdrProfile(
    val shadowLift: Float,
    val highlightPull: Float,
    val clarityStrength: Float,
    val baseSharpStrength: Float,
    val zoomSharpStrength: Float,
    val sCurveBlend: Float,
    val vibranceStrength: Float,
    val denoiseOnBase: Boolean,
    val denoiseOnZoom: Boolean,
    val denoiseRangeSigma: Float,
    val maxUpscaleEdge: Int,
    val targetZoomedEdge: Int,
    val skipCpuHdrAboveMegapixels: Float
) {
    companion object {
        val FLAGSHIP = AdaptiveHdrProfile(
            shadowLift = 0.08f,
            highlightPull = 0.09f,
            clarityStrength = 0.15f,
            baseSharpStrength = 0.22f,
            zoomSharpStrength = 0.48f,
            sCurveBlend = 0.10f,
            vibranceStrength = 0.06f,
            denoiseOnBase = false,
            denoiseOnZoom = false,
            denoiseRangeSigma = 0.020f,
            maxUpscaleEdge = 4096,
            targetZoomedEdge = 3600,
            skipCpuHdrAboveMegapixels = 22.0f
        )

        val MIDRANGE = AdaptiveHdrProfile(
            shadowLift = 0.15f,
            highlightPull = 0.12f,
            clarityStrength = 0.26f,
            baseSharpStrength = 0.42f,
            zoomSharpStrength = 0.82f,
            sCurveBlend = 0.18f,
            vibranceStrength = 0.10f,
            denoiseOnBase = false,
            denoiseOnZoom = true,
            denoiseRangeSigma = 0.026f,
            maxUpscaleEdge = 3840,
            targetZoomedEdge = 3200,
            skipCpuHdrAboveMegapixels = 26.0f
        )

        val ENTRY = AdaptiveHdrProfile(
            shadowLift = 0.23f,
            highlightPull = 0.16f,
            clarityStrength = 0.34f,
            baseSharpStrength = 0.54f,
            zoomSharpStrength = 0.95f,
            sCurveBlend = 0.22f,
            vibranceStrength = 0.14f,
            denoiseOnBase = true,
            denoiseOnZoom = true,
            denoiseRangeSigma = 0.032f,
            maxUpscaleEdge = 2560,
            targetZoomedEdge = 2400,
            skipCpuHdrAboveMegapixels = 18.0f
        )
    }
}

@Stable
data class DeviceHardwareProfile(
    val tier: HardwareTier,
    val primaryMegapixels: Int,
    val sensorDiagonalMm: Float,
    val hardwareLevelName: String,
    val hasOpticalTelephoto: Boolean,
    val opticalTeleZoomRatio: Float?,
    val opticalTeleFocalMm: Float?,
    val hasOis: Boolean,
    val hasGyroscope: Boolean,
    val supportsRaw: Boolean,
    val supportsHighQualityStillIsp: Boolean,
    val preferLogicalMultiCamOpticalZoom: Boolean,
    val totalRamGb: Int,
    val hdrProfile: AdaptiveHdrProfile
) {
    fun summaryLabel(isIndonesian: Boolean): String {
        val tierLabel = when (tier) {
            HardwareTier.FLAGSHIP -> "Flagship"
            HardwareTier.MIDRANGE -> if (isIndonesian) "Menengah" else "Mid-Range"
            HardwareTier.ENTRY -> "Entry"
        }
        val parts = mutableListOf<String>()
        parts.add(tierLabel)
        if (primaryMegapixels > 0) parts.add("${primaryMegapixels}MP")
        if (hasOpticalTelephoto && opticalTeleZoomRatio != null) {
            val ratioText = String.format(java.util.Locale.US, "%.1f×", opticalTeleZoomRatio)
            parts.add("Optical $ratioText")
        }
        val stab = when {
            hasOis && hasGyroscope -> "OIS+Gyro"
            hasOis -> "OIS"
            hasGyroscope -> "Gyro"
            else -> null
        }
        if (stab != null) parts.add(stab)
        parts.add(
            if (supportsHighQualityStillIsp) "ISP HQ"
            else "AI HDR Boost"
        )
        return parts.joinToString(" • ")
    }

    companion object {
        val DEFAULT = DeviceHardwareProfile(
            tier = HardwareTier.MIDRANGE,
            primaryMegapixels = 12,
            sensorDiagonalMm = 7.0f,
            hardwareLevelName = "FULL",
            hasOpticalTelephoto = false,
            opticalTeleZoomRatio = null,
            opticalTeleFocalMm = null,
            hasOis = false,
            hasGyroscope = true,
            supportsRaw = false,
            supportsHighQualityStillIsp = true,
            preferLogicalMultiCamOpticalZoom = false,
            totalRamGb = 6,
            hdrProfile = AdaptiveHdrProfile.MIDRANGE
        )
    }
}

/**
 * Probes real Camera2, hardware sensor, and memory capabilities on the user's
 * phone so TerasFrame adapts ISP quality keys, optical telephoto routing, and
 * AI HDR intensity to each device — from Flagship 50MP+ optical-zoom phones
 * down to entry-level devices.
 */
object DeviceHardwareProfiler {
    private const val TAG = "DeviceHardwareProfiler"

    fun detect(context: Context, catalog: LensCatalog.CatalogResult?): DeviceHardwareProfile {
        return try {
            val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            val primary = catalog?.primary
            val tele = catalog?.tele

            val primaryChars: CameraCharacteristics? = if (cameraManager != null) {
                val idToQuery = primary?.physicalCameraId
                    ?: primary?.logicalCameraId
                    ?: cameraManager.cameraIdList.firstOrNull { id ->
                        runCatching {
                            cameraManager.getCameraCharacteristics(id)
                                .get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                        }.getOrDefault(false)
                    }
                idToQuery?.let { id ->
                    runCatching { cameraManager.getCameraCharacteristics(id) }.getOrNull()
                }
            } else null

            val hwLevel = primaryChars?.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)
                ?: CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED

            val hwLevelName = when (hwLevel) {
                CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "LEVEL_3"
                CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "FULL"
                CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED"
                CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> "LEGACY"
                else -> "OTHER"
            }

            // Physical sensor diagonal (larger physical sensor = cleaner native signal)
            val physSize = primaryChars?.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
            val sensorDiagMm = if (physSize != null && physSize.width > 0f && physSize.height > 0f) {
                sqrt(physSize.width * physSize.width + physSize.height * physSize.height)
            } else 6.8f

            // Max native JPEG megapixels reported by the sensor stream map (or catalog)
            val maxJpegMp = runCatching {
                val map = primaryChars?.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                val maxSize = map?.getOutputSizes(ImageFormat.JPEG)?.maxByOrNull { it.width.toLong() * it.height.toLong() }
                if (maxSize != null) ((maxSize.width.toLong() * maxSize.height.toLong()) / 1_000_000.0).roundToInt()
                else 0
            }.getOrDefault(0)
            val primaryMp = maxOf(primary?.nativeMegapixels ?: 0, maxJpegMp).coerceAtLeast(8)

            // OIS & Gyroscope
            val oisModes = primaryChars?.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)
            val hasOis = (primary?.hasOIS == true) ||
                (oisModes?.contains(CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON) == true)

            val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            val hasGyroscope = sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE) != null

            // RAW & High-Quality Still ISP support
            val caps = primaryChars?.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
            val supportsRaw = (primary?.supportsRaw == true) ||
                (caps?.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_RAW) == true)

            val edgeModes = primaryChars?.get(CameraCharacteristics.EDGE_AVAILABLE_EDGE_MODES)
            val nrModes = primaryChars?.get(CameraCharacteristics.NOISE_REDUCTION_AVAILABLE_NOISE_REDUCTION_MODES)
            val advertisesHqIsp = (edgeModes?.contains(CameraMetadata.EDGE_MODE_HIGH_QUALITY) == true) ||
                (nrModes?.contains(CameraMetadata.NOISE_REDUCTION_MODE_HIGH_QUALITY) == true)

            // Optical Telephoto detection
            val hasOpticalTele = tele != null && primary != null &&
                tele.equivFocalMm >= primary.equivFocalMm * 1.75f
            val opticalTeleRatio = if (hasOpticalTele && primary != null && tele != null) {
                (tele.equivFocalMm / primary.equivFocalMm).coerceIn(1.8f, 12.0f)
            } else null

            // On Android 11+ logical multi-camera devices where Primary & Tele share the
            // same logicalCameraId, binding the logical camera on PRIMARY lets CameraX/HAL
            // automatically switch to the real Optical Telephoto lens at 3x/5x during shutter!
            val preferLogicalOptical = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                hasOpticalTele &&
                primary != null &&
                tele != null &&
                primary.logicalCameraId == tele.logicalCameraId

            // Device RAM (for OOM-safe upscale caps & tier scoring)
            val totalRamGb = runCatching {
                val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                val memInfo = ActivityManager.MemoryInfo()
                am?.getMemoryInfo(memInfo)
                ((memInfo.totalMem.toDouble() / (1024.0 * 1024.0 * 1024.0)) + 0.4).toInt().coerceAtLeast(2)
            }.getOrDefault(6)

            // Transparent hardware capability score
            var score = 0
            score += when (hwLevel) {
                CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> 35
                CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> 25
                CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> 10
                else -> 0
            }
            score += when {
                primaryMp >= 48 || sensorDiagMm >= 9.5f -> 20
                primaryMp >= 12 && sensorDiagMm >= 6.8f -> 12
                else -> 4
            }
            if (hasOpticalTele) score += 15
            if (hasOis) score += 10
            if (hasGyroscope) score += 5
            if (supportsRaw) score += 10
            if (advertisesHqIsp) score += 5
            score += when {
                totalRamGb >= 10 -> 10
                totalRamGb >= 6 -> 5
                else -> 0
            }

            val tier = when {
                score >= 72 -> HardwareTier.FLAGSHIP
                score >= 40 -> HardwareTier.MIDRANGE
                else -> HardwareTier.ENTRY
            }

            val supportsHqStill = advertisesHqIsp && tier != HardwareTier.ENTRY
            val hdrProfile = when (tier) {
                HardwareTier.FLAGSHIP -> AdaptiveHdrProfile.FLAGSHIP
                HardwareTier.MIDRANGE -> AdaptiveHdrProfile.MIDRANGE
                HardwareTier.ENTRY -> AdaptiveHdrProfile.ENTRY
            }

            val profile = DeviceHardwareProfile(
                tier = tier,
                primaryMegapixels = primaryMp,
                sensorDiagonalMm = sensorDiagMm,
                hardwareLevelName = hwLevelName,
                hasOpticalTelephoto = hasOpticalTele,
                opticalTeleZoomRatio = opticalTeleRatio,
                opticalTeleFocalMm = tele?.equivFocalMm,
                hasOis = hasOis,
                hasGyroscope = hasGyroscope,
                supportsRaw = supportsRaw,
                supportsHighQualityStillIsp = supportsHqStill,
                preferLogicalMultiCamOpticalZoom = preferLogicalOptical,
                totalRamGb = totalRamGb,
                hdrProfile = hdrProfile
            )
            Log.i(
                TAG,
                "Detected: ${profile.summaryLabel(false)} | score=$score hw=$hwLevelName " +
                    "diag=${String.format(java.util.Locale.US, "%.1f", sensorDiagMm)}mm ram=${totalRamGb}GB " +
                    "logicalOptZoom=$preferLogicalOptical"
            )
            profile
        } catch (e: Exception) {
            Log.w(TAG, "Hardware probe fallback to default", e)
            DeviceHardwareProfile.DEFAULT
        }
    }
}
