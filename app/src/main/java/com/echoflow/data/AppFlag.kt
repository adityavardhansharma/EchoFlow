package com.echoflow.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * One durable mark per user action that must survive app updates. Preferences can be
 * recreated; this table is part of the database the user keeps.
 */
@Entity(tableName = "app_flags")
data class AppFlag(
    @PrimaryKey val key: String,
    val value: Boolean,
)

@Dao
interface AppFlagDao {
    @Query("SELECT value FROM app_flags WHERE key = :key")
    fun observe(key: String): Flow<Boolean?>

    @Query("SELECT value FROM app_flags WHERE key = :key")
    suspend fun get(key: String): Boolean?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(flag: AppFlag)
}
