package app.pocketkoan

import android.app.Application
import android.content.Context
import androidx.room.Room
import app.pocketkoan.agent.AgentLoop
import app.pocketkoan.api.OpenCodeClient
import app.pocketkoan.data.ProjectRepository
import app.pocketkoan.data.SessionRepository
import app.pocketkoan.data.SettingsStore
import app.pocketkoan.data.db.PocketDatabase
import app.pocketkoan.data.db.ProjectEntity
import app.pocketkoan.security.SecretStore
import app.pocketkoan.tools.ToolRegistry
import java.io.File

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    private val database = Room.databaseBuilder(appContext, PocketDatabase::class.java, PocketDatabase.NAME)
        .fallbackToDestructiveMigration(dropAllTables = true)
        .build()

    val projects = ProjectRepository(database.projectDao())
    val sessions = SessionRepository(database.sessionDao(), database.messageDao())
    val settings = SettingsStore(appContext)
    val secrets = SecretStore(appContext)
    val tools = ToolRegistry()
    val client = OpenCodeClient()
    val agent = AgentLoop(client, tools, sessions)

    fun projectDir(project: ProjectEntity): File =
        File(appContext.filesDir, "projects/${project.dirName}").apply { mkdirs() }

    fun deleteProjectFiles(project: ProjectEntity) {
        File(appContext.filesDir, "projects/${project.dirName}").deleteRecursively()
    }
}

class PocketKoanApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
