package com.evernerve.picsift

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.evernerve.picsift.core.designsystem.PicSiftTheme
import com.evernerve.picsift.core.permission.MediaAccess
import com.evernerve.picsift.core.permission.MediaPermissions
import com.evernerve.picsift.data.MediaScanner
import com.evernerve.picsift.data.repository.DecisionRepository
import com.evernerve.picsift.domain.VideoExportPlan
import com.evernerve.picsift.domain.model.Decision
import com.evernerve.picsift.domain.model.EditKind
import com.evernerve.picsift.feature.months.MonthCard
import com.evernerve.picsift.feature.months.MonthsScreen
import com.evernerve.picsift.feature.months.MonthsViewModel
import com.evernerve.picsift.feature.onboarding.PermissionScreen
import com.evernerve.picsift.feature.onboarding.WelcomeScreen
import com.evernerve.picsift.feature.summary.SummaryScreen
import com.evernerve.picsift.feature.summary.SummaryViewModel
import com.evernerve.picsift.feature.sweep.SweepScreen
import com.evernerve.picsift.feature.sweep.SweepViewModel
import com.evernerve.picsift.work.CollageWorker
import com.evernerve.picsift.work.TrimExportWorker
import kotlinx.coroutines.launch
import java.time.YearMonth

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The app is black whatever the system theme, so the bars always need light icons. The default
        // follows the system and draws black icons on black while the phone is in light mode.
        val bars = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        setContent {
            PicSiftTheme { PicSiftRoot() }
        }
    }
}

/**
 * Three destinations, so navigation is a saved string rather than Navigation Compose.
 *
 * The library would buy route parsing, deep links, animated transitions and a back stack that this
 * app does not have a use for. A saved string plus a BackHandler is the whole requirement. Encoded
 * as `""`, `"sweep:<monthKey>"` or `"summary:<monthKey>"`, and stored via rememberSaveable so a
 * rotation or process death returns to the same screen.
 */
private const val MONTHS_ROUTE = ""
private const val SWEEP_PREFIX = "sweep:"
private const val SUMMARY_PREFIX = "summary:"

@Composable
private fun PicSiftRoot() {
    val context = LocalContext.current
    val container = remember { (context.applicationContext as PicSiftApp).container }

    val prefs = remember { container.prefs }

    var access by remember { mutableStateOf(MediaPermissions.current(context)) }
    var route by rememberSaveable { mutableStateOf(MONTHS_ROUTE) }

    // Onboarding is shown once, and only when it is actually useful. Someone reinstalling over an
    // existing grant already has permission and has seen the app before -- walking them through a
    // welcome tour would be pure interaction cost, which is exactly what the research warns about.
    var showWelcome by rememberSaveable {
        mutableStateOf(!prefs.hasOnboarded && MediaPermissions.current(context) != MediaAccess.Full)
    }
    var deniedThisSession by rememberSaveable { mutableStateOf(false) }

    val insets = Modifier.padding(WindowInsets.systemBars.asPaddingValues())

    val monthsVm: MonthsViewModel = viewModel(factory = MonthsViewModel.Factory(container))
    val monthsState by monthsVm.state.collectAsState()

    // Owned here, not inside MonthsScreen. MonthsScreen is removed from the composition while you
    // sweep a month, so anything it remembered is gone by the time you come back — which is why the
    // grid used to jump to the top and leave you hunting for where you were. This composable stays
    // alive across every route change, so the position survives.
    val monthsGridState = rememberLazyGridState()
    var tilesHaveAnimated by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        // The per-permission result map is ignored deliberately. On Android 14+ those booleans
        // cannot distinguish full access from a hand-picked subset; only re-reading the live
        // permission state can.
        prefs.hasRequestedMediaAccess = true
        access = MediaPermissions.current(context)
        // Remembered so the rationale can change tone on a second attempt rather than repeating
        // itself word for word, which reads as the app not listening.
        if (access != MediaAccess.Full) deniedThisSession = true
        if (access != MediaAccess.Denied) monthsVm.load(forceRefresh = true)
    }

    // Access can change outside the app entirely -- revoked or widened in system settings, then
    // straight back here. Re-checking on resume is the only way to notice.
    LifecycleResumeEffect(Unit) {
        val fresh = MediaPermissions.current(context)
        if (fresh != access) {
            access = fresh
            if (fresh != MediaAccess.Denied) monthsVm.load(forceRefresh = true)
        }
        onPauseOrDispose { }
    }

    LaunchedEffect(Unit) {
        if (access != MediaAccess.Denied) monthsVm.load()
    }

    @Composable
    fun Months(onOpenMonth: (MonthCard) -> Unit) {
        MonthsScreen(
            state = monthsState,
            onToggleCompleted = monthsVm::toggleShowCompleted,
            onRefresh = { monthsVm.load(forceRefresh = true) },
            // Changing filter or sort produces a genuinely different list, so returning to the top
            // is right there. Done in these handlers rather than a LaunchedEffect on the values,
            // because such an effect would also fire when the screen re-enters composition and
            // would undo the scroll restore we just added.
            onSetFilter = { filter ->
                monthsVm.setFilter(filter)
                scope.launch { monthsGridState.scrollToItem(0) }
            },
            onCycleSort = {
                monthsVm.cycleSort()
                scope.launch { monthsGridState.scrollToItem(0) }
            },
            onTogglePrivacy = monthsVm::togglePrivacy,
            onOpenMonth = onOpenMonth,
            gridState = monthsGridState,
            animateEntry = !tilesHaveAnimated,
            onEntryAnimated = { tilesHaveAnimated = true },
            modifier = insets,
        )
    }

    if (showWelcome) {
        WelcomeScreen(
            onContinue = {
                prefs.hasOnboarded = true
                showWelcome = false
            },
            modifier = insets,
        )
        return
    }

    if (access != MediaAccess.Full) {
        // Android stops showing its dialog after a refusal, and shouldStillAsk cannot tell that
        // apart from "never asked". Combining the OS signal with our own record of having asked is
        // the only way to know whether tapping the button will do anything -- and a button that
        // silently does nothing is how an app loses someone at the first screen.
        val activity = context.findActivity()
        val canStillAsk = activity == null ||
            !prefs.hasRequestedMediaAccess ||
            MediaPermissions.shouldShowRationale(activity)

        PermissionScreen(
            permanentlyDenied = !canStillAsk && deniedThisSession,
            partial = access == MediaAccess.Partial,
            onGrant = { permissionLauncher.launch(MediaPermissions.required()) },
            onOpenSettings = { context.openAppSettings() },
            modifier = insets,
        )
        return
    }

    when {
        route.startsWith(SWEEP_PREFIX) -> {
            val key = route.removePrefix(SWEEP_PREFIX)
            SweepRoute(
                monthKey = key,
                container = container,
                modifier = insets,
                onReview = { route = SUMMARY_PREFIX + key },
                onClose = { route = MONTHS_ROUTE },
            )
        }

        route.startsWith(SUMMARY_PREFIX) -> {
            val key = route.removePrefix(SUMMARY_PREFIX)
            SummaryRoute(
                monthKey = key,
                container = container,
                modifier = insets,
                onClose = {
                    // Returning from the summary must refresh the grid: items may have gone to the
                    // trash, so the counts and sizes behind us are stale.
                    monthsVm.load(forceRefresh = true)
                    route = MONTHS_ROUTE
                },
            )
        }

        else -> Months(
            onOpenMonth = { card ->
                // A month that is finished but still holding condemned items opens straight into
                // the review screen -- re-sweeping a completed month is not what that tap means.
                route = if (card.isComplete && card.pendingDelete > 0) {
                    SUMMARY_PREFIX + card.key
                } else {
                    SWEEP_PREFIX + card.key
                }
            },
        )
    }
}

@Composable
private fun SweepRoute(
    monthKey: String,
    container: AppContainer,
    modifier: Modifier,
    onReview: () -> Unit,
    onClose: () -> Unit,
) {
    val month = remember(monthKey) { parseMonthKey(monthKey) }

    // Keyed on the month so switching months builds a fresh view model rather than reusing one
    // still holding the previous month's items.
    val vm: SweepViewModel = viewModel(
        key = "sweep-$monthKey",
        factory = SweepViewModel.Factory(month, container),
    )
    val state by vm.state.collectAsState()
    val strip by vm.strip.collectAsState()
    val notice by vm.notice.collectAsState()
    val privacy by vm.privacy.collectAsState()
    val collage by vm.collage.collectAsState()
    val context = LocalContext.current

    LaunchedEffect(vm) { vm.reload() }

    BackHandler(onBack = onClose)

    SweepScreen(
        month = month,
        state = state,
        privacy = privacy,
        onTogglePrivacy = vm::togglePrivacy,
        onResetMonth = vm::resetMonth,
        onDecide = vm::decide,
        onUndo = vm::undo,
        onFocus = vm::focus,
        onReview = onReview,
        onClose = onClose,
        strip = strip,
        notice = notice,
        onOpenTrim = vm::loadStrip,
        onCloseTrim = vm::clearStrip,
        onGrabFrame = vm::grabFrame,
        onConfirmTrim = { confirmation ->
            // Editing a clip *is* a decision about it, so the card resolves rather than coming back
            // round for a swipe you have already effectively made.
            //
            // Recorded as KEEP even when the original is due to be replaced. The worker upgrades it
            // to DELETE once the new file verifiably exists — so a failed export leaves the original
            // kept and intact, which is the safe way round. Getting this backwards would condemn
            // footage on the strength of an export that never happened.
            vm.decide(
                confirmation.item,
                Decision.KEEP,
                EditKind.of(
                    trimmed = !confirmation.range.isWholeClip,
                    spedUp = confirmation.speed != 1f,
                ),
            )

            // Enqueued rather than awaited: the point of trimming here is that it does not
            // interrupt the sweep.
            TrimExportWorker.enqueue(
                context = context,
                sourceUri = MediaScanner.uriFor(confirmation.item),
                sourceId = confirmation.item.id,
                startMs = confirmation.range.startMs,
                endMs = confirmation.range.endMs,
                displayName = confirmation.item.displayName,
                monthKey = DecisionRepository.monthKey(month),
                dateTakenMs = confirmation.item.dateTakenMs,
                sizeBytes = confirmation.item.sizeBytes,
                replaceOriginal = confirmation.replaceOriginal,
                speed = confirmation.speed,
                durationMs = confirmation.item.durationMs ?: 0L,
                targetHeight = VideoExportPlan(
                    range = confirmation.range,
                    speed = confirmation.speed,
                    targetShortSide = confirmation.targetShortSide,
                    sourceBytes = confirmation.item.sizeBytes,
                    sourceWidth = confirmation.item.width,
                    sourceHeight = confirmation.item.height,
                ).targetHeightOrNull() ?: 0,
            )
            vm.noticeTrimQueued(confirmation.speed != 1f)
        },
        collage = collage,
        onToggleCollage = { item ->
            if (collage.any { it.id == item.id }) vm.removeFromCollage(item.id) else vm.addToCollage(item)
        },
        onBuildCollage = {
            val set = collage
            if (set.size >= 2) {
                CollageWorker.enqueue(
                    context = context,
                    ids = set.map { it.id },
                    widths = set.map { it.width },
                    heights = set.map { it.height },
                    // The earliest capture in the set, so the collage files itself under the month
                    // it belongs to rather than turning up as something taken today.
                    dateTakenMs = set.mapNotNull { it.dateTakenMs }.minOrNull(),
                )
                vm.noticeCollageQueued(set.size)
                vm.clearCollage()
            }
        },
        onClearCollage = vm::clearCollage,
        modifier = modifier,
    )
}

@Composable
private fun SummaryRoute(
    monthKey: String,
    container: AppContainer,
    modifier: Modifier,
    onClose: () -> Unit,
) {
    val month = remember(monthKey) { parseMonthKey(monthKey) }
    val vm: SummaryViewModel = viewModel(
        key = "summary-$monthKey",
        factory = SummaryViewModel.Factory(month, container),
    )
    val state by vm.state.collectAsState()
    val pendingIntent by vm.pendingIntent.collectAsState()

    LaunchedEffect(vm) { vm.reload() }

    // The trash confirmation is a system dialog reached through an IntentSender rather than a
    // normal Activity. The result code is not consulted: a cancelled dialog can still have trashed
    // part of a batch, so the view model asks MediaStore what actually happened instead.
    val trashLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) {
        vm.onBatchResult()
    }

    // A large month is split across several confirmations; each one appears here in turn.
    LaunchedEffect(pendingIntent) {
        pendingIntent?.let { intent ->
            trashLauncher.launch(IntentSenderRequest.Builder(intent).build())
            vm.onIntentLaunched()
        }
    }

    BackHandler(onBack = onClose)

    SummaryScreen(
        month = month,
        state = state,
        onRescue = vm::rescue,
        onCommit = vm::beginCommit,
        onClose = onClose,
        modifier = modifier,
    )
}

/**
 * Route key back to a month. "undated" and anything unparseable both mean the undated bucket -- a
 * corrupted saved route should land somewhere valid rather than crash on restore.
 */
private fun parseMonthKey(key: String): YearMonth? =
    runCatching { YearMonth.parse(key) }.getOrNull()

/** Compose's LocalContext can be a wrapper, so the Activity has to be unwrapped rather than cast. */
private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** Opens this app's page in system settings, the only route left once Android stops asking. */
private fun Context.openAppSettings() {
    startActivity(
        Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", packageName, null),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
}
