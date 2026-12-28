package com.evernerve.picsift.feature.search

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.evernerve.picsift.core.designsystem.Corner
import com.evernerve.picsift.core.designsystem.MainButton
import com.evernerve.picsift.core.designsystem.PicSiftColors
import com.evernerve.picsift.core.designsystem.PicSiftIcons
import com.evernerve.picsift.core.designsystem.RoundButton
import com.evernerve.picsift.core.designsystem.Spacing
import com.evernerve.picsift.core.designsystem.pressable
import com.evernerve.picsift.data.MediaScanner
import com.evernerve.picsift.data.repository.ScanProgress
import com.evernerve.picsift.domain.model.MediaItem
import com.evernerve.picsift.feature.piles.CloserLook

/** Describe a picture, then sweep whatever fits the description. */
@Composable
fun SearchScreen(
    phrase: String,
    /** Closest first, or null while nothing has been asked. */
    results: List<MediaItem>?,
    progress: ScanProgress,
    onSearch: (String) -> Unit,
    onSweep: (List<MediaItem>) -> Unit,
    onClose: () -> Unit,
    insets: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    var closer by remember { mutableStateOf<MediaItem?>(null) }
    // Straight to typing, unless this is the way back from a sweep.
    LaunchedEffect(Unit) { if (phrase.isEmpty()) focus.requestFocus() }

    Box(modifier.fillMaxSize().background(PicSiftColors.Surface)) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(top = insets.calculateTopPadding(), bottom = insets.calculateBottomPadding())
                .imePadding(),
        ) {
            Row(
                Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RoundButton(PicSiftIcons.Back, "Back to all months", onClose)
                Row(
                    Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(CircleShape)
                        .background(PicSiftColors.SurfaceHigh)
                        .padding(horizontal = Spacing.md),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        PicSiftIcons.Search,
                        contentDescription = null,
                        tint = PicSiftColors.OnSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                    BasicTextField(
                        value = phrase,
                        onValueChange = onSearch,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = PicSiftColors.Paper),
                        cursorBrush = SolidColor(PicSiftColors.Paper),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(focus)
                            .semantics { contentDescription = "Describe a photo" },
                        decorationBox = { field ->
                            if (phrase.isEmpty()) {
                                Text(
                                    "sunset by the sea",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = PicSiftColors.OnSurfaceVariant,
                                )
                            }
                            field()
                        },
                    )
                }
            }

            LazyVerticalGrid(
                modifier = Modifier.weight(1f),
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(start = Spacing.md, end = Spacing.md, bottom = Spacing.lg),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                item(key = "headline", span = { GridItemSpan(maxLineSpan) }) { Headline(results, progress) }
                items(results.orEmpty(), key = { it.id }) { item ->
                    AsyncImage(
                        model = MediaScanner.uriFor(item).toString(),
                        contentDescription = "Photo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .aspectRatio(1f)
                            .pressable(
                                onClick = {
                                    keyboard?.hide()
                                    closer = item
                                },
                                onClickLabel = "Closer look",
                            )
                            .clip(RoundedCornerShape(Corner.small))
                            .background(PicSiftColors.SurfaceContainer),
                    )
                }
            }

            if (!results.isNullOrEmpty()) {
                MainButton(
                    label = if (results.size == 1) "Sweep this one" else "Sweep these ${results.size}",
                    onClick = {
                        keyboard?.hide()
                        onSweep(results)
                    },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.md, vertical = 12.dp),
                )
            }
        }
        CloserLook(closer, onClose = { closer = null }, insets = insets)
    }
}

@Composable
private fun Headline(results: List<MediaItem>?, progress: ScanProgress) {
    Column(Modifier.padding(start = Spacing.sm, top = Spacing.md, bottom = 20.dp)) {
        Text(
            text = when {
                results == null -> "Search to clean"
                results.isEmpty() -> "Nothing found"
                results.size == 1 -> "1 match"
                else -> "${results.size} matches"
            },
            style = MaterialTheme.typography.displayLarge,
            color = PicSiftColors.Paper,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = listOfNotNull(
                when {
                    results == null -> "Describe what is in the picture, in English. Then sweep what turns up."
                    results.isEmpty() -> "Try other words. Photos you have already sifted are left out."
                    else -> "Closest first. Photos you have already sifted are left out."
                },
                if (progress.running) "${progress.done} of ${progress.total} photos seen so far." else null,
            ).joinToString(" "),
            style = MaterialTheme.typography.bodyMedium,
            color = PicSiftColors.OnSurfaceVariant,
        )
    }
}
