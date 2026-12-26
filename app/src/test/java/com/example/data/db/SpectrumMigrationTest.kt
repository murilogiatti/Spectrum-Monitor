package com.example.data.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class SpectrumMigrationTest {
    @Test
    fun migration3To4PreservesSessionAndSnapshots() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "migration-test.db"
        context.deleteDatabase(name)
        try {
            context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { old ->
                old.execSQL("""CREATE TABLE `benchmark_results` (`id` INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, `timestampMs` INTEGER NOT NULL, `targetHost` TEXT NOT NULL, `targetPort` INTEGER NOT NULL, `protocol` TEXT NOT NULL, `direction` TEXT NOT NULL, `durationSec` INTEGER NOT NULL, `ssid` TEXT, `band` TEXT, `primaryChannel` INTEGER, `channelWidthMhz` INTEGER, `phyRateMbps` INTEGER, `uploadMbps` REAL, `downloadMbps` REAL, `latencyMs` REAL, `jitterMs` REAL, `packetLossPercent` REAL)""")
                old.execSQL("""CREATE TABLE `monitoring_sessions` (`id` INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, `name` TEXT NOT NULL, `environmentTag` TEXT NOT NULL, `startTimeMs` INTEGER NOT NULL, `endTimeMs` INTEGER, `durationMs` INTEGER NOT NULL, `wifiCount` INTEGER NOT NULL, `btCount` INTEGER NOT NULL, `eventCount` INTEGER NOT NULL)""")
                old.execSQL("""CREATE TABLE `wifi_snapshots` (`id` INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, `sessionId` INTEGER NOT NULL, `timestampMs` INTEGER NOT NULL, `ssid` TEXT NOT NULL, `bssid` TEXT NOT NULL, `band` TEXT NOT NULL, `primaryChannel` INTEGER, `channelWidthMhz` INTEGER, `rssiDbm` INTEGER NOT NULL, `isConnected` INTEGER NOT NULL, `manufacturer` TEXT, `frequencyMhz` INTEGER, `security` TEXT, `standard` TEXT, `isDfs` INTEGER NOT NULL, `isRandomized` INTEGER NOT NULL)""")
                old.execSQL("""CREATE INDEX `index_wifi_snapshots_sessionId` ON `wifi_snapshots` (`sessionId`)""")
                old.execSQL("""CREATE INDEX `index_wifi_snapshots_timestampMs` ON `wifi_snapshots` (`timestampMs`)""")
                old.execSQL("""CREATE TABLE `bluetooth_snapshots` (`id` INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, `sessionId` INTEGER NOT NULL, `timestampMs` INTEGER NOT NULL, `address` TEXT NOT NULL, `name` TEXT, `category` TEXT NOT NULL, `manufacturer` TEXT, `technology` TEXT NOT NULL, `rssiDbm` INTEGER, `isRandomized` INTEGER NOT NULL)""")
                old.execSQL("""CREATE INDEX `index_bluetooth_snapshots_sessionId` ON `bluetooth_snapshots` (`sessionId`)""")
                old.execSQL("""CREATE INDEX `index_bluetooth_snapshots_timestampMs` ON `bluetooth_snapshots` (`timestampMs`)""")
                old.execSQL("""CREATE TABLE `session_events` (`id` INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, `sessionId` INTEGER NOT NULL, `timestampMs` INTEGER NOT NULL, `type` TEXT NOT NULL, `titlePt` TEXT NOT NULL, `titleEn` TEXT NOT NULL, `descriptionPt` TEXT NOT NULL, `descriptionEn` TEXT NOT NULL, `identifier` TEXT NOT NULL)""")
                old.execSQL("""CREATE INDEX `index_session_events_sessionId` ON `session_events` (`sessionId`)""")
                old.execSQL("""CREATE INDEX `index_session_events_timestampMs` ON `session_events` (`timestampMs`)""")
                old.execSQL("INSERT INTO monitoring_sessions VALUES (7,'fixture','office',123,456,333,2,1,1)")
                old.execSQL("INSERT INTO wifi_snapshots (id,sessionId,timestampMs,ssid,bssid,band,rssiDbm,isConnected,isDfs,isRandomized) VALUES (1,7,123,'fixture','fixture','2.4',-50,1,0,0)")
                old.execSQL("INSERT INTO bluetooth_snapshots (id,sessionId,timestampMs,address,category,technology,isRandomized) VALUES (1,7,123,'fixture','UNKNOWN','UNKNOWN',0)")
                old.execSQL("INSERT INTO session_events VALUES (1,7,123,'fixture','','','','','')")
                old.execSQL("INSERT INTO benchmark_results (id,timestampMs,targetHost,targetPort,protocol,direction,durationSec) VALUES (1,123,'localhost',5201,'TCP','download',1)")
                old.version = 3
            }
            repeat(2) {
                val room = Room.databaseBuilder(context, SpectrumDatabase::class.java, name)
                    .addMigrations(MIGRATION_3_4)
                    .allowMainThreadQueries()
                    .build()
                try {
                        val db = room.openHelper.writableDatabase
                        assertEquals(4, db.version)
                        db.query("SELECT name,configuredDurationMin,backgroundMonitoring,anonymizeMacs,notes FROM monitoring_sessions WHERE id=7").use { row ->
                            assertTrue(row.moveToFirst())
                            assertEquals("fixture", row.getString(0))
                            assertEquals(15, row.getInt(1))
                            assertEquals(0, row.getInt(2))
                            assertEquals(0, row.getInt(3))
                            assertEquals("", row.getString(4))
                        }
                        for (table in listOf("wifi_snapshots", "bluetooth_snapshots", "session_events")) {
                            db.query("SELECT count(*) FROM " + table + " WHERE sessionId=7").use { row ->
                                assertTrue(row.moveToFirst())
                                assertEquals(1, row.getInt(0))
                            }
                        }
                        db.query("SELECT count(*) FROM benchmark_results WHERE id=1").use { row ->
                            assertTrue(row.moveToFirst())
                            assertEquals(1, row.getInt(0))
                        }
                } finally {
                    room.close()
                }
            }
        } finally {
            context.deleteDatabase(name)
        }
    }
}
