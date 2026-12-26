package com.evernerve.picsift.data

import android.content.ContentResolver
import android.media.ExifInterface
import android.net.Uri
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Writes the time a picture belongs to into the JPEG itself.
 *
 * Setting DATE_TAKEN on the MediaStore row is not enough: as soon as the file stops being pending,
 * Android scans it and replaces that value with what the file says. A picture without EXIF then
 * turns up as something taken today.
 */
fun ContentResolver.writeTakenDate(jpeg: Uri, takenMs: Long) {
    val taken = Instant.ofEpochMilli(takenMs).atZone(ZoneId.systemDefault())
    openFileDescriptor(jpeg, "rw")?.use { file ->
        ExifInterface(file.fileDescriptor).apply {
            setAttribute(
                ExifInterface.TAG_DATETIME_ORIGINAL,
                DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss").format(taken),
            )
            setAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL, DateTimeFormatter.ofPattern("xxx").format(taken))
            saveAttributes()
        }
    }
}
