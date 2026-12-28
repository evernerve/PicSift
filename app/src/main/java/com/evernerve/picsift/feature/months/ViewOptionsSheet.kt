package com.evernerve.picsift.feature.months

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.evernerve.picsift.core.designsystem.Corner
import com.evernerve.picsift.core.designsystem.PicSiftColors
import com.evernerve.picsift.core.designsystem.PicSiftIcons
import com.evernerve.picsift.core.designsystem.SegmentedControl
import com.evernerve.picsift.core.designsystem.Spacing
import com.evernerve.picsift.core.designsystem.ToggleRow
import com.evernerve.picsift.core.designsystem.pressable
import com.evernerve.picsift.domain.model.MonthSort
import com.evernerve.picsift.work.ReminderWorker

/** How the month grid is shown. Settings people touch now and then, kept off the home screen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewOptionsSheet(
    state: MonthsUiState,
    onSetSort: (MonthSort) -> Unit,
    onToggleCompleted: () -> Unit,
    onRescan: () -> Unit,
    reminderHour: Int?,
    onSetReminder: (Int?) -> Unit,
    version: String,
    onCheckForUpdates: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = Corner.sheet, topEnd = Corner.sheet),
        containerColor = PicSiftColors.SurfaceContainer,
        contentColor = PicSiftColors.Paper,
    ) {
        ViewOptions(
            state, onSetSort, onToggleCompleted, onRescan, reminderHour, onSetReminder, version, onCheckForUpdates,
        )
    }
}

@Composable
fun ViewOptions(
    state: MonthsUiState,
    onSetSort: (MonthSort) -> Unit,
    onToggleCompleted: () -> Unit,
    onRescan: () -> Unit,
    /** Hour of the daily reminder, or null while it is off. */
    reminderHour: Int?,
    onSetReminder: (Int?) -> Unit,
    /** The version that is installed, to compare with the one on the download page. */
    version: String,
    onCheckForUpdates: () -> Unit,
    padding: PaddingValues = PaddingValues(start = Spacing.lg, end = Spacing.lg, bottom = Spacing.lg),
) {
    Column(Modifier.padding(padding)) {
        Text("View", style = MaterialTheme.typography.displaySmall, color = PicSiftColors.Paper)
        Spacer(Modifier.height(Spacing.md))
        SegmentedControl(
            options = MonthSort.entries.map { it.label },
            selectedIndex = state.sort.ordinal,
            onSelect = { onSetSort(MonthSort.entries[it]) },
        )
        Spacer(Modifier.height(Spacing.sm))
        ToggleRow("Show finished months", state.showCompleted, onToggleCompleted)
        ToggleRow(
            label = "Remind me every day",
            checked = reminderHour != null,
            onToggle = { onSetReminder(if (reminderHour == null) ReminderWorker.DEFAULT_HOUR else null) },
        )
        if (reminderHour != null) {
            SegmentedControl(
                options = ReminderWorker.HOURS.map { "$it:00" },
                selectedIndex = ReminderWorker.HOURS.indexOf(reminderHour),
                onSelect = { onSetReminder(ReminderWorker.HOURS[it]) },
            )
            Spacer(Modifier.height(Spacing.sm))
        }
        Row(
            Modifier
                .pressable(onClick = onRescan, enabled = !state.loading, pressedScale = 0.98f)
                .fillMaxWidth()
                .height(56.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (state.loading) "Scanning" else "Scan the gallery again",
                style = MaterialTheme.typography.titleMedium,
                color = if (state.loading) PicSiftColors.OnSurfaceVariant else PicSiftColors.Paper,
            )
            Icon(
                PicSiftIcons.Rescan,
                contentDescription = null,
                tint = PicSiftColors.OnSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        }
        Row(
            Modifier
                .pressable(onClick = onCheckForUpdates, pressedScale = 0.98f, onClickLabel = "Open the download page")
                .fillMaxWidth()
                .height(64.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text("Check for updates", style = MaterialTheme.typography.titleMedium, color = PicSiftColors.Paper)
                Text(
                    "You have $version. Opens in your browser.",
                    style = MaterialTheme.typography.labelMedium,
                    color = PicSiftColors.OnSurfaceVariant,
                )
            }
            Icon(
                PicSiftIcons.ArrowRight,
                contentDescription = null,
                tint = PicSiftColors.OnSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}
