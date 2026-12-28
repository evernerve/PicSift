package com.evernerve.picsift.feature.piles

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.evernerve.picsift.core.designsystem.Corner
import com.evernerve.picsift.core.designsystem.PicSiftColors
import com.evernerve.picsift.core.designsystem.PicSiftIcons
import com.evernerve.picsift.core.designsystem.ProgressTrack
import com.evernerve.picsift.core.designsystem.RoundButton
import com.evernerve.picsift.core.designsystem.Spacing
import com.evernerve.picsift.core.designsystem.formatBytes
import com.evernerve.picsift.core.designsystem.pressable
import com.evernerve.picsift.data.MediaScanner
import com.evernerve.picsift.data.repository.ScanProgress
import com.evernerve.picsift.domain.Pile
import com.evernerve.picsift.domain.model.MediaItem

/** The easy wins, one row for each kind. */
@Composable
fun PilesScreen(
    /** Null until they have been sorted. */
    piles: Map<Pile, List<MediaItem>>?,
    progress: ScanProgress,
    onOpen: (Pile) -> Unit,
    onClose: () -> Unit,
    insets: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val bytes = piles.orEmpty().values.sumOf { pile -> pile.sumOf { it.sizeBytes } }
    Column(
        modifier
            .fillMaxSize()
            .background(PicSiftColors.Surface)
            .padding(top = insets.calculateTopPadding()),
    ) {
        RoundButton(
            PicSiftIcons.Back,
            "Back to all months",
            onClose,
            Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
        )
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.md)
                .padding(bottom = insets.calculateBottomPadding() + Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.padding(start = Spacing.sm, top = Spacing.md, bottom = 14.dp)) {
                Text(
                    text = when {
                        piles == null -> "Quick piles"
                        bytes == 0L -> "All clear."
                        else -> "${formatBytes(bytes)} of easy wins"
                    },
                    style = MaterialTheme.typography.displayLarge,
                    color = PicSiftColors.Paper,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Nothing leaves before you have seen it.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = PicSiftColors.OnSurfaceVariant,
                )
                if (progress.running) {
                    Spacer(Modifier.height(Spacing.md))
                    ProgressTrack(progress.done.toFloat() / progress.total, height = 3.dp)
                    Spacer(Modifier.height(Spacing.sm))
                    Text(
                        "Still looking: ${progress.done} of ${progress.total} seen. The piles grow as it goes.",
                        style = MaterialTheme.typography.labelMedium,
                        color = PicSiftColors.OnSurfaceVariant,
                    )
                }
            }
            piles?.let {
                Pile.entries.forEach { pile ->
                    val items = it[pile].orEmpty()
                    if (items.isNotEmpty()) PileRow(pile, items, onClick = { onOpen(pile) })
                }
            }
        }
    }
}

@Composable
private fun PileRow(pile: Pile, items: List<MediaItem>, onClick: () -> Unit) {
    Row(
        Modifier
            .pressable(onClick = onClick, pressedScale = 0.98f)
            .fillMaxWidth()
            .clip(RoundedCornerShape(Corner.card))
            .background(PicSiftColors.SurfaceContainer)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = MediaScanner.uriFor(items.first()).toString(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(68.dp)
                .clip(RoundedCornerShape(Corner.small))
                .background(PicSiftColors.SurfaceHigh),
        )
        Column(Modifier.weight(1f)) {
            Text(pile.label, style = MaterialTheme.typography.titleMedium, color = PicSiftColors.Paper)
            Spacer(Modifier.height(2.dp))
            Text(
                "${items.size}  ·  ${formatBytes(items.sumOf { it.sizeBytes })}",
                style = MaterialTheme.typography.labelMedium,
                color = PicSiftColors.OnSurfaceVariant,
            )
        }
        Icon(
            PicSiftIcons.ArrowRight,
            contentDescription = null,
            tint = PicSiftColors.OnSurfaceVariant,
            modifier = Modifier.padding(end = 6.dp).size(20.dp),
        )
    }
}
