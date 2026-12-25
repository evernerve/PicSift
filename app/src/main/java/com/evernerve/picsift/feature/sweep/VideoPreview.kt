package com.evernerve.picsift.feature.sweep

import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import coil3.compose.AsyncImage
import com.evernerve.picsift.core.designsystem.PicSiftColors
import com.evernerve.picsift.core.designsystem.Spacing
import com.evernerve.picsift.data.MediaScanner
import com.evernerve.picsift.domain.model.MediaItem
import androidx.media3.common.MediaItem as ExoMediaItem

/**
 * Creates one ExoPlayer for a sweep session and releases it on the way out.
 *
 * One player, not a pool. The obvious optimisation is a second player pre-buffering the next video,
 * but these are local files: `prepare` costs tens of milliseconds with no network involved, and the
 * stall the user actually noticed came from a database round-trip, not from decoding. A pool is real
 * complexity — two lifecycles, two surfaces, a hand-off — and it stays out until something measured
 * says it is needed.
 */
@Composable
fun rememberSweepPlayer(): ExoPlayer {
    val context = LocalContext.current
    val player = remember {
        ExoPlayer.Builder(context).build().apply {
            // Muted by default. Sound firing unannounced while someone reviews photos in public is
            // a genuinely bad surprise, so audio is opt-in per session.
            volume = 0f
            repeatMode = Player.REPEAT_MODE_ONE
            playWhenReady = true
        }
    }

    DisposableEffect(player) {
        onDispose { player.release() }
    }

    // Stop playback when the app goes to the background. Without this a video keeps decoding behind
    // the launcher, which burns battery for something nobody can see.
    LifecycleResumeEffect(player) {
        player.playWhenReady = true
        onPauseOrDispose { player.playWhenReady = false }
    }

    return player
}

/**
 * Inline video playback for the top card.
 *
 * **A TextureView, not a SurfaceView.** This matters more than it looks. A SurfaceView is a separate
 * window layer punched through the view hierarchy: it ignores Compose's `graphicsLayer`, so during a
 * drag the card would tilt and slide away while the video stayed pinned in place. A TextureView
 * renders inside the hierarchy and therefore honours the transform. It costs a little more memory
 * and a frame of latency; the alternative is visibly broken.
 *
 * Also not media3's PlayerView, which brings its own touch handling and controls. This card lives
 * inside a drag gesture that must receive every event, and a View competing for those touches is the
 * kind of subtle input bug that is miserable to chase later.
 *
 * The Coil still frame stays underneath until the first video frame arrives, because the texture is
 * blank until it has something to draw — without the poster, every video would flash black on
 * arrival, which reads as a loading failure.
 */
@Composable
fun VideoPreview(
    item: MediaItem,
    player: ExoPlayer,
    modifier: Modifier = Modifier,
) {
    val uri = remember(item.id) { MediaScanner.uriFor(item) }
    var firstFrameRendered by remember(item.id) { mutableStateOf(false) }
    var muted by remember { mutableStateOf(true) }

    /**
     * The decoder's own idea of the frame shape, which overrides MediaStore's once known.
     *
     * MediaStore's WIDTH/HEIGHT/ORIENTATION are only as good as whatever wrote the file, and for
     * camera recordings they routinely disagree with what the decoder produces. The decoder cannot
     * be wrong about the frame it is emitting, so it wins; MediaStore is just the opening guess that
     * shapes the poster before playback starts.
     */
    var decodedAspect by remember(item.id) { mutableStateOf<Float?>(null) }

    LaunchedEffect(item.id) {
        firstFrameRendered = false
        player.setMediaItem(ExoMediaItem.fromUri(uri))
        player.prepare()
        player.play()
    }

    DisposableEffect(item.id) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                firstFrameRendered = true
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width <= 0 || videoSize.height <= 0) return
                // pixelWidthHeightRatio covers anamorphic content, where square pixels cannot be
                // assumed. Rotation needs no handling here: on every API level this app supports,
                // the decoder applies it and reports unappliedRotationDegrees as 0.
                decodedAspect =
                    (videoSize.width * videoSize.pixelWidthHeightRatio) / videoSize.height
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    LaunchedEffect(muted) {
        player.volume = if (muted) 0f else 1f
    }

    Box(modifier.background(PicSiftColors.SurfaceHigh), contentAlignment = Alignment.Center) {
        // Poster underneath, shown until the surface has real content.
        if (!firstFrameRendered) {
            AsyncImage(
                model = uri.toString(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }

        val aspect = decodedAspect ?: item.aspectRatio
        AndroidView(
            factory = { context ->
                TextureView(context).also { view ->
                    // Belt and braces: nothing about this view should ever intercept a drag.
                    view.isClickable = false
                    view.isFocusable = false
                    player.setVideoTextureView(view)
                }
            },
            onRelease = { player.clearVideoSurface() },
            modifier = if (aspect != null) {
                Modifier.aspectRatio(aspect)
            } else {
                // Dimensions unknown, so letterboxing is impossible. Filling is the lesser evil
                // over guessing an aspect ratio and distorting the frame.
                Modifier.fillMaxSize()
            },
        )

        MuteToggle(
            muted = muted,
            onToggle = { muted = !muted },
            modifier = Modifier.align(Alignment.TopEnd).padding(Spacing.sm),
        )
    }
}

/**
 * A corner button rather than tap-to-unmute.
 *
 * Tap-anywhere would mean a tap detector sharing the same pointer input as the drag detector, and
 * the two competing over whether a short movement is a tap or the start of a swipe. On the one
 * gesture the whole app depends on, that trade is not worth a saved tap target.
 */
@Composable
private fun MuteToggle(muted: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(PicSiftColors.Surface.copy(alpha = 0.72f))
            .clickable(onClick = onToggle)
            .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
    ) {
        Text(
            text = if (muted) "🔇 tap for sound" else "🔊 sound on",
            style = MaterialTheme.typography.labelSmall,
            color = if (muted) PicSiftColors.OnSurfaceVariant else PicSiftColors.Accent,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
