package com.brem.lite

import android.app.Application
import androidx.room.Room
import com.brem.lite.data.local.BremDatabase

class BremLiteApplication : Application() {
    val database: BremDatabase by lazy {
        Room.databaseBuilder(
            applicationContext,
            BremDatabase::class.java,
            "brem-lite.db"
        )
            .addMigrations(
                BremDatabase.MIGRATION_1_2,
                BremDatabase.MIGRATION_2_3,
                BremDatabase.MIGRATION_3_4,
                BremDatabase.MIGRATION_4_5,
                BremDatabase.MIGRATION_5_6,
                BremDatabase.MIGRATION_6_7
            )
            .build()
    }
}
