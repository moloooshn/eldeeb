package com.mohamedsaad.eldeeb.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.mohamedsaad.eldeeb.net.Session
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/**
 * Page thumbnails for the catcher. It reads one image per page - the poster the page itself
 * declared - downscales it to row height and keeps a handful in memory. No image library is
 * worth 2 MB of APK for this.
 */
object Thumbs {

    private val cache = LruCache<String, ImageBitmap>(24)

    suspend fun load(url: String): ImageBitmap? = withContext(Dispatchers.IO) {
        cache.get(url)?.let { return@withContext it }
        runCatching {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 6000
                readTimeout = 6000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", Session.userAgent())
            }
            conn.inputStream.use { stream ->
                val options = BitmapFactory.Options().apply { inSampleSize = 2 }
                val decoded = BitmapFactory.decodeStream(stream, null, options) ?: return@use null
                val height = 160
                val width = (height.toFloat() * decoded.width / decoded.height.coerceAtLeast(1))
                    .toInt().coerceAtLeast(1)
                val scaled = Bitmap.createScaledBitmap(decoded, width, height, true)
                scaled.asImageBitmap().also { cache.put(url, it) }
            }
        }.getOrNull()
    }
}
