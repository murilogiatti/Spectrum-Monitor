package com.example.data.repository

import com.example.data.db.BenchmarkResultEntity
import com.example.data.db.SpectrumDao
import kotlinx.coroutines.flow.Flow

class SpectrumRepository(private val dao: SpectrumDao) {

    val allBenchmarks: Flow<List<BenchmarkResultEntity>> = dao.observeAllBenchmarks()

    suspend fun saveBenchmark(entity: BenchmarkResultEntity): Long = dao.insertBenchmark(entity)

    suspend fun deleteBenchmark(id: Long) = dao.deleteBenchmark(id)

    suspend fun clearAllBenchmarks() = dao.deleteAllBenchmarks()
}
