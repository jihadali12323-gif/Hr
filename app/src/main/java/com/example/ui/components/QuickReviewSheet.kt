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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.example.R
import com.example.model.CapturedMedia
import com.example.ui.theme.CameraBlack
import com.example.ui.theme.CameraGlass
import com.example.ui.theme.CameraGlassBorder
import com.example.ui.theme.CameraRed
import com.example.ui.theme.CameraSurface
import com.example.ui.theme.CameraTextMuted
import com.example.ui.theme.CameraTextPrimary
import com.example.ui.theme.CameraTextSecondary
import com.example.ui.theme.CameraYellow
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@Composable
fun QuickReviewSheet(
    items: List<CapturedMedia>,
    initialIndex: Int,
    onClose: () -> Unit,
    onDelete: (CapturedMedia) -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onClose)

    val context = LocalContext.current
    var pendingDelete by remember { mutableStateOf<CapturedMedia?>(null) }

    Box(modifier = modifier.fillMaxSize().background(CameraBlack).testTag("quick_review_sheet")) {
        if (items.isEmpty()) {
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
                TextButton(onClick = onClose, modifier = Modifier.testTag("gallery_done_empty")) {
                    Text(stringResource(R.string.action_done), color = CameraYellow)
                }
            }
        } else {
            val safeInitial = initialIndex.coerceIn(0, items.lastIndex)
            val pagerState = rememberPagerState(initialPage = safeInitial, pageCount = { items.size })
            val currentItem = items.getOrNull(pagerState.currentPage) ?: items.first()

            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                val item = items[page]
                if (item.isVideo) {
                    VideoReviewPage(media = item)
                } else {
                    PhotoReviewPage(media = item)
                }
            }

            // Top Action Bar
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
                            .testTag("gallery_close_button"),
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
                        text = "${pagerState.currentPage + 1} / ${items.size}",
                        style = MaterialTheme.typography.labelLarge,
                        color = CameraTextPrimary,
                    )
                    val dateText =
                        remember(currentItem.timestampMs) {
                            DateFormat.getTimeInstance(DateFormat.SHORT)
                                .format(Date(currentItem.timestampMs))
                        }
                    Text(
                        text = dateText,
                        style = MaterialTheme.typography.labelSmall,
                        color = CameraTextSecondary,
                    )
                }

                Spacer(modifier = Modifier.size(40.dp))
            }

            // Bottom Share & Delete Bar
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(CameraBlack.copy(alpha = 0.72f))
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Box(
                    modifier =
                        Modifier.minimumInteractiveComponentSize()
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(CameraGlass)
                            .border(1.dp, CameraGlassBorder, CircleShape)
                            .clickable {
                                val mime = if (currentItem.isVideo) "video/*" else "image/jpeg"
                                val shareIntent =
                                    Intent(Intent.ACTION_SEND).apply {
                                        type = mime
                                        putExtra(Intent.EXTRA_STREAM, currentItem.uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                context.startActivity(
                                    Intent.createChooser(shareIntent, currentItem.displayName)
                                )
                            }
                            .testTag("gallery_share_button"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = stringResource(R.string.cd_share_media),
                        tint = CameraTextPrimary,
                        modifier = Modifier.size(20.dp),
                    )
                }

                val metaLabel =
                    if (currentItem.isVideo) {
                        val secs = (currentItem.durationMs / 1000L).toInt()
                        String.format(Locale.US, "VIDEO • %02d:%02d", secs / 60, secs % 60)
                    } else if (currentItem.width > 0 && currentItem.height > 0) {
                        "${currentItem.width}×${currentItem.height}"
                    } else {
                        currentItem.modeLabel
                    }

                Text(
                    text = metaLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = CameraTextSecondary,
                    modifier =
                        Modifier.clip(RoundedCornerShape(14.dp))
                            .background(CameraSurface)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                )

                Box(
                    modifier =
                        Modifier.minimumInteractiveComponentSize()
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(CameraGlass)
                            .border(1.dp, CameraGlassBorder, CircleShape)
                            .clickable { pendingDelete = currentItem }
                            .testTag("gallery_delete_button"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = stringResource(R.string.cd_delete_media),
                        tint = CameraRed,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }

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
                    Text(stringResource(R.string.action_cancel), color = CameraYellow)
                }
            },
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
private fun VideoReviewPage(media: CapturedMedia) {
    var isPlaying by remember(media.uri) { mutableStateOf(false) }
    var videoViewRef by remember(media.uri) { mutableStateOf<VideoView?>(null) }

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
                        seekTo(1)
                    }
                    setOnCompletionListener { isPlaying = false }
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
    }
}
