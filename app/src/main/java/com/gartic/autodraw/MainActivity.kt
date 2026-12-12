package com.gartic.autodraw

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import java.io.File
import java.io.FileOutputStream

class MainActivity : ComponentActivity() {
    private lateinit var preview: ImageView
    private lateinit var info: TextView
    private lateinit var stepLabel: TextView
    private var src: Bitmap? = null

    private val pick = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) Thread {
            try {
                val bmp = decode(uri)
                FileOutputStream(File(filesDir, "src.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                src = bmp
                refresh()
            } catch (e: Exception) {
                runOnUiThread { Toast.makeText(this, "Không đọc được ảnh", Toast.LENGTH_SHORT).show() }
            }
        }.start()
    }

    private fun decode(uri: Uri): Bitmap {
        val s = ImageDecoder.createSource(contentResolver, uri)
        return ImageDecoder.decodeBitmap(s) { dec, i, _ ->
            dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val m = maxOf(i.size.width, i.size.height)
            dec.setTargetSampleSize(maxOf(1, m / 1500))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(32), dp(16), dp(16))
        }
        fun button(t: String, a: () -> Unit) = Button(this).apply {
            text = t
            isAllCaps = false
            setOnClickListener { a() }
        }

        root.addView(TextView(this).apply { text = "Gartic Auto Draw"; textSize = 22f })
        root.addView(button("1. Bật dịch vụ trợ năng") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        root.addView(button("2. Chọn ảnh") { pick.launch("image/*") })

        stepLabel = TextView(this)
        stepLabel.text = "Cỡ nét: ${Cfg.step(this)} px"
        root.addView(stepLabel)
        root.addView(SeekBar(this).apply {
            max = 70
            progress = Cfg.step(this@MainActivity) - 10
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    stepLabel.text = "Cỡ nét: ${p + 10} px (khớp độ dày cọ trong game)"
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {
                    Cfg.setStep(this@MainActivity, (s?.progress ?: 14) + 10)
                    refresh()
                }
            })
        })

        info = TextView(this)
        root.addView(info)
        preview = ImageView(this).apply {
            adjustViewBounds = true
            maxHeight = dp(420)
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        root.addView(preview)

        root.addView(TextView(this).apply {
            textSize = 14f
            text = "\nCách dùng:\n" +
                "1. Bật dịch vụ \"Gartic Auto Draw\" trong Trợ năng.\n" +
                "2. Chọn ảnh, xem ảnh xem trước (đã đổi sang 22 màu của game).\n" +
                "3. Mở game tới màn vẽ, để bảng màu ở vị trí ban đầu (chưa vuốt). Bảng nút nổi hiện lên.\n" +
                "4. Bấm \"Căn chỉnh\" và chạm theo hướng dẫn: 2 góc khung vẽ, 12 ô màu, rồi app tự cuộn bảng màu và bạn chạm tiếp 10 ô còn lại. App tự lấy màu thật của từng ô. Chỉ cần làm 1 lần.\n" +
                "5. Chọn cọ dày trong game, bấm \"Thử nét\" để xem bề rộng, chỉnh thanh Cỡ nét cho khớp.\n" +
                "6. Bấm \"Vẽ\". Bảng nút sẽ tự thu nhỏ thành biểu tượng; chạm vào để mở lại và bấm Dừng.\n\n" +
                "Bảng nút: kéo ✥ để di chuyển, ◐ đổi độ mờ, – để thu nhỏ."
        })

        setContentView(ScrollView(this).apply { addView(root) })

        val f = File(filesDir, "src.png")
        if (f.exists()) src = BitmapFactory.decodeFile(f.path)
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val bmp = src ?: return
        Thread {
            Cfg.applyColors(this)
            val lay = Quantizer.layout(Cfg.canvas(this), Cfg.step(this), bmp.width, bmp.height)
            val g = Quantizer.grid(bmp, lay.cols, lay.rows)
            val n = Quantizer.plan(g, lay.cols, lay.rows).size
            val pv = Quantizer.preview(g, lay.cols, lay.rows)
            runOnUiThread {
                preview.setImageBitmap(pv)
                info.text = "Lưới ${lay.cols}×${lay.rows} • $n nét • ước tính ~${(n * 0.15).toInt()} giây"
            }
        }.start()
    }
}
