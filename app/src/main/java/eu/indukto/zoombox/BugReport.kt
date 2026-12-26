package eu.indukto.zoombox

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build

/**
 * GitHub issue tracker for TerasFrame (Samsung Priority + Global Universal).
 */
const val ISSUE_TRACKER_URL = "https://github.com/fadzlanboop/zoom-box-ai/issues"

data class BugReportSnapshot(
    val appVersion: String,
    val packageName: String,
    val androidRelease: String,
    val sdkInt: Int,
    val manufacturer: String,
    val model: String,
    val device: String,
    val hardwareSummary: String,
    val lensLines: List<String>,
    val settingLines: List<String>
)

fun collectBugReportSnapshot(context: Context, viewModel: CameraViewModel): BugReportSnapshot {
    val catalog = runCatching { viewModel.lensCatalogResult }.getOrNull()
    val hw = runCatching { viewModel.hardwareProfile.value }.getOrNull()
    val hwSummary = if (hw != null) {
        val eco = if (hw.isSamsungPriority) "Samsung Priority" else "Global Universal"
        "$eco | Tier=${hw.tier} | RAM=${hw.totalRamGb}GB | Camera2=${hw.hardwareLevelName} | " +
            "OIS=${hw.hasOis} | Gyro=${hw.hasGyroscope} | Tele=${hw.hasOpticalTelephoto} | UW=${hw.hasUltrawide}"
    } else "unknown"

    val lensLines = catalog?.allLenses?.map { profile ->
        buildString {
            append(profile.role)
            append(": ${profile.equivFocalMm}mm")
            append(", ${profile.nativeMegapixels}MP")
            append(", f/${profile.maxApertureF}")
            if (profile.hasOIS) append(", OIS")
            append(if (profile.hasVariableFocus) ", AF" else ", fixed-focus")
            append(if (profile.supportsRaw) ", RAW" else ", no RAW")
        }
    } ?: listOf("lens catalog unavailable")
    val settings = listOf(
        "look=${viewModel.activeLookId.value}, autoFilter=${viewModel.autoFilterMode.value}, autoTele=${viewModel.autoSwitchTelephoto.value}",
        "lens=${viewModel.selectedLensRole.value}" +
            (if (viewModel.isFrontCamera.value) " (front)" else " (rear)") +
            ", zoom=${viewModel.digitalZoomRatio.value}x" +
            ", ~${viewModel.effectiveFocalLength.value}mm",
        "resolution=${viewModel.outputResolution.value}, aspect=${viewModel.aspectRatio.value}",
        "ui=${viewModel.uiStyle.value}",
        "raw=${viewModel.rawModeEnabled.value} " +
            "(supported on this lens: ${viewModel.rawAvailableForCurrentLens.value})",
        "flash=${viewModel.flashMode.value}, timer=${viewModel.selfTimerMode.value}s",
        "grid=${viewModel.showGridLines.value}, frame=${viewModel.showGalleryFrame.value} (${viewModel.polaroidFrameStyle.value}), " +
            "doubleExposure=${viewModel.doubleExposureActive.value}",
        "extension=${viewModel.activeExtension.value} " +
            "(available: ${viewModel.availableExtensions.value}, probed: ${viewModel.extensionsProbeDone.value})"
    )
    return BugReportSnapshot(
        appVersion = runCatching { AppVersion.display }.getOrDefault("unknown"),
        packageName = context.packageName,
        androidRelease = Build.VERSION.RELEASE ?: "unknown",
        sdkInt = Build.VERSION.SDK_INT,
        manufacturer = Build.MANUFACTURER ?: "unknown",
        model = Build.MODEL ?: "unknown",
        device = Build.DEVICE ?: "unknown",
        hardwareSummary = hwSummary,
        lensLines = lensLines,
        settingLines = settings
    )
}

fun formatBugReport(snapshot: BugReportSnapshot): String = buildString {
    appendLine("## Bug report (TerasFrame ${snapshot.appVersion})")
    appendLine()
    appendLine("- App: ${snapshot.appVersion} (${snapshot.packageName})")
    appendLine("- Android: ${snapshot.androidRelease} (SDK ${snapshot.sdkInt})")
    appendLine("- Device: ${snapshot.manufacturer} ${snapshot.model} (${snapshot.device})")
    appendLine("- Profile: ${snapshot.hardwareSummary}")
    appendLine("- Lenses:")
    snapshot.lensLines.forEach { appendLine("  - $it") }
    appendLine("- Settings:")
    snapshot.settingLines.forEach { appendLine("  - $it") }
    appendLine("- Contains no location data, identifiers or photo content.")
    appendLine()
    appendLine("Please paste this into a new issue at $ISSUE_TRACKER_URL")
    appendLine("and describe what you expected vs. what happened.")
}

fun copyBugReportToClipboard(context: Context, text: String): Boolean = runCatching {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("terasframe-bug-report", text))
    true
}.getOrDefault(false)
