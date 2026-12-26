package com.evernerve.picsift.domain.model

/** Which media types are in play for this session. */
enum class MediaFilter(val label: String) {
    ALL("All"),
    PHOTOS("Photos"),
    VIDEOS("Videos"),
    ;

    fun accepts(item: MediaItem): Boolean = when (this) {
        ALL -> true
        PHOTOS -> item.type == MediaType.IMAGE
        VIDEOS -> item.type == MediaType.VIDEO
    }
}

/** How the month grid is ordered. */
enum class MonthSort(val label: String) {
    /** Newest month first — the default, because recent clutter is what people came to clear. */
    NEWEST("Newest first"),

    /** Biggest month first — for when the goal is reclaiming space rather than tidying. */
    LARGEST("Largest first"),
}
