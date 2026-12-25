package eu.indukto.zoombox

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * Policy for front-camera full-screen white flash:
 * - Rear camera: never uses screen flash
 * - flashMode == 1 (On): always fires on front camera
 * - flashMode == 2 (Off): never fires
 * - flashMode == 0 (Auto): fires when ambient light < 25 lux (or unknown in dark room)
 */
object ScreenFlashPolicy {
    private const val AUTO_LUX_THRESHOLD = 25f

    fun shouldUse(
        isFrontCamera: Boolean,
        flashMode: Int,
        ambientLux: Float?
    ): Boolean {
        if (!isFrontCamera) return false
        return when (flashMode) {
            1 -> true
            2 -> false
            else -> ambientLux != null && ambientLux < AUTO_LUX_THRESHOLD
        }
    }
}

@Composable
fun rememberAmbientLuxState(enabled: Boolean): State<Float?> {
    val context = LocalContext.current
    val state = remember { mutableStateOf<Float?>(null) }

    DisposableEffect(context, enabled) {
        if (!enabled) {
            state.value = null
            return@DisposableEffect onDispose {}
        }
        val sm = runCatching {
            context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        }.getOrNull()
        val lightSensor = runCatching {
            sm?.getDefaultSensor(Sensor.TYPE_LIGHT)
        }.getOrNull()
        if (sm == null || lightSensor == null) {
            state.value = null
            return@DisposableEffect onDispose {}
        }
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                event.values.firstOrNull()?.let { state.value = it }
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        runCatching { sm.registerListener(listener, lightSensor, SensorManager.SENSOR_DELAY_NORMAL) }
        onDispose { runCatching { sm.unregisterListener(listener) } }
    }
    return state
}

tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
