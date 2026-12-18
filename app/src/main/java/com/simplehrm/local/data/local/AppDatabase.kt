package com.simplehrm.local.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        CompanyProfileEntity::class,
        StaffEntity::class,
        VehicleEntity::class,
        DocumentEntity::class,
        VacationPeriodEntity::class,
        AdvanceEntryEntity::class,
        OvertimeEntryEntity::class
    ],
    version = 1,
    exportSchema = true
)
@TypeConverters(DbConverters::class)
abstract class AppDatabase : RoomDatabase() {

    abstract fun companyProfileDao(): CompanyProfileDao
    abstract fun staffDao(): StaffDao
    abstract fun vehicleDao(): VehicleDao
    abstract fun documentDao(): DocumentDao
    abstract fun vacationDao(): VacationDao
    abstract fun advanceDao(): AdvanceDao
    abstract fun overtimeDao(): OvertimeDao

    companion object {
        const val DB_NAME = "simple_hrm.db"

        @Volatile
        private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    DB_NAME
                )
                    // Intentionally NO fallbackToDestructiveMigration() so staff/doc data is never wiped on updates.
                    .build()
                    .also { instance = it }
            }
        }
    }
}
