package com.evernerve.picsift.feature.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.evernerve.picsift.core.designsystem.PicSiftColors
import com.evernerve.picsift.core.designsystem.Spacing

/**
 * Welcome. One screen, not a carousel.
 *
 * Nielsen Norman Group's position on onboarding is that it should be skipped where possible: it
 * raises interaction cost, leans on memory, and multi-page tutorials have not been shown to improve
 * task performance. Their exception is *feature promotion* where the interaction is genuinely
 * unfamiliar — and deciding a photo library by throwing cards left and right is not something
 * anybody has muscle memory for.
 *
 * So this earns its place by being one screen, showing rather than telling (the deck sorts itself
 * while you read), and having exactly one button. There is no page two to swipe through and no
 * "skip" to hunt for, because there is nothing to skip past.
 */
@Composable
fun WelcomeScreen(onContinue: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(PicSiftColors.Surface)
            .padding(horizontal = Spacing.lg),
    ) {
        Box(
            Modifier.fillMaxWidth().weight(1f),
            contentAlignment = Alignment.Center,
        ) {
            HeroDeck(Modifier.fillMaxSize())
        }

        RiseIn(order = 0) {
            Text(
                text = "PicSift",
                style = MaterialTheme.typography.displaySmall,
                color = PicSiftColors.OnSurface,
                fontWeight = FontWeight.Bold,
            )
        }
        Spacer(Modifier.height(Spacing.xs))
        RiseIn(order = 1) {
            Text(
                text = "Clean up your gallery one month at a time.",
                style = MaterialTheme.typography.titleMedium,
                color = PicSiftColors.OnSurfaceVariant,
            )
        }

        Spacer(Modifier.height(Spacing.xl))

        RiseIn(order = 2) {
            ValueRow(
                glyph = "→",
                tint = PicSiftColors.Keep,
                title = "Swipe to decide",
                body = "Right keeps, left bins, up decides later.",
            )
        }
        Spacer(Modifier.height(Spacing.md))
        RiseIn(order = 3) {
            ValueRow(
                glyph = "✓",
                tint = PicSiftColors.Accent,
                title = "Nothing goes without review",
                body = "You see every condemned photo before a single one moves.",
            )
        }
        Spacer(Modifier.height(Spacing.md))
        RiseIn(order = 4) {
            ValueRow(
                glyph = "◯",
                tint = PicSiftColors.Trim,
                title = "Stays on your phone",
                body = "No account, no uploads, no internet permission at all.",
            )
        }

        Spacer(Modifier.height(Spacing.xl))

        RiseIn(order = 5) {
            PrimaryButton(label = "Get started", onClick = onContinue)
        }
        Spacer(Modifier.height(Spacing.lg))
    }
}

/**
 * Permission priming, shown before the system dialog.
 *
 * The evidence on this is unusually consistent: a plain-language rationale ahead of the OS prompt
 * measurably raises grant rates, because people run a quick cost-benefit check and a bare system
 * dialog gives them nothing to weigh. NN/g's guidance is to lead with the *user's* benefit rather
 * than the app's needs, and to be specific about what is being accessed.
 *
 * The privacy line does real work here. "No internet permission" is not a promise — it is a fact
 * anyone can verify in the manifest, and it is the single strongest thing this app can say at the
 * moment somebody is deciding whether to hand over their photo library.
 *
 * @param permanentlyDenied when the OS will no longer show its dialog, so the only route left is
 *   system settings. Without distinguishing this, the button silently does nothing and the app
 *   looks broken.
 */
@Composable
fun PermissionScreen(
    permanentlyDenied: Boolean,
    partial: Boolean,
    onGrant: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(PicSiftColors.Surface)
            .padding(Spacing.lg),
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(PicSiftColors.Accent.copy(alpha = 0.14f))
                .border(1.5.dp, PicSiftColors.Accent.copy(alpha = 0.5f), RoundedCornerShape(24.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text("◵", style = MaterialTheme.typography.displaySmall, color = PicSiftColors.Accent)
        }

        Spacer(Modifier.height(Spacing.lg))

        Text(
            text = when {
                partial -> "PicSift needs your whole gallery"
                permanentlyDenied -> "Photo access is turned off"
                else -> "Let PicSift see your photos"
            },
            style = MaterialTheme.typography.displaySmall,
            color = PicSiftColors.OnSurface,
            fontWeight = FontWeight.Bold,
        )

        Spacer(Modifier.height(Spacing.sm))

        Text(
            text = when {
                partial ->
                    "You picked a few photos to share. PicSift counts and groups your whole library " +
                        "by month, so with only a selection every number it shows you would be wrong."
                permanentlyDenied ->
                    "Android won't ask again from inside the app, so this one has to be switched on " +
                        "in Settings. It's under Permissions → Photos and videos."
                else ->
                    "It reads your photos and videos so it can group them by month and show you one " +
                        "at a time. That's the whole app — without it there's nothing to sift."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = PicSiftColors.OnSurfaceVariant,
        )

        Spacer(Modifier.height(Spacing.lg))

        // The trust argument, given its own visual weight because it is the thing most likely to
        // tip a hesitant decision.
        Row(
            Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(PicSiftColors.SurfaceContainer)
                .padding(Spacing.md),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(PicSiftColors.Trim.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) {
                Text("⌂", style = MaterialTheme.typography.titleMedium, color = PicSiftColors.Trim)
            }
            Spacer(Modifier.width(Spacing.sm))
            Column {
                Text(
                    text = "Nothing leaves your phone",
                    style = MaterialTheme.typography.titleMedium,
                    color = PicSiftColors.OnSurface,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "PicSift has no internet permission, so it cannot upload anything even " +
                        "if it tried. Deleting always goes through Android's own confirmation.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = PicSiftColors.OnSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.height(Spacing.xl))

        PrimaryButton(
            label = when {
                permanentlyDenied -> "Open Settings"
                partial -> "Allow all photos"
                else -> "Allow photo access"
            },
            onClick = if (permanentlyDenied) onOpenSettings else onGrant,
        )

        if (!permanentlyDenied) {
            Spacer(Modifier.height(Spacing.sm))
            Text(
                text = "Android will ask you next. You can change your mind any time in Settings.",
                style = MaterialTheme.typography.labelSmall,
                color = PicSiftColors.OnSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun PrimaryButton(label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(PicSiftColors.Accent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            color = PicSiftColors.Surface,
            fontWeight = FontWeight.Bold,
        )
    }
}
