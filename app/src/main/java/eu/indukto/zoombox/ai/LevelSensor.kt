package eu.indukto.zoombox.ai

import android.content.Context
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
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.sqrt

/**
 * Multi-tier resilient 3-axis orientation sensor for horizon leveler & interactive square guide:
 * - Tier 1: TYPE_ROTATION_VECTOR (full gyro + accel + magnetometer)
 * - Tier 2: TYPE_GAME_ROTATION_VECTOR (gyro + accel, for phones without magnetometer)
 * - Tier 3: TYPE_GRAVITY / TYPE_ACCELEROMETER (for budget phones without gyroscope)
 * - Tier 4: Graceful `hasSensor = false` so UI shows manual "Lock Now" fallback
 */
@Composable
fun rememberLevelState(enabled: Boolean = true): State<LevelState> {
    val context = LocalContext.current
    val state = remember { mutableStateOf(LevelState()) }

    DisposableEffect(context, enabled) {
        if (!enabled) {
            state.value = LevelState()
            return@DisposableEffect onDispose {}
        }

        val sensorManager = runCatching {
            context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        }.getOrNull()

        val rotationSensor = runCatching {
            sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        }.getOrNull()
        val gameRotationSensor = runCatching {
            sensorManager?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
        }.getOrNull()
        val gravitySensor = runCatching {
            sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
        }.getOrNull()
        val accelSensor = runCatching {
            sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        }.getOrNull()

        val activeSensor = rotationSensor ?: gameRotationSensor ?: gravitySensor ?: accelSensor
        val sourceLabel = when (activeSensor) {
            rotationSensor -> "Gyro 3-Axis"
            gameRotationSensor -> "Game Gyro"
            gravitySensor -> "Gravity"
            accelSensor -> "Accel"
            else -> "Manual"
        }

        if (sensorManager == null || activeSensor == null) {
            state.value = LevelState(hasSensor = false, sensorSource = "Manual")
            return@DisposableEffect onDispose {}
        }

        val rotationMatrix = FloatArray(9)
        var smoothYaw = 0f
        var smoothRoll = 0f
        var smoothPitch = 0f
        var initialized = false
        var lastEmitNs = 0L
        var lastYaw = 0f
        var lastPitch = 0f
        var lastRoll = 0f
        val alpha = 0.22f

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                runCatching {
                    val rawYaw: Float
                    val rawRoll: Float
                    val rawPitch: Float

                    val isRotVec = event.sensor.type == Sensor.TYPE_ROTATION_VECTOR ||
                        event.sensor.type == Sensor.TYPE_GAME_ROTATION_VECTOR

                    if (isRotVec && event.values.size >= 3) {
                        SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                        // Direct 3D vector math from rotationMatrix (device -> world ENU):
                        // Eliminates AOSP remapCoordinateSystem ±180° roll flips & gimbal lock completely!
                        // Back camera forward vector = -Z_dev = (-R[2], -R[5], -R[8])
                        val fx = -rotationMatrix[2]
                        val fy = -rotationMatrix[5]
                        val fz = -rotationMatrix[8].coerceIn(-1f, 1f)
                        // yaw: + = turn RIGHT (clockwise), - = turn LEFT (counter-clockwise)
                        rawYaw = Math.toDegrees(atan2(fx.toDouble(), fy.toDouble())).toFloat()
                        // pitch: + = tilt camera UP, - = tilt camera DOWN
                        rawPitch = Math.toDegrees(asin(fz.toDouble())).toFloat()
                        // roll: World Up in device coords is (R[6], R[7], R[8]); 0° when phone upright at any pitch!
                        // Flat-lay / overhead guard: when pointing straight down/up (|pitch| > 70°), suppress gimbal roll spin.
                        rawRoll = if (abs(rawPitch) > 70f) 0f else {
                            Math.toDegrees(atan2(rotationMatrix[6].toDouble(), rotationMatrix[7].toDouble())).toFloat()
                        }
                    } else if (event.values.size >= 3) {
                        val ax = event.values[0]
                        val ay = event.values[1]
                        val az = event.values[2]
                        val norm = sqrt(ax * ax + ay * ay + az * az).coerceAtLeast(0.001f)
                        val nx = ax / norm
                        val ny = ay / norm
                        val nz = az / norm
                        rawYaw = 0f
                        rawPitch = Math.toDegrees(atan2(-nz.toDouble(), sqrt((nx * nx + ny * ny).toDouble()))).toFloat()
                        rawRoll = if (abs(rawPitch) > 70f) 0f else {
                            Math.toDegrees(atan2(nx.toDouble(), ny.toDouble())).toFloat()
                        }
                    } else {
                        return
                    }

                    if (rawYaw.isNaN() || rawPitch.isNaN() || rawRoll.isNaN()) return

                    val clampedRoll = rawRoll.coerceIn(-45f, 45f)
                    if (!initialized) {
                        smoothYaw = rawYaw
                        smoothPitch = rawPitch
                        smoothRoll = clampedRoll
                        initialized = true
                    } else {
                        var dyaw = rawYaw - smoothYaw
                        while (dyaw > 180f) dyaw -= 360f
                        while (dyaw < -180f) dyaw += 360f
                        smoothYaw += dyaw * alpha
                        smoothPitch += (rawPitch - smoothPitch) * alpha
                        smoothRoll += (clampedRoll - smoothRoll) * alpha
                    }

                    val nowNs = event.timestamp
                    val movedEnough = abs(smoothYaw - lastYaw) >= 0.55f ||
                        abs(smoothPitch - lastPitch) >= 0.55f ||
                        abs(smoothRoll - lastRoll) >= 0.65f
                    if (lastEmitNs == 0L || (nowNs - lastEmitNs >= 32_000_000L && movedEnough)) {
                        lastEmitNs = nowNs
                        lastYaw = smoothYaw
                        lastPitch = smoothPitch
                        lastRoll = smoothRoll
                        val isLevel = abs(smoothRoll) <= 1.8f
                        state.value = LevelState(
                            yawDegrees = smoothYaw,
                            rollDegrees = smoothRoll,
                            pitchDegrees = smoothPitch,
                            isLevel = isLevel,
                            hasSensor = true,
                            sensorSource = sourceLabel
                        )
                    }
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        val registered = runCatching {
            sensorManager.registerListener(listener, activeSensor, SensorManager.SENSOR_DELAY_GAME)
        }.getOrDefault(false)

        if (!registered) {
            state.value = LevelState(hasSensor = false, sensorSource = "Manual")
            return@DisposableEffect onDispose {}
        }

        onDispose {
            runCatching { sensorManager.unregisterListener(listener) }
        }
    }

    return state
}
