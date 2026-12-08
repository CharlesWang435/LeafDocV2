package com.leafdoc.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.leafdoc.app.data.model.LeafSegment
import com.leafdoc.app.data.model.LeafSession

@Database(
    entities = [LeafSession::class, LeafSegment::class],
    version = 5,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class LeafDocDatabase : RoomDatabase() {
    abstract fun leafSessionDao(): LeafSessionDao
    abstract fun leafSegmentDao(): LeafSegmentDao

    companion object {
        const val DATABASE_NAME = "leafdoc_database"

        /**
         * Migration definitions for database schema changes.
         * Add migrations here as the database evolves.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // Add frameLabel column for individual frame exports
                database.execSQL(
                    "ALTER TABLE leaf_segments ADD COLUMN frameLabel TEXT DEFAULT NULL"
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // Add treatment column for the new metadata field
                database.execSQL(
                    "ALTER TABLE leaf_sessions ADD COLUMN treatment TEXT NOT NULL DEFAULT ''"
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // LeafStudio transmittance calibration results per segment (all nullable).
                listOf(
                    "calibratedImagePath TEXT",
                    "calibrationStatus TEXT",
                    "calibrationNotes TEXT",
                    "transmittanceR REAL",
                    "transmittanceG REAL",
                    "transmittanceB REAL",
                    "mmPerPx REAL",
                    "leafAreaMm2 REAL",
                    "calibrationQcJson TEXT",
                ).forEach { column ->
                    database.execSQL("ALTER TABLE leaf_segments ADD COLUMN $column DEFAULT NULL")
                }
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // Calibrated leaf length and width (mm), nullable.
                database.execSQL("ALTER TABLE leaf_segments ADD COLUMN leafLengthMm REAL DEFAULT NULL")
                database.execSQL("ALTER TABLE leaf_segments ADD COLUMN leafWidthMm REAL DEFAULT NULL")
            }
        }

        val ALL_MIGRATIONS: Array<Migration> = arrayOf(
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5
        )
    }
}
