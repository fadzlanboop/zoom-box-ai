@file:Suppress("unused", "UnusedImports")

package eu.indukto.zoombox

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import eu.indukto.zoombox.ai.AutoFilterMode
import eu.indukto.zoombox.color.profileId
import eu.indukto.zoombox.ui.theme.UiStyle
import eu.indukto.zoombox.zoom.AspectRatio
import eu.indukto.zoombox.zoom.CaptureExtension
import eu.indukto.zoombox.zoom.LensRole
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.Locale

private val Context.settingsDataStore by preferencesDataStore("camera_settings")

/**
 * Saved resolution of JPEG captures. Each value carries the matching
 * `inSampleSize` to feed into `BitmapFactory.Options` on the full-decode
 * path in `processAndSavePhoto` (and into `BitmapRegionDecoder.decodeRegion`
 * on the crop path):
 *
 *  - [FULL] (inSampleSize = 1)            — full sensor resolution, ~3-4 s
 *                                            capture
 *  - [THREE_MEGAPIXEL] (inSampleSize = 2) — halved each axis (~3 MP),
 *                                            ~1 s capture, plenty for the
 *                                            retro filter aesthetic
 *  - [VINTAGE_DIGICAM] (inSampleSize = 4) — quartered each axis (~0.8 MP),
 *                                            soft old-digicam look,
 *                                            instant save
 *
 * When the cropped area is below 90 % of full-frame, the region decoder
 * scales the cropped rect by the same inSampleSize, so this preference
 * affects both paths.
 */
enum class OutputResolution(val inSampleSize: Int) {
    FULL(1),
    THREE_MEGAPIXEL(2),
    VINTAGE_DIGICAM(4);

    companion object {
        /** Parse a stored enum name with a safe fallback to the default (3 MP). */
        fun fromKey(key: String?): OutputResolution =
            key?.let { name -> runCatching { valueOf(name) }.getOrNull() }
                ?: FULL
    }
}

class UserPreferencesRepository(
    context: Context,
    // Injectable so a JVM test can own a private store. The production path
    // still defaults to the process-wide `camera_settings` delegate.
    private val dataStore: DataStore<Preferences> = context.settingsDataStore
) {

    companion object {
        /**
         * The look the user last picked, stored as a [CameraProfileRegistry]
         * look id (`"warm_portrait"`) rather than a [FilmPreset] enum name
         * (`"WARM_PORTRAIT"`). The DataStore key string itself is unchanged,
         * so existing installs keep their selection; [resolveLookId] translates
         * the legacy enum names written before the registry-driven picker.
         *
         * An id that no longer resolves is preserved verbatim instead of being
         * rewritten to the default: a look whose asset fails to load on one
         * launch must not silently erase the user's choice.
         *
         * The default is the neutral pass-through look. A new install opens
         * ungraded, so the first photo is exactly what the sensor saw and
         * every film look is a deliberate pick rather than the starting point.
         * Only a missing value lands here — an existing selection is never
         * rewritten to it.
         */
        val DEFAULT_LOOK_ID: String = FilmPreset.NORMAL.profileId

        /**
         * Upper bound for the legacy Film-Style scroll index. The grid picker
         * that replaced the old LazyRow no longer reads this, so the clamp is
         * a fixed sanity bound rather than the size of a particular catalog.
         */
        private const val MAX_LEGACY_SCROLL_INDEX = 63

        /** Maps a persisted value (look id or legacy enum name) to a look id. */
        fun resolveLookId(stored: String?): String {
            val raw = stored?.trim().orEmpty()
            if (raw.isEmpty()) return DEFAULT_LOOK_ID
            // Legacy installs stored the enum name. Exact match first so a
            // future enum/asset id collision can't be resolved the wrong way.
            FilmPreset.entries.firstOrNull { it.name == raw }?.let { return it.profileId }
            // Locale-explicit so a Turkish default locale can never turn
            // `I` into `ı` and lose the persisted selection.
            return raw.lowercase(Locale.ROOT)
        }

        private val RAW_MODE = booleanPreferencesKey("raw_mode")
        private val ASPECT_RATIO = stringPreferencesKey("aspect_ratio")
        private val ACTIVE_LOOK = stringPreferencesKey("active_preset")
        private val FLASH_MODE = intPreferencesKey("flash_mode")
        private val SHOW_GRID_LINES = booleanPreferencesKey("show_grid_lines")
        private val SHUTTER_SOUND = booleanPreferencesKey("shutter_sound")
        private val GALLERY_FRAME = booleanPreferencesKey("gallery_frame")
        private val SELF_TIMER_MODE = intPreferencesKey("self_timer_mode")
        private val DOUBLE_EXPOSURE = booleanPreferencesKey("double_exposure")
        private val IS_FRONT_CAMERA = booleanPreferencesKey("is_front_camera")
        private val ACTIVE_EXTENSION = stringPreferencesKey("active_extension")
        private val SELECTED_LENS_ROLE = stringPreferencesKey("selected_lens_role")
        // Preserves the LazyRow's horizontal scroll position inside the
        // "Film Style" bottom-sheet picker across sessions. Without these
        // two keys the picker always resets to the leftmost preset when
        // the sheet is re-opened, even though the active preset itself is
        // already persisted — so the user's *browse* progress is lost
        // even when their *selection* isn't.
        private val FILM_STYLE_SCROLL_INDEX = intPreferencesKey("film_style_scroll_index")
        private val FILM_STYLE_SCROLL_OFFSET = intPreferencesKey("film_style_scroll_offset")
        private val OUTPUT_RESOLUTION = stringPreferencesKey("output_resolution")
        // Chrome style for the camera controls: liquid glass (default) or flat
        // Material 3 surfaces. Stored by enum name; unknown values fall back.
        private val UI_STYLE = stringPreferencesKey("ui_style")
        // File names the user starred in the gallery. Stored by name (not
        // absolute path) so favorites survive reinstalls the same way the
        // public MediaStore mirror does.
        private val FAVORITE_PHOTOS = stringSetPreferencesKey("favorite_photos")
        private val DEFAULTS_V342_APPLIED = booleanPreferencesKey("defaults_v342_applied")
        private val AI_HDR_ENABLED = booleanPreferencesKey("ai_hdr_enabled")
        private val MIRROR_FRONT_CAMERA = booleanPreferencesKey("mirror_front_camera")
        private val PREVIEW_60FPS_ENABLED = booleanPreferencesKey("preview_60fps_enabled")
        private val HARDWARE_HQ_ISP_ENABLED = booleanPreferencesKey("hardware_hq_isp_enabled")
        private val POLAROID_FRAME_STYLE = stringPreferencesKey("polaroid_frame_style")
        private val AUTO_FILTER_MODE = stringPreferencesKey("auto_filter_mode")
        private val AUTO_SWITCH_TELEPHOTO = booleanPreferencesKey("auto_switch_telephoto")
        private val AI_BEST_SHOT_ENABLED = booleanPreferencesKey("ai_best_shot_enabled")
        val NIGHT_HDR_FUSION_ENABLED = booleanPreferencesKey("night_hdr_fusion_enabled")
    }

    data class Settings(
        val rawModeEnabled: Boolean = false,
        val aspectRatio: AspectRatio = AspectRatio.DEFAULT,
        /** Active look id — see [ACTIVE_LOOK]. */
        val activeLookId: String = DEFAULT_LOOK_ID,
        val flashMode: Int = 2,
        val showGridLines: Boolean = true,
        /** Shutter sound off by default for quiet street/AI framing. */
        val shutterSoundEnabled: Boolean = false,
        val showGalleryFrame: Boolean = true,
        val selfTimerMode: Int = 0,
        val doubleExposureActive: Boolean = false,
        val aiHdrEnabled: Boolean = true,
        val mirrorFrontCamera: Boolean = true,
        val preview60FpsEnabled: Boolean = false,
        val hardwareHqIspEnabled: Boolean = true,
        val isFrontCamera: Boolean = false,
        val activeExtension: CaptureExtension = CaptureExtension.NONE,
        val selectedLensRole: LensRole = LensRole.PRIMARY,
        val filmStyleScrollIndex: Int = 0,
        val filmStyleScrollOffset: Int = 0,
        val outputResolution: OutputResolution = OutputResolution.FULL,
        val uiStyle: UiStyle = UiStyle.GLASS,
        val favoritePhotoNames: Set<String> = emptySet(),
        val polaroidFrameStyle: PolaroidFrameStyle = PolaroidFrameStyle.CLASSIC_CREAM,
        val autoFilterMode: AutoFilterMode = AutoFilterMode.AI_ONLY,
        val autoSwitchTelephoto: Boolean = true,
        val aiBestShotEnabled: Boolean = true,
        val nightHdrFusionEnabled: Boolean = true
    )

    val settingsFlow: Flow<Settings> = dataStore.data.map { prefs ->
        Settings(
            rawModeEnabled = prefs[RAW_MODE] ?: false,
            aspectRatio = prefs[ASPECT_RATIO]?.let { name ->
                try { AspectRatio.valueOf(name) } catch (_: Exception) { AspectRatio.DEFAULT }
            } ?: AspectRatio.DEFAULT,
            activeLookId = resolveLookId(prefs[ACTIVE_LOOK]),
            flashMode = prefs[FLASH_MODE] ?: 2,
            showGridLines = prefs[SHOW_GRID_LINES] ?: true,
            shutterSoundEnabled = prefs[SHUTTER_SOUND] ?: false,
            showGalleryFrame = prefs[GALLERY_FRAME] ?: true,
            selfTimerMode = prefs[SELF_TIMER_MODE] ?: 0,
            doubleExposureActive = prefs[DOUBLE_EXPOSURE] ?: false,
            aiHdrEnabled = prefs[AI_HDR_ENABLED] ?: true,
            mirrorFrontCamera = prefs[MIRROR_FRONT_CAMERA] ?: true,
            preview60FpsEnabled = prefs[PREVIEW_60FPS_ENABLED] ?: false,
            hardwareHqIspEnabled = prefs[HARDWARE_HQ_ISP_ENABLED] ?: true,
            isFrontCamera = prefs[IS_FRONT_CAMERA] ?: false,
            activeExtension = prefs[ACTIVE_EXTENSION]?.let { name ->
                try { CaptureExtension.valueOf(name) } catch (_: Exception) { CaptureExtension.NONE }
            } ?: CaptureExtension.NONE,
            selectedLensRole = prefs[SELECTED_LENS_ROLE]?.let { name ->
                try { LensRole.valueOf(name) } catch (_: Exception) { LensRole.PRIMARY }
            } ?: LensRole.PRIMARY,
            // Clamp to a sane non-negative index so a previously persisted
            // out-of-range index (saved before a preset was added/removed)
            // can't be handed back to the picker. The grid picker that
            // replaced the LazyRow ignores this entirely; it is kept so the
            // persisted keys stay readable.
            filmStyleScrollIndex = (prefs[FILM_STYLE_SCROLL_INDEX] ?: 0)
                .coerceIn(0, MAX_LEGACY_SCROLL_INDEX),
            filmStyleScrollOffset = prefs[FILM_STYLE_SCROLL_OFFSET] ?: 0,
            outputResolution = OutputResolution.fromKey(prefs[OUTPUT_RESOLUTION]),
            uiStyle = UiStyle.fromKey(prefs[UI_STYLE]),
            favoritePhotoNames = prefs[FAVORITE_PHOTOS] ?: emptySet(),
            polaroidFrameStyle = PolaroidFrameStyle.fromKey(prefs[POLAROID_FRAME_STYLE]),
            autoFilterMode = AutoFilterMode.fromKey(prefs[AUTO_FILTER_MODE]),
            autoSwitchTelephoto = prefs[AUTO_SWITCH_TELEPHOTO] ?: true,
            aiBestShotEnabled = prefs[AI_BEST_SHOT_ENABLED] ?: true,
            nightHdrFusionEnabled = prefs[NIGHT_HDR_FUSION_ENABLED] ?: true
        )
    }

    suspend fun saveRawMode(enabled: Boolean) {
        dataStore.edit { it[RAW_MODE] = enabled }
    }

    suspend fun saveAspectRatio(ratio: AspectRatio) {
        dataStore.edit { it[ASPECT_RATIO] = ratio.name }
    }

    suspend fun saveActiveLookId(lookId: String) {
        dataStore.edit { it[ACTIVE_LOOK] = lookId }
    }

    suspend fun saveFlashMode(mode: Int) {
        dataStore.edit { it[FLASH_MODE] = mode }
    }

    suspend fun saveShowGridLines(enabled: Boolean) {
        dataStore.edit { it[SHOW_GRID_LINES] = enabled }
    }

    suspend fun saveShutterSound(enabled: Boolean) {
        dataStore.edit { it[SHUTTER_SOUND] = enabled }
    }

    suspend fun saveGalleryFrame(enabled: Boolean) {
        dataStore.edit { it[GALLERY_FRAME] = enabled }
    }

    suspend fun saveSelfTimerMode(mode: Int) {
        dataStore.edit { it[SELF_TIMER_MODE] = mode }
    }

    suspend fun saveDoubleExposure(enabled: Boolean) {
        dataStore.edit { it[DOUBLE_EXPOSURE] = enabled }
    }

    suspend fun saveIsFrontCamera(isFront: Boolean) {
        dataStore.edit { it[IS_FRONT_CAMERA] = isFront }
    }

    suspend fun saveActiveExtension(ext: CaptureExtension) {
        dataStore.edit { it[ACTIVE_EXTENSION] = ext.name }
    }

    suspend fun saveSelectedLensRole(role: LensRole) {
        dataStore.edit { it[SELECTED_LENS_ROLE] = role.name }
    }

    /**
     * Persist the LazyRow scroll position of the "Film Style" picker so the
     * browse position survives both closing the bottom sheet and fully
     * relaunching the app. Negative offsets (which can come from edge-case
     * overscroll on some OEMs) are clamped to 0 so the next session starts
     * at the saved item without artefacts.
     */
    suspend fun saveFilmStyleScrollPosition(index: Int, offset: Int) {
        dataStore.edit {
            it[FILM_STYLE_SCROLL_INDEX] = index.coerceAtLeast(0)
            it[FILM_STYLE_SCROLL_OFFSET] = offset.coerceAtLeast(0)
        }
    }

    suspend fun saveOutputResolution(resolution: OutputResolution) {
        dataStore.edit { it[OUTPUT_RESOLUTION] = resolution.name }
    }

    suspend fun saveUiStyle(style: UiStyle) {
        dataStore.edit { it[UI_STYLE] = style.name }
    }


    /**
     * One-time preset migration for both fresh installs and APK updates (v3.4.2):
     * Glass UI, Full resolution, 4:3, RAW off, Double Exposure off, Grid on,
     * Shutter Sound off, Timer off, Flash off, Photo Frame on.
     */
    suspend fun applyV342DefaultsIfNeeded() {
        dataStore.edit { prefs ->
            if (prefs[DEFAULTS_V342_APPLIED] != true) {
                prefs[UI_STYLE] = UiStyle.GLASS.name
                prefs[RAW_MODE] = false
                prefs[OUTPUT_RESOLUTION] = OutputResolution.FULL.name
                prefs[ASPECT_RATIO] = AspectRatio.DEFAULT.name
                prefs[DOUBLE_EXPOSURE] = false
                prefs[SHOW_GRID_LINES] = true
                prefs[SHUTTER_SOUND] = false
                prefs[SELF_TIMER_MODE] = 0
                prefs[FLASH_MODE] = 2
                prefs[GALLERY_FRAME] = true
                prefs[AI_HDR_ENABLED] = true
                prefs[DEFAULTS_V342_APPLIED] = true
            }
        }
    }

    suspend fun saveAiHdrEnabled(enabled: Boolean) {
        dataStore.edit { it[AI_HDR_ENABLED] = enabled }
    }

    suspend fun saveMirrorFrontCamera(enabled: Boolean) {
        dataStore.edit { it[MIRROR_FRONT_CAMERA] = enabled }
    }

    suspend fun savePreview60FpsEnabled(enabled: Boolean) {
        dataStore.edit { it[PREVIEW_60FPS_ENABLED] = enabled }
    }

    suspend fun saveHardwareHqIspEnabled(enabled: Boolean) {
        dataStore.edit { it[HARDWARE_HQ_ISP_ENABLED] = enabled }
    }

    suspend fun saveFavoritePhotoNames(names: Set<String>) {
        dataStore.edit { it[FAVORITE_PHOTOS] = names }
    }

    suspend fun savePolaroidFrameStyle(style: PolaroidFrameStyle) {
        dataStore.edit { it[POLAROID_FRAME_STYLE] = style.name }
    }

    suspend fun saveAutoFilterMode(mode: AutoFilterMode) {
        dataStore.edit { it[AUTO_FILTER_MODE] = mode.name }
    }

    suspend fun saveAutoSwitchTelephoto(enabled: Boolean) {
        dataStore.edit { it[AUTO_SWITCH_TELEPHOTO] = enabled }
    }

    suspend fun saveAiBestShotEnabled(enabled: Boolean) {
        dataStore.edit { it[AI_BEST_SHOT_ENABLED] = enabled }
    }

    suspend fun saveNightHdrFusionEnabled(enabled: Boolean) {
        dataStore.edit { it[NIGHT_HDR_FUSION_ENABLED] = enabled }
    }
}

