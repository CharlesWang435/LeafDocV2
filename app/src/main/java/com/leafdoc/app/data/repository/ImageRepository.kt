package com.leafdoc.app.data.repository

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.leafdoc.app.data.model.CaptureFormat
import com.leafdoc.app.data.model.ExportSettings
import com.leafdoc.app.data.model.ImageFormat
import com.leafdoc.app.data.model.ExportLocation
import com.leafdoc.app.data.model.EXPORT_BRAND
import com.leafdoc.app.data.model.LeafSession
import com.leafdoc.app.data.model.LeafSegment
import com.leafdoc.app.util.TiffWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ImageRepository @Inject constructor(
    private val context: Context
) {
    private val dateFormat = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)

    companion object {
        // 95% quality is visually identical to 100% but ~40% smaller file size
        private const val DEFAULT_JPEG_QUALITY = 95
        private const val THUMBNAIL_QUALITY = 80
        private const val MAX_STITCH_SIDE = 6000
        // Above this pixel count a JPEG→JPEG export byte-copies the original instead of
        // decoding it into a (potentially 200+ MB) bitmap and re-encoding it.
        private const val BYTE_COPY_PIXELS = 24_000_000L
    }

    private val segmentsDir: File by lazy {
        File(context.filesDir, "segments").apply { mkdirs() }
    }

    private val stitchedDir: File by lazy {
        File(context.filesDir, "stitched").apply { mkdirs() }
    }

    private val thumbnailDir: File by lazy {
        File(context.cacheDir, "thumbnails").apply { mkdirs() }
    }

    // Load-bearing display/AI proxies for masters Android can't decode (TIFF) live in
    // filesDir, NOT cacheDir: the OS evicts cacheDir under storage pressure and
    // clearThumbnailCache() wipes it, which would leave a TIFF segment permanently
    // unviewable and un-diagnosable. These are persistent app data, not throwaway cache.
    private val proxyDir: File by lazy {
        File(context.filesDir, "proxies").apply { mkdirs() }
    }

    // LeafStudio-calibrated display JPEGs, per session (persistent app data, like segments).
    private val calibratedDir: File by lazy {
        File(context.filesDir, "calibrated").apply { mkdirs() }
    }

    /**
     * Moves a calibrated display JPEG (written to the cache during capture review) into the
     * session's calibrated folder and returns its new path.
     */
    suspend fun adoptCalibratedImage(
        tempPath: String,
        sessionId: String,
        segmentIndex: Int
    ): String = withContext(Dispatchers.IO) {
        val dir = File(calibratedDir, sessionId).apply { mkdirs() }
        val src = File(tempPath)
        val dest = File(dir, "calibrated_${segmentIndex}_${dateFormat.format(Date())}.jpg")
        if (!src.renameTo(dest)) {
            src.copyTo(dest, overwrite = true)
            src.delete()
        }
        dest.absolutePath
    }

    suspend fun saveSegmentImage(
        bitmap: Bitmap,
        sessionId: String,
        segmentIndex: Int,
        format: CaptureFormat = CaptureFormat.JPEG,
        quality: Int = DEFAULT_JPEG_QUALITY
    ): String = withContext(Dispatchers.IO) {
        val sessionDir = File(segmentsDir, sessionId).apply { mkdirs() }
        val fileName = "segment_${segmentIndex}_${dateFormat.format(Date())}.${captureExtension(format)}"
        val file = File(sessionDir, fileName)

        FileOutputStream(file).use { out ->
            writeBitmap(bitmap, out, format, quality)
        }

        file.absolutePath
    }

    suspend fun saveStitchedImage(
        bitmap: Bitmap,
        sessionId: String,
        format: CaptureFormat = CaptureFormat.JPEG,
        quality: Int = DEFAULT_JPEG_QUALITY
    ): String = withContext(Dispatchers.IO) {
        val fileName = "stitched_${sessionId}_${dateFormat.format(Date())}.${captureExtension(format)}"
        val file = File(stitchedDir, fileName)

        FileOutputStream(file).use { out ->
            writeBitmap(bitmap, out, format, quality)
        }

        file.absolutePath
    }

    /**
     * Moves an already-encoded capture file (e.g. a full-sensor JPEG written straight from
     * the Camera2 ImageReader) into the session's segments directory — no decode/re-encode,
     * preserving the original bytes and avoiding a huge bitmap allocation.
     */
    suspend fun saveSegmentFile(
        srcPath: String,
        sessionId: String,
        segmentIndex: Int
    ): String = withContext(Dispatchers.IO) {
        val sessionDir = File(segmentsDir, sessionId).apply { mkdirs() }
        val src = File(srcPath)
        val ext = src.extension.ifEmpty { "jpg" }
        val dest = File(sessionDir, "segment_${segmentIndex}_${dateFormat.format(Date())}.$ext")
        if (!src.renameTo(dest)) {
            src.copyTo(dest, overwrite = true)
            src.delete()
        }
        dest.absolutePath
    }

    /**
     * Saves a captured RAW/DNG master to shared storage (Pictures/LeafStudio) so it's immediately
     * available in the device gallery / Files for off-device scientific use. Consumes the temp file.
     */
    suspend fun saveRawToGallery(srcPath: String, fileName: String): Boolean = withContext(Dispatchers.IO) {
        val src = File(srcPath)
        if (!src.exists()) return@withContext false
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val contentValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, "image/x-adobe-dng")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/$EXPORT_BRAND")
                }
                val uri = context.contentResolver.insert(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI, contentValues
                ) ?: return@withContext false
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    src.inputStream().use { it.copyTo(out) }
                }
            } else {
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                    EXPORT_BRAND
                ).apply { mkdirs() }
                src.copyTo(File(dir, fileName), overwrite = true)
            }
            src.delete()
            true
        } catch (e: Exception) {
            false
        }
    }

    /** File extension for a captured segment/stitched image in the given format. */
    private fun captureExtension(format: CaptureFormat): String = when (format) {
        CaptureFormat.JPEG -> "jpg"
        CaptureFormat.PNG -> "png"
        CaptureFormat.TIFF -> "tiff"
        CaptureFormat.RAW_DNG -> "jpg" // RAW path handled separately; defensive fallback
    }

    /** Encodes [bitmap] to [out] in the given capture format (lossless for PNG/TIFF). */
    private fun writeBitmap(bitmap: Bitmap, out: OutputStream, format: CaptureFormat, quality: Int) {
        when (format) {
            CaptureFormat.JPEG -> bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            CaptureFormat.PNG -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            CaptureFormat.TIFF -> TiffWriter.write(bitmap, out)
            CaptureFormat.RAW_DNG -> bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
        }
    }

    /**
     * Creates a displayable JPEG thumbnail directly from an in-memory bitmap.
     * Used at capture time so PNG/TIFF segments (which Coil/BitmapFactory can't render)
     * still have a viewable thumbnail in the gallery and results screens.
     */
    suspend fun createThumbnailFromBitmap(
        bitmap: Bitmap,
        sessionId: String,
        segmentIndex: Int,
        // Doubles as the in-app display/AI proxy for formats Android can't decode (TIFF),
        // so keep it reasonably large rather than a tiny thumbnail.
        maxSize: Int = 1024
    ): String = withContext(Dispatchers.IO) {
        // Persisted in proxyDir (filesDir), not thumbnailDir (cacheDir) — see proxyDir docs.
        val thumbnailFile = File(proxyDir, "thumb_${sessionId}_${segmentIndex}_${dateFormat.format(Date())}.jpg")

        val scale = (maxOf(bitmap.width, bitmap.height) / maxSize).coerceAtLeast(1)
        val thumb = if (scale > 1) {
            Bitmap.createScaledBitmap(bitmap, bitmap.width / scale, bitmap.height / scale, true)
        } else {
            bitmap
        }

        FileOutputStream(thumbnailFile).use { out ->
            thumb.compress(Bitmap.CompressFormat.JPEG, THUMBNAIL_QUALITY, out)
        }
        if (thumb != bitmap) thumb.recycle()

        thumbnailFile.absolutePath
    }

    /**
     * Writes a transient, downsampled JPEG preview of an in-memory capture to the cache and
     * returns its path. Used by Simple-mode review so the overlay can render the capture via
     * Coil (off a file) instead of holding the live full-res bitmap in composition — which would
     * crash if the ViewModel recycled it mid-draw. Caller is responsible for deleting it.
     */
    suspend fun saveReviewPreview(bitmap: Bitmap, maxSize: Int = 1600): String = withContext(Dispatchers.IO) {
        val file = File(context.cacheDir, "review_${System.nanoTime()}.jpg")
        val scale = (maxOf(bitmap.width, bitmap.height) / maxSize).coerceAtLeast(1)
        val preview = if (scale > 1) {
            Bitmap.createScaledBitmap(bitmap, bitmap.width / scale, bitmap.height / scale, true)
        } else {
            bitmap
        }
        FileOutputStream(file).use { out ->
            preview.compress(Bitmap.CompressFormat.JPEG, 90, out)
        }
        if (preview != bitmap) preview.recycle()
        file.absolutePath
    }

    suspend fun createThumbnail(
        imagePath: String,
        maxSize: Int = 256
    ): String = withContext(Dispatchers.IO) {
        val originalFile = File(imagePath)
        val thumbnailFile = File(thumbnailDir, "thumb_${originalFile.name}")

        if (thumbnailFile.exists()) {
            return@withContext thumbnailFile.absolutePath
        }

        val options = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        BitmapFactory.decodeFile(imagePath, options)

        val scale = maxOf(options.outWidth, options.outHeight) / maxSize
        options.inSampleSize = scale.coerceAtLeast(1)
        options.inJustDecodeBounds = false

        val bitmap = BitmapFactory.decodeFile(imagePath, options)
            ?: return@withContext imagePath

        FileOutputStream(thumbnailFile).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 80, out)
        }
        bitmap.recycle()

        thumbnailFile.absolutePath
    }

    /**
     * Decodes a frame for stitching/processing. Full-sensor captures (50–200 MP) are subsampled
     * so their long side stays ≤ [MAX_STITCH_SIDE]; decoding several at full size would OOM.
     * Standard ~12 MP frames are below the cap and decode at full resolution.
     */
    suspend fun loadBitmap(imagePath: String): Bitmap? = withContext(Dispatchers.IO) {
        decodeCapped(imagePath)
    }

    suspend fun loadBitmaps(imagePaths: List<String>): List<Bitmap> = withContext(Dispatchers.IO) {
        imagePaths.mapNotNull { decodeCapped(it) }
    }

    private fun decodeCapped(path: String): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_STITCH_SIDE) sample *= 2
        BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
    } catch (e: Exception) {
        null
    } catch (e: OutOfMemoryError) {
        null
    }

    suspend fun exportImage(
        imagePath: String,
        settings: ExportSettings,
        customFileName: String? = null
    ): Uri? = withContext(Dispatchers.IO) {
        val sourceFile = File(imagePath)
        if (!sourceFile.exists()) return@withContext null

        // Masters Android can't decode (TIFF/DNG): export the original bytes losslessly,
        // keeping the source extension/mime instead of re-encoding to the raster export format.
        val srcExt = sourceFile.extension.lowercase()
        if (srcExt == "tiff" || srcExt == "tif" || srcExt == "dng") {
            val base = customFileName?.substringBeforeLast('.')
                ?: "${EXPORT_BRAND}_${dateFormat.format(Date())}"
            val mime = if (srcExt == "dng") "image/x-adobe-dng" else "image/tiff"
            return@withContext exportRawBytes(sourceFile, "$base.$srcExt", mime, settings)
        }

        val fileName = customFileName
            ?: "${EXPORT_BRAND}_${dateFormat.format(Date())}.${settings.format.extension}"

        // Full-sensor JPEGs exported as JPEG: copy the original bytes (lossless, keeps EXIF,
        // no giant bitmap). Smaller images still go through the re-encode path below.
        if ((srcExt == "jpg" || srcExt == "jpeg") && settings.format == ImageFormat.JPEG) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(imagePath, bounds)
            if (bounds.outWidth.toLong() * bounds.outHeight > BYTE_COPY_PIXELS) {
                return@withContext exportRawBytes(sourceFile, fileName, "image/jpeg", settings)
            }
        }

        val bitmap = BitmapFactory.decodeFile(imagePath) ?: return@withContext null

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                exportToMediaStore(bitmap, fileName, settings)
            } else {
                exportToExternalStorage(bitmap, fileName, settings)
            }
        } finally {
            bitmap.recycle()
        }
    }

    /** Copies an already-encoded file (TIFF/DNG) into the chosen export location, losslessly. */
    private fun exportRawBytes(
        src: File,
        fileName: String,
        mimeType: String,
        settings: ExportSettings
    ): Uri? {
        // MediaStore is picky: the Images collection only allows Pictures/DCIM, while the Files
        // collection only allows Download/Documents. Route each directory to the right collection.
        val subDir = when (settings.exportLocation) {
            ExportLocation.DOCUMENTS_FOLDER -> Environment.DIRECTORY_DOCUMENTS
            ExportLocation.DOWNLOADS_FOLDER -> Environment.DIRECTORY_DOWNLOADS
            else -> Environment.DIRECTORY_PICTURES
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val collection = if (subDir == Environment.DIRECTORY_PICTURES) {
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            } else {
                MediaStore.Files.getContentUri("external")
            }
            val contentValues = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "$subDir/$EXPORT_BRAND")
            }
            val uri = context.contentResolver.insert(collection, contentValues) ?: return null
            context.contentResolver.openOutputStream(uri)?.use { out ->
                src.inputStream().use { it.copyTo(out) }
            }
            uri
        } else {
            val dir = File(Environment.getExternalStoragePublicDirectory(subDir), EXPORT_BRAND).apply { mkdirs() }
            val dest = File(dir, fileName)
            src.copyTo(dest, overwrite = true)
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", dest)
        }
    }

    private fun exportToMediaStore(
        bitmap: Bitmap,
        fileName: String,
        settings: ExportSettings
    ): Uri? {
        val relativePath = when (settings.exportLocation) {
            ExportLocation.PICTURES_FOLDER -> "${Environment.DIRECTORY_PICTURES}/$EXPORT_BRAND"
            ExportLocation.DOCUMENTS_FOLDER -> "${Environment.DIRECTORY_DOCUMENTS}/$EXPORT_BRAND"
            ExportLocation.DOWNLOADS_FOLDER -> "${Environment.DIRECTORY_DOWNLOADS}/$EXPORT_BRAND"
            ExportLocation.CUSTOM -> "${Environment.DIRECTORY_PICTURES}/$EXPORT_BRAND"
        }

        val contentValues = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, settings.format.mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
        }

        val uri = context.contentResolver.insert(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            contentValues
        ) ?: return null

        context.contentResolver.openOutputStream(uri)?.use { outputStream ->
            writeBitmapToStream(bitmap, outputStream, settings)
        }

        return uri
    }

    private fun exportToExternalStorage(
        bitmap: Bitmap,
        fileName: String,
        settings: ExportSettings
    ): Uri? {
        val baseDir = when (settings.exportLocation) {
            ExportLocation.PICTURES_FOLDER ->
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
            ExportLocation.DOCUMENTS_FOLDER ->
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
            ExportLocation.DOWNLOADS_FOLDER ->
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            ExportLocation.CUSTOM ->
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
        }

        val leafDocDir = File(baseDir, EXPORT_BRAND).apply { mkdirs() }
        val file = File(leafDocDir, fileName)

        FileOutputStream(file).use { outputStream ->
            writeBitmapToStream(bitmap, outputStream, settings)
        }

        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    /**
     * Exports all segments from a session as individual image files.
     * Returns list of exported URIs.
     */
    suspend fun exportAllSegments(
        session: LeafSession,
        segments: List<LeafSegment>,
        settings: ExportSettings,
        onProgress: ((current: Int, total: Int) -> Unit)? = null
    ): List<Uri> = withContext(Dispatchers.IO) {
        val exportedUris = mutableListOf<Uri>()

        segments.forEachIndexed { index, segment ->
            onProgress?.invoke(index + 1, segments.size)

            val fileName = buildSegmentFileName(session, segment, settings.format)
            val uri = exportImage(segment.imagePath, settings, fileName)

            if (uri != null) {
                exportedUris.add(uri)
            }
        }

        exportedUris
    }

    private fun buildSegmentFileName(
        session: LeafSession,
        segment: LeafSegment,
        format: ImageFormat
    ): String {
        val parts = mutableListOf<String>()
        parts.add(EXPORT_BRAND)

        if (session.farmerId.isNotEmpty()) {
            parts.add(session.farmerId.take(20))
        }
        if (session.fieldId.isNotEmpty()) {
            parts.add(session.fieldId.take(20))
        }
        if (session.treatment.isNotEmpty()) {
            parts.add(session.treatment.take(20))
        }
        parts.add("Leaf${session.leafNumber}")

        // Add frame label if present
        if (segment.frameLabel != null) {
            parts.add(segment.frameLabel.replace(" ", "_"))  // "Frame_3"
        } else {
            parts.add("Segment${segment.segmentIndex + 1}")
        }

        val timestamp = dateFormat.format(Date(segment.capturedAt))
        parts.add(timestamp)

        return "${parts.joinToString("_")}.${format.extension}"
    }

    private fun writeBitmapToStream(
        bitmap: Bitmap,
        outputStream: OutputStream,
        settings: ExportSettings
    ) {
        when (settings.format) {
            ImageFormat.JPEG -> bitmap.compress(Bitmap.CompressFormat.JPEG, settings.quality, outputStream)
            ImageFormat.PNG -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, outputStream)
            ImageFormat.TIFF -> TiffWriter.write(bitmap, outputStream)
        }
    }

    suspend fun deleteSessionImages(sessionId: String) = withContext(Dispatchers.IO) {
        // Delete segments
        val sessionSegmentsDir = File(segmentsDir, sessionId)
        sessionSegmentsDir.deleteRecursively()
        File(calibratedDir, sessionId).deleteRecursively()

        // Delete stitched images for this session
        stitchedDir.listFiles()?.filter { it.name.contains(sessionId) }?.forEach {
            it.delete()
        }

        // Delete the session's display/AI proxies (filenames are thumb_<sessionId>_...)
        proxyDir.listFiles()?.filter { it.name.contains(sessionId) }?.forEach {
            it.delete()
        }
    }

    suspend fun deleteImage(imagePath: String) = withContext(Dispatchers.IO) {
        File(imagePath).delete()
    }

    suspend fun getStorageUsage(): StorageInfo = withContext(Dispatchers.IO) {
        val segmentsSize = (segmentsDir.walkTopDown() + calibratedDir.walkTopDown())
            .filter { it.isFile }.sumOf { it.length() }
        val stitchedSize = stitchedDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        val thumbnailSize = (thumbnailDir.walkTopDown() + proxyDir.walkTopDown())
            .filter { it.isFile }.sumOf { it.length() }

        StorageInfo(
            segmentsBytes = segmentsSize,
            stitchedBytes = stitchedSize,
            thumbnailBytes = thumbnailSize,
            totalBytes = segmentsSize + stitchedSize + thumbnailSize
        )
    }

    suspend fun clearThumbnailCache() = withContext(Dispatchers.IO) {
        // Only the throwaway 256px thumbnails. Do NOT touch proxyDir — those are the only
        // renderable copy of TIFF segments and deleting them is permanent data loss.
        thumbnailDir.deleteRecursively()
        thumbnailDir.mkdirs()
    }

    fun getImageUri(imagePath: String): Uri {
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            File(imagePath)
        )
    }
}

data class StorageInfo(
    val segmentsBytes: Long,
    val stitchedBytes: Long,
    val thumbnailBytes: Long,
    val totalBytes: Long
) {
    fun formatSize(bytes: Long): String {
        return when {
            bytes < 1024 -> "$bytes B"
            bytes < 1024 * 1024 -> "${bytes / 1024} KB"
            bytes < 1024 * 1024 * 1024 -> "${bytes / (1024 * 1024)} MB"
            else -> "${"%.2f".format(bytes / (1024.0 * 1024 * 1024))} GB"
        }
    }
}
