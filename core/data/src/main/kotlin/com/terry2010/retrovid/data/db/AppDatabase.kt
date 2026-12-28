package com.terry2010.retrovid.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [JobEntity::class], version = 1, exportSchema = true)
abstract class AppDatabase : RoomDatabase() {
    abstract fun jobDao(): JobDao

    companion object {
        const val DB_NAME = "retrovid.db"

        fun build(
            context: Context,
            name: String = DB_NAME,
        ): AppDatabase =
            Room
                .databaseBuilder(context.applicationContext, AppDatabase::class.java, name)
                .fallbackToDestructiveMigrationOnDowngrade()
                .build()

        fun inMemory(context: Context): AppDatabase =
            Room
                .inMemoryDatabaseBuilder(context.applicationContext, AppDatabase::class.java)
                .allowMainThreadQueries()
                .build()
    }
}
