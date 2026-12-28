package com.evernerve.picsift.feature.sweep

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.evernerve.picsift.core.designsystem.MainButton
import com.evernerve.picsift.core.designsystem.PicSiftColors
import com.evernerve.picsift.core.designsystem.QuietButton
import com.evernerve.picsift.core.designsystem.Spacing
import com.evernerve.picsift.core.designsystem.formatBytes
import com.evernerve.picsift.domain.SweepState
import com.evernerve.picsift.domain.model.Decision

/**
 * The end of a session that is not a whole month: today's handful, similar shots or a search. It
 * says so clearly: being done is the point of it.
 */
@Composable
fun SessionFinished(
    headline: String,
    closeLabel: String,
    state: SweepState,
    onReview: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    /** Days in a row, for today's handful. */
    streak: Int = 0,
    /** Null when there is no reminder to offer. */
    onRemindMe: (() -> Unit)? = null,
    /** Asks whether to go on, as "Sift 10 more". Null when there is nothing left. */
    moreLabel: String? = null,
    onMore: () -> Unit = {},
    /** How many are marked by now, when that is more than this round. */
    toReview: Int? = null,
) {
    val condemned = state.markedForDeletion
    val kept = state.items.filter { state.decisionFor(it.id) == Decision.KEEP }

    Column(
        modifier.fillMaxSize().padding(horizontal = Spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Fan(photos = kept.ifEmpty { state.items }.take(3), modifier = Modifier.weight(1f).fillMaxWidth())

        Text(
            text = headline,
            style = MaterialTheme.typography.displayLarge,
            color = PicSiftColors.Paper,
            textAlign = TextAlign.Center,
        )
        if (streak >= 2) {
            Spacer(Modifier.height(6.dp))
            Text(
                "$streak days in a row",
                style = MaterialTheme.typography.titleMedium,
                color = PicSiftColors.Keep,
            )
        }
        Spacer(Modifier.height(Spacing.lg))
        if (condemned.isEmpty()) {
            Text(
                // What was thrown away and cleared is no longer in the list.
                if (state.items.isEmpty()) "All cleared." else "Everything stays.",
                style = MaterialTheme.typography.bodyMedium,
                color = PicSiftColors.OnSurfaceVariant,
            )
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Figure("${kept.size}", "kept", PicSiftColors.Keep)
                Figure("${condemned.size}", "to delete", PicSiftColors.Delete)
                Figure(formatBytes(condemned.sumOf { it.sizeBytes }), "to free up", PicSiftColors.Paper)
            }
        }
        Spacer(Modifier.height(Spacing.xl))

        val wide = Modifier.fillMaxWidth()
        val going = maxOf(condemned.size, toReview ?: 0)
        if (moreLabel != null) {
            MainButton(moreLabel, onMore, wide)
            if (going > 0) {
                Spacer(Modifier.height(Spacing.xs))
                QuietButton("Review $going to delete", onReview, color = PicSiftColors.Delete)
            }
        } else if (going > 0) {
            MainButton("Review and delete", onReview, wide)
        } else {
            MainButton(closeLabel, onClose, wide)
        }
        Spacer(Modifier.height(Spacing.xs))
        if (onRemindMe != null) QuietButton("Remind me every day", onRemindMe, color = PicSiftColors.Paper)
        if (moreLabel != null || going > 0) QuietButton(closeLabel, onClose)
        Spacer(Modifier.height(Spacing.sm))
    }
}
