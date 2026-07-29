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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import com.raef.picsift.core.designsystem.PicSiftTheme
import com.raef.picsift.core.permission.MediaAccess
import com.raef.picsift.core.permission.MediaPermissions
import com.raef.picsift.feature.scan.ScanScreen
import com.raef.picsift.feature.scan.ScanViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PicSiftTheme { PicSiftRoot() }
        }
    }
}

@Composable
private fun PicSiftRoot() {
    val vm: ScanViewModel = viewModel()
    val state by vm.state.collectAsState()

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        // The result map is ignored on purpose. Individual grant booleans do not tell us
        // whether access is Full or merely Partial on Android 14+ -- only re-reading the
        // live permission state does. Trusting the callback map is exactly how apps end up
        // believing they have full access when they have a hand-picked subset.
        vm.scan()
    }

    val context = LocalContext.current
    LaunchedEffect(Unit) {
        vm.refreshAccess()
        if (MediaPermissions.current(context) != MediaAccess.Denied) {
            vm.scan()
        }
    }

    ScanScreen(
        state = state,
        onRequestPermission = { permissionLauncher.launch(MediaPermissions.required()) },
        onRescan = { vm.scan() },
        modifier = Modifier.padding(WindowInsets.systemBars.asPaddingValues()),
    )
}
