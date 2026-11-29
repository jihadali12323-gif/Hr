package com.example.media

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.camera.core.ImageProxy
import com.example.model.AspectRatioOption
import com.example.model.CameraMode
import com.example.model.CapturedMedia
import com.example.model.ColorGradingConfig
import com.example.model.PhotoFilter
import com.example.model.PortraitBlurStyle
import com.example.model.PortraitLighting
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MediaStoreRepository(private val context: Context) {

    private val fileNameFormatter = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US)

    fun createVideoMediaStoreOptions(): Pair<ContentValues, Uri> {
        val name = "VID_${fileNameFormatter.format(Date())}.mp4"
        val values =
            ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(
                        MediaStore.Video.Media.RELATIVE_PATH,
                        "${Environment.DIRECTORY_MOVIES}/Aperture",
                    )
                }
            }
        return values to MediaStore.Video.Media.EXTERNAL_CONTENT_URI
    }

    suspend fun saveCapturedPhoto(
        imageProxy: ImageProxy,
        isFrontCamera: Boolean,
        aspectRatio: AspectRatioOption,
        filter: PhotoFilter,
        colorGrading: ColorGradingConfig = ColorGradingConfig(),
        mode: CameraMode,
        portraitLighting: PortraitLighting,
        portraitBlurStyle: PortraitBlurStyle = PortraitBlurStyle.CREAMY,
        portraitAperture: Float = 2.4f,
        focusNormX: Float = 0.5f,
        focusNormY: Float = 0.43f,
    ): Result<CapturedMedia> =
        withContext(Dispatchers.IO) {
            runCatching {
                val buffer = imageProxy.planes[0].buffer
                val bytes = ByteArray(buffer.remaining())
                buffer.get(bytes)

                val decoded =
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        ?: throw IOException("Failed to decode captured JPEG frame")

                val rotation = imageProxy.imageInfo.rotationDegrees
                val matrix =
                    Matrix().apply {
                        if (rotation != 0) {
                            postRotate(rotation.toFloat())
                        }
                        if (isFrontCamera) {
                            postScale(-1f, 1f)
                        }
                    }

                val orientedBitmap =
                    if (rotation != 0 || isFrontCamera) {
                        Bitmap.createBitmap(
                            decoded,
                            0,
                            0,
                            decoded.width,
                            decoded.height,
                            matrix,
                            true,
                        ).also {
                            if (it !== decoded) decoded.recycle()
                        }
                    } else {
                        decoded
                    }

                val croppedBitmap = cropToAspectRatio(orientedBitmap, aspectRatio)
                if (croppedBitmap !== orientedBitmap) {
                    orientedBitmap.recycle()
                }

                val styledBitmap =
                    applyPhotoStyling(
                        source = croppedBitmap,
                        filter = filter,
                        colorGrading = colorGrading,
                        mode = mode,
                        portraitLighting = portraitLighting,
                        portraitBlurStyle = portraitBlurStyle,
                        portraitAperture = portraitAperture,
                        focusNormX = focusNormX,
                        focusNormY = focusNormY,
                    )
                if (styledBitmap !== croppedBitmap) {
                    croppedBitmap.recycle()
                }

                val timestamp = System.currentTimeMillis()
                val fileName = "IMG_${fileNameFormatter.format(Date(timestamp))}.jpg"
                val contentValues =
                    ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                        put(MediaStore.Images.Media.WIDTH, styledBitmap.width)
                        put(MediaStore.Images.Media.HEIGHT, styledBitmap.height)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            put(
                                MediaStore.Images.Media.RELATIVE_PATH,
                                "${Environment.DIRECTORY_PICTURES}/Aperture",
                            )
                            put(MediaStore.Images.Media.IS_PENDING, 1)
                        }
                    }

                val resolver = context.contentResolver
                val uri =
                    resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, contentValues)
                        ?: throw IOException("Could not create MediaStore image entry")

                try {
                    resolver.openOutputStream(uri)?.use { stream ->
                        if (!styledBitmap.compress(Bitmap.CompressFormat.JPEG, 94, stream)) {
                            throw IOException("Failed to compress JPEG output")
                        }
                    } ?: throw IOException("Failed to open output stream for $uri")

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val publishValues =
                            ContentValues().apply {
                                put(MediaStore.Images.Media.IS_PENDING, 0)
                            }
                        resolver.update(uri, publishValues, null, null)
                    }
                } catch (t: Throwable) {
                    resolver.delete(uri, null, null)
                    throw t
                } finally {
                    styledBitmap.recycle()
                }

                CapturedMedia(
                    uri = uri,
                    isVideo = false,
                    displayName = fileName,
                    timestampMs = timestamp,
                    width = contentValues.getAsInteger(MediaStore.Images.Media.WIDTH) ?: 0,
                    height = contentValues.getAsInteger(MediaStore.Images.Media.HEIGHT) ?: 0,
                    modeLabel = mode.name,
                )
            }
        }

    suspend fun saveBitmapPhoto(
        bitmap: Bitmap,
        filter: PhotoFilter,
        colorGrading: ColorGradingConfig = ColorGradingConfig(),
        mode: CameraMode,
        portraitLighting: PortraitLighting,
        portraitBlurStyle: PortraitBlurStyle = PortraitBlurStyle.CREAMY,
        portraitAperture: Float = 2.4f,
        focusNormX: Float = 0.5f,
        focusNormY: Float = 0.43f,
    ): Result<CapturedMedia> =
        withContext(Dispatchers.IO) {
            runCatching {
                val styledBitmap =
                    applyPhotoStyling(
                        source = bitmap,
                        filter = filter,
                        colorGrading = colorGrading,
                        mode = mode,
                        portraitLighting = portraitLighting,
                        portraitBlurStyle = portraitBlurStyle,
                        portraitAperture = portraitAperture,
                        focusNormX = focusNormX,
                        focusNormY = focusNormY,
                    )
                if (styledBitmap !== bitmap) {
                    bitmap.recycle()
                }

                val timestamp = System.currentTimeMillis()
                val fileName = "IMG_${fileNameFormatter.format(Date(timestamp))}.jpg"
                val contentValues =
                    ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                        put(MediaStore.Images.Media.WIDTH, styledBitmap.width)
                        put(MediaStore.Images.Media.HEIGHT, styledBitmap.height)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            put(
                                MediaStore.Images.Media.RELATIVE_PATH,
                                "${Environment.DIRECTORY_PICTURES}/Aperture",
                            )
                            put(MediaStore.Images.Media.IS_PENDING, 1)
                        }
                    }

                val resolver = context.contentResolver
                val uri =
                    resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, contentValues)
                        ?: throw IOException("Could not create MediaStore image entry")

                try {
                    resolver.openOutputStream(uri)?.use { stream ->
                        if (!styledBitmap.compress(Bitmap.CompressFormat.JPEG, 94, stream)) {
                            throw IOException("Failed to compress JPEG output")
                        }
                    } ?: throw IOException("Failed to open output stream for $uri")

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val publishValues =
                            ContentValues().apply {
                                put(MediaStore.Images.Media.IS_PENDING, 0)
                            }
                        resolver.update(uri, publishValues, null, null)
                    }
                } catch (t: Throwable) {
                    resolver.delete(uri, null, null)
                    throw t
                } finally {
                    styledBitmap.recycle()
                }

                CapturedMedia(
                    uri = uri,
                    isVideo = false,
                    displayName = fileName,
                    timestampMs = timestamp,
                    width = contentValues.getAsInteger(MediaStore.Images.Media.WIDTH) ?: 0,
                    height = contentValues.getAsInteger(MediaStore.Images.Media.HEIGHT) ?: 0,
                    modeLabel = mode.name,
                )
            }
        }

    suspend fun loadOwnedMedia(): List<CapturedMedia> =
        withContext(Dispatchers.IO) {
            val items = mutableListOf<CapturedMedia>()
            val resolver = context.contentResolver

            val imageProjection =
                arrayOf(
                    MediaStore.Images.Media._ID,
                    MediaStore.Images.Media.DISPLAY_NAME,
                    MediaStore.Images.Media.DATE_ADDED,
                    MediaStore.Images.Media.WIDTH,
                    MediaStore.Images.Media.HEIGHT,
                )
            val imageSelection =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    "${MediaStore.Images.Media.RELATIVE_PATH} LIKE ?"
                } else {
                    null
                }
            val imageArgs =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    arrayOf("%Pictures/Aperture%")
                } else {
                    null
                }

            runCatching {
                resolver.query(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    imageProjection,
                    imageSelection,
                    imageArgs,
                    "${MediaStore.Images.Media.DATE_ADDED} DESC",
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                    val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                    val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
                    val wCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.WIDTH)
                    val hCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.HEIGHT)
                    var count = 0
                    while (cursor.moveToNext() && count < 40) {
                        val id = cursor.getLong(idCol)
                        val name = cursor.getString(nameCol) ?: "IMG_$id.jpg"
                        val dateSec = cursor.getLong(dateCol)
                        val uri =
                            ContentUris.withAppendedId(
                                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                                id,
                            )
                        items.add(
                            CapturedMedia(
                                uri = uri,
                                isVideo = false,
                                displayName = name,
                                timestampMs = dateSec * 1000L,
                                width = cursor.getInt(wCol),
                                height = cursor.getInt(hCol),
                                modeLabel = "PHOTO",
                            )
                        )
                        count++
                    }
                }
            }

            val videoProjection =
                arrayOf(
                    MediaStore.Video.Media._ID,
                    MediaStore.Video.Media.DISPLAY_NAME,
                    MediaStore.Video.Media.DATE_ADDED,
                    MediaStore.Video.Media.WIDTH,
                    MediaStore.Video.Media.HEIGHT,
                    MediaStore.Video.Media.DURATION,
                )
            val videoSelection =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    "${MediaStore.Video.Media.RELATIVE_PATH} LIKE ?"
                } else {
                    null
                }
            val videoArgs =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    arrayOf("%Movies/Aperture%")
                } else {
                    null
                }

            runCatching {
                resolver.query(
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    videoProjection,
                    videoSelection,
                    videoArgs,
                    "${MediaStore.Video.Media.DATE_ADDED} DESC",
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                    val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                    val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
                    val wCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.WIDTH)
                    val hCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.HEIGHT)
                    val durCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
                    var count = 0
                    while (cursor.moveToNext() && count < 20) {
                        val id = cursor.getLong(idCol)
                        val name = cursor.getString(nameCol) ?: "VID_$id.mp4"
                        val dateSec = cursor.getLong(dateCol)
                        val uri =
                            ContentUris.withAppendedId(
                                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                                id,
                            )
                        items.add(
                            CapturedMedia(
                                uri = uri,
                                isVideo = true,
                                displayName = name,
                                timestampMs = dateSec * 1000L,
                                width = cursor.getInt(wCol),
                                height = cursor.getInt(hCol),
                                modeLabel = "VIDEO",
                                durationMs = cursor.getLong(durCol),
                            )
                        )
                        count++
                    }
                }
            }

            items.sortedByDescending { it.timestampMs }
        }

    suspend fun deleteMedia(uri: Uri): Boolean =
        withContext(Dispatchers.IO) {
            runCatching { context.contentResolver.delete(uri, null, null) > 0 }.getOrDefault(false)
        }

    private fun cropToAspectRatio(source: Bitmap, aspectRatio: AspectRatioOption): Bitmap {
        val isPortraitFrame = source.height >= source.width
        val targetRatio =
            when (aspectRatio) {
                AspectRatioOption.SQUARE -> 1f
                AspectRatioOption.FOUR_THREE -> if (isPortraitFrame) 3f / 4f else 4f / 3f
                AspectRatioOption.SIXTEEN_NINE -> if (isPortraitFrame) 9f / 16f else 16f / 9f
            }

        val currentRatio = source.width.toFloat() / source.height.toFloat()
        if (kotlin.math.abs(currentRatio - targetRatio) < 0.02f) {
            return source
        }

        val cropWidth: Int
        val cropHeight: Int
        if (currentRatio > targetRatio) {
            cropHeight = source.height
            cropWidth = (cropHeight * targetRatio).roundToInt().coerceAtMost(source.width)
        } else {
            cropWidth = source.width
            cropHeight = (cropWidth / targetRatio).roundToInt().coerceAtMost(source.height)
        }

        val x = ((source.width - cropWidth) / 2).coerceAtLeast(0)
        val y = ((source.height - cropHeight) / 2).coerceAtLeast(0)
        return Bitmap.createBitmap(source, x, y, cropWidth, cropHeight)
    }

    private fun applyPhotoStyling(
        source: Bitmap,
        filter: PhotoFilter,
        colorGrading: ColorGradingConfig,
        mode: CameraMode,
        portraitLighting: PortraitLighting,
        portraitBlurStyle: PortraitBlurStyle,
        portraitAperture: Float,
        focusNormX: Float,
        focusNormY: Float,
    ): Bitmap {
        val combinedMatrix =
            ColorGradingUtils.buildCombinedColorMatrix(
                filter = filter,
                grading = colorGrading,
                mode = mode,
                portraitLighting = portraitLighting,
            )
        val needsPortraitEffect = mode == CameraMode.PORTRAIT
        if (combinedMatrix == null && !needsPortraitEffect) {
            return source
        }

        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        if (combinedMatrix != null) {
            paint.colorFilter = ColorMatrixColorFilter(combinedMatrix)
        }
        canvas.drawBitmap(source, 0f, 0f, paint)

        if (mode == CameraMode.PORTRAIT) {
            PortraitBlurProcessor.applyPortraitBokehToCanvas(
                canvas = canvas,
                source = source,
                aperture = portraitAperture,
                style = portraitBlurStyle,
                focusNormX = focusNormX,
                focusNormY = focusNormY,
                lighting = portraitLighting,
                paint = paint,
            )
        }

        return out
    }
}
