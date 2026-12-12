package com.gartic.autodraw

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PointF
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.io.File
import kotlin.math.abs

class DrawService : AccessibilityService() {

    private class Seg(val color: Int, val x0: Float, val y0: Float, val x1: Float, val y1: Float)

    private val h = Handler(Looper.getMainLooper())
    private lateinit var wm: WindowManager
    private var panel: View? = null
    private var calib: View? = null
    private var status: TextView? = null

    @Volatile private var running = false
    private var queue: List<Seg> = emptyList()
    private var idx = 0
    private var cur = -1
    private var pal: Array<PointF> = emptyArray()

    override fun onServiceConnected() {
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        showPanel()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() { running = false }

    override fun onUnbind(intent: Intent?): Boolean {
        running = false
        try { panel?.let { wm.removeView(it) } } catch (_: Exception) {}
        try { calib?.let { wm.removeView(it) } } catch (_: Exception) {}
        panel = null; calib = null
        return super.onUnbind(intent)
    }

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()

    // ---------------- Bảng nút nổi ----------------
    private fun showPanel() {
        val d = resources.displayMetrics.density
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xCC222222.toInt())
            setPadding((6 * d).toInt(), (4 * d).toInt(), (6 * d).toInt(), (4 * d).toInt())
        }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun btn(t: String, a: () -> Unit) = Button(this).apply {
            text = t
            textSize = 12f
            isAllCaps = false
            minWidth = 0
            minimumWidth = 0
            setOnClickListener { a() }
        }
        row.addView(btn("Căn chỉnh") { startCalibration() })
        row.addView(btn("Thử nét") { testStroke() })
        row.addView(btn("Vẽ") { startDrawing() })
        row.addView(btn("Dừng") { stopDrawing("Đã dừng") })
        val st = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 12f
            text = "Sẵn sàng"
        }
        status = st
        box.addView(row)
        box.addView(st)

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = (24 * d).toInt()
        }
        wm.addView(box, lp)
        panel = box
    }

    // ---------------- Căn chỉnh ----------------
    private fun startCalibration() {
        if (running || calib != null) return
        val steps = ArrayList<String>()
        steps.add("Chạm vào góc TRÊN-TRÁI của khung vẽ")
        steps.add("Chạm vào góc DƯỚI-PHẢI của khung vẽ")
        Palette.names.forEach { steps.add("Chạm vào ô màu: $it") }
        val pts = ArrayList<PointF>()
        val d = resources.displayMetrics.density

        val root = FrameLayout(this)
        root.setBackgroundColor(0x33000000)
        val tv = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 18f
            setBackgroundColor(0xDD000000.toInt())
            setPadding((12 * d).toInt(), (12 * d).toInt(), (12 * d).toInt(), (12 * d).toInt())
        }
        val cancel = Button(this).apply { text = "Hủy"; isAllCaps = false }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(tv)
        box.addView(cancel)
        root.addView(box, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))

        fun close() {
            try { wm.removeView(root) } catch (_: Exception) {}
            calib = null
        }
        fun show() { tv.text = "(${pts.size + 1}/${steps.size}) ${steps[pts.size]}" }
        cancel.setOnClickListener { close() }
        root.setOnTouchListener { _, e ->
            if (e.action == MotionEvent.ACTION_UP) {
                pts.add(PointF(e.rawX, e.rawY))
                if (pts.size == steps.size) {
                    val a = pts[0]; val b = pts[1]
                    Cfg.saveCanvas(this, RectF(minOf(a.x, b.x), minOf(a.y, b.y), maxOf(a.x, b.x), maxOf(a.y, b.y)))
                    Cfg.savePalette(this, pts.subList(2, pts.size))
                    toast("Đã lưu căn chỉnh")
                    close()
                } else show()
            }
            true
        }
        show()
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        wm.addView(root, lp)
        calib = root
    }

    // ---------------- Thử nét ----------------
    private fun testStroke() {
        if (running) return
        val c = Cfg.canvas(this)
        val y = (c.top + c.bottom) / 2f
        val p = Path().apply {
            moveTo(c.left + c.width() * 0.2f, y)
            lineTo(c.left + c.width() * 0.8f, y)
        }
        dispatch(p, 300) {}
    }

    // ---------------- Vẽ ----------------
    private fun startDrawing() {
        if (running) return
        val f = File(filesDir, "src.png")
        if (!f.exists()) { toast("Chưa chọn ảnh trong app"); return }
        status?.text = "Đang tính..."
        Thread {
            val bmp = BitmapFactory.decodeFile(f.path)
            if (bmp == null) { h.post { status?.text = "Không đọc được ảnh" }; return@Thread }
            val canvas = Cfg.canvas(this)
            val lay = Quantizer.layout(canvas, Cfg.step(this), bmp.width, bmp.height)
            val grid = Quantizer.grid(bmp, lay.cols, lay.rows)
            val segs = Quantizer.plan(grid, lay.cols, lay.rows).map { s ->
                val y = lay.oy + (s.row + 0.5f) * lay.step
                Seg(s.color, lay.ox + (s.c0 + 0.5f) * lay.step, y, lay.ox + (s.c1 + 0.5f) * lay.step, y)
            }
            h.post {
                pal = Cfg.palette(this)
                queue = segs
                idx = 0
                cur = -1
                running = true
                next()
            }
        }.start()
    }

    private fun stopDrawing(msg: String) {
        running = false
        status?.text = msg
    }

    private fun next() {
        if (!running) return
        if (idx >= queue.size) { stopDrawing("Xong!"); return }
        val s = queue[idx]
        if (s.color != cur) {
            cur = s.color
            val p = Path().apply { moveTo(pal[cur].x, pal[cur].y) }
            dispatch(p, 40) { h.postDelayed({ next() }, 150) }
            return
        }
        idx++
        if (idx % 20 == 0) status?.text = "Đang vẽ $idx/${queue.size}"
        val p = Path().apply {
            moveTo(s.x0, s.y0)
            lineTo(if (s.x1 == s.x0) s.x1 + 1f else s.x1, s.y1)
        }
        dispatch(p, maxOf(15L, (abs(s.x1 - s.x0) / 4f).toLong())) { next() }
    }

    private fun dispatch(path: Path, dur: Long, done: () -> Unit) {
        val g = try {
            GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0, dur))
                .build()
        } catch (e: Exception) { done(); return }
        val ok = dispatchGesture(g, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) { done() }
            override fun onCancelled(gestureDescription: GestureDescription?) { done() }
        }, null)
        if (!ok) stopDrawing("Lỗi gửi cử chỉ")
    }
}
