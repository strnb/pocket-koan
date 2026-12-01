package app.pocketkoan.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [ProjectEntity::class, SessionEntity::class, MessageEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class PocketDatabase : RoomDatabase() {
    abstract fun projectDao(): ProjectDao
    abstract fun sessionDao(): SessionDao
    abstract fun messageDao(): MessageDao

    companion object {
        const val NAME = "pocket-sage.db"
    }
}
