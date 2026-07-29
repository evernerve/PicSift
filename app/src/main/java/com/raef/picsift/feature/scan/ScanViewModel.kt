package com.raef.picsift.feature.scan

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.raef.picsift.core.permission.MediaAccess
import com.raef.picsift.core.permission.MediaPermissions
import com.raef.picsift.data.MediaScanner
import com.raef.picsift.domain.MonthBucketing
import com.raef.picsift.domain.model.MonthBucket
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.ZoneId

data class ScanUiState(
    val access: MediaAccess = MediaAccess.Denied,
    val scanning: Boolean = false,
    val buckets: List<MonthBucket> = emptyList(),
    val totalItems: Int = 0,
    val totalBytes: Long = 0L,
    val scanMillis: Long = 0L,
    val error: String? = null,
)

/**
 * Stage 1a: prove we can read the gallery and bucket it correctly on a real device.
 *
 * This deliberately renders numbers rather than a UI, because the numbers are what carry
 * risk. If the month counts here look right on your phone, the hard part of the data layer
 * is done and the rest is presentation.
 */
class ScanViewModel(app: Application) : AndroidViewModel(app) {

    // Held explicitly rather than calling AndroidViewModel.getApplication() at each use:
    // that method is generic (<T : Application>) and needs an inferable target type, which
    // it does not have when passed straight into a Context parameter.
    private val appContext: Context = app.applicationContext

    private val scanner = MediaScanner(app.contentResolver)

    private val _state = MutableStateFlow(ScanUiState())
    val state: StateFlow<ScanUiState> = _state.asStateFlow()

    fun refreshAccess() {
        _state.value = _state.value.copy(access = MediaPermissions.current(appContext))
    }

    fun scan() {
        val access = MediaPermissions.current(appContext)
        _state.value = _state.value.copy(access = access, error = null)
        if (access == MediaAccess.Denied) return

        viewModelScope.launch {
            _state.value = _state.value.copy(scanning = true)
            val startedAt = System.currentTimeMillis()
            try {
                val items = scanner.scanAll()
                // Zone and clock are read once, here, and passed into the pure bucketing
                // function -- so the same inputs always give the same buckets, and the
                // bucketing logic itself stays testable.
                val buckets = MonthBucketing.bucket(
                    items = items,
                    zone = ZoneId.systemDefault(),
                    nowMs = startedAt,
                )
                _state.value = _state.value.copy(
                    scanning = false,
                    buckets = buckets,
                    totalItems = items.size,
                    totalBytes = items.sumOf { it.sizeBytes },
                    scanMillis = System.currentTimeMillis() - startedAt,
                )
            } catch (e: Exception) {
                // Surfaced in the UI rather than swallowed: without adb logs on every run,
                // an on-screen message is the only diagnostic we get.
                _state.value = _state.value.copy(
                    scanning = false,
                    error = "${e::class.java.simpleName}: ${e.message}",
                )
            }
        }
    }
}
