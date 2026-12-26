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
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Hardware capability tier automatically detected from real 4-pillar telemetry:
 *  1. Camera2 physical capabilities (level, sensor size, aperture, MP, OIS, optical tele, RAW, HQ ISP)
 *  2. SoC / Chipset class (handles 6-8GB ex-flagships like S21/Pixel/Motorola & Camera2-locked China flagships)
 *  3. Android Media Performance Class (API 31+ Google-verified camera/ISP performance certification)
 *  4. Real system RAM (prevents 12-16GB flagships from misclassifying as Entry, and prevents 8GB budget phones
 *     with entry SoCs from misclassifying as Flagship)
 */
@Stable
enum class HardwareTier {
    FLAGSHIP,
    MIDRANGE,
    ENTRY
}

/**
 * Ecosystem calibration mode:
 * - [SAMSUNG_PRIORITY]: First-class tuned parameters for Samsung Indonesia lineup
 *   (A04-A08, A14-A18, M05-M18, A24-A28, A34-A38, A53-A58, M34-M57, S21-S26 FE/Ultra/Edge, Z Fold/Flip 4-8).
 * - [GLOBAL_UNIVERSAL]: Safe capability-probed global defaults for all other Android devices
 *   (Xiaomi/Redmi/POCO, OPPO, Vivo, Realme, Pixel, Motorola, Nothing, Asus, etc.).
 */
@Stable
enum class DeviceEcosystemMode {
    SAMSUNG_PRIORITY,
    GLOBAL_UNIVERSAL
}

private enum class SocTier {
    FLAGSHIP,
    UPPER_MID,
    ENTRY,
    UNKNOWN
}

/**
 * Per-tier computational AI HDR & Super-Res tuning parameters.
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
        // v4.0.0 Pure Optical Film-Grade Calibration (crisp native micro-contrast,
        // deep clean shadows without haze, natural backlit highlight roll-off, ZERO blur/denoise)
        val FLAGSHIP = AdaptiveHdrProfile(
            shadowLift = 0.025f,
            highlightPull = 0.08f,
            clarityStrength = 0.09f,
            baseSharpStrength = 0.16f,
            zoomSharpStrength = 0.28f,
            sCurveBlend = 0.10f,
            vibranceStrength = 0.04f,
            denoiseOnBase = false,
            denoiseOnZoom = false,
            denoiseRangeSigma = 0.010f,
            maxUpscaleEdge = 2048,
            targetZoomedEdge = 1440,
            skipCpuHdrAboveMegapixels = 18.0f
        )

        val MIDRANGE = AdaptiveHdrProfile(
            shadowLift = 0.03f,
            highlightPull = 0.10f,
            clarityStrength = 0.11f,
            baseSharpStrength = 0.20f,
            zoomSharpStrength = 0.34f,
            sCurveBlend = 0.12f,
            vibranceStrength = 0.05f,
            denoiseOnBase = false,
            denoiseOnZoom = false,
            denoiseRangeSigma = 0.012f,
            maxUpscaleEdge = 2048,
            targetZoomedEdge = 1440,
            skipCpuHdrAboveMegapixels = 18.0f
        )

        val ENTRY = AdaptiveHdrProfile(
            shadowLift = 0.04f,
            highlightPull = 0.11f,
            clarityStrength = 0.12f,
            baseSharpStrength = 0.22f,
            zoomSharpStrength = 0.36f,
            sCurveBlend = 0.13f,
            vibranceStrength = 0.06f,
            denoiseOnBase = false,
            denoiseOnZoom = false,
            denoiseRangeSigma = 0.014f,
            maxUpscaleEdge = 1920,
            targetZoomedEdge = 1400,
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
    val maxOptimalCapturePixels: Long,
    val hdrProfile: AdaptiveHdrProfile,
    val ecosystemMode: DeviceEcosystemMode = DeviceEcosystemMode.GLOBAL_UNIVERSAL,
    val hasUltrawide: Boolean = false,
    val aiUploadMaxEdge: Int = 512,
    val aiUploadJpegQuality: Int = 70,
    val lowLightSteadyThreshold: Float = 0.42f,
    val evSliderRangeLimit: Float = 2.2f,
    val supportsHardwareAeLock: Boolean = true
) {
    val isSamsungPriority: Boolean get() = ecosystemMode == DeviceEcosystemMode.SAMSUNG_PRIORITY

    fun summaryLabel(isIndonesian: Boolean): String {
        val ecoBadge = if (isSamsungPriority) "Samsung Priority" else "Global"
        val tierLabel = when (tier) {
            HardwareTier.FLAGSHIP -> "Flagship"
            HardwareTier.MIDRANGE -> if (isIndonesian) "Menengah" else "Mid-Range"
            HardwareTier.ENTRY -> "Entry"
        }
        val parts = mutableListOf<String>()
        parts.add(ecoBadge)
        parts.add(tierLabel)
        if (primaryMegapixels > 0) parts.add("${primaryMegapixels}MP")
        if (hasOpticalTelephoto && opticalTeleZoomRatio != null) {
            val ratioText = String.format(Locale.US, "%.1f×", opticalTeleZoomRatio)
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
            maxOptimalCapturePixels = 16_500_000L,
            hdrProfile = AdaptiveHdrProfile.MIDRANGE
        )
    }
}

/**
 * Probes real Camera2, SoC, Media Performance Class, sensor, and RAM capabilities
 * so TerasFrame classifies Flagships (including 6-8GB ex-flagships like Galaxy S21 /
 * Google Pixel / Motorola Edge and Camera2-locked China flagships like OPPO Find X /
 * Honor Magic / Vivo X), Mid-Range, and Entry devices accurately.
 */
object DeviceHardwareProfiler {
    private const val TAG = "DeviceHardwareProfiler"

    /**
     * Samsung Indonesia Priority Lineup Classifier:
     * Explicitly recognizes popular & viral Samsung models in Indonesia from Entry-Level
     * (A04/A05/A05s/A06/A07, A14/A15/A16/A17, M05/M06/M14/M15) through Mid-Range
     * (A24/A25/A26, A34/A35/A36, A54/A55/A56, M34/M35/M54/M55) up to Flagship Killer & Flagship
     * (S21 FE/S23 FE/S24 FE/S25 FE, S22/S23/S24/S25, Z Flip/Fold), even when Build.SOC_MODEL
     * reports internal Exynos codenames (S5E8535/S5E8825/S5E8835/S5E8845/S5E8855/S5E9925/S5E9945).
     */
    private fun classifySamsungModelTier(): SocTier? {
        val mfr = Build.MANUFACTURER.orEmpty().uppercase(Locale.US)
        val model = Build.MODEL.orEmpty().uppercase(Locale.US)
        if (!mfr.contains("SAMSUNG") && !model.startsWith("SM-")) return null

        // Flagship & Flagship Killer (up through 2026: S22–S26 Ultra/Edge, S23–S26 FE, Z Fold/Flip up to 8)
        val samsungFlagship = listOf(
            "SM-S9",                               // S22/S23/S24/S25/S26, S25/S26 Edge, Ultra
            "SM-S71", "SM-S72", "SM-S73", "SM-S74", "SM-S75", // S23 FE, S24 FE, S25 FE, S26 FE (SM-S741)
            "SM-G99", "SM-F9", "SM-F7"             // S21/S21 FE, Z Fold 4-8 (SM-F971), Z Flip 4-8
        )
        if (samsungFlagship.any { model.startsWith(it) }) return SocTier.FLAGSHIP

        // Upper-Midrange & Midrange (up through 2026: A57/A56/A55/A54/A53, A37/A36/A35/A34, A27/A26/A25/A24, M5x/M3x)
        val samsungMid = listOf(
            "SM-A58", "SM-A57", "SM-A56", "SM-A55", "SM-A54", "SM-A53",
            "SM-A38", "SM-A37", "SM-A36", "SM-A35", "SM-A34", "SM-A33",
            "SM-A28", "SM-A27", "SM-A26", "SM-A25", "SM-A24",
            "SM-M57", "SM-M56", "SM-M55", "SM-M54",
            "SM-M37", "SM-M36", "SM-M35", "SM-M34"
        )
        if (samsungMid.any { model.startsWith(it) }) return SocTier.UPPER_MID

        // Entry-Level viral Samsung Indonesia (up through 2026: A08/A07/A07s/A06/A05/A04, A18/A17/A16/A15/A14, M0x/M1x)
        val samsungEntry = listOf(
            "SM-A08", "SM-A07", "SM-A06", "SM-A05", "SM-A04",
            "SM-A18", "SM-A17", "SM-A16", "SM-A15", "SM-A14",
            "SM-M18", "SM-M17", "SM-M16", "SM-M15", "SM-M14",
            "SM-M08", "SM-M07", "SM-M06", "SM-M05"
        )
        if (samsungEntry.any { model.startsWith(it) }) return SocTier.ENTRY

        return null
    }

    private fun classifySocTier(): SocTier {
        classifySamsungModelTier()?.let { return it }

        val soc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Build.SOC_MODEL.orEmpty()
        } else ""
        val raw = "$soc ${Build.HARDWARE} ${Build.BOARD} ${Build.MODEL}".uppercase(Locale.US)

        // Flagship silicon: Snapdragon 8xx / 8 Gen / 8s / 8+ / 8 Elite / 8 Pro, Dimensity 9xxx (MT69xx),
        // Google Tensor (GS101/GS201/Zuma/Laguna), Exynos 2xxx / 99x (s5e99xx), Kirin 9xxx
        val flagshipPatterns = listOf(
            "SM8", "SDM8", "8 GEN", "8 ELITE", "8S GEN", "8+ GEN", "8 PRO", "888", "870", "865",
            "KALAMA", "PINEAPPLE", "SUN", "TARO", "LAHAINA", "KONA", "WAIPIO", "CROWN", "PAKALA",
            "MT69", "DIMENSITY 9",
            "TENSOR", "GS101", "GS201", "ZUMA", "LAGUNA",
            "EXYNOS 2", "EXYNOS2", "S5E99", "XCLIPSE 9", "EXYNOS990", "EXYNOS982",
            "KIRIN 9", "KIRIN9"
        )
        if (flagshipPatterns.any { raw.contains(it) }) return SocTier.FLAGSHIP

        // Upper-midrange / Midrange silicon: Snapdragon 7 Gen / 7+ / 7s / 6 Gen / 6s,
        // Dimensity 8xxx / 7xxx / 6xxx (MT68xx), Exynos 1280/1380/1480/1580, Unisoc T820/T770/T760
        val upperMidPatterns = listOf(
            "SM7", "7 GEN", "7+ GEN", "7S GEN", "778G", "782G", "SM6450", "SM6375", "6 GEN", "6S GEN",
            "MT689", "MT688", "MT687", "MT685", "MT683", "DIMENSITY 8", "DIMENSITY 7", "DIMENSITY 6",
            "S5E8865", "EXYNOS 16", "EXYNOS16", "S5E8855", "S5E8845", "S5E8835", "S5E8825", "EXYNOS 15", "EXYNOS 14", "EXYNOS 13", "EXYNOS 12",
            "EXYNOS15", "EXYNOS14", "EXYNOS13", "EXYNOS12",
            "UMS9620", "T820", "T770", "T760"
        )
        if (upperMidPatterns.any { raw.contains(it) }) return SocTier.UPPER_MID

        // Entry-level & legacy silicon: MediaTek Helio G25..G99/G99 Ultra/G100/G200, Helio P20/P25/P35/P60/P70/P90,
        // Helio A-series (MT67xx), Unisoc/Spreadtrum T6xx/SC98xx, Snapdragon 4xx/662/665/680/685, Exynos 850/1330
        val entryPatterns = listOf(
            "HELIO G", "HELIO A", "HELIO P", "G200", "G100", "G99", "G96", "G95", "G90", "G88", "G85",
            "G81", "G80", "G70", "G37", "G36", "G35", "G25", "P95", "P90", "P70", "P65", "P60",
            "P35", "P25", "P23", "P22", "P20", "MT67",
            "UNISOC", "SPREADTRUM", "UMS9", "SC98", "T603", "T606", "T610", "T612", "T615", "T616", "T618", "T620",
            "SM4", "4 GEN", "SM6225", "SM6115", "SM6125", "BENGAL", "KHAJE", "EXYNOS 850", "EXYNOS 1330", "S5E8535", "S5E3830"
        )
        if (entryPatterns.any { raw.contains(it) }) return SocTier.ENTRY

        return SocTier.UNKNOWN
    }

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

            // Fast primary lens aperture (<= f/1.95 is a strong hardware indicator of quality optics)
            val apertures = primaryChars?.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)
            val minAperture = apertures?.minOrNull() ?: 2.2f
            val hasFastAperture = minAperture in 1.0f..1.95f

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

            val preferLogicalOptical = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                hasOpticalTele &&
                primary != null &&
                tele != null &&
                primary.logicalCameraId == tele.logicalCameraId

            // Device RAM
            val totalRamGb = runCatching {
                val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                val memInfo = ActivityManager.MemoryInfo()
                am?.getMemoryInfo(memInfo)
                ((memInfo.totalMem.toDouble() / (1024.0 * 1024.0 * 1024.0)) + 0.4).toInt().coerceAtLeast(2)
            }.getOrDefault(6)

            // Android 12+ Google Media Performance Class (verified low-latency camera + fast ISP)
            val mediaPerfClass = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Build.VERSION.MEDIA_PERFORMANCE_CLASS
            } else 0

            val socTier = classifySocTier()

            // 4-Pillar Hardware Capability Score
            var score = 0
            score += when (hwLevel) {
                CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> 32
                CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> 24
                CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> 10
                else -> 0
            }
            score += when {
                primaryMp >= 48 || sensorDiagMm >= 9.0f -> 18
                primaryMp >= 12 && (sensorDiagMm >= 6.8f || hasFastAperture) -> 12
                else -> 4
            }
            if (hasOpticalTele) score += 15
            if (hasOis) score += 10
            if (hasGyroscope) score += 5
            if (supportsRaw) score += 10
            if (advertisesHqIsp) score += 5
            if (hasFastAperture) score += 4

            // SoC class weight (recognizes 6-8GB ex-flagships like S21/Pixel/Motorola & Camera2-locked flagships)
            score += when (socTier) {
                SocTier.FLAGSHIP -> 24
                SocTier.UPPER_MID -> 12
                SocTier.ENTRY -> -10
                SocTier.UNKNOWN -> 0
            }

            // Google Media Performance Class bonus (API 31+)
            if (mediaPerfClass >= Build.VERSION_CODES.TIRAMISU) score += 12
            else if (mediaPerfClass >= Build.VERSION_CODES.S) score += 8

            // RAM weight (avoid over-rewarding 8GB budget phones with entry SoCs)
            score += when {
                totalRamGb >= 12 -> 12
                totalRamGb >= 8 && socTier != SocTier.ENTRY -> 6
                totalRamGb >= 6 && socTier != SocTier.ENTRY -> 4
                else -> 0
            }

            val hasProCameraSignal = hasOis || hasOpticalTele || supportsRaw ||
                sensorDiagMm >= 8.5f ||
                hwLevel == CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_3 ||
                hwLevel == CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_FULL

            val tier = when {
                // Flagship silicon + at least 6GB RAM + any real pro camera signal OR >=12GB RAM
                socTier == SocTier.FLAGSHIP && totalRamGb >= 6 && (hasProCameraSignal || totalRamGb >= 12 || hasFastAperture) ->
                    HardwareTier.FLAGSHIP
                // High-RAM (>=12GB) non-entry device with strong camera telemetry
                totalRamGb >= 12 && socTier != SocTier.ENTRY && hasProCameraSignal && score >= 62 ->
                    HardwareTier.FLAGSHIP
                score >= 72 && socTier != SocTier.ENTRY ->
                    HardwareTier.FLAGSHIP
                // Anti-misclassification floor: Flagship SoC or >=12GB non-entry RAM never drops to Entry
                socTier == SocTier.FLAGSHIP || (totalRamGb >= 12 && socTier != SocTier.ENTRY) ->
                    HardwareTier.MIDRANGE
                score >= 40 ->
                    HardwareTier.MIDRANGE
                else ->
                    HardwareTier.ENTRY
            }

            val supportsHqStill = advertisesHqIsp && tier != HardwareTier.ENTRY
            val hdrProfile = when (tier) {
                HardwareTier.FLAGSHIP -> AdaptiveHdrProfile.FLAGSHIP
                HardwareTier.MIDRANGE -> AdaptiveHdrProfile.MIDRANGE
                HardwareTier.ENTRY -> AdaptiveHdrProfile.ENTRY
            }

            val isSamsungDevice = Build.MANUFACTURER.orEmpty().uppercase(Locale.US).contains("SAMSUNG") ||
                Build.MODEL.orEmpty().uppercase(Locale.US).startsWith("SM-")
            val ecosystemMode = if (isSamsungDevice) {
                DeviceEcosystemMode.SAMSUNG_PRIORITY
            } else {
                DeviceEcosystemMode.GLOBAL_UNIVERSAL
            }
            val hasUltrawide = catalog?.ultraWide != null
            val aiMaxEdge = when {
                tier == HardwareTier.ENTRY || totalRamGb <= 4 -> 448
                isSamsungDevice && tier == HardwareTier.FLAGSHIP -> 512
                else -> 480
            }
            val aiJpegQual = when {
                tier == HardwareTier.ENTRY || totalRamGb <= 4 -> 66
                isSamsungDevice -> 72
                else -> 68
            }
            val lowLightSteadyThresh = when {
                isSamsungDevice && hasOis -> 0.54f
                hasOis -> 0.48f
                else -> 0.38f
            }
            val evRangeLimit = if (isSamsungDevice) 2.5f else 2.0f
            val supportsAeLock = isSamsungDevice ||
                hwLevel == CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_3 ||
                hwLevel == CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_FULL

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
                maxOptimalCapturePixels = if (totalRamGb <= 4) 13_500_000L else 16_500_000L,
                hdrProfile = hdrProfile,
                ecosystemMode = ecosystemMode,
                hasUltrawide = hasUltrawide,
                aiUploadMaxEdge = aiMaxEdge,
                aiUploadJpegQuality = aiJpegQual,
                lowLightSteadyThreshold = lowLightSteadyThresh,
                evSliderRangeLimit = evRangeLimit,
                supportsHardwareAeLock = supportsAeLock
            )
            Log.i(
                TAG,
                "Detected: ${profile.summaryLabel(false)} | score=$score soc=$socTier " +
                    "mpc=$mediaPerfClass hw=$hwLevelName ap=f/$minAperture " +
                    "diag=${String.format(Locale.US, "%.1f", sensorDiagMm)}mm ram=${totalRamGb}GB " +
                    "logicalOptZoom=$preferLogicalOptical"
            )
            profile
        } catch (e: Exception) {
            Log.w(TAG, "Hardware probe fallback to default", e)
            DeviceHardwareProfile.DEFAULT
        }
    }
}
