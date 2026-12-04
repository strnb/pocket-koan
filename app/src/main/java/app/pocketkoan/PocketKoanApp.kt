package app.pocketkoan

import android.app.Application
import android.content.Context
import androidx.room.Room
import app.pocketkoan.agent.AgentLoop
import app.pocketkoan.agent.AgentRuns
import app.pocketkoan.api.ApiException
import app.pocketkoan.api.ModelCatalog
import app.pocketkoan.api.ModelInfo
import app.pocketkoan.api.OpenCodeClient
import app.pocketkoan.data.ProjectRepository
import app.pocketkoan.data.SessionRepository
import app.pocketkoan.data.SettingsStore
import app.pocketkoan.data.db.PocketDatabase
import app.pocketkoan.data.db.ProjectEntity
import app.pocketkoan.files.AttachmentStore
import app.pocketkoan.files.ExportStore
import app.pocketkoan.security.SecretStore
import app.pocketkoan.tools.ChaquopyExecutor
import app.pocketkoan.tools.ToolRegistry
import app.pocketkoan.tools.WebTools
import app.pocketkoan.tools.net.WebFetcher
import app.pocketkoan.tools.net.WebSearch
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(context: Context) {
    val context: Context = context.applicationContext
    private val appContext = context.applicationContext

    private val database = Room.databaseBuilder(appContext, PocketDatabase::class.java, PocketDatabase.NAME)
        // No destructive fallback: a schema change must ship a migration, because a silent
        // wipe would erase every project and chat.
        .build()

    val projects = ProjectRepository(database.projectDao())
    val sessions = SessionRepository(database.sessionDao(), database.messageDao())
    val settings = SettingsStore(appContext)
    val secrets = SecretStore(appContext)
    val tools = ToolRegistry(
        python = ChaquopyExecutor(appContext),
        web = WebTools(fetcher = WebFetcher(), search = WebSearch()),
    )
    val client = OpenCodeClient()
    val agent = AgentLoop(client, tools, sessions)
    val exports = ExportStore(appContext)
    val attachments = AttachmentStore(appContext)

    /** App-wide agent runs: they survive leaving the chat screen. */
    val runs = AgentRuns(
        context = appContext,
        sessions = sessions,
        projects = projects,
        agent = agent,
        secrets = secrets,
        settings = settings,
        contextTokens = { model -> cachedModels()?.firstOrNull { it.id == model }?.contextTokens },
        modelSupportsImages = { model ->
            cachedModels()?.firstOrNull { it.id == model }?.supportsImages ?: false
        },
        onModelMissing = { loadModels(force = true) },
    )

    init {
        // Python scratch folders are temporary by definition; do not let them pile up.
        pruneScratch()
    }

    private fun pruneScratch() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope.launch {
            val cutoff = System.currentTimeMillis() - SCRATCH_TTL_MILLIS
            val projects = File(appContext.filesDir, "projects").listFiles() ?: return@launch
            projects.forEach { project ->
                File(project, ".koan/tmp").listFiles()?.forEach { run ->
                    if (run.lastModified() < cutoff) run.deleteRecursively()
                }
            }
        }
    }

    private var modelCache: List<ModelInfo>? = null

    /** Cached catalog, from memory or the last successful fetch. */
    fun cachedModels(): List<ModelInfo>? {
        modelCache?.let { return it }
        val stored = settings.modelsJson
        if (stored.isBlank()) return null
        return ModelCatalog.decode(stored).takeIf { it.isNotEmpty() }?.also { modelCache = it }
    }

    fun catalogAgeMillis(): Long = System.currentTimeMillis() - settings.modelsFetchedAt

    fun isCatalogStale(): Boolean = catalogAgeMillis() > CATALOG_TTL_MILLIS

    /** Fetches the catalog and keeps the selection valid for the current key. */
    suspend fun loadModels(force: Boolean = false): List<ModelInfo> {
        if (!force) modelCache?.let { return it }
        val key = secrets.load() ?: throw ApiException(401)
        return client.listModels(key).also { models ->
            modelCache = models
            settings.modelsJson = ModelCatalog.encode(models)
            settings.modelsFetchedAt = System.currentTimeMillis()
            // Only models the chat can actually call may become the default.
            val supported = models.filter { it.supportsChatCompletions }
            if (supported.none { it.id == settings.model }) {
                supported.firstOrNull()?.let { settings.model = it.id }
            }
        }
    }

    /** Drops the catalog when the key changes or is removed. */
    fun forgetModels() {
        modelCache = null
        settings.modelsJson = ""
        settings.modelsFetchedAt = 0L
    }

    fun projectDir(project: ProjectEntity): File =
        File(appContext.filesDir, "projects/${project.dirName}").apply { mkdirs() }

    /** Same folder as [projectDir], for screens that only know the project id. */
    fun projectDirById(projectId: String): File =
        File(appContext.filesDir, "projects/$projectId").apply { mkdirs() }

    fun deleteProjectFiles(project: ProjectEntity) {
        File(appContext.filesDir, "projects/${project.dirName}").deleteRecursively()
    }

    private companion object {
        /** Scratch folders older than this are removed on launch. */
        const val SCRATCH_TTL_MILLIS = 24L * 60 * 60 * 1000

        /** Long enough to skip a fetch on every screen switch, short enough to notice catalog changes. */
        const val CATALOG_TTL_MILLIS = 30 * 60 * 1000L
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
