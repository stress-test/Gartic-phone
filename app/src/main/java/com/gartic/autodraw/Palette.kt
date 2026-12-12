package com.gartic.autodraw

import kotlin.math.cbrt
import kotlin.math.pow

/** 12 màu nhìn thấy sẵn trong bảng màu Gartic Phone (2 hàng x 6 cột). */
object Palette {
    val names = arrayOf(
        "Đen", "Xám đậm", "Xanh dương", "Xanh lá đậm", "Đỏ đậm", "Nâu",
        "Trắng", "Xám nhạt", "Xanh da trời", "Xanh lá", "Đỏ", "Cam"
    )
    // Giá trị RGB xấp xỉ, sửa lại nếu thấy màu lệch.
    val rgb = intArrayOf(
        0x000000, 0x666666, 0x1F55CC, 0x2A6E2E, 0x8E1B12, 0x8A4A1F,
        0xFFFFFF, 0xAAAAAA, 0x5BC8FA, 0x4CAF50, 0xE8342B, 0xF08030
    )
    val size = rgb.size
    const val WHITE = 6

    // Vị trí mặc định (tỉ lệ trên màn hình 1080x2400); sẽ bị ghi đè khi "Căn chỉnh".
    val defX = floatArrayOf(471f, 543f, 615f, 687f, 759f, 830f, 471f, 543f, 615f, 687f, 759f, 830f)
        .map { it / 1080f }.toFloatArray()
    val defY = floatArrayOf(2064f, 2064f, 2064f, 2064f, 2064f, 2064f, 2132f, 2132f, 2132f, 2132f, 2132f, 2132f)
        .map { it / 2400f }.toFloatArray()

    private fun toLab(c: Int): FloatArray {
        fun lin(v: Int): Double {
            val s = v / 255.0
            return if (s <= 0.04045) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
        }
        val r = lin(c shr 16 and 255)
        val g = lin(c shr 8 and 255)
        val b = lin(c and 255)
        val x = (0.4124 * r + 0.3576 * g + 0.1805 * b) / 0.95047
        val y = 0.2126 * r + 0.7152 * g + 0.0722 * b
        val z = (0.0193 * r + 0.1192 * g + 0.9505 * b) / 1.08883
        fun f(t: Double) = if (t > 0.008856) cbrt(t) else 7.787 * t + 16.0 / 116
        return floatArrayOf(
            (116 * f(y) - 16).toFloat(),
            (500 * (f(x) - f(y))).toFloat(),
            (200 * (f(y) - f(z))).toFloat()
        )
    }

    private val lab = Array(size) { toLab(rgb[it]) }

    fun nearest(color: Int): Int {
        val l = toLab(color)
        var best = 0
        var bd = Float.MAX_VALUE
        for (i in 0 until size) {
            val dl = l[0] - lab[i][0]
            val da = l[1] - lab[i][1]
            val db = l[2] - lab[i][2]
            val d = dl * dl + da * da + db * db
            if (d < bd) { bd = d; best = i }
        }
        return best
    }
}
