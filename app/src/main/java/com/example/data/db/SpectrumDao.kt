package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SpectrumDao {

    @Query("SELECT * FROM benchmark_results ORDER BY timestampMs DESC")
    fun observeAllBenchmarks(): Flow<List<BenchmarkResultEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBenchmark(result: BenchmarkResultEntity): Long

    @Query("DELETE FROM benchmark_results WHERE id = :id")
    suspend fun deleteBenchmark(id: Long)

    @Query("DELETE FROM benchmark_results")
    suspend fun deleteAllBenchmarks()
}
