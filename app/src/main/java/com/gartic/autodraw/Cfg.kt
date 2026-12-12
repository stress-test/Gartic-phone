package com.gartic.autodraw

import android.content.Context
import android.content.SharedPreferences
import android.graphics.PointF
import android.graphics.RectF
import android.util.DisplayMetrics
import android.view.WindowManager

object Cfg {
    fun sp(c: Context): SharedPreferences = c.getSharedPreferences("cfg", Context.MODE_PRIVATE)

    @Suppress("DEPRECATION")
    fun screen(c: Context): Pair<Int, Int> {
        val dm = DisplayMetrics()
        (c.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(dm)
        return dm.widthPixels to dm.heightPixels
    }

    fun step(c: Context): Int = sp(c).getInt("step", 24)
    fun setStep(c: Context, v: Int) = sp(c).edit().putInt("step", v).apply()

    fun getInt(c: Context, k: String, def: Int) = sp(c).getInt(k, def)
    fun putInt(c: Context, k: String, v: Int) = sp(c).edit().putInt(k, v).apply()

    fun panelAlpha(c: Context) = sp(c).getFloat("panelAlpha", 1f)
    fun setPanelAlpha(c: Context, v: Float) = sp(c).edit().putFloat("panelAlpha", v).apply()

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

    /** Vị trí 22 ô màu (trang A: 0..11, trang B: 12..21). */
    fun palette(c: Context): Array<PointF> {
        val (w, h) = screen(c)
        val s = sp(c)
        return Array(Palette.size) { i ->
            PointF(s.getFloat("q22x$i", Palette.defX[i] * w), s.getFloat("q22y$i", Palette.defY[i] * h))
        }
    }

    fun savePalette(c: Context, pts: List<PointF>) {
        val e = sp(c).edit()
        pts.forEachIndexed { i, p -> e.putFloat("q22x$i", p.x).putFloat("q22y$i", p.y) }
        e.apply()
    }

    fun colors(c: Context): IntArray {
        val s = sp(c)
        return IntArray(Palette.size) { s.getInt("q22c$it", Palette.defaultRgb[it]) }
    }

    fun saveColors(c: Context, cols: IntArray) {
        val e = sp(c).edit()
        cols.forEachIndexed { i, v -> e.putInt("q22c$i", v) }
        e.apply()
    }

    fun applyColors(c: Context) = Palette.setColors(colors(c))
}
