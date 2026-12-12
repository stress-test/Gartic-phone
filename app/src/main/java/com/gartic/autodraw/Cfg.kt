package com.gartic.autodraw

import android.content.Context
import android.graphics.PointF
import android.graphics.RectF
import android.util.DisplayMetrics
import android.view.WindowManager

object Cfg {
    private fun sp(c: Context) = c.getSharedPreferences("cfg", Context.MODE_PRIVATE)

    @Suppress("DEPRECATION")
    fun screen(c: Context): Pair<Int, Int> {
        val dm = DisplayMetrics()
        (c.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(dm)
        return dm.widthPixels to dm.heightPixels
    }

    fun step(c: Context): Int = sp(c).getInt("step", 24)
    fun setStep(c: Context, v: Int) = sp(c).edit().putInt("step", v).apply()

    fun canvas(c: Context): RectF {
        val (w, h) = screen(c)
        val s = sp(c)
        return RectF(
            s.getFloat("cl", 0f),
            s.getFloat("ct", h * 330f / 2400f),
            s.getFloat("cr", w.toFloat()),
            s.getFloat("cb", h * 1940f / 2400f)
        )
    }

    fun saveCanvas(c: Context, r: RectF) = sp(c).edit()
        .putFloat("cl", r.left).putFloat("ct", r.top)
        .putFloat("cr", r.right).putFloat("cb", r.bottom).apply()

    fun palette(c: Context): Array<PointF> {
        val (w, h) = screen(c)
        val s = sp(c)
        return Array(Palette.size) { i ->
            PointF(s.getFloat("px$i", Palette.defX[i] * w), s.getFloat("py$i", Palette.defY[i] * h))
        }
    }

    fun savePalette(c: Context, pts: List<PointF>) {
        val e = sp(c).edit()
        pts.forEachIndexed { i, p -> e.putFloat("px$i", p.x).putFloat("py$i", p.y) }
        e.apply()
    }
}
