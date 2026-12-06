package app.pocketkoan.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [ProjectEntity::class, SessionEntity::class, MessageEntity::class],
    version = 3,
    exportSchema = true,
)
abstract class PocketDatabase : RoomDatabase() {
    abstract fun projectDao(): ProjectDao
    abstract fun sessionDao(): SessionDao
    abstract fun messageDao(): MessageDao
    abstract fun searchDao(): SearchDao

    companion object {
        const val NAME = "pocket-koan.db"
    }
}
