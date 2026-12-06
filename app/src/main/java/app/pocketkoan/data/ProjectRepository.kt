package app.pocketkoan.data

import app.pocketkoan.data.db.ProjectDao
import app.pocketkoan.data.db.ProjectEntity
import java.util.UUID
import kotlinx.coroutines.flow.Flow

class ProjectRepository(private val dao: ProjectDao) {
    fun observeAll(): Flow<List<ProjectEntity>> = dao.observeAll()

    suspend fun get(id: String): ProjectEntity? = dao.get(id)

    suspend fun create(name: String): ProjectEntity {
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        val project = ProjectEntity(
            id = id,
            name = name.trim(),
            dirName = id,
            createdAt = now,
            lastOpenedAt = now,
        )
        dao.insert(project)
        return project
    }

    suspend fun touch(id: String) = dao.touch(id, System.currentTimeMillis())

    /** Most recently opened project, used by the home-screen widget. */
    suspend fun latest(): ProjectEntity? = dao.observeAllFirst()

    suspend fun rename(id: String, name: String) {
        val trimmed = name.trim().take(60)
        if (trimmed.isEmpty()) return
        dao.rename(id, trimmed)
    }

    suspend fun delete(id: String) = dao.delete(id)

    /** Toggles pinning: pinned projects sort to the top of every list. */
    suspend fun setPinned(id: String, pinned: Boolean) {
        dao.setPinned(id, if (pinned) System.currentTimeMillis() else 0L)
    }
}
