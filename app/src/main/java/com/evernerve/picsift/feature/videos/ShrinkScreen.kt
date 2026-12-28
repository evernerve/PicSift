package com.evernerve.picsift.feature.videos

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.evernerve.picsift.core.designsystem.Corner
import com.evernerve.picsift.core.designsystem.MainButton
import com.evernerve.picsift.core.designsystem.PicSiftColors
import com.evernerve.picsift.core.designsystem.PicSiftIcons
import com.evernerve.picsift.core.designsystem.RoundButton
import com.evernerve.picsift.core.designsystem.Spacing
import com.evernerve.picsift.core.designsystem.formatBytes
import com.evernerve.picsift.core.designsystem.formatDuration
import com.evernerve.picsift.core.designsystem.pressable
import com.evernerve.picsift.core.designsystem.resolutionLabel
import com.evernerve.picsift.core.designsystem.takenAt
import com.evernerve.picsift.data.MediaScanner
import com.evernerve.picsift.domain.ShrinkOption
import com.evernerve.picsift.domain.model.MediaItem

/** The third answer to a big video: keep it, but as a smaller copy. */
@Composable
fun ShrinkScreen(
    item: MediaItem,
    options: List<ShrinkOption>,
    onShrink: (ShrinkOption) -> Unit,
    onClose: () -> Unit,
    insets: PaddingValues,
) {
    var chosen by remember(item.id) { mutableStateOf(options.first()) }
    BackHandler(onBack = onClose)

    Column(
        Modifier.fillMaxSize().background(PicSiftColors.Surface).padding(insets).padding(horizontal = Spacing.md),
    ) {
        RoundButton(PicSiftIcons.Back, "Back to the video", onClose, Modifier.padding(vertical = Spacing.sm))
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(Corner.card))
                .background(PicSiftColors.SurfaceContainer),
        ) {
            AsyncImage(
                model = MediaScanner.uriFor(item).toString(),
                contentDescription = "Video",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Text(
                listOfNotNull(item.takenAt(), formatDuration(item.durationMs)).joinToString("  ·  "),
                style = MaterialTheme.typography.labelLarge,
                color = PicSiftColors.Paper,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(14.dp)
                    .clip(RoundedCornerShape(Corner.small))
                    .background(PicSiftColors.Ink.copy(alpha = 0.6f))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
        Text(
            "Free ${formatBytes(item.sizeBytes - chosen.estimatedBytes)}, keep it",
            style = MaterialTheme.typography.displayMedium,
            color = PicSiftColors.Paper,
            modifier = Modifier.padding(start = Spacing.xs, top = Spacing.lg, bottom = Spacing.md),
        )
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            SizeRow("Original", item.resolutionLabel().orEmpty(), item.sizeBytes)
            options.forEach { option ->
                SizeRow(
                    option.label,
                    "${option.shortSide}p",
                    option.estimatedBytes,
                    chosen = option == chosen,
                    onClick = { chosen = option },
                )
            }
        }
        Text(
            "Sizes are estimates. The original waits for your review once the copy is safe.",
            style = MaterialTheme.typography.labelMedium,
            color = PicSiftColors.OnSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.md),
        )
        MainButton("Make a smaller copy", { onShrink(chosen) }, Modifier.fillMaxWidth())
        Spacer(Modifier.height(Spacing.md))
    }
}

@Composable
private fun SizeRow(
    label: String,
    resolution: String,
    bytes: Long,
    chosen: Boolean = false,
    /** Null for the original, which is only there to compare with. */
    onClick: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(Corner.small)
    Row(
        Modifier
            .then(
                if (onClick == null) Modifier
                else Modifier
                    .semantics { selected = chosen }
                    .pressable(onClick = onClick, role = Role.RadioButton, pressedScale = 0.98f)
            )
            .fillMaxWidth()
            .height(52.dp)
            .clip(shape)
            .background(PicSiftColors.SurfaceContainer)
            .border(2.dp, if (chosen) PicSiftColors.Trim else Color.Transparent, shape)
            .padding(horizontal = Spacing.md),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.titleMedium, color = PicSiftColors.Paper)
        Text(
            resolution,
            style = MaterialTheme.typography.labelMedium,
            color = PicSiftColors.OnSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(formatBytes(bytes), style = MaterialTheme.typography.titleMedium, color = PicSiftColors.Paper)
    }
}
