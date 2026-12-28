package app.pocketkoan

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import app.pocketkoan.agent.AgentLoop
import app.pocketkoan.agent.AgentRuns
import app.pocketkoan.api.ApiException
import app.pocketkoan.api.ProviderPreset
import app.pocketkoan.api.ModelCatalog
import app.pocketkoan.api.ModelInfo
import app.pocketkoan.api.OpenCodeClient
import app.pocketkoan.data.ProjectRepository
import app.pocketkoan.data.SearchRepository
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
        .addMigrations(
            app.pocketkoan.data.db.MIGRATION_1_2,
            app.pocketkoan.data.db.MIGRATION_2_3,
            app.pocketkoan.data.db.MIGRATION_3_4,
            app.pocketkoan.data.db.MIGRATION_4_5,
            app.pocketkoan.data.db.MIGRATION_5_6,
            app.pocketkoan.data.db.MIGRATION_6_7,
      app.pocketkoan.data.db.MIGRATION_7_8,
            app.pocketkoan.data.db.MIGRATION_8_9,
        )
        // A fresh install never runs a migration, so the search index is built here too.
        .addCallback(
            object : androidx.room.RoomDatabase.Callback() {
                override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                    app.pocketkoan.data.db.createSearchIndex(db)
                }
            },
        )
        // No destructive fallback: a schema change must ship a migration, because a silent
        // wipe would erase every project and chat.
        .build()

    val projects = ProjectRepository(database.projectDao())
    val sessions = SessionRepository(database.sessionDao(), database.messageDao())
    val drafts = app.pocketkoan.data.DraftRepository(database.draftDao())
    val search = SearchRepository(database.searchDao())
    val projectRules = app.pocketkoan.data.ProjectRules()
    val skills = app.pocketkoan.data.SkillsStore(java.io.File(appContext.filesDir, "skills"))
    val settings = SettingsStore(appContext)
    val secrets = SecretStore(appContext)
    val tools = ToolRegistry(
        python = ChaquopyExecutor(appContext),
        web = WebTools(fetcher = WebFetcher(), search = WebSearch(), context = appContext),
        context = appContext,
    )

    val client = OpenCodeClient(provider = { settings.providerConfig() })
    val agent = AgentLoop(client, tools, sessions)
    val exports = ExportStore(appContext)
    val attachments = AttachmentStore(appContext)

    /** One database transaction for multi-row work: an import either lands whole or not. */
    suspend fun <T> inTransaction(block: suspend () -> T): T =
        database.withTransaction { block() }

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
        modelInfo = { id -> cachedModels()?.firstOrNull { it.id == id } },
        // The send-while-running queue is on disk so a process death cannot drop a
        // message the user already sent.
        queueStore = app.pocketkoan.agent.QueueStore(
            java.io.File(appContext.filesDir, "queued-turns.json"),
        ),
        // A restored queued turn already consumed its draft; clear a copy that outlived a crash.
        drafts = drafts,
    )

    init {
        // Python scratch folders are temporary by definition; do not let them pile up.
        pruneScratch()
        // Upgrade from 0.1.4: move the single provider and model into per-provider slots.
        settings.migrateLegacyProvider()
        // Catalogs cached before protocol metadata existed cannot route Claude, Gemini or
        // GPT models correctly, so they are dropped once.
        if (settings.modelsJson.isNotBlank() && settings.modelCacheVersion < 2) {
            forgetModels()
            settings.modelCacheVersion = 2
        }
        // 0.1.4 stored the OpenCode key in the default slot; the subscription plans now
        // use a named slot so that direct providers keep their own keys.
        migrateLegacyOpencodeKey()
    }

    private fun migrateLegacyOpencodeKey() {
        if (secrets.hasKey("opencode")) return
        if (!secrets.hasKey("")) return
        secrets.load("")?.let { secrets.save(it, "opencode") }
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
                // Prepared JPEG copies for vision: one per attachment × size × quality,
                // never referenced after the chat moves on. Old ones used to grow forever.
                File(project, ".koan/api").listFiles()?.forEach { cached ->
                    if (cached.isFile && cached.lastModified() < cutoff) cached.delete()
                }
            }
        }
    }

    private var modelCache: List<ModelInfo>? = null

    /** Cached catalog, from memory or the last successful fetch. */
    /** Window size of a model from the last catalogue, for the context meter. */
    fun contextTokensFor(modelId: String): Long? =
        cachedModels()?.firstOrNull { it.id == modelId }?.contextTokens

    fun cachedModels(): List<ModelInfo>? {        modelCache?.let { return it }
        val stored = settings.modelsJson
        if (stored.isBlank()) return null
        return ModelCatalog.decode(stored).takeIf { it.isNotEmpty() }?.also { modelCache = it }
    }



    /** Key for the active provider, or null when it has not been saved yet. */
    fun currentKey(): String? = secrets.load(settings.keySlot())

    fun hasCredentials(): Boolean = secrets.hasKey(settings.keySlot())

    /** Whether a stored key exists for a preset, without switching to it. */
    fun hasKeyFor(preset: ProviderPreset): Boolean = secrets.hasKey(preset.keySlot)

    fun saveKey(apiKey: String) = secrets.save(apiKey, settings.keySlot())

    fun removeKey() = secrets.clear(settings.keySlot())

    /** Fetches the catalog and keeps the selection valid for the current key. */
    suspend fun loadModels(force: Boolean = false): List<ModelInfo> {
        if (!force) {
            modelCache?.let { cached ->
                val age = System.currentTimeMillis() - settings.modelsFetchedAt
                // A cached catalog is good until the TTL expires; without the bound it
                // would never notice a model being added or retired.
                if (age in 0..CATALOG_TTL_MILLIS) return cached
            }
        }
        val key = currentKey() ?: throw ApiException(401)
        val models = client.listModels(key)
        // An empty answer is a broken plan or a gateway bug, not a reason to wipe a
        // working catalog and lose context windows and protocol routing.
        if (models.isEmpty() && modelCache != null) return modelCache.orEmpty()
        modelCache = models
        settings.modelsJson = ModelCatalog.encode(models)
        settings.modelsFetchedAt = System.currentTimeMillis()
        // Only models the chat can actually call may become the default.
        val supported = models.filter { it.supportsChatCompletions }
        if (supported.none { it.id == settings.model }) {
            supported.firstOrNull()?.let { settings.model = it.id }
        }
        return models
    }

    /** Drops the catalog when the key changes or is removed. */
    fun forgetModels() {        modelCache = null
        settings.modelsJson = ""
        settings.modelsFetchedAt = 0L
    }

    fun projectDir(project: ProjectEntity): File =
        File(appContext.filesDir, "projects/${project.dirName}").apply { mkdirs() }

    /**
     * Same folder as [projectDir], for screens that only know the project id. Delegates
     * so a future change to how a folder is named cannot split the project in two.
     */
    suspend fun projectDirById(projectId: String): File {
        val project = projects.get(projectId)
        return if (project != null) {
            projectDir(project)
        } else {
            File(appContext.filesDir, "projects/$projectId").apply { mkdirs() }
        }
    }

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
