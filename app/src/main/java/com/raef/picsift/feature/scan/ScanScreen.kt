package com.raef.picsift.feature.scan

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.raef.picsift.core.permission.MediaAccess
import com.raef.picsift.core.designsystem.PicSiftColors
import com.raef.picsift.core.designsystem.Spacing
import com.raef.picsift.domain.model.MonthBucket
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun ScanScreen(
    state: ScanUiState,
    onRequestPermission: () -> Unit,
    onRescan: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(PicSiftColors.Surface)
            .padding(horizontal = Spacing.md),
    ) {
        Spacer(Modifier.height(Spacing.xl))

        Text(
            text = "PicSift",
            style = MaterialTheme.typography.displaySmall,
            color = PicSiftColors.OnSurface,
        )
        Text(
            text = "STAGE 1A · GALLERY SCAN CHECK",
            style = MaterialTheme.typography.labelSmall,
            color = PicSiftColors.Accent,
        )

        Spacer(Modifier.height(Spacing.lg))

        when (state.access) {
            MediaAccess.Denied -> AccessPrompt(
                headline = "PicSift needs to read your gallery",
                body = "Photos and videos are read on-device only. There is no network " +
                    "permission in this app, so nothing can be uploaded.",
                cta = "Grant access",
                onClick = onRequestPermission,
            )

            MediaAccess.Partial -> AccessPrompt(
                headline = "Only part of your gallery is visible",
                body = "You granted access to a hand-picked selection, so month counts " +
                    "below would be incomplete and misleading. PicSift needs to see the " +
                    "whole library to tell you how much a month actually holds.",
                cta = "Grant full access",
                onClick = onRequestPermission,
                tint = PicSiftColors.Skip,
            )

            MediaAccess.Full -> ScanResults(
                state = state,
                onRescan = onRescan,
            )
        }
    }
}

@Composable
private fun AccessPrompt(
    headline: String,
    body: String,
    cta: String,
    onClick: () -> Unit,
    tint: Color = PicSiftColors.Accent,
) {
    Column {
        Text(headline, style = MaterialTheme.typography.headlineSmall, color = PicSiftColors.OnSurface)
        Spacer(Modifier.height(Spacing.sm))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = PicSiftColors.OnSurfaceVariant)
        Spacer(Modifier.height(Spacing.lg))
        Button(
            onClick = onClick,
            colors = ButtonDefaults.buttonColors(
                containerColor = tint,
                contentColor = PicSiftColors.Surface,
            ),
        ) { Text(cta, fontWeight = FontWeight.SemiBold) }
    }
}

// Declared as a ColumnScope extension so the LazyColumn below can take weight(1f). Without
// an explicit weight, a lazy list inside a Column relies on how Column happens to propagate
// its remaining-height constraint -- which works, but only by luck.
@Composable
private fun ColumnScope.ScanResults(state: ScanUiState, onRescan: () -> Unit) {
    if (state.error != null) {
        Text("Scan failed", style = MaterialTheme.typography.headlineSmall, color = PicSiftColors.Delete)
        Spacer(Modifier.height(Spacing.sm))
        Text(state.error, style = MaterialTheme.typography.bodyMedium, color = PicSiftColors.OnSurfaceVariant)
        Spacer(Modifier.height(Spacing.md))
    }

    when {
        state.scanning -> Text(
            "Scanning…",
            style = MaterialTheme.typography.titleMedium,
            color = PicSiftColors.OnSurfaceVariant,
        )

        state.buckets.isEmpty() && state.error == null -> Column {
            Text(
                "No photos or videos found",
                style = MaterialTheme.typography.titleMedium,
                color = PicSiftColors.OnSurface,
            )
            Spacer(Modifier.height(Spacing.sm))
            Text(
                "Either the gallery is genuinely empty, or MediaStore has not indexed it yet.",
                style = MaterialTheme.typography.bodyMedium,
                color = PicSiftColors.OnSurfaceVariant,
            )
        }

        else -> {
            Text(
                "${state.totalItems} items · ${formatBytes(state.totalBytes)}",
                style = MaterialTheme.typography.headlineSmall,
                color = PicSiftColors.OnSurface,
            )
            Text(
                "${state.buckets.size} months · scanned in ${state.scanMillis} ms",
                style = MaterialTheme.typography.bodyMedium,
                color = PicSiftColors.OnSurfaceVariant,
            )
        }
    }

    Spacer(Modifier.height(Spacing.md))

    Button(
        onClick = onRescan,
        enabled = !state.scanning,
        colors = ButtonDefaults.buttonColors(
            containerColor = PicSiftColors.SurfaceHigh,
            contentColor = PicSiftColors.Accent,
        ),
    ) { Text(if (state.buckets.isEmpty()) "Scan gallery" else "Rescan") }

    Spacer(Modifier.height(Spacing.md))

    LazyColumn(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        items(state.buckets, key = { it.yearMonth?.toString() ?: "undated" }) { bucket ->
            MonthRow(bucket)
        }
        item { Spacer(Modifier.height(Spacing.xl)) }
    }
}

@Composable
private fun MonthRow(bucket: MonthBucket) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(PicSiftColors.SurfaceContainer)
            .padding(horizontal = Spacing.md, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(3.dp)
                .height(34.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(if (bucket.isUndated) PicSiftColors.Skip else PicSiftColors.Accent),
        )
        Spacer(Modifier.width(Spacing.md))
        Column(Modifier.weight(1f)) {
            Text(
                text = bucket.label(),
                style = MaterialTheme.typography.titleMedium,
                color = PicSiftColors.OnSurface,
            )
            Text(
                text = buildString {
                    append("${bucket.imageCount} photos")
                    if (bucket.videoCount > 0) append(" · ${bucket.videoCount} videos")
                },
                style = MaterialTheme.typography.bodyMedium,
                color = PicSiftColors.OnSurfaceVariant,
            )
        }
        Text(
            text = formatBytes(bucket.totalBytes),
            style = MaterialTheme.typography.bodyMedium,
            color = PicSiftColors.OnSurfaceVariant,
        )
    }
}

private fun MonthBucket.label(): String {
    val ym = yearMonth ?: return "Undated"
    val month = ym.month.getDisplayName(TextStyle.FULL, Locale.getDefault())
    return "$month ${ym.year}"
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_000_000_000L -> String.format(Locale.US, "%.1f GB", bytes / 1_000_000_000.0)
    bytes >= 1_000_000L -> String.format(Locale.US, "%.0f MB", bytes / 1_000_000.0)
    bytes >= 1_000L -> String.format(Locale.US, "%.0f KB", bytes / 1_000.0)
    else -> "$bytes B"
}
