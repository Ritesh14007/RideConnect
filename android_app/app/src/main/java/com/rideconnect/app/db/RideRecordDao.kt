package com.rideconnect.app.db

import androidx.room.*
import com.rideconnect.app.models.RideRecord
import kotlinx.coroutines.flow.Flow

@Dao
interface RideRecordDao {
    @Query("SELECT * FROM ride_records ORDER BY date DESC")
    fun getAllRideRecords(): Flow<List<RideRecord>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRideRecord(record: RideRecord)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRideRecords(records: List<RideRecord>)

    @Delete
    suspend fun delete(record: RideRecord)

    @Query("DELETE FROM ride_records")
    suspend fun deleteAll()
}
