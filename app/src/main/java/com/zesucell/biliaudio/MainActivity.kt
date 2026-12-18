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
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer

class MainActivity : Activity() {
    private lateinit var linkInput: EditText
    private lateinit var status: TextView
    private lateinit var videoInfo: TextView
    private var resolvedVideoUrl: String? = null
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
            setPadding(0, 24, 0, 10)
        })
        linkInput = EditText(this).apply {
            hint = "粘贴 b23.tv、BV 或 av 链接"
            textSize = 14f
            minLines = 2
            setPadding(18, 14, 18, 14)
        }
        root.addView(linkInput, matchWidth())
        root.addView(Button(this).apply {
            text = "识别视频信息"
            setOnClickListener { identifyVideo() }
        }, matchWidth())
        videoInfo = TextView(this).apply {
            text = "识别后将在这里显示公开的视频标题和作者。"
            textSize = 15f
            setPadding(0, 14, 0, 10)
        }
        root.addView(videoInfo)
        root.addView(Button(this).apply {
            text = "在哔哩哔哩打开视频"
            setOnClickListener {
                val target = resolvedVideoUrl ?: linkInput.text.toString().trim()
                if (target.isNotBlank()) {
                    val normalized = if (target.startsWith("http")) target else "https://$target"
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(normalized)))
                } else linkInput.error = "请先粘贴视频链接"
            }
        }, matchWidth())
        root.addView(TextView(this).apply {
            text = "本地文件处理：选择你有权处理的视频，提取其中已有的 AAC 音轨。"
            textSize = 14f
            setPadding(0, 24, 0, 10)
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
            setPadding(0, 18, 0, 0)
        }
        root.addView(status)
        setContentView(root)
    }

    private fun matchWidth() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    )

    private fun identifyVideo() {
        val raw = linkInput.text.toString().trim()
        if (raw.isEmpty()) {
            linkInput.error = "请先粘贴 B 站视频链接"
            return
        }
        val normalized = if (raw.startsWith("http://") || raw.startsWith("https://")) raw else "https://$raw"
        val uri = try { Uri.parse(normalized) } catch (_: Exception) { null }
        val host = uri?.host?.lowercase()
        val validHost = host == "b23.tv" || host == "bilibili.com" || host?.endsWith(".bilibili.com") == true
        if (uri == null || !validHost || uri.scheme !in listOf("http", "https")) {
            linkInput.error = "请输入有效的 b23.tv 或 bilibili.com 链接"
            return
        }
        status.text = "正在识别公开视频信息…"
        videoInfo.text = ""
        Thread {
            try {
                val finalUrl = resolveUrl(normalized)
                val finalUri = Uri.parse(finalUrl)
                val bvid = Regex("(?i)/video/(BV[0-9A-Za-z]+)").find(finalUri.path ?: "")?.groupValues?.get(1)
                val aid = Regex("(?i)/video/av([0-9]+)").find(finalUri.path ?: "")?.groupValues?.get(1)
                if (bvid == null && aid == null) throw IllegalArgumentException("没有识别到 BV 或 av 视频编号")
                val api = if (bvid != null)
                    "https://api.bilibili.com/x/web-interface/view?bvid=$bvid"
                else "https://api.bilibili.com/x/web-interface/view?aid=$aid"
                val json = JSONObject(httpGet(api))
                if (json.optInt("code", -1) != 0) throw IllegalStateException(json.optString("message", "视频信息暂不可用"))
                val data = json.getJSONObject("data")
                val title = data.optString("title", "未命名视频")
                val owner = data.optJSONObject("owner")?.optString("name", "未知作者") ?: "未知作者"
                val duration = data.optInt("duration", 0)
                val info = "标题：$title\n作者：$owner\n时长：${duration / 60}分${duration % 60}秒\n编号：${bvid ?: "av$aid"}"
                runOnUiThread {
                    resolvedVideoUrl = finalUrl
                    videoInfo.text = info
                    status.text = "识别成功。当前只读取公开视频信息，不会从 B 站下载音轨。"
                }
            } catch (e: Exception) {
                runOnUiThread {
                    status.text = "识别失败：${e.message ?: "网络或视频信息不可用"}"
                    videoInfo.text = "请检查链接是否正确、网络是否可用，或视频是否公开。"
                }
            }
        }.start()
    }

    private fun resolveUrl(value: String): String {
        var current = value
        repeat(5) {
            val connection = URL(current).openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 10000
            connection.readTimeout = 10000
            connection.setRequestProperty("User-Agent", "Mozilla/5.0")
            connection.connect()
            val code = connection.responseCode
            val location = connection.getHeaderField("Location")
            connection.disconnect()
            if (code in 300..399 && !location.isNullOrBlank()) {
                current = URL(URL(current), location).toString()
            } else return current
        }
        return current
    }

    private fun httpGet(value: String): String {
        val connection = URL(value).openConnection() as HttpURLConnection
        connection.connectTimeout = 12000
        connection.readTimeout = 12000
        connection.setRequestProperty("User-Agent", "Mozilla/5.0")
        connection.setRequestProperty("Referer", "https://www.bilibili.com/")
        return try {
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            connection.disconnect()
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
