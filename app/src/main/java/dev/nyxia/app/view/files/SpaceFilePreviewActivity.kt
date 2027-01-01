package dev.nyxia.app.view.files

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.format.Formatter
import android.view.View
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.widget.Toolbar
import androidx.core.view.isVisible
import dev.nyxia.app.R
import dev.nyxia.app.view.base.BaseActivity
import dev.nyxia.app.view.base.nxTick
import top.niunaijun.blackbox.files.SpaceFileStore
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors

class SpaceFilePreviewActivity : BaseActivity() {

    companion object {
        private const val MAX_EDGE = 2048
        private const val MAX_TEXT_BYTES = 512 * 1024
        private val TEXT_EXTENSIONS = setOf("txt", "md", "json", "xml", "csv", "log")

        fun start(context: Context, userId: Int, relativePath: String) {
            context.startActivity(Intent(context, SpaceFilePreviewActivity::class.java).apply {
                putExtra("userID", userId)
                putExtra("relative_path", relativePath)
            })
        }
    }

    private val executor = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val userId by lazy { currentUserID() }
    private val relativePath by lazy { intent.getStringExtra("relative_path").orEmpty() }

    private lateinit var toolbar: Toolbar
    private lateinit var image: ImageView
    private lateinit var textScroll: ScrollView
    private lateinit var text: TextView
    private lateinit var meta: View
    private lateinit var metaName: TextView
    private lateinit var metaType: TextView
    private lateinit var metaSize: TextView
    private lateinit var loading: ProgressBar
    private lateinit var error: View

    private var mime = "application/octet-stream"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(layoutInflater.inflate(R.layout.activity_space_file_preview, null))
        toolbar = findViewById(R.id.toolbar)
        image = findViewById(R.id.preview_image)
        textScroll = findViewById(R.id.preview_text_scroll)
        text = findViewById(R.id.preview_text)
        meta = findViewById(R.id.preview_meta)
        metaName = findViewById(R.id.preview_meta_name)
        metaType = findViewById(R.id.preview_meta_type)
        metaSize = findViewById(R.id.preview_meta_size)
        loading = findViewById(R.id.preview_loading)
        error = findViewById(R.id.preview_error)

        initToolbar(toolbar, R.string.space_file_preview_title, true)
        File(relativePath).name.takeIf { it.isNotBlank() }?.let {
            toolbar.title = it
            image.contentDescription = it
        }

        findViewById<View>(R.id.preview_open_button).setOnClickListener {
            if (isNativeStyle) it.nxTick()
            sendFile(false)
        }
        findViewById<View>(R.id.preview_share_button).setOnClickListener {
            if (isNativeStyle) it.nxTick()
            sendFile(true)
        }
        findViewById<View>(R.id.preview_back_button).setOnClickListener {
            if (isNativeStyle) it.nxTick()
            finish()
        }

        load()
    }

    private fun load() {
        loading.isVisible = true
        error.isVisible = false
        executor.execute {
            try {
                val store = SpaceFileStore.forUser(userId)
                val file = store.resolve(relativePath)
                if (!file.isFile) throw IOException("Not a file")
                mime = SpaceFileStore.mimeType(file.name)
                val name = file.name
                val size = file.length()
                when {
                    mime.startsWith("image/") -> {
                        val bitmap = try { decodeSampled(file) } catch (_: OutOfMemoryError) { null }
                        onMain { if (bitmap == null) showMeta(name, mime, size) else showImage(bitmap) }
                    }
                    isText(mime, name) -> {
                        val result = readText(file)
                        onMain { showText(result.first, result.second) }
                    }
                    else -> onMain { showMeta(name, mime, size) }
                }
            } catch (_: Exception) {
                onMain { showError() }
            }
        }
    }

    private fun decodeSampled(file: File): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val width = bounds.outWidth
        val height = bounds.outHeight
        if (width <= 0 || height <= 0) return null
        var sample = 1
        while (width / sample > MAX_EDGE || height / sample > MAX_EDGE) sample *= 2
        return BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private fun isText(mimeType: String, name: String): Boolean {
        if (mimeType.startsWith("text/")) return true
        return name.substringAfterLast('.', "").lowercase() in TEXT_EXTENSIONS
    }

    private fun readText(file: File): Pair<String, Boolean> {
        val buffer = ByteArrayOutputStream()
        var truncated = false
        file.inputStream().use { input ->
            val chunk = ByteArray(8192)
            var total = 0
            while (true) {
                val count = input.read(chunk)
                if (count < 0) break
                total += count
                if (total > MAX_TEXT_BYTES) {
                    buffer.write(chunk, 0, count - (total - MAX_TEXT_BYTES))
                    truncated = true
                    break
                }
                buffer.write(chunk, 0, count)
            }
        }
        return buffer.toString("UTF-8") to truncated
    }

    private fun showImage(bitmap: Bitmap) {
        loading.isVisible = false
        findViewById<View>(R.id.preview_actions).isVisible = true
        image.setImageBitmap(bitmap)
        image.isVisible = true
    }

    private fun showText(content: String, truncated: Boolean) {
        loading.isVisible = false
        findViewById<View>(R.id.preview_actions).isVisible = true
        text.text = if (truncated) content + "\n\n… " + getString(R.string.space_file_preview_truncated) else content
        textScroll.isVisible = true
    }

    private fun showMeta(name: String, mimeType: String, size: Long) {
        loading.isVisible = false
        findViewById<View>(R.id.preview_actions).isVisible = true
        metaName.text = name
        metaType.text = mimeType
        metaSize.text = Formatter.formatFileSize(this, size)
        meta.isVisible = true
    }

    private fun showError() {
        loading.isVisible = false
        error.isVisible = true
    }

    private fun sendFile(share: Boolean) {
        if (loading.isVisible) return
        loading.isVisible = true
        executor.execute {
            val copy = runCatching { SpaceFileTransfer.shareUris(this, userId, listOf(relativePath)).single() }
            onMain {
                loading.isVisible = false
                try {
                    val uri = copy.getOrThrow()
                    val send = if (share) Intent(Intent.ACTION_SEND).apply {
                        type = mime
                        putExtra(Intent.EXTRA_STREAM, uri)
                        clipData = android.content.ClipData.newRawUri(null, uri)
                    } else Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime)
                    send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    startActivity(if (share) Intent.createChooser(send, getString(R.string.space_file_preview_share)) else send)
                } catch (_: ActivityNotFoundException) {
                    toast(R.string.space_file_preview_no_handler)
                } catch (_: Exception) {
                    toast(R.string.space_file_preview_failed)
                }
            }
        }
    }

    private fun toast(messageId: Int) =
        Toast.makeText(this, getString(messageId), Toast.LENGTH_SHORT).show()

    private fun onMain(action: () -> Unit) {
        main.post { if (!isFinishing && !isDestroyed) action() }
    }

    override fun onDestroy() {
        executor.shutdownNow()
        main.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
