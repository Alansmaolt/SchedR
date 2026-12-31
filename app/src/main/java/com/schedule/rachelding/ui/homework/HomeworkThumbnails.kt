package com.schedule.rachelding.ui.homework

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal val LocalHomeworkThumbnails = staticCompositionLocalOf { HomeworkThumbnails() }

/** 由详情页持有，关闭作业或切换账号即释放。 */
internal class HomeworkThumbnails {
    private val images = object : LruCache<String, ImageBitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }
    private val locks = Array(3) { Mutex() }

    suspend fun get(url: String, loader: suspend (String) -> ByteArray): ImageBitmap? =
        locks[Math.floorMod(url.hashCode(), locks.size)].withLock {
            images.get(url)?.let { return@withLock it }
            try {
                val bytes = loader(url)
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                opts.inJustDecodeBounds = false
                opts.inSampleSize = 1
                while (maxOf(opts.outWidth, opts.outHeight) / opts.inSampleSize > 512) opts.inSampleSize *= 2
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()?.also { images.put(url, it) }
            } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
        }
}
