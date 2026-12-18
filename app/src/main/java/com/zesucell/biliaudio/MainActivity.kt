package com.zesucell.biliaudio

import android.app.Activity
import android.content.Intent
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.nio.ByteBuffer

class MainActivity : Activity() {
    private lateinit var linkInput: EditText
    private lateinit var status: TextView
    private val pickVideo = 1001

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 36, 28, 28)
        }

        root.addView(TextView(this).apply {
            text = "B站音频提取器"
            textSize = 26f
            setTextColor(0xFF172033.toInt())
        })
        root.addView(TextView(this).apply {
            text = "粘贴 B 站视频链接"
            textSize = 16f
            setPadding(0, 28, 0, 10)
        })

        linkInput = EditText(this).apply {
            hint = "https://b23.tv/ 或 https://www.bilibili.com/video/BV..."
            textSize = 14f
            singleLine = false
            minLines = 2
            setPadding(18, 14, 18, 14)
        }
        root.addView(linkInput, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        root.addView(Button(this).apply {
            text = "打开并识别视频链接"
            setOnClickListener { openBilibiliLink() }
        }, matchWidth())

        root.addView(TextView(this).apply {
            text = "如果你已通过官方方式下载了视频，或拥有该视频文件的处理权限，可以使用下面的功能提取其中已有的 AAC 音轨。"
            textSize = 14f
            setPadding(0, 22, 0, 12)
        })

        root.addView(Button(this).apply {
            text = "选择本地视频并提取音频"
            setOnClickListener {
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "video/*"
                }
                startActivityForResult(intent, pickVideo)
            }
        }, matchWidth())

        status = TextView(this).apply {
            text = "等待粘贴 B 站链接"
            textSize = 14f
            setPadding(0, 22, 0, 0)
        }
        root.addView(status)
        setContentView(root)
    }

    private fun matchWidth() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    )

    private fun openBilibiliLink() {
        val raw = linkInput.text.toString().trim()
        if (raw.isEmpty()) {
            linkInput.error = "请先粘贴 B 站视频链接"
            return
        }
        val normalized = if (raw.startsWith("http://") || raw.startsWith("https://")) raw else "https://$raw"
        val uri = try { Uri.parse(normalized) } catch (_: Exception) { null }
        val host = uri?.host?.lowercase()
        val validHost = host == "b23.tv" || host == "bilibili.com" ||
            (host?.endsWith(".bilibili.com") == true)
        if (uri == null || !validHost || uri.scheme !in listOf("http", "https")) {
            linkInput.error = "请输入有效的 B 站链接（b23.tv 或 bilibili.com）"
            return
        }
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
            status.text = "已交给浏览器或哔哩哔哩官方 App 打开。当前版本不会直接抓取在线视频音轨。"
        } catch (_: Exception) {
            status.text = "无法打开链接，请检查手机是否有可用浏览器。"
        }
    }

    @Deprecated("Deprecated in Android API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == pickVideo && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            Thread {
                try {
                    val output = extractAac(uri)
                    runOnUiThread {
                        status.text = "提取完成：${output.absolutePath}"
                        Toast.makeText(this, "已保存到应用专属 Music 文件夹", Toast.LENGTH_LONG).show()
                    }
                } catch (e: Exception) {
                    runOnUiThread { status.text = "提取失败：${e.message ?: "文件不支持或没有 AAC 音轨"}" }
                }
            }.start()
        }
    }

    private fun extractAac(uri: Uri): File {
        val extractor = MediaExtractor()
        extractor.setDataSource(this, uri, null)
        var audioTrack = -1
        var audioFormat: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val format = extractor.getTrackFormat(i)
            if (format.getString(MediaFormat.KEY_MIME) == "audio/mp4a-latm") {
                audioTrack = i
                audioFormat = format
                break
            }
        }
        if (audioTrack < 0 || audioFormat == null) {
            extractor.release()
            throw IllegalArgumentException("没有找到 AAC 音轨")
        }
        extractor.selectTrack(audioTrack)
        val dir = getExternalFilesDir("Music") ?: filesDir
        val output = File(dir, "audio_${System.currentTimeMillis()}.m4a")
        val muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        try {
            val outTrack = muxer.addTrack(audioFormat)
            muxer.start()
            val buffer = ByteBuffer.allocate(1024 * 1024)
            val info = MediaCodec.BufferInfo()
            while (true) {
                info.offset = 0
                info.size = extractor.readSampleData(buffer, 0)
                if (info.size < 0) break
                info.presentationTimeUs = extractor.sampleTime
                info.flags = extractor.sampleFlags
                muxer.writeSampleData(outTrack, buffer, info)
                extractor.advance()
            }
            muxer.stop()
        } finally {
            muxer.release()
            extractor.release()
        }
        return output
    }
}
