package com.evernerve.picsift

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.evernerve.picsift.core.designsystem.Motion
import com.evernerve.picsift.core.designsystem.PicSiftTheme
import com.evernerve.picsift.core.designsystem.PrivacyBrightness
import com.evernerve.picsift.core.designsystem.monthName
import com.evernerve.picsift.core.permission.MediaAccess
import com.evernerve.picsift.core.permission.MediaPermissions
import com.evernerve.picsift.data.MediaScanner
import com.evernerve.picsift.data.repository.DecisionRepository
import com.evernerve.picsift.domain.DailyPick
import com.evernerve.picsift.domain.Pile
import com.evernerve.picsift.domain.ShotGroup
import com.evernerve.picsift.domain.SweepState
import com.evernerve.picsift.domain.VideoExportPlan
import com.evernerve.picsift.domain.model.Decision
import com.evernerve.picsift.domain.model.EditKind
import com.evernerve.picsift.domain.model.MediaItem
import com.evernerve.picsift.feature.months.MonthCard
import com.evernerve.picsift.feature.months.MonthsScreen
import com.evernerve.picsift.feature.months.MonthsViewModel
import com.evernerve.picsift.feature.months.ViewOptionsSheet
import com.evernerve.picsift.feature.onboarding.PermissionScreen
import com.evernerve.picsift.feature.onboarding.WelcomeScreen
import com.evernerve.picsift.feature.piles.PileScreen
import com.evernerve.picsift.feature.piles.PileViewModel
import com.evernerve.picsift.feature.piles.PilesScreen
import com.evernerve.picsift.feature.search.SearchScreen
import com.evernerve.picsift.feature.search.SearchViewModel
import com.evernerve.picsift.feature.similar.SimilarScreen
import com.evernerve.picsift.feature.similar.SimilarViewModel
import com.evernerve.picsift.feature.summary.SummaryScreen
import com.evernerve.picsift.feature.summary.SummaryViewModel
import com.evernerve.picsift.feature.sweep.SessionFinished
import com.evernerve.picsift.feature.sweep.SweepScreen
import com.evernerve.picsift.feature.sweep.SweepViewModel
import com.evernerve.picsift.feature.trash.TrashScreen
import com.evernerve.picsift.feature.trash.TrashViewModel
import com.evernerve.picsift.feature.videos.VideosScreen
import com.evernerve.picsift.feature.videos.VideosViewModel
import com.evernerve.picsift.work.CollageWorker
import com.evernerve.picsift.work.ReminderWorker
import com.evernerve.picsift.work.ScanWorker
import com.evernerve.picsift.work.TrimExportWorker
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.YearMonth

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The app is black whatever the system theme, so the bars always need light icons. The default
        // follows the system and draws black icons on black while the phone is in light mode.
        val bars = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        // Not after a rotation: the intent is still the one from the notification then.
        if (savedInstanceState == null) openDaily(intent)
        setContent {
            PicSiftTheme { PicSiftRoot(dailyRequested) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openDaily(intent)
    }

    /** Set when the reminder was tapped, until the screen has opened. */
    private val dailyRequested = mutableStateOf(false)

    private fun openDaily(intent: Intent) {
        if (intent.getBooleanExtra(EXTRA_OPEN_DAILY, false)) dailyRequested.value = true
    }

    companion object {
        const val EXTRA_OPEN_DAILY = "open_daily"
    }
}

/**
 * A few destinations, so navigation is a saved string rather than Navigation Compose.
 *
 * The library would buy route parsing, deep links and a back stack that this app does not have a use
 * for. A saved string, an AnimatedContent and a BackHandler are the whole requirement. Encoded
 * as `""`, `"daily"`, `"videos"`, `"piles"`, `"search"`, `"similar"`, `"trash"`, `"sweep:<monthKey>"`,
 * `"summary:<monthKey>"`, `"pile:<name>"`, or `"group:"`, `"groups:"`, `"found:"`, `"review:"`,
 * `"review-similar:"` and `"review-daily:"` with the ids of what they show, and stored via rememberSaveable so a rotation or process death returns to the same
 * screen.
 */
private const val MONTHS_ROUTE = ""
private const val DAILY_ROUTE = "daily"
private const val VIDEOS_ROUTE = "videos"
private const val PILES_ROUTE = "piles"
private const val SEARCH_ROUTE = "search"
private const val SIMILAR_ROUTE = "similar"
private const val TRASH_ROUTE = "trash"
private const val PILE_PREFIX = "pile:"
private const val GROUP_PREFIX = "group:"
private const val GROUPS_PREFIX = "groups:"
private const val FOUND_PREFIX = "found:"
private const val REVIEW_PREFIX = "review:"
private const val REVIEW_SIMILAR_PREFIX = "review-similar:"
private const val REVIEW_DAILY_PREFIX = "review-daily:"
private const val SWEEP_PREFIX = "sweep:"
private const val SUMMARY_PREFIX = "summary:"

@Composable
private fun PicSiftRoot(dailyRequested: MutableState<Boolean>) {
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

    LaunchedEffect(dailyRequested.value) {
        if (dailyRequested.value) {
            route = DAILY_ROUTE
            dailyRequested.value = false
        }
    }

    val insets = WindowInsets.systemBars.asPaddingValues()

    val monthsVm: MonthsViewModel = viewModel(factory = MonthsViewModel.Factory(container))
    val monthsState by monthsVm.state.collectAsState()
    var optionsOpen by remember { mutableStateOf(false) }

    // Here and not in the screens: while one screen gives way to the next both are composed, and the
    // one leaving would hand the brightness back under the one arriving.
    PrivacyBrightness(enabled = monthsState.privacy)

    // Owned here, not inside MonthsScreen. MonthsScreen is removed from the composition while you
    // sweep a month, so anything it remembered is gone by the time you come back — which is why the
    // grid used to jump to the top and leave you hunting for where you were. This composable stays
    // alive across every route change, so the position survives.
    val monthsGridState = rememberLazyGridState()
    val similarListState = rememberLazyListState()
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

    var reminderHour by remember { mutableStateOf(prefs.reminderHour) }
    fun setReminder(hour: Int?) {
        reminderHour = hour
        prefs.reminderHour = hour
        ReminderWorker.schedule(context, hour)
    }
    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            setReminder(ReminderWorker.DEFAULT_HOUR)
        } else {
            Toast.makeText(
                context,
                "Allow notifications for PicSift in the phone's settings first.",
                Toast.LENGTH_LONG,
            ).show()
        }
    }
    // Asked for here and nowhere else: only someone who wants a reminder should ever see the dialog.
    val onSetReminder = { hour: Int? ->
        if (hour == null || NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            setReminder(hour)
        } else {
            // Before Android 13 there is no dialog, and this answers "denied" right away.
            notificationLauncher.launch("android.permission.POST_NOTIFICATIONS")
        }
    }

    // Access can change outside the app entirely -- revoked or widened in system settings, then
    // straight back here. Re-checking on resume is the only way to notice.
    LifecycleResumeEffect(Unit) {
        val fresh = MediaPermissions.current(context)
        if (fresh != access) {
            access = fresh
            if (fresh != MediaAccess.Denied) monthsVm.load(forceRefresh = true)
        } else if (fresh == MediaAccess.Full) {
            monthsVm.refreshDaily()
        }
        onPauseOrDispose { }
    }

    LaunchedEffect(Unit) {
        if (access != MediaAccess.Denied) monthsVm.load()
    }

    // Each time the gallery has been read, in case there is something new in it. Not in the middle of
    // reading it, because the scan would wait for the same thing.
    LaunchedEffect(monthsState.loading) {
        if (access != MediaAccess.Denied && !monthsState.loading) ScanWorker.start(context)
    }

    @Composable
    fun Months(onOpenMonth: (MonthCard) -> Unit) {
        MonthsScreen(
            state = monthsState,
            onOpenOptions = { optionsOpen = true },
            // Changing filter or sort produces a genuinely different list, so returning to the top
            // is right there. Done in these handlers rather than a LaunchedEffect on the values,
            // because such an effect would also fire when the screen re-enters composition and
            // would undo the scroll restore we just added.
            onSetFilter = { filter ->
                monthsVm.setFilter(filter)
                scope.launch { monthsGridState.scrollToItem(0) }
            },
            onTogglePrivacy = monthsVm::togglePrivacy,
            onOpenMonth = onOpenMonth,
            onOpenVideos = { route = VIDEOS_ROUTE },
            onOpenDaily = { route = DAILY_ROUTE },
            onOpenSimilar = {
                scope.launch { similarListState.scrollToItem(0) }
                route = SIMILAR_ROUTE
            },
            onOpenPiles = { route = PILES_ROUTE },
            onOpenSearch = { route = SEARCH_ROUTE },
            gridState = monthsGridState,
            animateEntry = !tilesHaveAnimated,
            onEntryAnimated = { tilesHaveAnimated = true },
            insets = insets,
        )
        if (optionsOpen) {
            ViewOptionsSheet(
                state = monthsState,
                onSetSort = { sort ->
                    monthsVm.setSort(sort)
                    scope.launch { monthsGridState.scrollToItem(0) }
                },
                onToggleCompleted = monthsVm::toggleShowCompleted,
                onRescan = { monthsVm.load(forceRefresh = true) },
                reminderHour = reminderHour,
                onSetReminder = onSetReminder,
                onOpenTrash = {
                    optionsOpen = false
                    route = TRASH_ROUTE
                },
                onDismiss = { optionsOpen = false },
            )
        }
    }

    if (showWelcome) {
        WelcomeScreen(
            onContinue = {
                prefs.hasOnboarded = true
                showWelcome = false
            },
            insets = insets,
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
            insets = insets,
        )
        return
    }

    // A month that is finished but still holding condemned items opens straight into the review
    // screen -- re-sweeping a completed month is not what that tap means.
    fun open(card: MonthCard) {
        route = (if (card.isComplete && card.pendingDelete > 0) SUMMARY_PREFIX else SWEEP_PREFIX) + card.key
    }

    AnimatedContent(
        targetState = route,
        transitionSpec = {
            (fadeIn(Motion.quick()) + scaleIn(Motion.quick(), initialScale = 0.96f))
                .togetherWith(fadeOut(Motion.exit()))
        },
        label = "route",
    ) { shown ->
        when {
            shown.startsWith(SWEEP_PREFIX) -> {
                val key = shown.removePrefix(SWEEP_PREFIX)
                val next = monthsState.nextAfter(key)
                SweepRoute(
                    monthKey = key,
                    container = container,
                    insets = insets,
                    nextMonth = next?.month?.monthName(),
                    onReview = { route = SUMMARY_PREFIX + key },
                    onNextMonth = { next?.let(::open) },
                    onClose = { route = MONTHS_ROUTE },
                )
            }

            shown.startsWith(SUMMARY_PREFIX) -> {
                val key = shown.removePrefix(SUMMARY_PREFIX)
                val next = monthsState.nextAfter(key)
                SummaryRoute(
                    monthKey = key,
                    container = container,
                    insets = insets,
                    privacy = monthsState.privacy,
                    nextMonth = next?.month?.monthName(),
                    // Leaving the summary must refresh the grid: items may have gone to the trash,
                    // so the counts and sizes behind us are stale.
                    onNextMonth = {
                        monthsVm.load(forceRefresh = true)
                        next?.let(::open)
                    },
                    onClose = {
                        monthsVm.load(forceRefresh = true)
                        route = MONTHS_ROUTE
                    },
                )
            }

            shown == DAILY_ROUTE -> DailyRoute(
                container = container,
                insets = insets,
                onRemindMe = { onSetReminder(ReminderWorker.DEFAULT_HOUR) }.takeIf { reminderHour == null },
                onReview = { route = REVIEW_DAILY_PREFIX + it.joinToString(",") },
                onClose = {
                    monthsVm.load()
                    route = MONTHS_ROUTE
                },
            )

            shown == SIMILAR_ROUTE -> SimilarRoute(
                container = container,
                listState = similarListState,
                insets = insets,
                onSift = { groups ->
                    route = (if (groups.size == 1) GROUP_PREFIX else GROUPS_PREFIX) +
                        groups.flatMap { it.photos }.joinToString(",") { it.id.toString() }
                },
                onReview = { route = REVIEW_SIMILAR_PREFIX + it.joinToString(",") { item -> item.id.toString() } },
                onClose = {
                    monthsVm.load()
                    route = MONTHS_ROUTE
                },
            )

            shown.startsWith(GROUP_PREFIX) || shown.startsWith(GROUPS_PREFIX) -> SelectionRoute(
                title = "Similar shots",
                ids = shown.substringAfter(':').toIds(),
                container = container,
                insets = insets,
                onReview = { route = REVIEW_SIMILAR_PREFIX + it.joinToString(",") },
                onClose = { route = SIMILAR_ROUTE },
                // One group is a single swipe. The overview shows what came of it.
                closeWhenDone = shown.startsWith(GROUP_PREFIX),
            )

            // Back to the end of the round, where the next ten wait.
            shown.startsWith(REVIEW_DAILY_PREFIX) -> PileRoute(
                pile = null,
                ids = shown.removePrefix(REVIEW_DAILY_PREFIX).toIds(),
                container = container,
                insets = insets,
                onClose = { route = DAILY_ROUTE },
                closeWhenDone = true,
            )

            shown.startsWith(REVIEW_SIMILAR_PREFIX) -> PileRoute(
                pile = null,
                ids = shown.removePrefix(REVIEW_SIMILAR_PREFIX).toIds(),
                container = container,
                insets = insets,
                onClose = { route = SIMILAR_ROUTE },
            )

            shown.startsWith(FOUND_PREFIX) -> SelectionRoute(
                title = "Search results",
                ids = shown.removePrefix(FOUND_PREFIX).toIds(),
                container = container,
                insets = insets,
                onReview = { route = REVIEW_PREFIX + it.joinToString(",") },
                onClose = { route = SEARCH_ROUTE },
            )

            shown == SEARCH_ROUTE -> SearchRoute(
                container = container,
                insets = insets,
                onSweep = { found -> route = FOUND_PREFIX + found.joinToString(",") { it.id.toString() } },
                onClose = {
                    monthsVm.load()
                    route = MONTHS_ROUTE
                },
            )

            shown == TRASH_ROUTE -> TrashRoute(
                container = container,
                insets = insets,
                onClose = {
                    monthsVm.load()
                    route = MONTHS_ROUTE
                },
            )

            shown == PILES_ROUTE -> PilesRoute(
                container = container,
                insets = insets,
                onOpen = { route = PILE_PREFIX + it.name },
                onClose = {
                    monthsVm.load()
                    route = MONTHS_ROUTE
                },
            )

            shown.startsWith(PILE_PREFIX) -> {
                val pile = Pile.entries.firstOrNull { it.name == shown.removePrefix(PILE_PREFIX) }
                PileRoute(
                    pile = pile,
                    ids = emptyList(),
                    container = container,
                    insets = insets,
                    onClose = { route = PILES_ROUTE },
                )
            }

            shown.startsWith(REVIEW_PREFIX) -> PileRoute(
                pile = null,
                ids = shown.removePrefix(REVIEW_PREFIX).toIds(),
                container = container,
                insets = insets,
                onClose = {
                    monthsVm.load(forceRefresh = true)
                    route = MONTHS_ROUTE
                },
            )

            shown == VIDEOS_ROUTE -> VideosRoute(
                container = container,
                insets = insets,
                onClose = {
                    monthsVm.load(forceRefresh = true)
                    route = MONTHS_ROUTE
                },
            )

            else -> Months(onOpenMonth = ::open)
        }
    }
}

@Composable
private fun SweepRoute(
    monthKey: String,
    container: AppContainer,
    insets: PaddingValues,
    nextMonth: String?,
    onReview: () -> Unit,
    onNextMonth: () -> Unit,
    onClose: () -> Unit,
    /** Only these items of the month, or null for all of it. */
    only: List<Long>? = null,
    /** What to show at the end instead of the month's own summary. */
    finished: (@Composable (SweepState, Modifier) -> Unit)? = null,
    /** Set when [only] comes from all over the gallery. [monthKey] means nothing then. */
    title: String? = null,
    /** With the ids that are marked to go. Used in place of [onReview] together with [title]. */
    onReviewMarked: (List<Long>) -> Unit = {},
    onState: (SweepState) -> Unit = {},
) {
    val month = remember(monthKey) { parseMonthKey(monthKey) }

    // Keyed on what is shown, so switching months builds a fresh view model rather than reusing one
    // still holding the previous month's items.
    val vm: SweepViewModel = viewModel(
        key = "sweep-$monthKey-${only?.joinToString().orEmpty()}",
        factory = SweepViewModel.Factory(month, container, only, anyMonth = title != null),
    )
    val state by vm.state.collectAsState()
    val strip by vm.strip.collectAsState()
    val notice by vm.notice.collectAsState()
    val privacy by vm.privacy.collectAsState()
    val collage by vm.collage.collectAsState()
    val likelyFirst by vm.likelyFirst.collectAsState()
    val context = LocalContext.current

    LaunchedEffect(vm) { vm.reload() }
    LaunchedEffect(state) { onState(state) }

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
        nextMonth = nextMonth,
        onReview = if (title == null) onReview else { { onReviewMarked(state.markedForDeletion.map { it.id }) } },
        onNextMonth = onNextMonth,
        onClose = onClose,
        title = title,
        onDecideGroup = vm::decideGroup,
        onSkipGroup = vm::skipGroup,
        likelyFirst = likelyFirst,
        onSetLikelyFirst = vm::setLikelyFirst,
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
                monthKey = DecisionRepository.monthKey(vm.monthOf(confirmation.item)),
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
            vm.noticeTrimQueued()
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
                    // The earliest capture in the set, so the collage files itself under the month
                    // it belongs to rather than turning up as something taken today.
                    dateTakenMs = set.mapNotNull { it.dateTakenMs }.minOrNull(),
                )
                vm.noticeCollageQueued(set.size)
                vm.clearCollage()
            }
        },
        onClearCollage = vm::clearCollage,
        insets = insets,
        finished = finished?.let { show -> { modifier -> show(state, modifier) } },
    )
}

/** Today's handful: a normal sweep that stops after ten, and asks whether to go on. */
@Composable
private fun DailyRoute(
    container: AppContainer,
    insets: PaddingValues,
    onRemindMe: (() -> Unit)?,
    onReview: (List<Long>) -> Unit,
    onClose: () -> Unit,
) {
    val daily by container.daily.state.collectAsState()
    val scope = rememberCoroutineScope()
    // Held on to, so midnight does not swap the photos under someone's finger.
    var pick by remember { mutableStateOf<DailyPick?>(null) }
    LaunchedEffect(Unit) {
        pick = container.daily.refresh().pick
        // The gallery can run out between the reminder and the tap.
        if (pick == null) onClose()
    }
    val shown = pick ?: return
    val month = shown.month

    SweepRoute(
        monthKey = DecisionRepository.monthKey(month),
        container = container,
        insets = insets,
        nextMonth = null,
        onReview = {},
        onNextMonth = {},
        onClose = onClose,
        only = shown.ids,
        finished = { state, modifier ->
            LaunchedEffect(shown) { scope.launch { container.daily.finishToday() } }
            // The last swipe may not have reached the list of the day yet.
            val marked = (daily.marked + state.markedForDeletion.map { it.id }).distinct()
            SessionFinished(
                headline = "Done for today.",
                closeLabel = "See you tomorrow",
                state = state,
                onReview = { onReview(marked) },
                onClose = onClose,
                modifier = modifier,
                streak = daily.streak,
                onRemindMe = onRemindMe,
                moreLabel = "Sift ${daily.more} more".takeIf { daily.more > 0 },
                onMore = { scope.launch { container.daily.another()?.let { pick = it } } },
                toReview = marked.size,
            )
        },
    )
}

/** A sweep through photos from all over the gallery. */
@Composable
private fun SelectionRoute(
    title: String,
    ids: List<Long>,
    container: AppContainer,
    insets: PaddingValues,
    onReview: (List<Long>) -> Unit,
    onClose: () -> Unit,
    /** Goes back by itself after the last choice, without a word on how it went. */
    closeWhenDone: Boolean = false,
) {
    // What is on screen first can still be the end of an earlier visit.
    var started by remember { mutableStateOf(false) }
    SweepRoute(
        monthKey = "",
        container = container,
        insets = insets,
        nextMonth = null,
        onReview = {},
        onNextMonth = {},
        onClose = onClose,
        only = ids,
        title = title,
        onReviewMarked = onReview,
        onState = { state ->
            if (state.current != null) started = true else if (closeWhenDone && started) onClose()
        },
        finished = { state, modifier ->
            if (closeWhenDone) {
                Spacer(modifier)
            } else {
                SessionFinished(
                    headline = "That was all of them.",
                    closeLabel = "Done",
                    state = state,
                    onReview = { onReview(state.markedForDeletion.map { it.id }) },
                    onClose = onClose,
                    modifier = modifier,
                )
            }
        },
    )
}

/** All groups of similar shots, to pick from. */
@Composable
private fun SimilarRoute(
    container: AppContainer,
    listState: LazyListState,
    insets: PaddingValues,
    onSift: (List<ShotGroup>) -> Unit,
    onReview: (List<MediaItem>) -> Unit,
    onClose: () -> Unit,
) {
    val vm: SimilarViewModel = viewModel(factory = SimilarViewModel.Factory(container))
    val groups by vm.groups.collectAsState()
    val progress by container.insights.progress.collectAsState()
    LaunchedEffect(progress.done / 250, progress.running) { vm.reload() }
    val leave = {
        vm.forget()
        onClose()
    }
    BackHandler(onBack = leave)
    SimilarScreen(groups, progress, onSift, vm::keepAll, vm::takeBack, onReview, leave, listState, insets)
}

@Composable
private fun SearchRoute(
    container: AppContainer,
    insets: PaddingValues,
    onSweep: (List<MediaItem>) -> Unit,
    onClose: () -> Unit,
) {
    val vm: SearchViewModel = viewModel(factory = SearchViewModel.Factory(container))
    val phrase by vm.phrase.collectAsState()
    val results by vm.results.collectAsState()
    val progress by vm.progress.collectAsState()
    LaunchedEffect(vm) { vm.refresh() }
    BackHandler(onBack = onClose)
    SearchScreen(phrase, results, progress, vm::search, onSweep, onClose, insets)
}

@Composable
private fun PilesRoute(
    container: AppContainer,
    insets: PaddingValues,
    onOpen: (Pile) -> Unit,
    onClose: () -> Unit,
) {
    val progress by container.insights.progress.collectAsState()
    var piles by remember { mutableStateOf<Map<Pile, List<MediaItem>>?>(null) }
    LaunchedEffect(progress.done / 250, progress.running) { piles = container.insights.piles() }
    BackHandler(onBack = onClose)
    PilesScreen(piles, progress, onOpen, onClose, insets)
}

/** One of the quick piles, or with none the given ids to look over before they go. */
@Composable
private fun PileRoute(
    pile: Pile?,
    ids: List<Long>,
    container: AppContainer,
    insets: PaddingValues,
    onClose: () -> Unit,
    /** Goes back by itself once everything has left, or was left behind on purpose. */
    closeWhenDone: Boolean = false,
) {
    val vm: PileViewModel = viewModel(
        key = "pile-${pile?.name ?: ids.joinToString()}",
        factory = PileViewModel.Factory(container, pile, ids),
    )
    val state by vm.state.collectAsState()
    LaunchedEffect(vm) { vm.reload() }
    TrashConfirmation(vm.trashRun.pendingIntent, vm.trashRun::onIntentLaunched, vm.trashRun::onBatchResult)
    BackHandler(onBack = onClose)
    var leftBehind by remember { mutableStateOf(false) }
    val done = !state.loading && state.marked.isEmpty() && (leftBehind || (state.lastResult?.trashed ?: 0) > 0)
    LaunchedEffect(done) {
        if (closeWhenDone && done) {
            // Long enough to read how much was cleared.
            delay(1_500)
            onClose()
        }
    }
    PileScreen(
        title = pile?.label ?: "${state.marked.size} to delete",
        line = pile?.line ?: "A last look before they go.",
        state = state,
        onMark = vm::mark,
        onMarkAll = vm::markAll,
        onTakeBack = vm::takeBack,
        onCommit = vm::commit,
        onLeaveLeftovers = {
            leftBehind = true
            vm.leaveLeftovers()
        },
        onClose = onClose,
        insets = insets,
        doneLabel = "Go on".takeIf { pile == null },
    )
}

/** What Android still keeps, to bring back. */
@Composable
private fun TrashRoute(container: AppContainer, insets: PaddingValues, onClose: () -> Unit) {
    val vm: TrashViewModel = viewModel(factory = TrashViewModel.Factory(container))
    val state by vm.state.collectAsState()
    // Also after a visit to another app, which may have changed what is in there.
    LifecycleResumeEffect(vm) {
        vm.reload()
        onPauseOrDispose { }
    }
    TrashConfirmation(vm.pendingIntent, vm::onIntentLaunched, vm::onBatchResult)
    BackHandler(onBack = onClose)
    TrashScreen(state, vm::toggle, vm::markAll, vm::bringBack, onClose, insets)
}

@Composable
private fun VideosRoute(container: AppContainer, insets: PaddingValues, onClose: () -> Unit) {
    val vm: VideosViewModel = viewModel(factory = VideosViewModel.Factory(container))
    val state by vm.state.collectAsState()
    LaunchedEffect(vm) { vm.reload() }
    TrashConfirmation(vm.trashRun.pendingIntent, vm.trashRun::onIntentLaunched, vm.trashRun::onBatchResult)
    BackHandler(onBack = onClose)
    val context = LocalContext.current

    VideosScreen(
        state = state,
        onMark = vm::mark,
        onKeep = vm::keep,
        onTakeBack = vm::takeBack,
        onCommit = vm::commit,
        onLeaveLeftovers = vm::leaveLeftovers,
        onShrink = { item, option ->
            // Marks nothing yet. The worker marks the original once the copy exists.
            TrimExportWorker.enqueue(
                context = context,
                sourceUri = MediaScanner.uriFor(item),
                sourceId = item.id,
                startMs = 0L,
                endMs = item.durationMs ?: 0L,
                displayName = item.displayName,
                monthKey = DecisionRepository.monthKey(vm.monthOf(item)),
                dateTakenMs = item.dateTakenMs,
                sizeBytes = item.sizeBytes,
                replaceOriginal = true,
                speed = 1f,
                durationMs = item.durationMs ?: 0L,
                targetHeight = option.targetHeight ?: 0,
                bitrate = option.bitrate,
                shortSide = option.shortSide,
            )
        },
        onClose = onClose,
        insets = insets,
    )
}

/** Shows Android's own confirmations, one after the other. */
@Composable
private fun TrashConfirmation(
    pending: StateFlow<PendingIntent?>,
    onLaunched: () -> Unit,
    onResult: (allowed: Boolean) -> Unit,
) {
    val pendingIntent by pending.collectAsState()

    // The trash confirmation is a system dialog reached through an IntentSender rather than a
    // normal Activity. The result code is not consulted: a cancelled dialog can still have trashed
    // part of a batch, so MediaStore is asked what actually happened instead.
    val trashLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) {
        onResult(it.resultCode == Activity.RESULT_OK)
    }

    // A large month is split across several confirmations; each one appears here in turn.
    LaunchedEffect(pendingIntent) {
        pendingIntent?.let { intent ->
            trashLauncher.launch(IntentSenderRequest.Builder(intent).build())
            onLaunched()
        }
    }
}

@Composable
private fun SummaryRoute(
    monthKey: String,
    container: AppContainer,
    insets: PaddingValues,
    privacy: Boolean,
    nextMonth: String?,
    onNextMonth: () -> Unit,
    onClose: () -> Unit,
) {
    val month = remember(monthKey) { parseMonthKey(monthKey) }
    val vm: SummaryViewModel = viewModel(
        key = "summary-$monthKey",
        factory = SummaryViewModel.Factory(month, container),
    )
    val state by vm.state.collectAsState()

    LaunchedEffect(vm) { vm.reload() }

    TrashConfirmation(vm.trashRun.pendingIntent, vm.trashRun::onIntentLaunched, vm.trashRun::onBatchResult)

    BackHandler(onBack = onClose)

    SummaryScreen(
        month = month,
        state = state,
        privacy = privacy,
        nextMonth = nextMonth,
        onRescue = vm::rescue,
        onCondemn = vm::condemn,
        onCommit = vm::beginCommit,
        onLeaveLeftovers = vm::leaveLeftovers,
        onNextMonth = onNextMonth,
        onClose = onClose,
        insets = insets,
    )
}

/**
 * Route key back to a month. "undated" and anything unparseable both mean the undated bucket -- a
 * corrupted saved route should land somewhere valid rather than crash on restore.
 */
private fun parseMonthKey(key: String): YearMonth? =
    runCatching { YearMonth.parse(key) }.getOrNull()

private fun String.toIds(): List<Long> = split(',').mapNotNull { it.toLongOrNull() }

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
