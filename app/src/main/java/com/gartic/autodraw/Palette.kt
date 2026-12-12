package com.gartic.autodraw

import kotlin.math.cbrt
import kotlin.math.pow

/**
 * 22 màu của Gartic Phone: 11 cột x 2 hàng, bảng màu cuộn ngang.
 * Chỉ số i: cột = i / 2, hàng = i % 2 (0 = hàng trên, 1 = hàng dưới).
 * Trang A (chưa cuộn): cột 1-6 = chỉ số 0..11. Trang B (cuộn hết cỡ sang phải): cột 7-11 = chỉ số 12..21.
 */
object Palette {
    val names = arrayOf(
        "Đen", "Trắng", "Xám đậm", "Xám nhạt", "Xanh dương", "Xanh da trời",
        "Xanh lá đậm", "Xanh lá", "Đỏ đậm", "Đỏ", "Nâu", "Cam",
        "Vàng đất", "Vàng", "Tím đỏ", "Hồng", "Hồng đất", "Hồng nhạt",
        "Tím đậm", "Tím", "Ô liu", "Vàng chanh"
    )
    // Màu mặc định (ước lượng). Khi "Căn chỉnh" app sẽ tự lấy màu thật từ màn hình.
    val defaultRgb = intArrayOf(
        0x000000, 0xFFFFFF, 0x666666, 0xAAAAAA, 0x1F55CC, 0x5BC8FA,
        0x2A6E2E, 0x4CAF50, 0x8E1B12, 0xE8342B, 0x8A4A1F, 0xF08030,
        0xAA7D32, 0xF5C846, 0x8E1B50, 0xEC3A8C, 0xBF6358, 0xF4B0A6,
        0x4B0F8C, 0x6B22F0, 0x7F8423, 0xFFEE22
    )
    val size = defaultRgb.size
    const val WHITE = 1
    const val PAGE_A_COUNT = 12

    fun pageOf(i: Int) = if (i < PAGE_A_COUNT) 0 else 1
    fun hint(i: Int) = "cột ${i / 2 + 1}, hàng ${if (i % 2 == 0) "trên" else "dưới"}"

    private val colX = floatArrayOf(471f, 543f, 615f, 687f, 759f, 830f, 575f, 647f, 719f, 791f, 863f)
    val defX = FloatArray(size) { colX[it / 2] / 1080f }
    val defY = FloatArray(size) { (if (it % 2 == 0) 2064f else 2132f) / 2400f }

    @Volatile var rgb: IntArray = defaultRgb.copyOf()
        private set
    @Volatile private var lab: Array<FloatArray> = Array(size) { toLab(defaultRgb[it]) }

    fun setColors(c: IntArray) {
        rgb = c.copyOf()
        lab = Array(size) { toLab(c[it]) }
    }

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

    fun nearest(color: Int): Int {
        val l = toLab(color)
        val ref = lab
        var best = 0
        var bd = Float.MAX_VALUE
        for (i in 0 until size) {
            val dl = l[0] - ref[i][0]
            val da = l[1] - ref[i][1]
            val db = l[2] - ref[i][2]
            val d = dl * dl + da * da + db * db
            if (d < bd) { bd = d; best = i }
        }
        return best
    }
}
