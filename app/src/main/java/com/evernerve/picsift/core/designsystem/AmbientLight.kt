package com.evernerve.picsift.core.designsystem

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.evernerve.picsift.data.MediaScanner
import com.evernerve.picsift.domain.model.MediaItem

/**
 * The room around a photo, lit by the photo.
 *
 * Decoded at 48 px and blurred at a quarter of the screen size, then scaled up: nobody can tell, and
 * it costs a sixteenth of a full-screen blur. Android 11 has no blur, and there the tiny decode
 * stretched to full size is soft enough on its own.
 *
 * Fades to black towards the bottom, where the controls are.
 */
@Composable
fun AmbientLight(item: MediaItem?, modifier: Modifier = Modifier, strength: Float = 0.5f) {
    val context = LocalContext.current
    Box(modifier.clipToBounds()) {
        Crossfade(targetState = item, animationSpec = tween(450), label = "ambient") { shown ->
            if (shown != null) {
                val request = remember(shown.id) {
                    ImageRequest.Builder(context)
                        .data(MediaScanner.uriFor(shown).toString())
                        .size(48)
                        .build()
                }
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    AsyncImage(
                        model = request,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize(0.25f)
                            .graphicsLayer {
                                scaleX = 4.6f
                                scaleY = 4.6f
                                alpha = strength
                            }
                            .blur(14.dp),
                    )
                }
            }
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to PicSiftColors.Surface.copy(alpha = 0.35f),
                        0.45f to PicSiftColors.Surface.copy(alpha = 0.25f),
                        1f to PicSiftColors.Surface,
                    )
                ),
        )
    }
}
