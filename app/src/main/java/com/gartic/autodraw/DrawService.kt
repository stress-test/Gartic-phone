package com.gartic.autodraw

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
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
    private var dens = 1f

    private var panel: LinearLayout? = null
    private var panelLp: WindowManager.LayoutParams? = null
    private var fullView: View? = null
    private var pill: TextView? = null
    private var statusTv: TextView? = null
    private var calib: View? = null

    @Volatile private var running = false
    private var queue: List<Seg> = emptyList()
    private var idx = 0
    private var cur = -1
    private var curPage = 0
    private var pal: Array<PointF> = emptyArray()
    private val alphas = floatArrayOf(1f, 0.6f, 0.3f)

    override fun onServiceConnected() {
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        dens = resources.displayMetrics.density
        Cfg.applyColors(this)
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

    private fun dp(v: Int) = (v * dens).toInt()
    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()
    private fun setStatus(t: String) { statusTv?.text = t }

    // ================= Bảng nút nổi =================
    private fun chip(t: String, a: () -> Unit) = TextView(this).apply {
        text = t
        setTextColor(Color.WHITE)
        textSize = 12f
        gravity = Gravity.CENTER
        setPadding(dp(8), dp(7), dp(8), dp(7))
        background = GradientDrawable().apply {
            setColor(0xFF3B3B46.toInt())
            cornerRadius = dp(10).toFloat()
        }
        setOnClickListener { a() }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { marginStart = dp(3) }
    }

    private fun showPanel() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(0xE61E1E24.toInt())
                cornerRadius = dp(14).toFloat()
            }
            setPadding(dp(5), dp(5), dp(5), dp(5))
            alpha = Cfg.panelAlpha(this@DrawService)
        }
        val grip = TextView(this).apply {
            text = "✥"
            setTextColor(0xFFBBBBBB.toInt())
            textSize = 18f
            setPadding(dp(8), dp(2), dp(8), dp(2))
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(grip)
        row.addView(chip("Căn chỉnh") { startCalibration() })
        row.addView(chip("Thử nét") { testStroke() })
        row.addView(chip("Vẽ") { startDrawing() })
        row.addView(chip("Dừng") { stopDrawing("Đã dừng") })
        row.addView(chip("◐") { cycleAlpha() })
        row.addView(chip("–") { setCollapsed(true) })

        val st = TextView(this).apply {
            setTextColor(0xFFDDDDDD.toInt())
            textSize = 11f
            text = "Sẵn sàng"
            setPadding(dp(8), dp(3), dp(8), 0)
        }
        val full = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        full.addView(row)
        full.addView(st)

        val pl = TextView(this).apply {
            text = "🎨"
            textSize = 20f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(6), dp(10), dp(6))
            visibility = View.GONE
        }
        box.addView(full)
        box.addView(pl)

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = Cfg.getInt(this@DrawService, "panelX", dp(8))
            y = Cfg.getInt(this@DrawService, "panelY", dp(24))
        }
        panel = box
        panelLp = lp
        fullView = full
        pill = pl
        statusTv = st
        makeDraggable(grip, null)
        makeDraggable(pl) { setCollapsed(false) }
        wm.addView(box, lp)
    }

    private fun makeDraggable(handle: View, onTap: (() -> Unit)?) {
        var sx = 0f; var sy = 0f; var ox = 0; var oy = 0; var moved = false
        val slop = dp(8)
        handle.setOnTouchListener { _, e ->
            val lp = panelLp
            val box = panel
            if (lp == null || box == null) return@setOnTouchListener false
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { sx = e.rawX; sy = e.rawY; ox = lp.x; oy = lp.y; moved = false }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - sx
                    val dy = e.rawY - sy
                    if (abs(dx) > slop || abs(dy) > slop) moved = true
                    if (moved) {
                        val (sw, sh) = Cfg.screen(this)
                        lp.x = (ox + dx).toInt().coerceIn(0, sw - dp(40))
                        lp.y = (oy + dy).toInt().coerceIn(0, sh - dp(40))
                        try { wm.updateViewLayout(box, lp) } catch (_: Exception) {}
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (moved) {
                        Cfg.putInt(this, "panelX", lp.x)
                        Cfg.putInt(this, "panelY", lp.y)
                    } else onTap?.invoke()
                }
            }
            true
        }
    }

    private fun setCollapsed(c: Boolean) {
        fullView?.visibility = if (c) View.GONE else View.VISIBLE
        pill?.visibility = if (c) View.VISIBLE else View.GONE
    }

    private fun cycleAlpha() {
        val now = Cfg.panelAlpha(this)
        val i = alphas.indexOfFirst { abs(it - now) < 0.01f }
        val n = alphas[(i + 1) % alphas.size]
        Cfg.setPanelAlpha(this, n)
        panel?.alpha = n
    }

    // ================= Căn chỉnh =================
    private fun setTouchable(view: View, touchable: Boolean) {
        val lp = view.layoutParams as? WindowManager.LayoutParams ?: return
        lp.flags = if (touchable) lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        else lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        try { wm.updateViewLayout(view, lp) } catch (_: Exception) {}
    }

    private fun startCalibration() {
        if (running || calib != null) return
        val steps = ArrayList<String>()
        steps.add("Chạm vào góc TRÊN-TRÁI của khung vẽ")
        steps.add("Chạm vào góc DƯỚI-PHẢI của khung vẽ")
        for (i in 0 until Palette.size) steps.add("Chạm vào ô màu: ${Palette.names[i]} (${Palette.hint(i)})")
        val pts = ArrayList<PointF>()
        var busy = false

        val root = FrameLayout(this)
        root.setBackgroundColor(0x33000000)
        val tv = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 18f
            setBackgroundColor(0xDD000000.toInt())
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        val cancel = chip("Hủy") {}
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(tv)
        box.addView(cancel)
        root.addView(box, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))

        fun close() {
            try { wm.removeView(root) } catch (_: Exception) {}
            calib = null
        }
        fun show() {
            tv.text = "(${pts.size + 1}/${steps.size}) ${steps[pts.size]}" +
                if (pts.size == 2) "\nĐể bảng màu ở vị trí ban đầu (chưa vuốt)" else ""
        }
        cancel.setOnClickListener { close() }
        root.setOnTouchListener { _, e ->
            if (busy) return@setOnTouchListener true
            if (e.action == MotionEvent.ACTION_UP) {
                pts.add(PointF(e.rawX, e.rawY))
                when (pts.size) {
                    2 + Palette.PAGE_A_COUNT -> {
                        busy = true
                        tv.text = "Đang cuộn bảng màu..."
                        setTouchable(root, false)
                        val pageA = ArrayList(pts.subList(2, pts.size))
                        h.postDelayed({
                            dispatch(scrollPath(true, pageA), 350) {
                                h.postDelayed({ setTouchable(root, true); busy = false; show() }, 700)
                            }
                        }, 250)
                    }
                    steps.size -> {
                        val a = pts[0]; val b = pts[1]
                        Cfg.saveCanvas(this, RectF(minOf(a.x, b.x), minOf(a.y, b.y), maxOf(a.x, b.x), maxOf(a.y, b.y)))
                        val pp = ArrayList(pts.subList(2, pts.size))
                        Cfg.savePalette(this, pp)
                        close()
                        sampleColors(pp)
                    }
                    else -> show()
                }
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

    /** Vuốt bảng màu: toB = true cuộn sang phải hết cỡ (trang B), false = về đầu (trang A). */
    private fun scrollPath(toB: Boolean, p: List<PointF>): Path {
        val y = (p[0].y + p[1].y) / 2f
        val sp = p[10].x - p[8].x
        val xr = p[10].x + sp * 0.6f
        val xl = p[0].x - sp * 0.4f
        return Path().apply {
            if (toB) { moveTo(xr, y); lineTo(xl, y) } else { moveTo(xl, y); lineTo(xr, y) }
        }
    }

    // ----- Lấy màu thật của các ô màu bằng ảnh chụp màn hình (Android 11+) -----
    private fun shot(cb: (Bitmap?) -> Unit) {
        if (Build.VERSION.SDK_INT < 30) { cb(null); return }
        try {
            takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : AccessibilityService.TakeScreenshotCallback {
                override fun onSuccess(r: AccessibilityService.ScreenshotResult) {
                    val hb = r.hardwareBuffer
                    val b = try {
                        Bitmap.wrapHardwareBuffer(hb, r.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false)
                    } catch (e: Exception) { null }
                    hb.close()
                    cb(b)
                }
                override fun onFailure(errorCode: Int) { cb(null) }
            })
        } catch (e: Exception) { cb(null) }
    }

    private fun sample(b: Bitmap, p: PointF): Int {
        val (sw, _) = Cfg.screen(this)
        val k = b.width / sw.toFloat()
        val cx = (p.x * k).toInt()
        val cy = (p.y * k).toInt()
        var r = 0; var g = 0; var bl = 0; var n = 0
        for (dy in -2..2) for (dx in -2..2) {
            val c = b.getPixel((cx + dx).coerceIn(0, b.width - 1), (cy + dy).coerceIn(0, b.height - 1))
            r += Color.red(c); g += Color.green(c); bl += Color.blue(c); n++
        }
        return Color.rgb(r / n, g / n, bl / n)
    }

    private fun sampleColors(p: List<PointF>) {
        setStatus("Đang lấy màu...")
        val cols = Cfg.colors(this)
        // Hiện đang ở trang B (vừa chạm xong 10 ô cuối).
        h.postDelayed({
            shot { bmpB ->
                if (bmpB != null) for (i in Palette.PAGE_A_COUNT until Palette.size) cols[i] = sample(bmpB, p[i])
                dispatch(scrollPath(false, p), 350) {
                    curPage = 0
                    h.postDelayed({
                        shot { bmpA ->
                            if (bmpA != null) for (i in 0 until Palette.PAGE_A_COUNT) cols[i] = sample(bmpA, p[i])
                            Cfg.saveColors(this, cols)
                            Palette.setColors(cols)
                            setStatus(if (bmpA != null && bmpB != null) "Đã lưu căn chỉnh + màu thật" else "Đã lưu căn chỉnh (dùng màu mặc định)")
                        }
                    }, 1300)
                }
            }
        }, 600)
    }

    // ================= Thử nét =================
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

    // ================= Vẽ =================
    private fun startDrawing() {
        if (running) return
        val f = File(filesDir, "src.png")
        if (!f.exists()) { toast("Chưa chọn ảnh trong app"); return }
        setStatus("Đang tính...")
        Thread {
            Cfg.applyColors(this)
            val bmp = BitmapFactory.decodeFile(f.path)
            if (bmp == null) { h.post { setStatus("Không đọc được ảnh") }; return@Thread }
            val lay = Quantizer.layout(Cfg.canvas(this), Cfg.step(this), bmp.width, bmp.height)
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
                pill?.text = "0%"
                setCollapsed(true)
                // Đưa bảng màu về đầu (trang A) cho chắc.
                dispatch(scrollPath(false, pal.toList()), 350) {
                    curPage = 0
                    h.postDelayed({ next() }, 600)
                }
            }
        }.start()
    }

    private fun stopDrawing(msg: String) {
        running = false
        pill?.text = "🎨"
        setCollapsed(false)
        setStatus(msg)
    }

    private fun next() {
        if (!running) return
        if (idx >= queue.size) { stopDrawing("Xong!"); return }
        val s = queue[idx]
        if (s.color != cur) {
            val page = Palette.pageOf(s.color)
            if (page != curPage) {
                dispatch(scrollPath(page == 1, pal.toList()), 350) {
                    curPage = page
                    h.postDelayed({ next() }, 600)
                }
                return
            }
            cur = s.color
            val p = Path().apply { moveTo(pal[cur].x, pal[cur].y) }
            dispatch(p, 40) { h.postDelayed({ next() }, 150) }
            return
        }
        idx++
        if (idx % 10 == 0) {
            val pct = idx * 100 / queue.size
            pill?.text = "$pct%"
            setStatus("Đang vẽ $idx/${queue.size}")
        }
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
