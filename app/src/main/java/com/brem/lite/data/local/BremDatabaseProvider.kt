package com.brem.lite.data.local

import android.content.Context
import androidx.room.Room

/**
 * Process-wide Room database for BREM Lite's offline-first records.
 * Migrations are registered explicitly so existing customer and loan data is preserved.
 */
object BremDatabaseProvider {
    @Volatile
    private var instance: BremDatabase? = null

    fun get(context: Context): BremDatabase =
        instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                BremDatabase::class.java,
                "brem-lite.db"
            )
                .addMigrations(BremDatabase.MIGRATION_1_2, BremDatabase.MIGRATION_2_3, BremDatabase.MIGRATION_3_4, BremDatabase.MIGRATION_4_5, BremDatabase.MIGRATION_5_6)
                .build()
                .also { instance = it }
        }
}