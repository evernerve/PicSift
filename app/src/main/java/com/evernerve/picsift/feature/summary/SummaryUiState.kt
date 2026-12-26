package com.evernerve.picsift.feature.summary

import com.evernerve.picsift.domain.model.MediaItem

data class SummaryUiState(
    val condemned: List<MediaItem> = emptyList(),
    val committing: Boolean = false,
    /** Set once a run finishes, so the screen can report what actually happened. */
    val lastResult: CommitResult? = null,
    val error: String? = null,
) {
    val totalBytes: Long get() = condemned.sumOf { it.sizeBytes }
    val isEmpty: Boolean get() = condemned.isEmpty()
}

data class CommitResult(
    val requested: Int,
    val trashed: Int,
    /** Size of what went to the trash. */
    val bytes: Long,
) {
    val keptBack: Int get() = (requested - trashed).coerceAtLeast(0)
    val partial: Boolean get() = keptBack > 0
}
