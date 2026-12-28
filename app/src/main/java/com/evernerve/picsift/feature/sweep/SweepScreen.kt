package com.evernerve.picsift.feature.sweep

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.evernerve.picsift.core.designsystem.AmbientLight
import com.evernerve.picsift.core.designsystem.Motion
import com.evernerve.picsift.core.designsystem.PicSiftColors
import com.evernerve.picsift.core.designsystem.PicSiftIcons
import com.evernerve.picsift.core.designsystem.PrivacyButton
import com.evernerve.picsift.core.designsystem.ProgressTrack
import com.evernerve.picsift.core.designsystem.RoundButton
import com.evernerve.picsift.core.designsystem.Spacing
import com.evernerve.picsift.core.designsystem.formatBytes
import com.evernerve.picsift.core.designsystem.formatDuration
import com.evernerve.picsift.core.designsystem.monthAndYear
import com.evernerve.picsift.core.designsystem.resolutionLabel
import com.evernerve.picsift.core.designsystem.takenAt
import com.evernerve.picsift.domain.SweepPhase
import com.evernerve.picsift.domain.SweepState
import com.evernerve.picsift.domain.model.Decision
import com.evernerve.picsift.domain.model.MediaItem
import com.evernerve.picsift.domain.model.MediaType
import java.time.YearMonth

@Composable
fun SweepScreen(
    month: YearMonth?,
    state: SweepState,
    privacy: Boolean,
    /** Name of the next month with work left, or null when there is none. */
    nextMonth: String?,
    onDecide: (MediaItem, Decision) -> Unit,
    onUndo: () -> Unit,
    onFocus: (MediaItem) -> Unit,
    onReview: () -> Unit,
    onNextMonth: () -> Unit,
    onClose: () -> Unit,
    onTogglePrivacy: () -> Unit,
    onResetMonth: () -> Unit,
    strip: List<Bitmap>,
    notice: String?,
    onOpenTrim: (MediaItem) -> Unit,
    onCloseTrim: () -> Unit,
    onGrabFrame: (MediaItem, Long) -> Unit,
    onConfirmTrim: (TrimConfirmation) -> Unit,
    collage: List<MediaItem>,
    onToggleCollage: (MediaItem) -> Unit,
    onBuildCollage: () -> Unit,
    onClearCollage: () -> Unit,
    insets: PaddingValues,
    modifier: Modifier = Modifier,
    /** What to show at the end instead of the month's own summary. */
    finished: (@Composable (Modifier) -> Unit)? = null,
) {
    var intent by remember { mutableStateOf(SwipeIntent()) }
    var command by remember { mutableStateOf<SwipeCommand?>(null) }
    var trimming by remember { mutableStateOf(false) }
    var zooming by remember { mutableStateOf(false) }
    // The decisions as they were before an undo, so the photo can come back from the side it left.
    var beforeUndo by remember { mutableStateOf<Map<Long, Decision>>(emptyMap()) }
    val current = state.current
    val player = rememberSweepPlayer()

    // Release the decoder as soon as the top card is not a video: some devices allow only a handful
    // of concurrent hardware decoders, and holding one through a run of photos wastes a scarce one.
    LaunchedEffect(current?.id, current?.type) {
        if (current == null || current.type != MediaType.VIDEO) {
            player.stop()
            player.clearMediaItems()
        }
    }

    // The sheet belongs to one specific video. If the card changes underneath it, close rather than
    // silently retarget to a different clip.
    LaunchedEffect(current?.id) {
        zooming = false
        if (trimming) {
            trimming = false
            onCloseTrim()
        }
    }

    // Back closes the sheet first, not the whole month.
    BackHandler(enabled = trimming) {
        trimming = false
        onCloseTrim()
    }

    val undo = {
        beforeUndo = state.decisions
        onUndo()
    }

    // Everything around the photo steps back while two fingers are on it.
    val chrome by animateFloatAsState(if (zooming) 0f else 1f, Motion.quick(), label = "chrome")
    val fading = Modifier.graphicsLayer { alpha = chrome }

    Box(modifier.fillMaxSize().background(PicSiftColors.Surface)) {
        AmbientLight(
            item = current ?: state.items.firstOrNull(),
            strength = if (privacy) 0.2f else 0.55f,
            modifier = Modifier.fillMaxSize(),
        )
        EdgeGlow(intent)

        Column(Modifier.fillMaxSize().padding(top = insets.calculateTopPadding())) {
            AnimatedVisibility(!trimming, enter = fadeIn(Motion.quick()), exit = fadeOut(Motion.exit())) {
                TopBar(month, state, privacy, onTogglePrivacy, undo, onClose, fading)
            }

            when {
                state.totalCount == 0 -> Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
                    Text(
                        "This month is empty.",
                        style = MaterialTheme.typography.headlineSmall,
                        color = PicSiftColors.OnSurfaceVariant,
                    )
                }

                current == null && finished != null ->
                    finished(Modifier.weight(1f).padding(bottom = insets.calculateBottomPadding()))

                current == null -> MonthFinished(
                    month = month,
                    state = state,
                    nextMonth = nextMonth,
                    onReview = onReview,
                    onNextMonth = onNextMonth,
                    onClose = onClose,
                    onResetMonth = onResetMonth,
                    modifier = Modifier.weight(1f).padding(bottom = insets.calculateBottomPadding()),
                )

                else -> {
                    Box(Modifier.weight(1f).zIndex(if (zooming) 1f else 0f)) {
                        PhotoDeck(
                            current = current,
                            // Three deep, so the photos after the next are decoded in time as well.
                            upcoming = state.upcoming(3),
                            player = player,
                            swipeEnabled = !trimming,
                            intent = intent,
                            command = command,
                            enterFrom = beforeUndo[current.id],
                            onIntentChange = { intent = it },
                            onDecided = { decision ->
                                intent = SwipeIntent()
                                command = null
                                beforeUndo = emptyMap()
                                onDecide(current, decision)
                            },
                            onZoomChange = { zooming = it },
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = Spacing.md, vertical = Spacing.md),
                        )
                        Notice(notice, Modifier.align(Alignment.BottomCenter))
                    }

                    if (!trimming) {
                        Controls(
                            state = state,
                            current = current,
                            privacy = privacy,
                            intent = intent,
                            collage = collage,
                            onCommand = { command = SwipeCommand(it) },
                            onUndo = undo,
                            onTrim = {
                                trimming = true
                                onOpenTrim(current)
                            },
                            onToggleCollage = { onToggleCollage(current) },
                            onBuildCollage = onBuildCollage,
                            onClearCollage = onClearCollage,
                            onFocus = onFocus,
                            modifier = fading.padding(bottom = insets.calculateBottomPadding() + Spacing.sm),
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = trimming && current != null,
                enter = slideInVertically(Motion.quick()) { it } + fadeIn(Motion.quick()),
                exit = slideOutVertically(Motion.exit()) { it } + fadeOut(Motion.exit()),
            ) {
                if (current != null) {
                    TrimSheet(
                        item = current,
                        player = player,
                        strip = strip,
                        onGrabFrame = { atMs -> onGrabFrame(current, atMs) },
                        onConfirm = { confirmation ->
                            trimming = false
                            onCloseTrim()
                            onConfirmTrim(confirmation)
                        },
                        onDismiss = {
                            trimming = false
                            onCloseTrim()
                        },
                        bottomInset = insets.calculateBottomPadding(),
                    )
                }
            }
        }
    }
}

@Composable
private fun TopBar(
    month: YearMonth?,
    state: SweepState,
    privacy: Boolean,
    onTogglePrivacy: () -> Unit,
    onUndo: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier,
) {
    Column(modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundButton(PicSiftIcons.Back, "Back to all months", onClose)
            // On the finished screen the headline names the month, and the last swipe can still be
            // taken back from here.
            if (state.current == null) {
                Spacer(Modifier.weight(1f))
                if (state.decidedCount > 0) RoundButton(PicSiftIcons.Undo, "Undo the last choice", onUndo)
            } else {
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = month.monthAndYear(),
                        style = MaterialTheme.typography.titleMedium,
                        color = PicSiftColors.Paper,
                        maxLines = 1,
                    )
                    Text(
                        text = buildAnnotatedString {
                            if (state.phase == SweepPhase.SKIPS) {
                                withStyle(SpanStyle(PicSiftColors.Skip)) {
                                    append("${state.skipped.size} left for later")
                                }
                            } else {
                                append("${state.currentPosition} of ${state.totalCount}")
                            }
                            if (state.markedForDeletion.isNotEmpty()) {
                                append("  ·  ")
                                withStyle(SpanStyle(PicSiftColors.Delete)) {
                                    append("${state.markedForDeletion.size} to delete")
                                }
                            }
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = PicSiftColors.OnSurfaceVariant,
                        maxLines = 1,
                    )
                }
                PrivacyButton(privacy, onTogglePrivacy)
            }
        }
        if (state.current != null) {
            Spacer(Modifier.height(12.dp))
            ProgressTrack(state.progress, height = 3.dp)
        }
    }
}

/** Everything below the photo: what it is, what to do with it, and where you are. */
@Composable
private fun ColumnScope.Controls(
    state: SweepState,
    current: MediaItem,
    privacy: Boolean,
    intent: SwipeIntent,
    collage: List<MediaItem>,
    onCommand: (Decision) -> Unit,
    onUndo: () -> Unit,
    onTrim: () -> Unit,
    onToggleCollage: () -> Unit,
    onBuildCollage: () -> Unit,
    onClearCollage: () -> Unit,
    onFocus: (MediaItem) -> Unit,
    modifier: Modifier,
) {
    Column(modifier) {
        Text(
            // Privacy mode hides the text a shoulder-surfer could actually read and remember. The
            // photo itself is unreadable at 8% brightness; a date is not. The line stays, empty, so
            // the photo does not change size.
            text = if (privacy) "" else current.details(),
            style = MaterialTheme.typography.labelMedium,
            color = PicSiftColors.OnSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg),
        )
        Spacer(Modifier.height(Spacing.md))
        DecisionBar(
            isVideo = current.type == MediaType.VIDEO,
            canUndo = state.decidedCount > 0 || state.skipped.isNotEmpty(),
            activeIntent = intent.decision.takeIf { intent.fraction >= 1f },
            inCollage = collage.any { it.id == current.id },
            onDecide = onCommand,
            onUndo = onUndo,
            onTrim = onTrim,
            onCollage = onToggleCollage,
        )
        Spacer(Modifier.height(20.dp))
        if (collage.isEmpty()) {
            Filmstrip(state, current, onFocus)
        } else {
            CollageTray(collage, onBuildCollage, onClearCollage)
        }
    }
}

private fun MediaItem.details(): String = listOfNotNull(
    durationMs?.takeIf { type == MediaType.VIDEO }?.let(::formatDuration),
    takenAt(),
    formatBytes(sizeBytes),
    resolutionLabel(),
).joinToString("  ·  ")

/** A passing remark over the foot of the photo. */
@Composable
private fun Notice(text: String?, modifier: Modifier) {
    // Holds on to the last words, so they do not vanish before the pill has faded out.
    var shown by remember { mutableStateOf("") }
    if (text != null) shown = text
    AnimatedVisibility(
        visible = text != null,
        modifier = modifier,
        enter = fadeIn(Motion.quick()) + slideInVertically(Motion.quick()) { it },
        exit = fadeOut(Motion.quick()),
    ) {
        Text(
            text = shown,
            style = MaterialTheme.typography.labelMedium,
            color = PicSiftColors.Paper,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .padding(horizontal = Spacing.xl, vertical = Spacing.lg)
                .clip(CircleShape)
                .background(PicSiftColors.SurfaceHigh.copy(alpha = 0.94f))
                .padding(horizontal = 18.dp, vertical = 12.dp),
        )
    }
}
