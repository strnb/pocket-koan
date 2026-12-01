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

    suspend fun delete(id: String) = dao.delete(id)
}
