package com.raef.picsift

import android.os.Bundle
import androidx.activity.ComponentActivity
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
import com.raef.picsift.core.designsystem.PicSiftTheme
import com.raef.picsift.core.permission.MediaAccess
import com.raef.picsift.core.permission.MediaPermissions
import com.raef.picsift.data.MediaScanner
import com.raef.picsift.data.repository.DecisionRepository
import com.raef.picsift.feature.months.MonthCard
import com.raef.picsift.feature.months.MonthsScreen
import com.raef.picsift.feature.months.MonthsViewModel
import com.raef.picsift.feature.summary.SummaryScreen
import com.raef.picsift.feature.summary.SummaryViewModel
import com.raef.picsift.feature.sweep.SweepScreen
import com.raef.picsift.feature.sweep.SweepViewModel
import com.raef.picsift.work.TrimExportWorker
import kotlinx.coroutines.launch
import java.time.YearMonth

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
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

    var access by remember { mutableStateOf(MediaPermissions.current(context)) }
    var route by rememberSaveable { mutableStateOf(MONTHS_ROUTE) }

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
        access = MediaPermissions.current(context)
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
            access = access,
            state = monthsState,
            onRequestPermission = { permissionLauncher.launch(MediaPermissions.required()) },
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

    if (access != MediaAccess.Full) {
        Months(onOpenMonth = {})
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
    val context = LocalContext.current

    BackHandler(onBack = onClose)

    SweepScreen(
        month = month,
        state = state,
        privacy = privacy,
        onTogglePrivacy = vm::togglePrivacy,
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
            // Enqueued rather than awaited: the point of trimming here is that it does not
            // interrupt the sweep. The worker publishes the result and, only on success, marks the
            // original for review.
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
            )
            vm.noticeTrimQueued()
        },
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
