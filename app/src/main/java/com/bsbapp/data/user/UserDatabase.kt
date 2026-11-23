package com.bsbapp.data.user

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.driver.bundled.BundledSQLiteDriver

@Database(
    entities = [
        RibbonEntity::class,
        HighlightEntity::class,
        NoteEntity::class,
        BookmarkEntity::class,
        ReadingHistoryEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class UserDatabase : RoomDatabase() {
    abstract fun userDao(): UserDao

    companion object {
        private const val DB_NAME = "user.db"

        fun create(context: Context): UserDatabase {
            val dbFile = context.getDatabasePath(DB_NAME)
            dbFile.parentFile?.mkdirs()
            return Room.databaseBuilder<UserDatabase>(
                context = context.applicationContext,
                name = dbFile.absolutePath,
            )
                .setDriver(BundledSQLiteDriver())
                .build()
        }
    }
}
