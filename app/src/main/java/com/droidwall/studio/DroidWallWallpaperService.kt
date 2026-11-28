package com.droidwall.studio

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.LinearGradient
import android.graphics.Shader
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import android.service.wallpaper.WallpaperService
import android.view.MotionEvent
import android.view.SurfaceHolder
import org.json.JSONObject
import kotlin.math.*
import kotlin.random.Random

class DroidWallWallpaperService : WallpaperService() {
    // Shared particle model belongs to the service class, not the inner engine.
    private data class Dot(var x: Float, var y: Float, var r: Float, var vx: Float, var vy: Float)

    override fun onCreateEngine(): Engine = WallpaperEngine()

    inner class WallpaperEngine : Engine() {
        private val handler = Handler(Looper.getMainLooper())
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val sensorManager = getSystemService(SENSOR_SERVICE) as SensorManager
        private val rotationSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        private var visibleNow = false
        private var t = 0.0
        private var tiltX = 0f
        private var tiltY = 0f
        private var homeX = 0f
        private var touchX = -10000f
        private var touchY = -10000f
        private var touchTime = -10.0
        private var cachedMediaPath: String? = null
        private var cachedMediaBitmap: Bitmap? = null
        private var drops = FloatArray(180) { Random.nextFloat() * 100f }
        private val dots = MutableList(220) {
            Dot(Random.nextFloat(), Random.nextFloat(), Random.nextFloat() * 2.2f + 0.7f,
                (Random.nextFloat() - .5f) * .0008f, (Random.nextFloat() - .5f) * .0008f)
        }
        private val sensorListener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                if (event.sensor.type == Sensor.TYPE_ROTATION_VECTOR) {
                    val matrix = FloatArray(9)
                    SensorManager.getRotationMatrixFromVector(matrix, event.values)
                    val orientation = FloatArray(3)
                    SensorManager.getOrientation(matrix, orientation)
                    tiltX = (-orientation[2] / 0.55f).coerceIn(-1f, 1f)
                    tiltY = (orientation[1] / 0.55f).coerceIn(-1f, 1f)
                }
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }
        private val frame = object : Runnable {
            override fun run() {
                drawFrame()
                if (visibleNow) handler.postDelayed(this, frameDelay())
            }
        }

        init { setTouchEventsEnabled(true) }

        private fun design(): JSONObject = getSharedPreferences("wallpaper", MODE_PRIVATE)
            .getString("design", "{}")?.let { JSONObject(it) } ?: JSONObject()
        private fun frameDelay(): Long = 1000L / design().optInt("fpsCap", 30).coerceIn(15, 60)

        override fun onVisibilityChanged(visible: Boolean) {
            visibleNow = visible
            handler.removeCallbacks(frame)
            if (visible) {
                rotationSensor?.let { sensorManager.registerListener(sensorListener, it, SensorManager.SENSOR_DELAY_GAME) }
                handler.post(frame)
            } else sensorManager.unregisterListener(sensorListener)
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            drawFrame()
        }

        override fun onDestroy() {
            handler.removeCallbacks(frame)
            sensorManager.unregisterListener(sensorListener)
            cachedMediaBitmap?.recycle()
            cachedMediaBitmap = null
            super.onDestroy()
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            visibleNow = false
            handler.removeCallbacks(frame)
            sensorManager.unregisterListener(sensorListener)
            super.onSurfaceDestroyed(holder)
        }

        override fun onOffsetsChanged(xOffset: Float, yOffset: Float, xOffsetStep: Float, yOffsetStep: Float, xPixelOffset: Int, yPixelOffset: Int) {
            homeX = (xOffset - 0.5f) * 2f
        }

        override fun onTouchEvent(event: MotionEvent) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    touchX = event.x
                    touchY = event.y
                    touchTime = t
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    touchX = event.x
                    touchY = event.y
                    touchTime = t
                }
            }
            super.onTouchEvent(event)
        }

        private fun drawFrame() {
            var canvas: Canvas? = null
            try {
                canvas = surfaceHolder.lockCanvas() ?: return
                val w = canvas.width.toFloat()
                val h = canvas.height.toFloat()
                val d = design()
                val preset = d.optString("preset", "cyber_grid")
                val primary = parseColor(d.optString("primaryColor", "#06b6d4"), "#06b6d4")
                val secondary = parseColor(d.optString("secondaryColor", "#d946ef"), "#d946ef")
                val bg = parseColor(d.optString("bgColor", "#090514"), "#090514")
                val speed = d.optDouble("speed", 1.2).toFloat().coerceIn(.1f, 3f)
                val density = d.optInt("density", 65).coerceIn(10, 100) / 100f
                val parallax = d.optInt("parallaxDepth", 25).coerceIn(0, 60)
                val px = (tiltX * parallax + homeX * 18f)
                val py = tiltY * parallax
                canvas.drawColor(bg)
                when (preset) {
                    "custom_media" -> drawCustomImage(canvas, w, h, d.optString("mediaPath", ""))
                    "matrix_rain" -> drawMatrix(canvas, w, h, primary, d, speed, density, px)
                    "liquid_aurora" -> drawAurora(canvas, w, h, primary, secondary, px, py)
                    "cosmic_nebula" -> drawCosmos(canvas, w, h, primary, secondary, density, px, py, d.optString("touchMode", "ripple"))
                    else -> drawCyber(canvas, w, h, primary, secondary, bg, density, px, py)
                }
                drawTouch(canvas, w, h, primary, secondary, d.optString("touchMode", "ripple"))
                t += 0.035 * speed
            } catch (_: Exception) {
            } finally {
                if (canvas != null) surfaceHolder.unlockCanvasAndPost(canvas)
            }
        }

        private fun parseColor(value: String, fallback: String): Int =
            try { Color.parseColor(value) } catch (_: Exception) { Color.parseColor(fallback) }


        private fun drawCustomImage(c: Canvas, w: Float, h: Float, path: String) {
            if (path.isBlank()) {
                // No saved image is available: keep a clear, intentional fallback.
                drawCyber(c, w, h, Color.CYAN, Color.MAGENTA, Color.BLACK, 0.65f, 0f, 0f)
                return
            }
            if (cachedMediaPath != path || cachedMediaBitmap == null || cachedMediaBitmap?.isRecycled == true) {
                cachedMediaBitmap?.recycle()
                cachedMediaBitmap = try { BitmapFactory.decodeFile(path) } catch (_: Exception) { null }
                cachedMediaPath = path
            }
            val bitmap = cachedMediaBitmap
            if (bitmap == null || bitmap.isRecycled) {
                drawCyber(c, w, h, Color.CYAN, Color.MAGENTA, Color.BLACK, 0.65f, 0f, 0f)
                return
            }
            val scale = max(w / bitmap.width, h / bitmap.height)
            val drawW = bitmap.width * scale
            val drawH = bitmap.height * scale
            val left = (w - drawW) * 0.5f
            val top = (h - drawH) * 0.5f
            val save = c.save()
            c.translate(left, top)
            c.scale(scale, scale)
            paint.alpha = 255
            c.drawBitmap(bitmap, 0f, 0f, paint)
            c.restoreToCount(save)
        }

        private fun drawMatrix(c: Canvas, w: Float, h: Float, primary: Int, d: JSONObject, speed: Float, density: Float, px: Float) {
            val glyphs = d.optString("matrixGlyphs", "0123456789ABCDEF").ifEmpty { "01" }
            val step = 18f
            val cols = (w / step).toInt().coerceAtMost(drops.size)
            paint.typeface = android.graphics.Typeface.MONOSPACE
            paint.textSize = 18f
            for (i in 0 until cols) {
                val x = i * step + px * .25f
                val y = drops[i] * step
                paint.color = Color.argb((190 * density).toInt().coerceAtLeast(50), Color.red(primary), Color.green(primary), Color.blue(primary))
                c.drawText(glyphs[(i + (t.toInt())) % glyphs.length].toString(), x, y, paint)
                paint.color = Color.WHITE
                c.drawText(glyphs[(i * 7 + t.toInt()) % glyphs.length].toString(), x, y - step, paint)
                drops[i] += .45f * speed
                if (drops[i] * step > h && Random.nextFloat() > .94f) drops[i] = 0f
            }
        }

        private fun drawAurora(c: Canvas, w: Float, h: Float, a: Int, b: Int, px: Float, py: Float) {
            for (i in 0..7) {
                val x = w * (.10f + i * .115f) + sin(t + i * .8).toFloat() * w * .10f + px
                val y = h * (.18f + (i % 4) * .20f) + cos(t * .7 + i).toFloat() * h * .07f + py
                val radius = w * .48f
                paint.shader = RadialGradient(x, y, radius,
                    intArrayOf(if (i % 2 == 0) withAlpha(a, 115) else withAlpha(b, 115), Color.TRANSPARENT),
                    null, Shader.TileMode.CLAMP)
                c.drawCircle(x, y, radius, paint)
            }
            paint.shader = null
        }

        private fun drawCosmos(c: Canvas, w: Float, h: Float, a: Int, b: Int, density: Float, px: Float, py: Float, mode: String) {
            val count = (dots.size * density).toInt().coerceAtLeast(20)
            for (i in 0 until count) {
                val p = dots[i]
                var x = (p.x + px / w + sin(t + p.y * 8).toFloat() * .012f + 1f) % 1f * w
                var y = (p.y + py / h + cos(t * .6 + p.x * 7).toFloat() * .008f + 1f) % 1f * h
                val dx = x - touchX
                val dy = y - touchY
                val dist = sqrt(dx * dx + dy * dy)
                if (touchTime >= 0 && t - touchTime < 2.0 && dist < 180f) {
                    when (mode) {
                        "repel" -> { x += dx / (dist + 1f) * 24f; y += dy / (dist + 1f) * 24f }
                        "attract" -> { x -= dx / (dist + 1f) * 20f; y -= dy / (dist + 1f) * 20f }
                    }
                }
                paint.color = if (i % 5 == 0) b else a
                paint.alpha = (150 + 105 * abs(sin(t * 2 + i))).toInt().coerceIn(45, 255)
                c.drawCircle(x, y, p.r * (if (i % 9 == 0) 1.5f else 1f), paint)
                if (i % 3 == 0 && i + 1 < count) {
                    val q = dots[i + 1]
                    val qx = q.x * w + px
                    val qy = q.y * h + py
                    if (hypot(qx - x, qy - y) < min(w, h) * .18f) {
                        paint.color = withAlpha(a, 55)
                        paint.strokeWidth = .7f
                        c.drawLine(x, y, qx, qy, paint)
                    }
                }
            }
            paint.alpha = 255
        }

        private fun drawCyber(c: Canvas, w: Float, h: Float, a: Int, b: Int, bg: Int, density: Float, px: Float, py: Float) {
            val horizon = h * .44f + py * .35f
            paint.shader = LinearGradient(0f, 0f, 0f, horizon, bg, withAlpha(b, 105), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, horizon, paint)
            paint.shader = null
            val sunR = min(w, h) * .21f
            val sunX = w * .5f + px * .5f
            val sunY = horizon - sunR * .35f
            paint.shader = LinearGradient(0f, sunY - sunR, 0f, sunY + sunR, a, b, Shader.TileMode.CLAMP)
            c.drawCircle(sunX, sunY, sunR, paint)
            paint.shader = null
            paint.color = bg
            for (i in 0..5) c.drawRect(sunX - sunR, sunY + i * sunR * .16f, sunX + sunR, sunY + i * sunR * .16f + 1.5f + i * .9f, paint)
            paint.color = withAlpha(a, 190)
            paint.strokeWidth = 1.2f
            val cols = (8 + density * 12).toInt()
            val vanishX = w * .5f + px
            for (i in -cols..cols) c.drawLine(vanishX, horizon, vanishX + i * (w / (cols * .45f)), h, paint)
            for (i in 0..18) {
                val f = ((i / 18f + (t.toFloat() % 1f)) % 1f)
                val y = horizon + f * f * (h - horizon)
                paint.color = withAlpha(b, (80 + f * 140).toInt())
                c.drawLine(0f, y, w, y, paint)
            }
        }

        private fun drawTouch(c: Canvas, w: Float, h: Float, a: Int, b: Int, mode: String) {
            val age = (t - touchTime).toFloat()
            if (touchX < 0 || age < 0 || age > 1.6f || mode == "none") return
            when (mode) {
                "ripple" -> {
                    val radius = age * min(w, h) * .55f
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = 3f * (1f - age / 1.6f).coerceAtLeast(.2f)
                    paint.color = withAlpha(a, (220 * (1f - age / 1.6f)).toInt().coerceIn(0, 220))
                    c.drawCircle(touchX, touchY, radius, paint)
                    c.drawCircle(touchX, touchY, radius * .65f, paint)
                    paint.style = Paint.Style.FILL
                }
                "sparkle" -> {
                    paint.color = b
                    for (i in 0..11) {
                        val ang = i * PI / 6
                        val r = age * 100f + (i % 3) * 8
                        c.drawCircle(touchX + cos(ang).toFloat() * r, touchY + sin(ang).toFloat() * r, 2.5f, paint)
                    }
                }
            }
        }

        private fun withAlpha(color: Int, alpha: Int): Int =
            Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
    }
}
