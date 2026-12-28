package com.evernerve.picsift.feature.summary

import com.evernerve.picsift.domain.model.MediaItem

data class SummaryUiState(
    val condemned: List<MediaItem> = emptyList(),
    val committing: Boolean = false,
    /** Set once a run finishes, so the screen can report what actually happened. */
    val lastResult: CommitResult? = null,
    val error: String? = null,
) {
    val isEmpty: Boolean get() = condemned.isEmpty()
}

data class CommitResult(
    val requested: Int,
    val trashed: Int,
    /** Size of what went to the trash. */
    val bytes: Long,
    /** Whether Android's question was answered with yes. */
    val allowed: Boolean,
    /** The folders of the ones that are still there. */
    val stuckIn: List<String> = emptyList(),
) {
    val keptBack: Int get() = (requested - trashed).coerceAtLeast(0)

    /** Android was allowed to move them and did not. Asking again will not help. */
    val refused: Boolean get() = allowed && keptBack > 0

    private val where: String get() = if (stuckIn.isEmpty()) "" else " (in ${stuckIn.joinToString()})"

    /** What to say about the ones that are still there, or null when all of them left. */
    val leftover: String? get() = when {
        keptBack == 0 -> null
        refused && keptBack == 1 ->
            "Android could not move one of them$where. You can delete it in your gallery app."
        refused -> "Android could not move $keptBack of them$where. You can delete them in your gallery app."
        else -> "Still here, because Android's question was not answered with Allow."
    }
}
