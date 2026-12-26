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

        // Prefer TYPE_GAME_ROTATION_VECTOR (pure Gyro + Accel, ZERO magnetometer jumps indoors/near metal)
        // for rock-solid AR-grade tracking stability like iOS CoreMotion; fall back to TYPE_ROTATION_VECTOR.
        val activeSensor = gameRotationSensor ?: rotationSensor ?: gravitySensor ?: accelSensor
        val sourceLabel = when (activeSensor) {
            gameRotationSensor -> "Game Gyro"
            rotationSensor -> "Gyro 3-Axis"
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
        var currentSnapDeg = 0
        var lastSnapDeg = 0
        var smoothMotion = 0f
        var steadySinceNs = 0L
        var lastSteadyState = true
        var smoothYawRate = 0f
        var smoothPitchRate = 0f
        var lastRateNs = 0L

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                runCatching {
                    val rawYaw: Float
                    val rawRoll: Float
                    val rawPitch: Float
                    var currentRot3x3: Rotation3x3? = null

                    val isRotVec = event.sensor.type == Sensor.TYPE_ROTATION_VECTOR ||
                        event.sensor.type == Sensor.TYPE_GAME_ROTATION_VECTOR

                    if (isRotVec && event.values.size >= 3) {
                        SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                        currentRot3x3 = Rotation3x3.fromArray(rotationMatrix)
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

                    // Full 360° orientation snapping (Portrait 0°, Landscape Left +90°, Landscape Right -90°, Upside-Down 180°)
                    // with hysteresis deadband so holding near ±45° does not jitter, and flat-lay guard (|pitch| > 70°).
                    val prevSnapDeg = currentSnapDeg
                    if (abs(rawPitch) <= 70f) {
                        if (!initialized) {
                            currentSnapDeg = when {
                                abs(rawRoll) <= 45f -> 0
                                rawRoll > 45f && rawRoll < 135f -> 90
                                rawRoll < -45f && rawRoll > -135f -> -90
                                else -> 180
                            }
                        } else {
                            currentSnapDeg = when {
                                rawRoll in -35f..35f -> 0
                                rawRoll in 55f..125f -> 90
                                rawRoll in -125f..-55f -> -90
                                abs(rawRoll) >= 145f -> 180
                                else -> currentSnapDeg
                            }
                        }
                    }

                    var relRoll = if (abs(rawPitch) > 70f) 0f else (rawRoll - currentSnapDeg)
                    while (relRoll > 180f) relRoll -= 360f
                    while (relRoll < -180f) relRoll += 360f
                    val clampedRoll = relRoll.coerceIn(-45f, 45f)

                    if (!initialized) {
                        smoothYaw = rawYaw
                        smoothPitch = rawPitch
                        smoothRoll = clampedRoll
                        initialized = true
                    } else {
                        var dyaw = rawYaw - smoothYaw
                        while (dyaw > 180f) dyaw -= 360f
                        while (dyaw < -180f) dyaw += 360f
                        val dpitchRaw = rawPitch - smoothPitch
                        // Adaptive 1-Euro style smoothing: ultra-steady when holding still (zero micro-jitter),
                        // crisp & responsive when panning/tilting fast (zero lag).
                        val angularSpeed = abs(dyaw) + abs(dpitchRaw)
                        val dynAlpha = when {
                            angularSpeed < 0.28f -> 0.26f
                            angularSpeed < 1.00f -> 0.48f
                            else -> 0.78f
                        }
                        smoothYaw += dyaw * dynAlpha
                        smoothPitch += dpitchRaw * dynAlpha
                        smoothRoll = if (currentSnapDeg != prevSnapDeg) {
                            clampedRoll
                        } else {
                            smoothRoll + (clampedRoll - smoothRoll) * dynAlpha
                        }
                    }

                    val nowNs = event.timestamp
                    var stepDyaw = smoothYaw - lastYaw
                    while (stepDyaw > 180f) stepDyaw -= 360f
                    while (stepDyaw < -180f) stepDyaw += 360f
                    val stepDpitch = smoothPitch - lastPitch
                    if (lastRateNs > 0L) {
                        val dtSec = ((nowNs - lastRateNs) / 1_000_000_000f).coerceIn(0.004f, 0.12f)
                        val instYawRate = (stepDyaw / dtSec).coerceIn(-120f, 120f)
                        val instPitchRate = (stepDpitch / dtSec).coerceIn(-120f, 120f)
                        smoothYawRate = smoothYawRate * 0.68f + instYawRate * 0.32f
                        smoothPitchRate = smoothPitchRate * 0.68f + instPitchRate * 0.32f
                    }
                    lastRateNs = nowNs
                    val instMotion = abs(stepDyaw) + abs(stepDpitch) + abs(smoothRoll - lastRoll)
                    smoothMotion = smoothMotion * 0.72f + instMotion * 0.28f
                    if (smoothMotion <= 0.55f) {
                        if (steadySinceNs == 0L) steadySinceNs = nowNs
                    } else if (smoothMotion >= 1.10f) {
                        steadySinceNs = 0L
                    }
                    val isSteadyNow = steadySinceNs > 0L && (nowNs - steadySinceNs) >= 380_000_000L
                    val shakeNorm = (smoothMotion / 2.2f).coerceIn(0f, 1f)

                    val snapChanged = currentSnapDeg != lastSnapDeg
                    val steadyChanged = isSteadyNow != lastSteadyState
                    val movedEnough = snapChanged || steadyChanged ||
                        abs(smoothYaw - lastYaw) >= 0.06f ||
                        abs(smoothPitch - lastPitch) >= 0.06f ||
                        abs(smoothRoll - lastRoll) >= 0.14f
                    if (lastEmitNs == 0L || snapChanged || steadyChanged || (nowNs - lastEmitNs >= 8_000_000L && movedEnough)) {
                        lastEmitNs = nowNs
                        lastYaw = smoothYaw
                        lastPitch = smoothPitch
                        lastRoll = smoothRoll
                        lastSnapDeg = currentSnapDeg
                        lastSteadyState = isSteadyNow
                        val isLevel = abs(smoothRoll) <= 1.8f
                        state.value = LevelState(
                            yawDegrees = smoothYaw,
                            rollDegrees = smoothRoll,
                            pitchDegrees = smoothPitch,
                            isLevel = isLevel,
                            hasSensor = true,
                            sensorSource = sourceLabel,
                            orientationSnapDeg = currentSnapDeg,
                            isHandSteady = isSteadyNow,
                            shakeLevel = shakeNorm,
                            yawRateDegPerSec = smoothYawRate,
                            pitchRateDegPerSec = smoothPitchRate,
                            rotationMatrix = currentRot3x3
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
