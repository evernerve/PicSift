package com.raef.picsift

import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.raef.picsift.core.designsystem.PicSiftTheme
import com.raef.picsift.core.permission.MediaAccess
import com.raef.picsift.core.permission.MediaPermissions
import com.raef.picsift.feature.months.MonthsScreen
import com.raef.picsift.feature.months.MonthsViewModel
import com.raef.picsift.feature.sweep.SweepScreen
import com.raef.picsift.feature.sweep.SweepViewModel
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
 * Two destinations, so navigation is a saved string rather than Navigation Compose.
 *
 * The whole library would buy route parsing, deep links and a back stack we do not need for a
 * grid and a sweep screen. `null` here means "the month grid"; a month key means "sweeping that
 * month". Stored via rememberSaveable so a rotation or process death returns to the same place.
 */
private const val MONTHS_ROUTE = ""

@Composable
private fun PicSiftRoot() {
    val context = LocalContext.current
    val container = remember { (context.applicationContext as PicSiftApp).container }

    var access by remember { mutableStateOf(MediaPermissions.current(context)) }
    var route by rememberSaveable { mutableStateOf(MONTHS_ROUTE) }

    val insets = Modifier.padding(WindowInsets.systemBars.asPaddingValues())

    val monthsVm: MonthsViewModel = viewModel(factory = MonthsViewModel.Factory(container))
    val monthsState by monthsVm.state.collectAsState()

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

    if (route == MONTHS_ROUTE || access != MediaAccess.Full) {
        MonthsScreen(
            access = access,
            state = monthsState,
            onRequestPermission = { permissionLauncher.launch(MediaPermissions.required()) },
            onToggleCompleted = monthsVm::toggleShowCompleted,
            onRefresh = { monthsVm.load(forceRefresh = true) },
            onOpenMonth = { card -> route = card.key },
            modifier = insets,
        )
        return
    }

    val month: YearMonth? = remember(route) { parseMonthKey(route) }

    // Keyed on the route so switching months builds a fresh view model rather than reusing one
    // still holding the previous month's items.
    val sweepVm: SweepViewModel = viewModel(
        key = "sweep-$route",
        factory = SweepViewModel.Factory(month, container),
    )
    val sweepState by sweepVm.state.collectAsState()

    BackHandler { route = MONTHS_ROUTE }

    SweepScreen(
        month = month,
        state = sweepState,
        onDecide = sweepVm::decide,
        onUndo = sweepVm::undo,
        onFocus = sweepVm::focus,
        onClose = { route = MONTHS_ROUTE },
        modifier = insets,
    )
}

/**
 * Route key back to a month. "undated" and anything unparseable both mean the undated bucket --
 * a corrupted saved route should land somewhere valid rather than crash on restore.
 */
private fun parseMonthKey(key: String): YearMonth? =
    runCatching { YearMonth.parse(key) }.getOrNull()
