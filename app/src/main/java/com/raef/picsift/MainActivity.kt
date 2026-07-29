package com.raef.picsift

import android.os.Bundle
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

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PicSiftTheme { PicSiftRoot() }
        }
    }
}

// Named Root, not App: PicSiftApp is the Application class that owns the dependency container.
@Composable
private fun PicSiftRoot() {
    val context = LocalContext.current
    val container = remember { (context.applicationContext as PicSiftApp).container }
    val vm: MonthsViewModel = viewModel(factory = MonthsViewModel.Factory(container))
    val state by vm.state.collectAsState()

    var access by remember { mutableStateOf(MediaPermissions.current(context)) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        // The per-permission result map is ignored deliberately. On Android 14+ those booleans
        // cannot distinguish full access from a hand-picked subset; only re-reading the live
        // permission state can. Trusting the callback is how apps end up believing they see
        // the whole gallery when they see a fraction of it.
        access = MediaPermissions.current(context)
        if (access != MediaAccess.Denied) vm.load(forceRefresh = true)
    }

    // Access can change outside the app entirely -- the user may revoke or widen it in system
    // settings and come straight back. Re-checking on every resume is the only way to notice.
    LifecycleResumeEffect(Unit) {
        val fresh = MediaPermissions.current(context)
        if (fresh != access) {
            access = fresh
            if (fresh != MediaAccess.Denied) vm.load(forceRefresh = true)
        }
        onPauseOrDispose { }
    }

    LaunchedEffect(Unit) {
        if (access != MediaAccess.Denied) vm.load()
    }

    MonthsScreen(
        access = access,
        state = state,
        onRequestPermission = { permissionLauncher.launch(MediaPermissions.required()) },
        onToggleCompleted = vm::toggleShowCompleted,
        onRefresh = { vm.load(forceRefresh = true) },
        modifier = Modifier.padding(WindowInsets.systemBars.asPaddingValues()),
    )
}
