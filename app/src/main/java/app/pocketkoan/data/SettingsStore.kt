package app.pocketkoan.data

import android.content.Context
import androidx.core.content.edit
import app.pocketkoan.api.ProviderConfig
import app.pocketkoan.api.ProviderPreset

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var model: String
        get() = prefs.getString(KEY_MODEL, "").orEmpty()
        set(value) {
            prefs.edit { putString(KEY_MODEL, value) }
        }

    /** Most recently selected models, newest first, at most [MAX_RECENT]. */
    val recentModels: List<String>
        get() = prefs.getString(KEY_RECENT, "").orEmpty()
            .split(SEPARATOR)
            .filter { it.isNotBlank() }

    fun rememberModel(id: String) {
        val updated = (listOf(id) + recentModels.filter { it != id }).take(MAX_RECENT)
        prefs.edit { putString(KEY_RECENT, updated.joinToString(SEPARATOR)) }
    }

    /** Last successfully fetched catalog, so the picker opens without a network round trip. */
    var modelsJson: String
        get() = prefs.getString(KEY_MODELS, "").orEmpty()
        set(value) {
            prefs.edit { putString(KEY_MODELS, value) }
        }

    var modelsFetchedAt: Long
        get() = prefs.getLong(KEY_MODELS_AT, 0L)
        set(value) {
            prefs.edit { putLong(KEY_MODELS_AT, value) }
        }

    /** When false, network tools are not offered at all and the prompt says so. */
    var networkToolsEnabled: Boolean
        get() = prefs.getBoolean(KEY_NETWORK_TOOLS, true)
        set(value) {
            prefs.edit { putBoolean(KEY_NETWORK_TOOLS, value) }
        }

    /**
     * Reasoning effort chosen for a model, or null for the model default.
     * Stored per model because the allowed levels differ between models.
     */
    fun reasoningEffort(model: String): String? =
        prefs.getString(KEY_EFFORT_PREFIX + model, "").orEmpty().ifBlank { null }

    fun setReasoningEffort(model: String, effort: String?) {
        prefs.edit {
            if (effort.isNullOrBlank()) {
                remove(KEY_EFFORT_PREFIX + model)
            } else {
                putString(KEY_EFFORT_PREFIX + model, effort)
            }
        }
    }

    /** SAF tree chosen by the user; empty means the default Downloads folder. */
    var exportTreeUri: String
        get() = prefs.getString(KEY_EXPORT_TREE, "").orEmpty()
        set(value) {
            prefs.edit { putString(KEY_EXPORT_TREE, value) }
        }

    /** True once the notification prompt was shown; asked in context, not at launch. */
    var notificationAsked: Boolean
        get() = prefs.getBoolean(KEY_NOTIFICATION_ASKED, false)
        set(value) {
            prefs.edit { putBoolean(KEY_NOTIFICATION_ASKED, value) }
        }

    /**
     * Keep the agent running while the app is in the background. Android requires a
     * visible notification for that, so turning this off means the run stops when the
     * screen leaves the foreground.
     */
    var keepRunningInBackground: Boolean
        get() = prefs.getBoolean(KEY_BACKGROUND_RUNS, true)
        set(value) {
            prefs.edit { putBoolean(KEY_BACKGROUND_RUNS, value) }
        }

    /**
     * Blocks the app when it comes back from the background, using the device's fingerprint,
     * face or PIN. Off by default: on a phone with no lock screen set, turning this on would
     * lock the user out of their own chats.
     */
    var appLock: Boolean
        get() = prefs.getBoolean(KEY_APP_LOCK, false)
        set(value) {
            prefs.edit { putBoolean(KEY_APP_LOCK, value) }
        }

    /**
     * Keeps the chat out of the recent-apps thumbnail and out of screenshots. On by default:
     * the app is full of private conversations, and a thumbnail is the easiest leak.
     */
    var hideInRecents: Boolean
        get() = prefs.getBoolean(KEY_HIDE_RECENTS, true)
        set(value) {
            prefs.edit { putBoolean(KEY_HIDE_RECENTS, value) }
        }

    /** 0 = follow the system, 1 = dark, 2 = light. */
    var themeMode: Int
        get() = prefs.getInt(KEY_THEME, THEME_SYSTEM)
        set(value) {
            prefs.edit { putInt(KEY_THEME, value) }
        }

    /** Empty = follow the system, otherwise a BCP-47 language tag such as "ru". */
    var languageTag: String
        get() = prefs.getString(KEY_LANGUAGE, "").orEmpty()
        set(value) {
            prefs.edit { putString(KEY_LANGUAGE, value) }
        }

    val preset: ProviderPreset
        get() {
            val stored = prefs.getString(KEY_PRESET, null)
            return if (stored != null) {
                ProviderPreset.from(stored)
            } else {
                // Written by 0.1.4 as "opencode" or "custom".
                ProviderPreset.fromLegacy(prefs.getString(KEY_PROVIDER_LEGACY, null))
            }
        }

    /** Normalized base URL for the custom provider; empty until the user saves one. */
    var customBaseUrl: String
        get() = prefs.getString(KEY_CUSTOM_BASE, "").orEmpty()
        set(value) {
            prefs.edit { putString(KEY_CUSTOM_BASE, value) }
        }

    fun providerConfig(): ProviderConfig = ProviderConfig(preset, customBaseUrl)

    /** Key slot for the active provider, so one account does not overwrite the other. */
    fun keySlot(): String = preset.keySlot

    /**
     * Switches provider and carries the model along. A model id from one provider rarely
     * exists on another, so each keeps its own; the active one lives in [model] because
     * the rest of the app reads only that.
     */
    fun selectProvider(next: ProviderPreset) {
        val current = preset
        if (current == next) return
        val currentModel = model
        val storedNext = storedModelFor(next)
        prefs.edit {
            putString(modelSlot(current), currentModel)
            putString(KEY_PRESET, next.id)
            putString(KEY_MODEL, storedNext)
        }
    }

    /**
     * Writes the preset and its model into the new per-provider slots. Called once on
     * first launch after upgrading from 0.1.4, whose settings used a single provider.
     */
    fun migrateLegacyProvider() {
        if (prefs.contains(KEY_PRESET)) return
        val preset = ProviderPreset.fromLegacy(prefs.getString(KEY_PROVIDER_LEGACY, null))
        val legacyModel = prefs.getString(KEY_MODEL, "").orEmpty()
        prefs.edit {
            putString(KEY_PRESET, preset.id)
            if (legacyModel.isNotBlank()) putString(modelSlot(preset), legacyModel)
        }
    }

    /**
     * Stored model for a preset. No fallback to the global key: since 0.2 that key holds
     * the *active* provider's model, so falling back would hand OpenCode Go a model chosen
     * for a custom endpoint (and then persist it there on the next switch).
     */
    fun storedModelFor(preset: ProviderPreset): String =
        prefs.getString(modelSlot(preset), "").orEmpty()

    /**
     * Version of the cached catalog format. Bumped when parsed fields change, so an old
     * cache is refetched once instead of silently missing protocol routing data.
     */
    var modelCacheVersion: Int
        get() = prefs.getInt(KEY_MODELS_VERSION, 0)
        set(value) {
            prefs.edit { putInt(KEY_MODELS_VERSION, value) }
        }

    /** How much the agent may change. Defaults to project write, not deletion. */
    var toolAccess: app.pocketkoan.agent.ToolAccess
        get() = app.pocketkoan.agent.ToolAccess.from(prefs.getString(KEY_TOOL_ACCESS, null))
        set(value) {
            prefs.edit { putString(KEY_TOOL_ACCESS, value.storageValue) }
        }

    /** Plan or build. Defaults to build: most requests want the work done. */
    var agentMode: app.pocketkoan.agent.AgentMode
        get() = app.pocketkoan.agent.AgentMode.from(prefs.getString(KEY_AGENT_MODE, null))
        set(value) {
            prefs.edit { putString(KEY_AGENT_MODE, value.storageValue) }
        }

    /**
     * Chat answers without tools; Work runs the agent. Defaults to Work so chats created
     * before this setting existed keep the behaviour they had: Build with project access.
     */
    var interactionMode: app.pocketkoan.agent.InteractionMode
        get() = app.pocketkoan.agent.InteractionMode.from(
            prefs.getString(KEY_INTERACTION_MODE, null),
        )
        set(value) {
            prefs.edit { putString(KEY_INTERACTION_MODE, value.storageValue) }
        }

    /**
     * Adds the project's MEMORY.md to the start of every run. On by default: the file is
     * the user's own notes, and a chat that ignores them repeats the same work. The file
     * goes to the model provider, so switching it off is one tap away in Settings and in
     * each chat.
     */
    var memoryAcrossChats: Boolean
        get() = prefs.getBoolean(KEY_MEMORY, true)
        set(value) {
            prefs.edit { putBoolean(KEY_MEMORY, value) }
        }

    /** Chats where memory was turned off, as a set of session ids. */
    val memoryOffChats: Set<String>
        // SharedPreferences hands out its own mutable set; a copy keeps callers from
        // editing the stored value by accident.
        get() = prefs.getStringSet(KEY_MEMORY_OFF, emptySet()).orEmpty().toSet()

    fun isMemoryOn(sessionId: String): Boolean =
        memoryAcrossChats && sessionId !in memoryOffChats

    fun setMemoryInChat(sessionId: String, on: Boolean) {
        val current = memoryOffChats.toMutableSet()
        if (on) current -= sessionId else current += sessionId
        prefs.edit { putStringSet(KEY_MEMORY_OFF, current) }
    }

    /** Drops per-chat preferences when the chat is gone, so the set cannot grow forever. */
    fun forgetChat(sessionId: String) {
        if (sessionId !in memoryOffChats) return
        prefs.edit { putStringSet(KEY_MEMORY_OFF, memoryOffChats - sessionId) }
    }

    /** Models the user starred; the picker shows them in a separate section on top. */
    val favoriteModels: Set<String>
        get() = prefs.getStringSet(KEY_FAVORITES, emptySet()).orEmpty().toSet()

    fun setFavorite(modelId: String, favorite: Boolean) {
        val current = favoriteModels.toMutableSet()
        if (favorite) current += modelId else current -= modelId
        prefs.edit { putStringSet(KEY_FAVORITES, current) }
    }

    fun isFavorite(modelId: String): Boolean = modelId in favoriteModels

    /** Remembers the chosen model for the active provider, not just globally. */
    fun rememberProviderModel(modelId: String) {
        prefs.edit { putString(modelSlot(preset), modelId) }
    }

    /**
     * Keeps unsent text and attachments in the chat. On by default: losing a half-written
     * question to a process death is worse than a few kilobytes on disk.
     */
    var draftAutoSave: Boolean
        get() = prefs.getBoolean(KEY_DRAFT_AUTOSAVE, true)
        set(value) {
            prefs.edit { putBoolean(KEY_DRAFT_AUTOSAVE, value) }
        }

    /** Longest side of an image sent to a vision model, in pixels. */
    var imageMaxSide: Int
        get() = prefs.getInt(KEY_IMAGE_MAX_SIDE, DEFAULT_IMAGE_MAX_SIDE)
            .coerceIn(MIN_IMAGE_MAX_SIDE, MAX_IMAGE_MAX_SIDE)
        set(value) {
            prefs.edit { putInt(KEY_IMAGE_MAX_SIDE, value.coerceIn(MIN_IMAGE_MAX_SIDE, MAX_IMAGE_MAX_SIDE)) }
        }

    /** JPEG quality for images sent to a vision model. */
    var imageQuality: Int
        get() = prefs.getInt(KEY_IMAGE_QUALITY, DEFAULT_IMAGE_QUALITY)
            .coerceIn(MIN_IMAGE_QUALITY, MAX_IMAGE_QUALITY)
        set(value) {
            prefs.edit { putInt(KEY_IMAGE_QUALITY, value.coerceIn(MIN_IMAGE_QUALITY, MAX_IMAGE_QUALITY)) }
        }

    /** Opens the crop/rotate editor right after a camera shot. */
    var openEditorAfterCamera: Boolean
        get() = prefs.getBoolean(KEY_OPEN_EDITOR_AFTER_CAMERA, true)
        set(value) {
            prefs.edit { putBoolean(KEY_OPEN_EDITOR_AFTER_CAMERA, value) }
        }

    /** Keeps the untouched camera file when the editor saves an edited copy. */
    var keepCameraOriginal: Boolean
        get() = prefs.getBoolean(KEY_KEEP_CAMERA_ORIGINAL, false)
        set(value) {
            prefs.edit { putBoolean(KEY_KEEP_CAMERA_ORIGINAL, value) }
        }

    /** Extra transitions on top of the system animation scale. */
    var extraAnimations: Boolean
        get() = prefs.getBoolean(KEY_EXTRA_ANIMATIONS, true)
        set(value) {
            prefs.edit { putBoolean(KEY_EXTRA_ANIMATIONS, value) }
        }

    /** Stored as a string so the store stays free of UI enums; see files/FileSort.kt. */
    var fileSortField: String
        get() = prefs.getString(KEY_FILE_SORT_FIELD, "date").orEmpty().ifBlank { "date" }
        set(value) {
            prefs.edit { putString(KEY_FILE_SORT_FIELD, value) }
        }

    var fileSortAscending: Boolean
        get() = prefs.getBoolean(KEY_FILE_SORT_ASCENDING, false)
        set(value) {
            prefs.edit { putBoolean(KEY_FILE_SORT_ASCENDING, value) }
        }

    /** Stored as a string so the store stays free of UI enums; see files/FileSort.kt. */
    var fileGrouping: String
        get() = prefs.getString(KEY_FILE_GROUPING, "sections").orEmpty().ifBlank { "sections" }
        set(value) {
            prefs.edit { putString(KEY_FILE_GROUPING, value) }
        }

    private fun modelSlot(preset: ProviderPreset): String = "model_${preset.keySlot}"
    private companion object {
        const val KEY_MODEL = "model"
        const val KEY_RECENT = "recent_models"
        const val KEY_MODELS = "models_json"
        const val KEY_MODELS_AT = "models_fetched_at"
        const val KEY_FAVORITES = "favorite_models"
        const val KEY_AGENT_MODE = "agent_mode"
        const val KEY_INTERACTION_MODE = "interaction_mode"
        const val KEY_TOOL_ACCESS = "tool_access"
        const val KEY_MODELS_VERSION = "models_cache_version"
        const val KEY_NETWORK_TOOLS = "network_tools_enabled"
        const val KEY_EFFORT_PREFIX = "effort:"
        const val KEY_EXPORT_TREE = "export_tree_uri"
        const val KEY_NOTIFICATION_ASKED = "notification_asked"
        const val KEY_BACKGROUND_RUNS = "background_runs"
        const val KEY_APP_LOCK = "app_lock"
        const val KEY_HIDE_RECENTS = "hide_in_recents"
        const val KEY_MEMORY = "memory_across_chats"
        const val KEY_MEMORY_OFF = "memory_off_chats"
        const val KEY_THEME = "theme_mode"
        const val KEY_LANGUAGE = "language_tag"
        const val KEY_PRESET = "provider_preset"
        const val KEY_PROVIDER_LEGACY = "provider_kind"
        const val KEY_CUSTOM_BASE = "custom_base_url"
        const val KEY_DRAFT_AUTOSAVE = "draft_auto_save"
        const val KEY_IMAGE_MAX_SIDE = "image_max_side"
        const val KEY_IMAGE_QUALITY = "image_quality"
        const val KEY_OPEN_EDITOR_AFTER_CAMERA = "open_editor_after_camera"
        const val KEY_KEEP_CAMERA_ORIGINAL = "keep_camera_original"
        const val KEY_EXTRA_ANIMATIONS = "extra_animations"
        const val KEY_FILE_SORT_FIELD = "file_sort_field"
        const val KEY_FILE_SORT_ASCENDING = "file_sort_ascending"
        const val KEY_FILE_GROUPING = "file_grouping"
        const val DEFAULT_IMAGE_MAX_SIDE = 1536
        const val MIN_IMAGE_MAX_SIDE = 768
        const val MAX_IMAGE_MAX_SIDE = 2048
        const val DEFAULT_IMAGE_QUALITY = 85
        const val MIN_IMAGE_QUALITY = 70
        const val MAX_IMAGE_QUALITY = 95
        const val MAX_RECENT = 5
        const val SEPARATOR = "\u0001"

        /** Duplicated in SettingsStore.ThemeMode so the store stays Android-free. */
        const val THEME_SYSTEM = 0
    }
}
