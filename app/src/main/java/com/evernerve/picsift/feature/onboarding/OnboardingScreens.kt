package com.evernerve.picsift.feature.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.evernerve.picsift.core.designsystem.MainButton
import com.evernerve.picsift.core.designsystem.PicSiftColors
import com.evernerve.picsift.core.designsystem.PicSiftIcons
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
fun WelcomeScreen(onContinue: () -> Unit, insets: PaddingValues) {
    Column(
        Modifier
            .fillMaxSize()
            .background(PicSiftColors.Surface)
            .padding(insets),
    ) {
        HeroDeck(Modifier.fillMaxWidth().weight(1f))

        Column(Modifier.padding(horizontal = Spacing.lg)) {
            RiseIn(order = 0) {
                Text(
                    text = "Keep the\ngood ones.",
                    style = MaterialTheme.typography.displayLarge,
                    color = PicSiftColors.Paper,
                )
            }
            Spacer(Modifier.height(12.dp))
            RiseIn(order = 1) {
                Text(
                    text = "PicSift goes through your gallery month by month. Swipe right to keep, " +
                        "left to delete. You check everything once more before it goes.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = PicSiftColors.OnSurfaceVariant,
                )
            }
            Spacer(Modifier.height(28.dp))
            RiseIn(order = 2) { MainButton("Get started", onContinue, Modifier.fillMaxWidth()) }
            Spacer(Modifier.height(Spacing.md))
            RiseIn(order = 3) {
                Promise()
            }
            Spacer(Modifier.height(Spacing.md))
        }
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
    insets: PaddingValues,
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(PicSiftColors.Surface)
            .padding(insets)
            .padding(horizontal = Spacing.lg),
    ) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            // A small library, waiting to be let in.
            listOf(-1f to 2, 1f to 1, 0f to 0).forEach { (side, scene) ->
                Landscape(
                    scene,
                    Modifier
                        .offset(x = (84 * side).dp, y = if (side == 0f) 0.dp else 14.dp)
                        .graphicsLayer { rotationZ = 10f * side }
                        .size(width = 146.dp, height = 194.dp),
                )
            }
        }

        Text(
            text = when {
                partial -> "PicSift needs the whole gallery."
                permanentlyDenied -> "Photo access is off."
                else -> "Let PicSift see your photos."
            },
            style = MaterialTheme.typography.displayLarge,
            color = PicSiftColors.Paper,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = when {
                partial ->
                    "You picked a few photos to share. PicSift groups the whole library by month, " +
                        "so with only a selection every number it shows would be wrong."
                permanentlyDenied ->
                    "Android does not ask again from inside the app. You can switch it on in " +
                        "Settings, under Permissions, Photos and videos."
                else ->
                    "It groups them by month and shows them to you one at a time. Android will ask " +
                        "you next, and you can change your mind any time in Settings."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = PicSiftColors.OnSurfaceVariant,
        )
        Spacer(Modifier.height(28.dp))
        MainButton(
            label = when {
                permanentlyDenied -> "Open Settings"
                partial -> "Allow all photos"
                else -> "Allow photo access"
            },
            onClick = if (permanentlyDenied) onOpenSettings else onGrant,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(Spacing.md))
        Promise()
        Spacer(Modifier.height(Spacing.md))
    }
}

@Composable
private fun Promise() {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(PicSiftIcons.Shield, null, tint = PicSiftColors.OnSurfaceVariant, modifier = Modifier.size(16.dp))
        Text(
            "No account, no uploads, no internet permission.",
            style = MaterialTheme.typography.labelSmall,
            color = PicSiftColors.OnSurfaceVariant,
        )
    }
}
