package com.studytimer.app.data.os

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Movie
import android.graphics.drawable.AnimatedImageDrawable
import android.net.Uri
import android.os.Build
import com.studytimer.app.domain.model.computeScaledBitmapDimensions
import com.studytimer.app.domain.model.ClockImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.DataInputStream
import java.io.InputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

@Suppress("DEPRECATION")
internal sealed interface ClockAnimation {
    data class Drawable(val image: AnimatedImageDrawable) : ClockAnimation
    data class Legacy(val movie: Movie) : ClockAnimation
}

/**
 * Stores an optional user-selected photo or GIF in an app-private clock background file.
 *
 * - Uses Android's system document picker (`OpenDocument`), requiring zero storage permissions.
 * - Uses `ImageDecoder` on API 28+ for automatic EXIF orientation handling and bounded target sizing,
 *   with a safe two-pass `BitmapFactory` fallback on API 26–27.
 * - Writes to a temporary file and atomically replaces the target file without deleting any
 *   previously saved background first, so failed imports never lose an existing photo.
 */
object ClockBackgroundStorage {
    private const val FILE_NAME = "clock_background.jpg"
    private const val MAX_DIMENSION_PX = 1920
    private const val MAX_GIF_DIMENSION_PX = 1024

    fun backgroundFile(context: Context): File =
        File(context.applicationContext.filesDir, FILE_NAME)

    fun exists(context: Context): Boolean {
        val file = backgroundFile(context)
        return file.exists() && file.length() > 0L
    }

    internal suspend fun stageFromUri(context: Context, uri: Uri, stagedFile: File): Bitmap? =
        withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            runCatching {
                val isGif = resolver.openInputStream(uri)?.use(::hasGifSignature) ?: return@runCatching null
                if (isGif) {
                    val input = resolver.openInputStream(uri) ?: return@runCatching null
                    input.use { copyGif(it, stagedFile) }
                    if (!validGif(stagedFile)) return@runCatching null
                } else {
                    val bitmap = decodeScaledBitmap(context, uri) ?: return@runCatching null
                    try {
                        val compressed = FileOutputStream(stagedFile).use { output ->
                            val written = bitmap.compress(Bitmap.CompressFormat.JPEG, 92, output)
                            output.fd.sync()
                            written
                        }
                        if (!compressed) return@runCatching null
                    } finally {
                        bitmap.recycle()
                    }
                }
                BitmapFactory.decodeFile(stagedFile.absolutePath)
            }.getOrNull()
        }

    private fun hasGifSignature(input: InputStream): Boolean {
        val signature = ByteArray(6)
        return runCatching { DataInputStream(input).readFully(signature) }.isSuccess &&
            ClockImage.isGif(signature)
    }

    private fun copyGif(input: InputStream, destination: File) {
        FileOutputStream(destination).use { output ->
            val buffer = ByteArray(8192)
            var size = 0
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                size += count
                require(size <= ClockImage.MAX_BYTES)
                output.write(buffer, 0, count)
            }
            output.fd.sync()
        }
    }

    private fun validGif(file: File): Boolean {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        return bounds.outWidth in 1..MAX_GIF_DIMENSION_PX &&
            bounds.outHeight in 1..MAX_GIF_DIMENSION_PX &&
            runCatching { decodeAnimation(file) != null }.getOrDefault(false)
    }

    @Suppress("DEPRECATION")
    private fun decodeAnimation(file: File): ClockAnimation? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val drawable = ImageDecoder.decodeDrawable(ImageDecoder.createSource(file))
            (drawable as? AnimatedImageDrawable)?.let { ClockAnimation.Drawable(it) }
        } else {
            Movie.decodeFile(file.absolutePath)?.takeIf { it.width() > 0 && it.height() > 0 }
                ?.let { ClockAnimation.Legacy(it) }
        }
    }

    internal suspend fun loadAnimation(
        context: Context,
        file: File = backgroundFile(context),
    ): ClockAnimation? = withContext(Dispatchers.IO) {
        runCatching {
            if (file.inputStream().use(::hasGifSignature)) decodeAnimation(file) else null
        }.getOrNull()
    }

    private fun decodeScaledBitmap(context: Context, uri: Uri): Bitmap? {
        val resolver = context.contentResolver
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // Platform ImageDecoder automatically applies EXIF rotation and scales during decode.
            val source = ImageDecoder.createSource(resolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val scaled = computeScaledBitmapDimensions(
                    rawWidth = info.size.width,
                    rawHeight = info.size.height,
                    maxEdgePx = MAX_DIMENSION_PX,
                )
                if (scaled != null) {
                    decoder.setTargetSize(scaled.first, scaled.second)
                }
            }
        } else {
            // API 26–27 fallback: guard the stream itself; decodeStream returns null by design with inJustDecodeBounds=true.
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            val boundsStream = resolver.openInputStream(uri) ?: return null
            boundsStream.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            val rawW = bounds.outWidth
            val rawH = bounds.outHeight
            if (rawW <= 0 || rawH <= 0) return null

            var sampleSize = 1
            while ((rawW / sampleSize) > MAX_DIMENSION_PX || (rawH / sampleSize) > MAX_DIMENSION_PX) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decodeStream = resolver.openInputStream(uri) ?: return null
            decodeStream.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            }
        }
    }

    private fun replaceAtomically(tempFile: File, targetFile: File) {
        val src = tempFile.toPath()
        val dst = targetFile.toPath()
        try {
            Files.move(
                src,
                dst,
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(src, dst, StandardCopyOption.REPLACE_EXISTING)
        }
    }

    suspend fun loadBitmap(context: Context): Bitmap? = withContext(Dispatchers.IO) {
        val file = backgroundFile(context)
        if (!file.exists() || file.length() <= 0L) return@withContext null
        runCatching {
            BitmapFactory.decodeFile(file.absolutePath)
        }.getOrNull()
    }

    suspend fun clear(context: Context): Boolean = withContext(Dispatchers.IO) {
        val file = backgroundFile(context)
        if (!file.exists()) true else file.delete()
    }

    fun readSavedBytes(context: Context): ByteArray? {
        val file = backgroundFile(context)
        if (!file.exists() || !file.isFile) return null
        val len = file.length()
        if (len <= 0L || len > ClockImage.MAX_BYTES) return null
        return runCatching { file.readBytes() }.getOrNull()
    }

    /**
     * Decodes, validates, downscales (<= 1920px), and compresses raw image bytes from a backup into
     * a temporary staging file WITHOUT touching the currently saved clock background photo.
     */
    suspend fun stageFromBytes(context: Context, rawBytes: ByteArray): File? = withContext(Dispatchers.IO) {
        if (rawBytes.isEmpty() || rawBytes.size > ClockImage.MAX_BYTES) return@withContext null
        val stagedFile = File(context.applicationContext.filesDir, "clock_background_restore.jpg.tmp")

        if (ClockImage.isGif(rawBytes)) {
            val valid = runCatching {
                rawBytes.inputStream().use { copyGif(it, stagedFile) }
                validGif(stagedFile)
            }.getOrDefault(false)
            return@withContext if (valid) stagedFile else {
                stagedFile.delete()
                null
            }
        }
        var bitmap: Bitmap? = null
        var scaled: Bitmap? = null
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
            val rawW = bounds.outWidth
            val rawH = bounds.outHeight
            if (rawW <= 0 || rawH <= 0) return@withContext null

            var sampleSize = 1
            while ((rawW / sampleSize) > MAX_DIMENSION_PX || (rawH / sampleSize) > MAX_DIMENSION_PX) {
                sampleSize *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            bitmap = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, opts) ?: return@withContext null
            val targetDims = computeScaledBitmapDimensions(bitmap.width, bitmap.height, MAX_DIMENSION_PX)
            val finalBitmap = if (targetDims != null) {
                Bitmap.createScaledBitmap(bitmap, targetDims.first, targetDims.second, true).also { scaled = it }
            } else {
                bitmap
            }
            FileOutputStream(stagedFile).use { out ->
                if (!finalBitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)) {
                    runCatching { stagedFile.delete() }
                    return@withContext null
                }
                out.flush()
                runCatching { out.fd.sync() }
            }
            if (!stagedFile.exists() || stagedFile.length() <= 0L) {
                runCatching { stagedFile.delete() }
                return@withContext null
            }
            stagedFile
        } catch (_: Throwable) {
            runCatching { stagedFile.delete() }
            null
        } finally {
            scaled?.recycle()
            bitmap?.recycle()
        }
    }

    fun commitStagedPhoto(context: Context, stagedFile: File): Boolean {
        val target = backgroundFile(context)
        return runCatching {
            replaceAtomically(stagedFile, target)
            target.exists() && target.length() > 0L
        }.getOrDefault(false)
    }

    fun discardStagedPhoto(stagedFile: File?) {
        if (stagedFile != null) runCatching { stagedFile.delete() }
    }

    fun backupCurrentPhoto(context: Context): File? {
        val current = backgroundFile(context)
        if (!current.exists() || current.length() <= 0L) return null
        val backup = File(context.applicationContext.filesDir, "clock_background_prev.jpg.bak")
        return runCatching {
            current.copyTo(backup, overwrite = true)
            backup.takeIf { it.exists() && it.length() > 0L }
        }.getOrNull()
    }

    fun restorePhotoBackup(context: Context, backupFile: File?) {
        val target = backgroundFile(context)
        if (backupFile != null && backupFile.exists() && backupFile.length() > 0L) {
            runCatching { replaceAtomically(backupFile, target) }
        } else {
            runCatching { if (target.exists()) target.delete() }
        }
    }

    fun deletePhotoBackup(backupFile: File?) {
        if (backupFile != null) runCatching { backupFile.delete() }
    }
}
