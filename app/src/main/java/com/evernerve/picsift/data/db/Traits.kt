package com.evernerve.picsift.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import com.evernerve.picsift.domain.Traits

/**
 * What the background scan found out about one item, kept so that each is only looked at once.
 *
 * The rows of decided items stay after the photo has gone to the trash: they are what the app learns
 * someone's taste from. A row holds numbers only, and no picture can be made from them.
 */
@Entity(tableName = "traits")
class TraitsEntity(
    @PrimaryKey val mediaId: Long,
    /** Together with [modifiedSec] this tells whether the file is still the one that was looked at. */
    val sizeBytes: Long,
    val modifiedSec: Long,
    /** Null when the file could not be read. */
    val meaning: ByteArray?,
    val sharpness: Float,
    val highlights: Int,
    val closedEyes: Int,
    val receipt: Float,
    val meme: Float,
) {
    fun toTraits(): Traits? = meaning?.let { Traits(it, sharpness, highlights, closedEyes, receipt, meme) }
}

/** The fingerprint of a whole file. Only taken of files that share their size with another. */
@Entity(tableName = "fingerprints")
data class FingerprintEntity(
    @PrimaryKey val mediaId: Long,
    val sizeBytes: Long,
    val modifiedSec: Long,
    val hash: String,
)

@Dao
interface TraitsDao {

    @Query("SELECT * FROM traits")
    suspend fun all(): List<TraitsEntity>

    @Upsert
    suspend fun save(rows: List<TraitsEntity>)

    @Query("DELETE FROM traits WHERE mediaId IN (:mediaIds)")
    suspend fun delete(mediaIds: List<Long>)

    @Query("SELECT * FROM fingerprints")
    suspend fun fingerprints(): List<FingerprintEntity>

    @Upsert
    suspend fun saveFingerprint(row: FingerprintEntity)

    @Query("DELETE FROM fingerprints WHERE mediaId IN (:mediaIds)")
    suspend fun deleteFingerprints(mediaIds: List<Long>)
}
