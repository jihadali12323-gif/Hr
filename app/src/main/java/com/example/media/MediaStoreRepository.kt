package com.example.media

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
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
import com.example.model.SaveLocationOption
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MediaStoreRepository(private val context: Context) {

    private val fileNameFormatter = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US)

    fun createVideoMediaStoreOptions(
        saveLocation: SaveLocationOption = SaveLocationOption.ZOOMIFY_PRO,
    ): Pair<ContentValues, Uri> {
        val name = "VID_${fileNameFormatter.format(Date())}.mp4"
        val values =
            ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(
                        MediaStore.Video.Media.RELATIVE_PATH,
                        saveLocation.videoRelativePath,
                    )
                }
            }
        return values to MediaStore.Video.Media.EXTERNAL_CONTENT_URI
    }

    fun createRawDngMediaStoreOptions(
        saveLocation: SaveLocationOption = SaveLocationOption.ZOOMIFY_PRO,
    ): Pair<ContentValues, Uri> {
        val name = "RAW_${fileNameFormatter.format(Date())}.dng"
        val values =
            ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/x-adobe-dng")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(
                        MediaStore.Images.Media.RELATIVE_PATH,
                        saveLocation.imageRelativePath,
                    )
                }
            }
        return values to MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    }

    fun createJpegMediaStoreOptions(
        saveLocation: SaveLocationOption = SaveLocationOption.ZOOMIFY_PRO,
    ): Pair<ContentValues, Uri> {
        val name = "IMG_${fileNameFormatter.format(Date())}.jpg"
        val values =
            ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(
                        MediaStore.Images.Media.RELATIVE_PATH,
                        saveLocation.imageRelativePath,
                    )
                }
            }
        return values to MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    }

    suspend fun saveCapturedPhoto(
        imageProxy: ImageProxy,
        isFrontCamera: Boolean,
        aspectRatio: AspectRatioOption,
        filter: PhotoFilter,
        colorGrading: ColorGradingConfig = ColorGradingConfig(),
        isFilterEnabled: Boolean = true,
        mode: CameraMode,
        portraitLighting: PortraitLighting,
        portraitBlurStyle: PortraitBlurStyle = PortraitBlurStyle.CREAMY,
        portraitAperture: Float = 2.4f,
        focusNormX: Float = 0.5f,
        focusNormY: Float = 0.43f,
        jpegQuality: Int = 95,
        saveLocation: SaveLocationOption = SaveLocationOption.ZOOMIFY_PRO,
        isoLabel: String? = null,
        shutterLabel: String? = null,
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
                        isFilterEnabled = isFilterEnabled,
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
                                saveLocation.imageRelativePath,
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
                        if (!styledBitmap.compress(
                                Bitmap.CompressFormat.JPEG,
                                jpegQuality.coerceIn(70, 100),
                                stream,
                            )
                        ) {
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
                    mimeType = "image/jpeg",
                    relativePath = saveLocation.imageRelativePath,
                    isoLabel = isoLabel,
                    shutterLabel = shutterLabel,
                )
            }
        }

    suspend fun saveBitmapPhoto(
        bitmap: Bitmap,
        filter: PhotoFilter,
        colorGrading: ColorGradingConfig = ColorGradingConfig(),
        isFilterEnabled: Boolean = true,
        mode: CameraMode,
        portraitLighting: PortraitLighting,
        portraitBlurStyle: PortraitBlurStyle = PortraitBlurStyle.CREAMY,
        portraitAperture: Float = 2.4f,
        focusNormX: Float = 0.5f,
        focusNormY: Float = 0.43f,
        jpegQuality: Int = 95,
        saveLocation: SaveLocationOption = SaveLocationOption.ZOOMIFY_PRO,
    ): Result<CapturedMedia> =
        withContext(Dispatchers.IO) {
            runCatching {
                val styledBitmap =
                    applyPhotoStyling(
                        source = bitmap,
                        filter = filter,
                        colorGrading = colorGrading,
                        isFilterEnabled = isFilterEnabled,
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
                                saveLocation.imageRelativePath,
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
                        if (!styledBitmap.compress(
                                Bitmap.CompressFormat.JPEG,
                                jpegQuality.coerceIn(70, 100),
                                stream,
                            )
                        ) {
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
                    mimeType = "image/jpeg",
                    relativePath = saveLocation.imageRelativePath,
                )
            }
        }

    suspend fun saveCopyToStorage(media: CapturedMedia): Result<Uri> =
        withContext(Dispatchers.IO) {
            runCatching {
                val resolver = context.contentResolver
                val collection =
                    if (media.isVideo) MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                val ext =
                    when {
                        media.isVideo -> "mp4"
                        media.displayName.endsWith(".dng", ignoreCase = true) -> "dng"
                        else -> "jpg"
                    }
                val copyName = "COPY_${fileNameFormatter.format(Date())}.$ext"
                val mime =
                    when {
                        media.isVideo -> "video/mp4"
                        ext == "dng" -> "image/x-adobe-dng"
                        else -> "image/jpeg"
                    }
                val values =
                    ContentValues().apply {
                        if (media.isVideo) {
                            put(MediaStore.Video.Media.DISPLAY_NAME, copyName)
                            put(MediaStore.Video.Media.MIME_TYPE, mime)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                put(
                                    MediaStore.Video.Media.RELATIVE_PATH,
                                    "${Environment.DIRECTORY_MOVIES}/ZoomifyPro",
                                )
                                put(MediaStore.Video.Media.IS_PENDING, 1)
                            }
                        } else {
                            put(MediaStore.Images.Media.DISPLAY_NAME, copyName)
                            put(MediaStore.Images.Media.MIME_TYPE, mime)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                put(
                                    MediaStore.Images.Media.RELATIVE_PATH,
                                    "${Environment.DIRECTORY_PICTURES}/ZoomifyPro",
                                )
                                put(MediaStore.Images.Media.IS_PENDING, 1)
                            }
                        }
                    }

                val destUri =
                    resolver.insert(collection, values)
                        ?: throw IOException("Unable to allocate MediaStore copy")
                try {
                    resolver.openInputStream(media.uri)?.use { input ->
                        resolver.openOutputStream(destUri)?.use { output ->
                            input.copyTo(output)
                        } ?: throw IOException("Unable to write copy")
                    } ?: throw IOException("Unable to read source media")

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val publish = ContentValues().apply {
                            put(MediaStore.MediaColumns.IS_PENDING, 0)
                        }
                        resolver.update(destUri, publish, null, null)
                    }
                } catch (t: Throwable) {
                    resolver.delete(destUri, null, null)
                    throw t
                }
                destUri
            }
        }

    suspend fun loadExifDetails(media: CapturedMedia): CapturedMedia =
        withContext(Dispatchers.IO) {
            if (media.isVideo) return@withContext media
            runCatching {
                val resolver = context.contentResolver
                var sizeBytes = media.sizeBytes
                var relPath = media.relativePath
                resolver.query(
                    media.uri,
                    arrayOf(
                        MediaStore.Images.Media.SIZE,
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            MediaStore.Images.Media.RELATIVE_PATH
                        } else {
                            MediaStore.Images.Media.DISPLAY_NAME
                        },
                    ),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        sizeBytes = cursor.getLong(0)
                        relPath = cursor.getString(1) ?: relPath
                    }
                }

                var iso: String? = media.isoLabel
                var shutter: String? = media.shutterLabel
                var focal: String? = media.focalLengthLabel
                var aperture: String? = media.apertureLabel
                resolver.openInputStream(media.uri)?.use { stream ->
                    val exif = ExifInterface(stream)
                    iso =
                        exif.getAttribute(ExifInterface.TAG_ISO_SPEED_RATINGS)
                            ?: exif.getAttribute("PhotographicSensitivity")
                            ?: iso
                    val expTime = exif.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, 0.0)
                    if (expTime > 0.0) {
                        shutter =
                            if (expTime < 1.0) "1/${(1.0 / expTime).roundToInt()}s"
                            else String.format(Locale.US, "%.1fs", expTime)
                    }
                    val focalVal = exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, 0.0)
                    if (focalVal > 0.0) {
                        focal = String.format(Locale.US, "%.1f mm", focalVal)
                    }
                    val fNum = exif.getAttributeDouble(ExifInterface.TAG_F_NUMBER, 0.0)
                    if (fNum > 0.0) {
                        aperture = String.format(Locale.US, "ƒ/%.1f", fNum)
                    }
                }

                media.copy(
                    sizeBytes = sizeBytes,
                    relativePath = relPath,
                    isoLabel = iso,
                    shutterLabel = shutter,
                    focalLengthLabel = focal,
                    apertureLabel = aperture,
                )
            }.getOrDefault(media)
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
                    MediaStore.Images.Media.SIZE,
                    MediaStore.Images.Media.MIME_TYPE,
                )
            val imageSelection =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    "(${MediaStore.Images.Media.RELATIVE_PATH} LIKE ? OR ${MediaStore.Images.Media.RELATIVE_PATH} LIKE ?)"
                } else {
                    null
                }
            val imageArgs =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    arrayOf("%ZoomifyPro%", "%Aperture%")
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
                    val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
                    val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.MIME_TYPE)
                    var count = 0
                    while (cursor.moveToNext() && count < 60) {
                        val id = cursor.getLong(idCol)
                        val name = cursor.getString(nameCol) ?: "IMG_$id.jpg"
                        val dateSec = cursor.getLong(dateCol)
                        val uri =
                            ContentUris.withAppendedId(
                                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                                id,
                            )
                        val isDng = name.endsWith(".dng", ignoreCase = true)
                        items.add(
                            CapturedMedia(
                                uri = uri,
                                isVideo = false,
                                displayName = name,
                                timestampMs = dateSec * 1000L,
                                width = cursor.getInt(wCol),
                                height = cursor.getInt(hCol),
                                modeLabel = if (isDng) "RAW" else "PHOTO",
                                sizeBytes = cursor.getLong(sizeCol),
                                mimeType = cursor.getString(mimeCol) ?: "image/jpeg",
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
                    MediaStore.Video.Media.SIZE,
                    MediaStore.Video.Media.MIME_TYPE,
                )
            val videoSelection =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    "(${MediaStore.Video.Media.RELATIVE_PATH} LIKE ? OR ${MediaStore.Video.Media.RELATIVE_PATH} LIKE ?)"
                } else {
                    null
                }
            val videoArgs =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    arrayOf("%ZoomifyPro%", "%Aperture%")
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
                    val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                    val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.MIME_TYPE)
                    var count = 0
                    while (cursor.moveToNext() && count < 30) {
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
                                sizeBytes = cursor.getLong(sizeCol),
                                mimeType = cursor.getString(mimeCol) ?: "video/mp4",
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
        isFilterEnabled: Boolean,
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
                isFilterEnabled = isFilterEnabled,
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
