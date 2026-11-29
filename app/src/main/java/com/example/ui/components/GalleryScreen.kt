package com.example.ui.components

import android.content.Intent
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.example.R
import com.example.model.CapturedMedia
import com.example.model.GalleryFilterTab
import com.example.ui.theme.CameraBlack
import com.example.ui.theme.CameraGlass
import com.example.ui.theme.CameraGlassBorder
import com.example.ui.theme.CameraRed
import com.example.ui.theme.CameraSurface
import com.example.ui.theme.CameraSurfaceElevated
import com.example.ui.theme.CameraTextMuted
import com.example.ui.theme.CameraTextPrimary
import com.example.ui.theme.CameraTextSecondary
import com.example.ui.theme.LocalAccentColor
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

@Composable
fun GalleryScreen(
    items: List<CapturedMedia>,
    selectedIndex: Int?,
    onSelectViewerIndex: (Int) -> Unit,
    onOpenGrid: () -> Unit,
    onClose: () -> Unit,
    onDelete: (CapturedMedia) -> Unit,
    onSaveCopy: (CapturedMedia) -> Unit,
    onLoadExifDetails: suspend (CapturedMedia) -> CapturedMedia,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccentColor.current
    var activeTab by remember { mutableStateOf(GalleryFilterTab.ALL) }
    val filteredItems =
        remember(items, activeTab) {
            when (activeTab) {
                GalleryFilterTab.ALL -> items
                GalleryFilterTab.PHOTOS -> items.filter { !it.isVideo }
                GalleryFilterTab.VIDEOS -> items.filter { it.isVideo }
            }
        }

    BackHandler {
        if (selectedIndex != null) {
            onOpenGrid()
        } else {
            onClose()
        }
    }

    var pendingDelete by remember { mutableStateOf<CapturedMedia?>(null) }
    var infoTarget by remember { mutableStateOf<CapturedMedia?>(null) }
    var resolvedInfo by remember { mutableStateOf<CapturedMedia?>(null) }

    LaunchedEffect(infoTarget) {
        val target = infoTarget
        if (target != null) {
            resolvedInfo = onLoadExifDetails(target)
        } else {
            resolvedInfo = null
        }
    }

    Box(modifier = modifier.fillMaxSize().background(CameraBlack).testTag("gallery_screen")) {
        if (selectedIndex == null || filteredItems.isEmpty()) {
            // Grid Media Browser
            Column(
                modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
            ) {
                // Header
                Row(
                    modifier =
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Box(
                        modifier =
                            Modifier.minimumInteractiveComponentSize()
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(CameraSurfaceElevated)
                                .border(1.dp, CameraGlassBorder, CircleShape)
                                .clickable(onClick = onClose)
                                .testTag("gallery_close_button"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_close_gallery),
                            tint = CameraTextPrimary,
                        )
                    }

                    Text(
                        text = stringResource(R.string.gallery_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = CameraTextPrimary,
                    )

                    Text(
                        text = "${filteredItems.size}",
                        style = MaterialTheme.typography.labelLarge,
                        color = accent,
                        modifier =
                            Modifier.clip(RoundedCornerShape(12.dp))
                                .background(accent.copy(alpha = 0.14f))
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }

                // Filter Tabs: All | Photos | Videos
                Row(
                    modifier =
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GalleryFilterTab.entries.forEach { tab ->
                        val selected = tab == activeTab
                        Box(
                            modifier =
                                Modifier.minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(
                                        if (selected) accent else CameraSurfaceElevated
                                    )
                                    .border(
                                        1.dp,
                                        if (selected) accent else CameraGlassBorder,
                                        RoundedCornerShape(16.dp),
                                    )
                                    .clickable { activeTab = tab }
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                                    .testTag("gallery_tab_${tab.name.lowercase()}"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(tab.labelRes),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) CameraBlack else CameraTextPrimary,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }

                if (filteredItems.isEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Box(
                            modifier =
                                Modifier.size(72.dp)
                                    .clip(CircleShape)
                                    .background(CameraSurface)
                                    .border(1.dp, CameraGlassBorder, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PhotoCamera,
                                contentDescription = null,
                                tint = CameraTextMuted,
                                modifier = Modifier.size(32.dp),
                            )
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = stringResource(R.string.gallery_empty_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = CameraTextPrimary,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.gallery_empty_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = CameraTextSecondary,
                        )
                        Spacer(modifier = Modifier.height(24.dp))
                        TextButton(
                            onClick = onClose,
                            modifier = Modifier.testTag("gallery_done_empty"),
                        ) {
                            Text(stringResource(R.string.action_done), color = accent)
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 112.dp),
                        contentPadding = PaddingValues(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxSize().testTag("gallery_grid"),
                    ) {
                        itemsIndexed(
                            items = filteredItems,
                            key = { _, item -> item.uri.toString() },
                        ) { idx, item ->
                            Box(
                                modifier =
                                    Modifier.aspectRatio(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(CameraSurface)
                                        .clickable { onSelectViewerIndex(idx) }
                                        .testTag("gallery_grid_item_$idx"),
                            ) {
                                AsyncImage(
                                    model = item.uri,
                                    contentDescription = item.displayName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                if (item.isVideo) {
                                    val secs = (item.durationMs / 1000L).toInt()
                                    Row(
                                        modifier =
                                            Modifier.align(Alignment.BottomEnd)
                                                .padding(6.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(CameraBlack.copy(alpha = 0.72f))
                                                .padding(horizontal = 6.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Videocam,
                                            contentDescription = null,
                                            tint = accent,
                                            modifier = Modifier.size(11.dp),
                                        )
                                        Text(
                                            text = String.format(Locale.US, "%d:%02d", secs / 60, secs % 60),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontSize = 10.sp,
                                            color = CameraTextPrimary,
                                        )
                                    }
                                } else if (item.modeLabel == "RAW") {
                                    Text(
                                        text = "RAW",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = CameraBlack,
                                        modifier =
                                            Modifier.align(Alignment.TopEnd)
                                                .padding(6.dp)
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(accent)
                                                .padding(horizontal = 5.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // Full-Screen Swipeable Media Viewer
            val context = LocalContext.current
            val safeInitial = selectedIndex.coerceIn(0, filteredItems.lastIndex)
            val pagerState =
                rememberPagerState(initialPage = safeInitial, pageCount = { filteredItems.size })
            val currentItem = filteredItems.getOrNull(pagerState.currentPage) ?: filteredItems.first()

            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                val item = filteredItems[page]
                if (item.isVideo) {
                    VideoReviewPage(media = item, accent = accent)
                } else {
                    PhotoReviewPage(media = item)
                }
            }

            // Top Viewer Bar
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .background(CameraBlack.copy(alpha = 0.65f))
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Box(
                    modifier =
                        Modifier.minimumInteractiveComponentSize()
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(CameraGlass)
                            .border(1.dp, CameraGlassBorder, CircleShape)
                            .clickable(onClick = onClose)
                            .testTag("viewer_close_button"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.cd_close_gallery),
                        tint = CameraTextPrimary,
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "${pagerState.currentPage + 1} / ${filteredItems.size}",
                        style = MaterialTheme.typography.labelLarge,
                        color = CameraTextPrimary,
                    )
                    val dateText =
                        remember(currentItem.timestampMs) {
                            DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                                .format(Date(currentItem.timestampMs))
                        }
                    Text(
                        text = dateText,
                        style = MaterialTheme.typography.labelSmall,
                        color = CameraTextSecondary,
                    )
                }

                Box(
                    modifier =
                        Modifier.minimumInteractiveComponentSize()
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(CameraGlass)
                            .border(1.dp, CameraGlassBorder, CircleShape)
                            .clickable(onClick = onOpenGrid)
                            .testTag("viewer_open_grid_button"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GridView,
                        contentDescription = stringResource(R.string.gallery_title),
                        tint = CameraTextPrimary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            // Bottom Action Bar: Share | Info | Save Copy | Delete
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(CameraBlack.copy(alpha = 0.78f))
                        .navigationBarsPadding()
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                ViewerActionButton(
                    icon = Icons.Rounded.Share,
                    label = stringResource(R.string.action_share),
                    tint = CameraTextPrimary,
                    tag = "gallery_share_button",
                    onClick = {
                        val mime = if (currentItem.isVideo) "video/*" else "image/*"
                        val shareIntent =
                            Intent(Intent.ACTION_SEND).apply {
                                type = mime
                                putExtra(Intent.EXTRA_STREAM, currentItem.uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                        context.startActivity(
                            Intent.createChooser(shareIntent, currentItem.displayName)
                        )
                    },
                )

                ViewerActionButton(
                    icon = Icons.Rounded.Info,
                    label = stringResource(R.string.action_info),
                    tint = CameraTextPrimary,
                    tag = "gallery_info_button",
                    onClick = { infoTarget = currentItem },
                )

                ViewerActionButton(
                    icon = Icons.Rounded.Download,
                    label = stringResource(R.string.action_save_copy),
                    tint = accent,
                    tag = "gallery_save_copy_button",
                    onClick = { onSaveCopy(currentItem) },
                )

                ViewerActionButton(
                    icon = Icons.Rounded.DeleteOutline,
                    label = stringResource(R.string.action_delete),
                    tint = CameraRed,
                    tag = "gallery_delete_button",
                    onClick = { pendingDelete = currentItem },
                )
            }
        }
    }

    // EXIF / Capture Info Modal
    val infoItem = resolvedInfo ?: infoTarget
    if (infoItem != null) {
        AlertDialog(
            onDismissRequest = { infoTarget = null },
            containerColor = CameraSurface,
            titleContentColor = CameraTextPrimary,
            textContentColor = CameraTextSecondary,
            title = { Text(stringResource(R.string.gallery_info_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    InfoRow("File", infoItem.displayName)
                    if (infoItem.width > 0 && infoItem.height > 0) {
                        InfoRow("Resolution", "${infoItem.width} × ${infoItem.height}")
                    }
                    InfoRow(
                        "Captured",
                        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                            .format(Date(infoItem.timestampMs)),
                    )
                    InfoRow("Mode", infoItem.modeLabel)
                    if (infoItem.sizeBytes > 0L) {
                        val mb = infoItem.sizeBytes / (1024f * 1024f)
                        InfoRow("File Size", String.format(Locale.US, "%.2f MB", mb))
                    }
                    infoItem.isoLabel?.let { InfoRow("ISO", it) }
                    infoItem.shutterLabel?.let { InfoRow("Shutter", it) }
                    infoItem.apertureLabel?.let { InfoRow("Aperture", it) }
                    infoItem.focalLengthLabel?.let { InfoRow("Focal Length", it) }
                    if (infoItem.relativePath.isNotBlank()) {
                        InfoRow("Folder", infoItem.relativePath)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { infoTarget = null }) {
                    Text(stringResource(R.string.action_done), color = accent)
                }
            },
        )
    }

    // Delete Confirmation Dialog
    pendingDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = CameraSurface,
            titleContentColor = CameraTextPrimary,
            textContentColor = CameraTextSecondary,
            title = { Text(stringResource(R.string.delete_confirm_title)) },
            text = { Text(stringResource(R.string.delete_confirm_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDelete = null
                        onDelete(item)
                    },
                    modifier = Modifier.testTag("confirm_delete_button"),
                ) {
                    Text(stringResource(R.string.action_delete), color = CameraRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(stringResource(R.string.action_cancel), color = accent)
                }
            },
        )
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = CameraTextMuted,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = CameraTextPrimary,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ViewerActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    tag: String,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
        modifier =
            Modifier.minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 4.dp)
                .testTag(tag),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(21.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontSize = 10.sp,
            color = tint,
        )
    }
}

@Composable
private fun PhotoReviewPage(media: CapturedMedia) {
    var scale by remember(media.uri) { mutableFloatStateOf(1f) }
    var pan by remember(media.uri) { mutableStateOf(Offset.Zero) }

    Box(
        modifier =
            Modifier.fillMaxSize()
                .pointerInput(media.uri) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (scale > 1.2f) {
                                scale = 1f
                                pan = Offset.Zero
                            } else {
                                scale = 2.4f
                            }
                        }
                    )
                }
                .pointerInput(media.uri) {
                    detectTransformGestures { _, panChange, zoomChange, _ ->
                        val nextScale = (scale * zoomChange).coerceIn(1f, 4f)
                        scale = nextScale
                        pan = if (nextScale > 1f) pan + panChange else Offset.Zero
                    }
                },
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = media.uri,
            contentDescription = media.displayName,
            contentScale = ContentScale.Fit,
            modifier =
                Modifier.fillMaxSize().graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = pan.x
                    translationY = pan.y
                },
        )
    }
}

@Composable
private fun VideoReviewPage(media: CapturedMedia, accent: Color) {
    var isPlaying by remember(media.uri) { mutableStateOf(false) }
    var durationMs by remember(media.uri) { mutableIntStateOf(media.durationMs.toInt().coerceAtLeast(1)) }
    var positionMs by remember(media.uri) { mutableIntStateOf(0) }
    var videoViewRef by remember(media.uri) { mutableStateOf<VideoView?>(null) }

    LaunchedEffect(isPlaying, videoViewRef) {
        val vv = videoViewRef ?: return@LaunchedEffect
        while (isPlaying) {
            positionMs = runCatching { vv.currentPosition }.getOrDefault(0)
            delay(200L)
        }
    }

    Box(
        modifier =
            Modifier.fillMaxSize().clickable {
                val vv = videoViewRef ?: return@clickable
                if (vv.isPlaying) {
                    vv.pause()
                    isPlaying = false
                } else {
                    vv.start()
                    isPlaying = true
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        AndroidView(
            factory = { ctx ->
                VideoView(ctx).apply {
                    setVideoURI(media.uri)
                    setOnPreparedListener { mp ->
                        mp.isLooping = false
                        durationMs = mp.duration.coerceAtLeast(1)
                        seekTo(1)
                    }
                    setOnCompletionListener {
                        isPlaying = false
                        positionMs = durationMs
                    }
                    videoViewRef = this
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        if (!isPlaying) {
            Box(
                modifier =
                    Modifier.size(64.dp)
                        .clip(CircleShape)
                        .background(CameraBlack.copy(alpha = 0.65f))
                        .border(1.5.dp, CameraTextPrimary.copy(alpha = 0.7f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = CameraTextPrimary,
                    modifier = Modifier.size(34.dp),
                )
            }
        }

        // Video Playback Scrubber & Play/Pause Bar above bottom action bar
        Row(
            modifier =
                Modifier.align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 78.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(CameraBlack.copy(alpha = 0.72f))
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = accent,
                modifier =
                    Modifier.size(22.dp).clickable {
                        val vv = videoViewRef ?: return@clickable
                        if (vv.isPlaying) {
                            vv.pause()
                            isPlaying = false
                        } else {
                            vv.start()
                            isPlaying = true
                        }
                    },
            )
            Slider(
                value = positionMs.toFloat().coerceIn(0f, durationMs.toFloat()),
                onValueChange = { pos ->
                    positionMs = pos.toInt()
                    videoViewRef?.seekTo(positionMs)
                },
                valueRange = 0f..durationMs.toFloat(),
                colors =
                    SliderDefaults.colors(
                        thumbColor = accent,
                        activeTrackColor = accent,
                        inactiveTrackColor = CameraGlassBorder,
                    ),
                modifier = Modifier.weight(1f).height(26.dp),
            )
            val secPos = positionMs / 1000
            val secDur = durationMs / 1000
            Text(
                text = String.format(Locale.US, "%d:%02d / %d:%02d", secPos / 60, secPos % 60, secDur / 60, secDur % 60),
                style = MaterialTheme.typography.labelSmall,
                color = CameraTextSecondary,
                fontSize = 10.sp,
            )
        }
    }
}
