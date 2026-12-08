package com.leafdoc.app.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import com.google.gson.Gson
import com.leafdoc.app.calibration.CalibrationQc
import com.leafdoc.app.calibration.CalibrationResult
import com.leafdoc.app.calibration.CalibrationStatus
import com.leafdoc.app.calibration.DngReader
import com.leafdoc.app.calibration.LeafCalibrator
import com.leafdoc.app.calibration.LinearImage
import com.leafdoc.app.calibration.SrgbDownsampler
import com.leafdoc.app.camera.CapturedImage
import com.leafdoc.app.data.model.LeafSegment
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/** Result of calibrating one capture: QC plus a calibrated display JPEG in the cache (if any). */
data class CaptureCalibration(val qc: CalibrationQc, val displayTempPath: String?) {
    val usable: Boolean get() = displayTempPath != null &&
        (qc.status == CalibrationStatus.PASS || qc.status == CalibrationStatus.WARN)
}

/**
 * Runs the LeafStudio transmittance calibration ([LeafCalibrator], a port of tools/leafcal) on
 * captures. Works on linear data: RAW captures are decoded from the DNG; JPEG/PNG/TIFF captures
 * use the decoded 8-bit sRGB pixels (the in-memory bitmap or the on-disk JPEG) through
 * sRGB → linear. The capture is downsampled to [WORKING_LONG_SIDE] first so the float planes
 * stay small; the original master file is never modified.
 */
@Singleton
class CalibrationRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val gson: Gson
) {
    companion object {
        /** Long side of the calibrated image. ~4 MP keeps the float planes around 50 MB. */
        const val WORKING_LONG_SIDE = 2400
        private const val DISPLAY_JPEG_QUALITY = 95
    }

    /**
     * Calibrates [image]. Must run before the capture's bitmap is recycled and before its DNG
     * is moved to the gallery. Never throws for a bad photo (returns an ERROR QC record);
     * returns null only if the capture has no image data.
     */
    suspend fun calibrate(image: CapturedImage, name: String = ""): CaptureCalibration? =
        withContext(Dispatchers.Default) {
            try {
                val (linear, orientation) = load(image) ?: return@withContext null
                coroutineContext.ensureActive()
                val outcome = LeafCalibrator.calibrateOrError(linear, name)
                coroutineContext.ensureActive()
                val path = outcome.result?.let { writeDisplay(it, orientation) }
                if (!isActive) {
                    // Cancelled (e.g. retake) while writing: don't leave the file in the cache.
                    path?.let { File(it).delete() }
                    throw CancellationException("calibration cancelled")
                }
                Timber.d("LeafStudio calibration %s: %s", outcome.qc.status, outcome.qc.notes)
                CaptureCalibration(outcome.qc, path)
            } catch (e: CancellationException) {
                throw e
            } catch (e: OutOfMemoryError) {
                Timber.w(e, "Calibration ran out of memory")
                CaptureCalibration(CalibrationQc.error(name, "not enough memory to calibrate"), null)
            } catch (e: Exception) {
                Timber.w(e, "Calibration failed")
                CaptureCalibration(CalibrationQc.error(name, e.message ?: "calibration failed"), null)
            }
        }

    /** Copies the calibration results onto a segment row. */
    fun applyTo(segment: LeafSegment, calibration: CaptureCalibration, calibratedImagePath: String?): LeafSegment {
        val qc = calibration.qc
        return segment.copy(
            calibratedImagePath = calibratedImagePath,
            calibrationStatus = qc.status.name,
            calibrationNotes = qc.notes.joinToString("; "),
            transmittanceR = qc.leafTR?.toFloat(),
            transmittanceG = qc.leafTG?.toFloat(),
            transmittanceB = qc.leafTB?.toFloat(),
            mmPerPx = qc.mmPerPx?.toFloat(),
            leafAreaMm2 = qc.leafAreaMm2?.toFloat(),
            calibrationQcJson = gson.toJson(qc),
            leafLengthMm = qc.leafLengthMm?.toFloat(),
            leafWidthMm = qc.leafWidthMm?.toFloat()
        )
    }

    /** Deletes a calibration's cache file (e.g. on retake). */
    fun discard(calibration: CaptureCalibration?) {
        calibration?.displayTempPath?.let { File(it).delete() }
    }

    // ------------------------------------------------------------------ loading

    private fun load(image: CapturedImage): Pair<LinearImage, Int>? {
        image.dngFilePath?.let { dng ->
            val file = File(dng)
            if (file.exists()) {
                val decoded = DngReader.read(file)
                return decoded.image.downsampled(WORKING_LONG_SIDE) to decoded.orientation
            }
        }
        image.bitmap?.let { bmp ->
            if (bmp.isRecycled) return null
            // CameraX bitmaps are already rotated upright.
            return fromBitmap(bmp) to ExifInterface.ORIENTATION_NORMAL
        }
        image.filePath?.let { path ->
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            if (bounds.outWidth <= 0) return null
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= WORKING_LONG_SIDE) sample *= 2
            val bmp = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }) ?: return null
            try {
                val orientation = try {
                    ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
                } catch (e: Exception) {
                    ExifInterface.ORIENTATION_NORMAL
                }
                return fromBitmap(bmp) to orientation
            } finally {
                bmp.recycle()
            }
        }
        return null
    }

    private fun fromBitmap(bmp: Bitmap): LinearImage {
        val w = bmp.width
        return SrgbDownsampler.downsample(w, bmp.height, WORKING_LONG_SIDE) { y, row ->
            bmp.getPixels(row, 0, w, 0, y, w, 1)
        }
    }

    // ------------------------------------------------------------------ output

    private fun writeDisplay(res: CalibrationResult, orientation: Int): String {
        val pixels = LeafCalibrator.displayPixels(res)
        var bmp = Bitmap.createBitmap(pixels, res.width, res.height, Bitmap.Config.ARGB_8888)
        val matrix = orientationMatrix(orientation)
        if (matrix != null) {
            val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
            if (rotated != bmp) bmp.recycle()
            bmp = rotated
        }
        val file = File(context.cacheDir, "calibrated_${System.nanoTime()}.jpg")
        try {
            FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.JPEG, DISPLAY_JPEG_QUALITY, it) }
        } finally {
            bmp.recycle()
        }
        return file.absolutePath
    }

    private fun orientationMatrix(orientation: Int): Matrix? = when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> Matrix().apply { postRotate(90f) }
        ExifInterface.ORIENTATION_ROTATE_180 -> Matrix().apply { postRotate(180f) }
        ExifInterface.ORIENTATION_ROTATE_270 -> Matrix().apply { postRotate(270f) }
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> Matrix().apply { postScale(-1f, 1f) }
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> Matrix().apply { postScale(1f, -1f) }
        else -> null
    }
}
