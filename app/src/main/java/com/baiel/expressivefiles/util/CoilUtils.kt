package com.baiel.expressivefiles.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import androidx.core.graphics.drawable.toBitmap
import androidx.core.graphics.drawable.toDrawable
import androidx.core.graphics.scale
import coil.ImageLoader
import coil.decode.DataSource
import coil.decode.Decoder
import coil.decode.VideoFrameDecoder
import coil.disk.DiskCache
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.fetch.SourceResult
import coil.memory.MemoryCache
import coil.request.Options
import coil.size.Dimension
import coil.size.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Call
import java.io.File
import java.security.MessageDigest

class ApkIconFetcher(
    private val data: File,
    private val context: Context,
    private val requestedSize: Size
) : Fetcher {
    override suspend fun fetch(): FetchResult? {
        val cacheDir = context.cacheDir.resolve("apk_icons").apply { if (!exists()) mkdirs() }
        val reqW = (requestedSize.width as? Dimension.Pixels)?.px ?: -1
        val reqH = (requestedSize.height as? Dimension.Pixels)?.px ?: -1
        val cacheFile = cacheDir.resolve("${apkIconCacheKey(data.absolutePath, data.lastModified(), reqW, reqH)}.png")

        if (cacheFile.exists()) {
            Drawable.createFromPath(cacheFile.absolutePath)?.let {
                return DrawableResult(drawable = it, isSampled = true, dataSource = DataSource.DISK)
            }
            cacheFile.delete()
        }

        val pm = context.packageManager
        @Suppress("DEPRECATION")
        val info = pm.getPackageArchiveInfo(data.path, 0) ?: return null
        val appInfo = info.applicationInfo?.apply {
            sourceDir = data.path
            publicSourceDir = data.path
        } ?: return null
        val drawable = appInfo.loadIcon(pm) ?: return null
        val scaled = rasterizeScaled(drawable, reqW, reqH)

        runCatching {
            withContext(Dispatchers.IO) {
                val tmp = File.createTempFile("apk_icon_", ".tmp", cacheDir)
                try {
                    tmp.outputStream().use { scaled.compress(Bitmap.CompressFormat.PNG, 90, it) }
                    if (!tmp.renameTo(cacheFile)) tmp.delete()
                } catch (e: Throwable) {
                    tmp.delete()
                    throw e
                }
            }
        }

        return DrawableResult(drawable = scaled.toDrawable(context.resources), isSampled = true, dataSource = DataSource.DISK)
    }

    private fun rasterizeScaled(drawable: Drawable, reqW: Int, reqH: Int): Bitmap {
        val iw = drawable.intrinsicWidth
        val ih = drawable.intrinsicHeight
        if (iw > 0 && ih > 0) {
            val scale = when {
                reqW > 0 && reqH > 0 -> minOf(reqW.toFloat() / iw, reqH.toFloat() / ih)
                reqW > 0 -> reqW.toFloat() / iw
                reqH > 0 -> reqH.toFloat() / ih
                else -> 1f
            }
            val factor = if (scale.isFinite() && scale < 1f) scale else 1f
            val dstW = (iw * factor).toInt().coerceAtLeast(1)
            val dstH = (ih * factor).toInt().coerceAtLeast(1)
            return drawable.toBitmap(width = dstW, height = dstH)
        }
        return scaleDown(drawable.toBitmap(), reqW, reqH)
    }

    internal fun scaleDown(source: Bitmap, reqW: Int, reqH: Int): Bitmap {
        if ((reqW <= 0 && reqH <= 0) || source.width <= 0 || source.height <= 0) return source
        val scale = when {
            reqW > 0 && reqH > 0 -> minOf(reqW.toFloat() / source.width, reqH.toFloat() / source.height)
            reqW > 0 -> reqW.toFloat() / source.width
            else -> reqH.toFloat() / source.height
        }
        if (!scale.isFinite() || scale >= 1f) return source
        return source.scale((source.width * scale).toInt().coerceAtLeast(1), (source.height * scale).toInt().coerceAtLeast(1))
    }

    class Factory(private val context: Context) : Fetcher.Factory<File> {
        override fun create(data: File, options: Options, imageLoader: ImageLoader): Fetcher? =
            if (data.extension.lowercase() == "apk") ApkIconFetcher(data, context, options.size) else null
    }
}

internal fun apkIconCacheKey(path: String, lastModified: Long, reqWidth: Int, reqHeight: Int): String =
    MessageDigest.getInstance("MD5")
        .digest("$path:$lastModified:$reqWidth x$reqHeight".toByteArray())
        .joinToString("") { "%02x".format(it) }

object DirectVideoDecoderFactory : Decoder.Factory {
    override fun create(result: SourceResult, options: Options, imageLoader: ImageLoader): Decoder =
        VideoFrameDecoder(result.source, options)
    override fun equals(other: Any?) = other === this
    override fun hashCode() = javaClass.hashCode()
}

fun createSharedImageLoader(context: Context): ImageLoader = ImageLoader.Builder(context)
    .components {
        add(VideoFrameDecoder.Factory())
        add(ApkIconFetcher.Factory(context))
    }
    .memoryCache { MemoryCache.Builder(context).maxSizePercent(0.06).build() }
    .diskCache { DiskCache.Builder().directory(context.cacheDir.resolve("image_cache")).maxSizeBytes(32L * 1024 * 1024).build() }
    .allowRgb565(true)
    .allowHardware(true)
    .respectCacheHeaders(false)
    .networkObserverEnabled(false)
    .callFactory(Call.Factory { throw UnsupportedOperationException("Local-only ImageLoader") })
    .build()
