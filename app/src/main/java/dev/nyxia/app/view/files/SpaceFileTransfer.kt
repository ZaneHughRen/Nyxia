package dev.nyxia.app.view.files

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import top.niunaijun.blackbox.files.SpaceFileStore
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit

internal object SpaceFileTransfer {
    const val MAX_SHARE = 100

    // Give recipients time to read the copy, then expire it on the next visit.
    fun prune(context: Context) {
        val cutoff = System.currentTimeMillis() - TimeUnit.HOURS.toMillis(24)
        val cache = File(context.cacheDir.canonicalFile, "space_share")
        if (cache.canonicalFile != cache.absoluteFile) return
        cache.listFiles()?.forEach { batch ->
            if (batch.lastModified() < cutoff) removeBatch(batch)
        }
    }

    fun shareUris(context: Context, userId: Int, relativePaths: List<String>): ArrayList<Uri> {
        require(relativePaths.size in 1..MAX_SHARE)
        val store = SpaceFileStore.forUser(userId)
        val batch = File(context.cacheDir.canonicalFile, "space_share/${UUID.randomUUID()}")
        if (batch.canonicalFile != batch.absoluteFile || !batch.mkdirs()) throw IOException("Share cache unavailable")
        try {
            val uris = ArrayList<Uri>(relativePaths.size)
            relativePaths.forEachIndexed { index, path ->
                val dir = File(batch, index.toString())
                if (!dir.mkdir()) throw IOException("Cannot stage file")
                val target = File(dir, store.resolve(path).name)
                target.outputStream().use { store.copyTo(path, it) }
                uris.add(FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", target))
            }
            return uris
        } catch (e: Exception) {
            removeBatch(batch)
            throw e
        }
    }

    private fun removeBatch(batch: File) {
        runCatching {
            if (batch.canonicalFile != batch.absoluteFile) return
            batch.listFiles()?.forEach { dir ->
                if (dir.canonicalFile == dir.absoluteFile) dir.listFiles()?.forEach { it.delete() }
                dir.delete()
            }
            batch.delete()
        }
    }
}
