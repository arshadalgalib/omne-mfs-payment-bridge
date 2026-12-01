package com.omneverse.mfspaymentbridge.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Room database, version 1.
 * Schema exports are written to app/schemas (see gradle.properties) so
 * future migrations can be reviewed and tested.
 */
@Database(
    entities = [TransactionEntity::class, DiagnosticEntity::class],
    version = 1,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun transactionDao(): TransactionDao
    abstract fun diagnosticDao(): DiagnosticDao

    companion object {
        @Volatile private var INSTANCE: AppDatabase? = null

        fun get(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java, "omne-mfs.db",
                ).build().also { INSTANCE = it }
            }

        /** Example migration shape for v1 -> v2 (add a column, never drop data). */
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN orderId INTEGER NOT NULL DEFAULT 0")
            }
        }
    }
}

class Converters {
    @androidx.room.TypeConverter fun syncToString(v: SyncStatus) = v.name
    @androidx.room.TypeConverter fun stringToSync(v: String) = SyncStatus.valueOf(v)
    @androidx.room.TypeConverter fun matchToString(v: MatchingStatus) = v.name
    @androidx.room.TypeConverter fun stringToMatch(v: String) = MatchingStatus.valueOf(v)
}
