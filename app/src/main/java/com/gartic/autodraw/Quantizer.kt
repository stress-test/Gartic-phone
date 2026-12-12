package com.gartic.autodraw

import android.graphics.Bitmap
import android.graphics.RectF
import kotlin.math.roundToInt

data class Layout(val cols: Int, val rows: Int, val ox: Float, val oy: Float, val step: Float)
data class Stroke(val color: Int, val row: Int, val c0: Int, val c1: Int)

object Quantizer {

    /** Căn ảnh vào giữa khung vẽ, mỗi ô lưới = 1 bề rộng cọ (step px). */
    fun layout(canvas: RectF, step: Int, imgW: Int, imgH: Int): Layout {
        val availC = (canvas.width() / step).toInt().coerceAtLeast(1)
        val availR = (canvas.height() / step).toInt().coerceAtLeast(1)
        val scale = minOf(availC.toFloat() / imgW, availR.toFloat() / imgH)
        val cols = (imgW * scale).roundToInt().coerceIn(1, availC)
        val rows = (imgH * scale).roundToInt().coerceIn(1, availR)
        val ox = canvas.left + (canvas.width() - cols * step) / 2f
        val oy = canvas.top + (canvas.height() - rows * step) / 2f
        return Layout(cols, rows, ox, oy, step.toFloat())
    }

    /** Lấy màu trung bình mỗi ô rồi đổi sang màu gần nhất trong bảng màu (không gian Lab). */
    fun grid(src: Bitmap, cols: Int, rows: Int): IntArray {
        val w = src.width
        val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        val n = cols * rows
        val sr = IntArray(n); val sg = IntArray(n); val sb = IntArray(n); val cnt = IntArray(n)
        for (y in 0 until h) {
            val cy = y * rows / h
            for (x in 0 until w) {
                val i = cy * cols + x * cols / w
                val p = px[y * w + x]
                val a = p ushr 24
                val r = (p shr 16) and 255
                val g = (p shr 8) and 255
                val b = p and 255
                sr[i] += (r * a + 255 * (255 - a)) / 255
                sg[i] += (g * a + 255 * (255 - a)) / 255
                sb[i] += (b * a + 255 * (255 - a)) / 255
                cnt[i]++
            }
        }
        return IntArray(n) { i ->
            val c = cnt[i].coerceAtLeast(1)
            Palette.nearest(((sr[i] / c) shl 16) or ((sg[i] / c) shl 8) or (sb[i] / c))
        }
    }

    /**
     * Vẽ theo kiểu "sơn lớp": màu chiếm nhiều diện tích nhất vẽ trước, kéo liền qua cả các ô
     * sẽ được màu khác đè lên sau. Nền trắng không cần vẽ (canvas vốn trắng).
     */
    fun plan(grid: IntArray, cols: Int, rows: Int): List<Stroke> {
        val counts = IntArray(Palette.size)
        grid.forEach { counts[it]++ }
        // Vẽ hết các màu của trang bảng màu "nặng" hơn trước để chỉ phải cuộn bảng màu 1 lần.
        val pageSum = IntArray(2)
        for (i in 0 until Palette.size) if (i != Palette.WHITE) pageSum[Palette.pageOf(i)] += counts[i]
        val firstPage = if (pageSum[1] > pageSum[0]) 1 else 0
        val order = (0 until Palette.size)
            .filter { it != Palette.WHITE && counts[it] > 0 }
            .sortedWith(compareBy<Int>({ if (Palette.pageOf(it) == firstPage) 0 else 1 }, { -counts[it] }))
        val rank = IntArray(Palette.size) { -1 }
        order.forEachIndexed { i, c -> rank[c] = i }

        val out = ArrayList<Stroke>()
        for (a in order) {
            for (r in 0 until rows) {
                var c = 0
                while (c < cols) {
                    val first = grid[r * cols + c]
                    if (first == Palette.WHITE || rank[first] < rank[a]) { c++; continue }
                    var e = c
                    var firstA = -1
                    var lastA = -1
                    while (e < cols) {
                        val x = grid[r * cols + e]
                        if (x == Palette.WHITE || rank[x] < rank[a]) break
                        if (x == a) { if (firstA < 0) firstA = e; lastA = e }
                        e++
                    }
                    if (firstA >= 0) out.add(Stroke(a, r, firstA, lastA))
                    c = e
                }
            }
        }
        return out
    }

    fun preview(grid: IntArray, cols: Int, rows: Int): Bitmap {
        val b = Bitmap.createBitmap(cols, rows, Bitmap.Config.ARGB_8888)
        b.setPixels(IntArray(grid.size) { Palette.rgb[grid[it]] or (0xFF shl 24) }, 0, cols, 0, 0, cols, rows)
        return Bitmap.createScaledBitmap(b, cols * 4, rows * 4, false)
    }
}
