package com.moratv.home

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Line icons drawn in code on a 24x24 grid, so the APK needs no icon assets. */
internal class Icon(c: Context, private var type: Int) : View(c) {
    private var level = 4
    private var color = 0xFFFFFFFF.toInt()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val path = Path()
    private val r = RectF()

    fun setType(t: Int) {
        type = t
        invalidate()
    }

    fun setLevel(l: Int) {
        level = l
        invalidate()
    }

    fun setColor(c: Int) {
        color = c
        invalidate()
    }

    fun color(): Int = color

    override fun onDraw(c: Canvas) {
        val sz = min(width, height).toFloat()
        val u = sz / 24f
        c.save()
        c.translate((width - sz) / 2f, (height - sz) / 2f)
        c.scale(u, u)
        p.strokeWidth = 1.8f
        p.color = color
        fill.color = color
        when (type) {
            WIFI, WIFI_OFF -> {
                val dim = U.alpha(color, 0.28f)
                for (i in 0 until 3) {
                    val rad = 4f + i * 4.2f
                    r.set(12f - rad, 19f - rad, 12f + rad, 19f + rad)
                    p.color = if (level > i + 1 && type == WIFI) color else dim
                    c.drawArc(r, 225f, 90f, false, p)
                }
                fill.color = if (level > 0 && type == WIFI) color else dim
                c.drawCircle(12f, 19f, 1.6f, fill)
                if (type == WIFI_OFF) {
                    p.color = color
                    c.drawLine(4f, 4f, 20f, 20f, p)
                }
            }
            ETHERNET -> {
                r.set(4f, 6f, 20f, 18f)
                c.drawRoundRect(r, 2f, 2f, p)
                c.drawLine(8f, 18f, 8f, 14f, p)
                c.drawLine(12f, 18f, 12f, 14f, p)
                c.drawLine(16f, 18f, 16f, 14f, p)
            }
            HDMI -> {
                path.reset()
                path.moveTo(3f, 8f)
                path.lineTo(21f, 8f)
                path.lineTo(21f, 13f)
                path.lineTo(18f, 16f)
                path.lineTo(6f, 16f)
                path.lineTo(3f, 13f)
                path.close()
                c.drawPath(path, p)
                c.drawLine(7f, 11.5f, 17f, 11.5f, p)
            }
            GEAR -> {
                c.drawCircle(12f, 12f, 3.2f, p)
                for (i in 0 until 8) {
                    val a = Math.PI * 2 * i / 8
                    val x1 = 12f + cos(a).toFloat() * 6.4f
                    val y1 = 12f + sin(a).toFloat() * 6.4f
                    val x2 = 12f + cos(a).toFloat() * 9f
                    val y2 = 12f + sin(a).toFloat() * 9f
                    c.drawLine(x1, y1, x2, y2, p)
                }
                c.drawCircle(12f, 12f, 6.4f, p)
            }
            SLIDERS -> {
                c.drawLine(4f, 7f, 20f, 7f, p)
                c.drawLine(4f, 12f, 20f, 12f, p)
                c.drawLine(4f, 17f, 20f, 17f, p)
                fill.color = color
                c.drawCircle(15f, 7f, 2.3f, fill)
                c.drawCircle(8f, 12f, 2.3f, fill)
                c.drawCircle(13f, 17f, 2.3f, fill)
            }
            WALL -> {
                r.set(3f, 5f, 21f, 19f)
                c.drawRoundRect(r, 2.5f, 2.5f, p)
                path.reset()
                path.moveTo(5f, 17f)
                path.lineTo(10f, 11f)
                path.lineTo(13.5f, 14.5f)
                path.lineTo(15.5f, 12.5f)
                path.lineTo(19f, 17f)
                c.drawPath(path, p)
                c.drawCircle(16f, 9f, 1.4f, fill)
            }
            SEARCH -> {
                c.drawCircle(10.5f, 10.5f, 6f, p)
                c.drawLine(15f, 15f, 20f, 20f, p)
            }
            PLAY -> {
                path.reset()
                path.moveTo(7f, 4.5f)
                path.lineTo(19.5f, 12f)
                path.lineTo(7f, 19.5f)
                path.close()
                c.drawPath(path, fill)
            }
            INFO -> {
                c.drawCircle(12f, 12f, 9f, p)
                c.drawLine(12f, 11f, 12f, 16.5f, p)
                c.drawCircle(12f, 7.6f, 1.1f, fill)
            }
            PREV -> {
                path.reset()
                path.moveTo(14.5f, 6f)
                path.lineTo(8.5f, 12f)
                path.lineTo(14.5f, 18f)
                c.drawPath(path, p)
            }
            NEXT -> {
                path.reset()
                path.moveTo(9.5f, 6f)
                path.lineTo(15.5f, 12f)
                path.lineTo(9.5f, 18f)
                c.drawPath(path, p)
            }
            EYE -> {
                path.reset()
                path.moveTo(2.5f, 12f)
                path.quadTo(12f, 3f, 21.5f, 12f)
                path.quadTo(12f, 21f, 2.5f, 12f)
                path.close()
                c.drawPath(path, p)
                c.drawCircle(12f, 12f, 3f, p)
            }
            APPS -> {
                for (y in 0 until 3) {
                    for (x in 0 until 3) {
                        c.drawCircle(6f + x * 6f, 6f + y * 6f, 1.7f, fill)
                    }
                }
            }
            CHECK -> {
                path.reset()
                path.moveTo(5f, 12.5f)
                path.lineTo(10f, 17.5f)
                path.lineTo(19f, 7f)
                c.drawPath(path, p)
            }
            SUN -> {
                c.drawCircle(12f, 12f, 4f, p)
                for (i in 0 until 8) {
                    val a = Math.PI * 2 * i / 8
                    c.drawLine(
                        12f + cos(a).toFloat() * 7f,
                        12f + sin(a).toFloat() * 7f,
                        12f + cos(a).toFloat() * 9.5f,
                        12f + sin(a).toFloat() * 9.5f,
                        p
                    )
                }
            }
            MOON -> {
                path.reset()
                path.moveTo(20.5f, 13.5f)
                path.cubicTo(19.5f, 18f, 15f, 21f, 10.5f, 20.5f)
                path.cubicTo(5f, 19.8f, 2f, 14f, 3.8f, 9f)
                path.cubicTo(5f, 5.6f, 8f, 3.4f, 11.2f, 3f)
                path.cubicTo(8.5f, 6.5f, 9.5f, 12f, 13.5f, 14.5f)
                path.cubicTo(15.8f, 15.8f, 18.5f, 15.6f, 20.5f, 13.5f)
                c.drawPath(path, p)
            }
            CLOUD, RAIN -> {
                path.reset()
                path.moveTo(7f, 17f)
                path.cubicTo(3.5f, 17f, 3f, 12f, 6.5f, 11.2f)
                path.cubicTo(7f, 6.5f, 13.5f, 5.5f, 15.2f, 9.6f)
                path.cubicTo(19.5f, 9.2f, 21.5f, 14.5f, 18f, 17f)
                path.close()
                c.drawPath(path, p)
                if (type == RAIN) {
                    c.drawLine(8f, 19.5f, 7.2f, 21.5f, p)
                    c.drawLine(12f, 19.5f, 11.2f, 21.5f, p)
                    c.drawLine(16f, 19.5f, 15.2f, 21.5f, p)
                }
            }
            SHIELD, SHIELD_OFF -> {
                path.reset()
                path.moveTo(12f, 3f)
                path.lineTo(19f, 6f)
                path.lineTo(19f, 12f)
                path.cubicTo(19f, 16.5f, 16f, 19.5f, 12f, 21f)
                path.cubicTo(8f, 19.5f, 5f, 16.5f, 5f, 12f)
                path.lineTo(5f, 6f)
                path.close()
                c.drawPath(path, p)
                if (type == SHIELD) {
                    path.reset()
                    path.moveTo(9f, 12f)
                    path.lineTo(11f, 14f)
                    path.lineTo(15f, 10f)
                    c.drawPath(path, p)
                } else {
                    c.drawLine(4f, 4f, 20f, 20f, p)
                }
            }
            CHEVRON_DOWN -> {
                path.reset()
                path.moveTo(6f, 9f)
                path.lineTo(12f, 15f)
                path.lineTo(18f, 9f)
                c.drawPath(path, p)
            }
            GRID4 -> {
                c.drawCircle(7f, 7f, 3.3f, fill)
                c.drawCircle(17f, 7f, 3.3f, fill)
                c.drawCircle(7f, 17f, 3.3f, fill)
                c.drawCircle(17f, 17f, 3.3f, fill)
            }
            ORBIT -> {
                c.drawCircle(12f, 12f, 4.2f, fill)
                r.set(2.5f, 8.5f, 21.5f, 15.5f)
                c.save()
                c.rotate(-24f, 12f, 12f)
                c.drawOval(r, p)
                c.restore()
            }
            NUVIO -> {
                c.drawCircle(12f, 12f, 9f, p)
                path.reset()
                path.moveTo(10f, 8.5f)
                path.lineTo(16f, 12f)
                path.lineTo(10f, 15.5f)
                path.close()
                c.drawPath(path, fill)
            }
            PERSON -> {
                c.drawCircle(12f, 8.2f, 3.4f, p)
                path.reset()
                path.moveTo(5.5f, 20.5f)
                path.cubicTo(5.5f, 16.5f, 8.2f, 14.2f, 12f, 14.2f)
                path.cubicTo(15.8f, 14.2f, 18.5f, 16.5f, 18.5f, 20.5f)
                c.drawPath(path, p)
            }
            BLUETOOTH -> {
                path.reset()
                path.moveTo(12f, 3f)
                path.lineTo(12f, 21f)
                path.moveTo(12f, 12f)
                path.lineTo(17.5f, 7f)
                path.lineTo(12f, 3f)
                path.moveTo(12f, 12f)
                path.lineTo(17.5f, 17f)
                path.lineTo(12f, 21f)
                path.moveTo(12f, 12f)
                path.lineTo(6.5f, 7.5f)
                path.moveTo(12f, 12f)
                path.lineTo(6.5f, 16.5f)
                c.drawPath(path, p)
            }
            BELL -> {
                path.reset()
                path.moveTo(18f, 16f)
                path.lineTo(6f, 16f)
                path.lineTo(7.5f, 14f)
                path.lineTo(7.5f, 10.5f)
                path.cubicTo(7.5f, 7.5f, 9.2f, 5.5f, 12f, 5f)
                path.cubicTo(14.8f, 5.5f, 16.5f, 7.5f, 16.5f, 10.5f)
                path.lineTo(16.5f, 14f)
                path.close()
                c.drawPath(path, p)
                c.drawLine(10f, 18.5f, 14f, 18.5f, p)
                c.drawLine(12f, 3.5f, 12f, 5f, p)
            }
            PICTURE -> {
                r.set(3f, 5f, 21f, 17f)
                c.drawRoundRect(r, 2f, 2f, p)
                c.drawCircle(9f, 9.5f, 1.4f, fill)
                path.reset()
                path.moveTo(5f, 15f)
                path.lineTo(9f, 10.5f)
                path.lineTo(12f, 13.5f)
                path.lineTo(14.5f, 11f)
                path.lineTo(19f, 15f)
                c.drawPath(path, p)
            }
            SOUND -> {
                path.reset()
                path.moveTo(4f, 9f)
                path.lineTo(8f, 9f)
                path.lineTo(12.5f, 5f)
                path.lineTo(12.5f, 19f)
                path.lineTo(8f, 15f)
                path.lineTo(4f, 15f)
                path.close()
                c.drawPath(path, p)
                path.reset()
                path.moveTo(15.5f, 9.5f)
                path.quadTo(17.5f, 12f, 15.5f, 14.5f)
                c.drawPath(path, p)
                path.reset()
                path.moveTo(18.2f, 7f)
                path.quadTo(21.5f, 12f, 18.2f, 17f)
                c.drawPath(path, p)
            }
            ACCESS -> {
                c.drawCircle(12f, 4.5f, 1.8f, fill)
                c.drawLine(7f, 8.5f, 17f, 8.5f, p)
                c.drawLine(12f, 6.5f, 12f, 13f, p)
                c.drawLine(12f, 13f, 8.5f, 20f, p)
                c.drawLine(12f, 13f, 15.5f, 20f, p)
            }
            INPUT -> {
                r.set(3f, 5f, 21f, 16f)
                c.drawRoundRect(r, 2f, 2f, p)
                c.drawLine(9f, 19f, 15f, 19f, p)
                c.drawLine(12f, 16f, 12f, 19f, p)
                path.reset()
                path.moveTo(9f, 10.5f)
                path.lineTo(12f, 8f)
                path.lineTo(15f, 10.5f)
                c.drawPath(path, p)
                c.drawLine(12f, 8f, 12f, 13.5f, p)
            }
            PALETTE -> {
                path.reset()
                path.moveTo(12f, 20f)
                path.cubicTo(7.2f, 20f, 3.5f, 16.3f, 3.5f, 12f)
                path.cubicTo(3.5f, 7.2f, 7.2f, 3.5f, 12f, 3.5f)
                path.cubicTo(16.8f, 3.5f, 20.5f, 7.2f, 20.5f, 12f)
                path.cubicTo(20.5f, 14.1f, 18.8f, 15.2f, 17f, 15.2f)
                path.lineTo(15.2f, 15.2f)
                path.cubicTo(13.8f, 15.2f, 13.6f, 16.6f, 14.2f, 17.6f)
                path.cubicTo(14.8f, 18.8f, 13.8f, 20f, 12f, 20f)
                path.close()
                c.drawPath(path, p)
                c.drawCircle(8.2f, 10.4f, 1.25f, fill)
                c.drawCircle(11.2f, 7.7f, 1.25f, fill)
                c.drawCircle(15.2f, 8.2f, 1.25f, fill)
                c.drawCircle(16.7f, 11.6f, 1.25f, fill)
                c.drawCircle(8.8f, 15.2f, 1.4f, p)
            }
            TV -> {
                r.set(3f, 6f, 21f, 17.5f)
                c.drawRoundRect(r, 2.2f, 2.2f, p)
                c.drawLine(8.5f, 20.5f, 15.5f, 20.5f, p)
                c.drawLine(12f, 17.5f, 12f, 20.5f, p)
                c.drawLine(7.5f, 3f, 12f, 6f, p)
                c.drawLine(16.5f, 3f, 12f, 6f, p)
            }
        }
        c.restore()
    }

    companion object {
        const val WIFI: Int = 1
        const val WIFI_OFF: Int = 2
        const val ETHERNET: Int = 3
        const val HDMI: Int = 4
        const val GEAR: Int = 5
        const val SLIDERS: Int = 6
        const val WALL: Int = 7
        const val SEARCH: Int = 8
        const val PLAY: Int = 9
        const val INFO: Int = 10
        const val PREV: Int = 11
        const val NEXT: Int = 12
        const val EYE: Int = 13
        const val APPS: Int = 14
        const val CHECK: Int = 15
        const val NUVIO: Int = 16
        const val SUN: Int = 17
        const val MOON: Int = 18
        const val CLOUD: Int = 19
        const val RAIN: Int = 20
        const val SHIELD: Int = 21
        const val SHIELD_OFF: Int = 22
        const val CHEVRON_DOWN: Int = 23
        const val GRID4: Int = 24
        const val ORBIT: Int = 25
        const val PERSON: Int = 26
        const val BLUETOOTH: Int = 27
        const val BELL: Int = 28
        const val PICTURE: Int = 29
        const val SOUND: Int = 30
        const val ACCESS: Int = 31
        const val INPUT: Int = 32
        const val PALETTE: Int = 33
        const val TV: Int = 34
    }
}
