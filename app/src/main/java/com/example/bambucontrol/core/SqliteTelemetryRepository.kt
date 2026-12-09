package com.example.bambucontrol.core

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * Natívna SQLite databáza pre 10-sekundové vzorky telemetrie.
 * Nevyžaduje Room ani KSP plugin, funguje okamžite na každej verzii Androidu, Macu aj Windowsu.
 */
class SqliteTelemetryRepository(
    context: Context
) : SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION), TelemetryRepository {

    // Signál pre reaktívne prekreslenie grafov len vtedy, keď je otvorená obrazovka
    private val changeSignal = MutableSharedFlow<Unit>(
        replay = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    ).apply { tryEmit(Unit) }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_SAMPLES (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                timestamp_ms INTEGER NOT NULL,
                power_watts REAL NOT NULL,
                energy_delta_kwh REAL NOT NULL,
                nozzle_temp REAL NOT NULL,
                bed_temp REAL NOT NULL,
                progress_percent INTEGER NOT NULL,
                printer_status TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_samples_ts ON $TABLE_SAMPLES(timestamp_ms)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS $TABLE_SAMPLES")
        onCreate(db)
    }

    override suspend fun recordSample(sample: TelemetrySample) = withContext(Dispatchers.IO) {
        val values = ContentValues().apply {
            put("timestamp_ms", sample.timestampMillis)
            put("power_watts", sample.powerWatts)
            put("energy_delta_kwh", sample.energyDeltaKwh)
            put("nozzle_temp", sample.nozzleTemp)
            put("bed_temp", sample.bedTemp)
            put("progress_percent", sample.progressPercent)
            put("printer_status", sample.printerStatus)
        }
        writableDatabase.insert(TABLE_SAMPLES, null, values)
        changeSignal.tryEmit(Unit)
        Unit
    }

    override fun observeSamplesSince(sinceMillis: Long): Flow<List<TelemetrySample>> {
        return changeSignal
            .map { querySamplesSince(sinceMillis) }
            .flowOn(Dispatchers.IO)
    }

    override fun observeTotalEnergyKwh(): Flow<Double> {
        return changeSignal
            .map { queryTotalEnergyKwh() }
            .flowOn(Dispatchers.IO)
    }

    override suspend fun pruneOlderThan(cutoffMillis: Long) = withContext(Dispatchers.IO) {
        writableDatabase.delete(TABLE_SAMPLES, "timestamp_ms < ?", arrayOf(cutoffMillis.toString()))
        changeSignal.tryEmit(Unit)
        Unit
    }

    private fun querySamplesSince(sinceMillis: Long): List<TelemetrySample> {
        val list = mutableListOf<TelemetrySample>()
        readableDatabase.rawQuery(
            """
            SELECT id, timestamp_ms, power_watts, energy_delta_kwh, nozzle_temp, bed_temp, progress_percent, printer_status
            FROM $TABLE_SAMPLES
            WHERE timestamp_ms >= ?
            ORDER BY timestamp_ms ASC
            """.trimIndent(),
            arrayOf(sinceMillis.toString())
        ).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(
                    TelemetrySample(
                        id = cursor.getLong(0),
                        timestampMillis = cursor.getLong(1),
                        powerWatts = cursor.getDouble(2),
                        energyDeltaKwh = cursor.getDouble(3),
                        nozzleTemp = cursor.getFloat(4),
                        bedTemp = cursor.getFloat(5),
                        progressPercent = cursor.getInt(6),
                        printerStatus = cursor.getString(7)
                    )
                )
            }
        }
        return list
    }

    private fun queryTotalEnergyKwh(): Double {
        return readableDatabase.rawQuery(
            "SELECT COALESCE(SUM(energy_delta_kwh), 0.0) FROM $TABLE_SAMPLES",
            null
        ).use { cursor ->
            if (cursor.moveToFirst()) cursor.getDouble(0) else 0.0
        }
    }

    companion object {
        private const val DB_NAME = "bambucontrol_telemetry.db"
        private const val DB_VERSION = 1
        private const val TABLE_SAMPLES = "telemetry_samples"
    }
}
