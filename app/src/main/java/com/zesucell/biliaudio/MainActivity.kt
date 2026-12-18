package com.zesucell.biliaudio

import android.app.Activity
import android.content.Intent
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.nio.ByteBuffer

class MainActivity : Activity() {
    private lateinit var status: TextView
    private val pickVideo = 1001

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(36, 48, 36, 36) }
        layout.addView(TextView(this).apply { text = "B站音频提取器"; textSize = 24f })
        layout.addView(TextView(this).apply {
            text = "选择手机中有权处理的视频文件，提取其中已有的 AAC 音轨并保存为 M4A。\n\n说明：B 站链接目前只用于打开官方页面，本应用不会下载在线视频或绕过平台访问限制。"
            textSize = 16f; setPadding(0, 24, 0, 24)
        })
        layout.addView(Button(this).apply {
            text = "选择本地视频并提取音频"
            setOnClickListener {
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type = "video/*" }
                startActivityForResult(intent, pickVideo)
            }
        })
        layout.addView(Button(this).apply {
            text = "打开哔哩哔哩"
            setOnClickListener { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.bilibili.com/"))) }
        })
        status = TextView(this).apply { text = "等待选择文件"; textSize = 14f; setPadding(0, 24, 0, 0) }
        layout.addView(status)
        setContentView(layout)
    }

    @Deprecated("Deprecated in Android API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == pickVideo && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            Thread {
                try {
                    val output = extractAac(uri)
                    runOnUiThread { status.text = "提取完成：${output.absolutePath}"; Toast.makeText(this, "已保存到应用专属文件夹", Toast.LENGTH_LONG).show() }
                } catch (e: Exception) {
                    runOnUiThread { status.text = "提取失败：${e.message ?: "文件不支持"}" }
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
            if (format.getString(MediaFormat.KEY_MIME) == "audio/mp4a-latm") { audioTrack = i; audioFormat = format; break }
        }
        if (audioTrack < 0 || audioFormat == null) { extractor.release(); throw IllegalArgumentException("没有找到 AAC 音轨") }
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
        } finally { muxer.release(); extractor.release() }
        return output
    }
}
