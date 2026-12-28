package app.pocketkoan.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pocketkoan.R

/** One searchable place in Settings; a tap opens the tab it lives on. */
private data class CatalogEntry(
    val id: String,
    val tab: SettingsTabKey,
    @StringRes val title: Int,
    @StringRes val subtitle: Int = 0,
    /** Extra words in both languages: the user may search by a synonym or an old name. */
    val keywords: String = "",
)

private val CATALOG = listOf(
    CatalogEntry(
        "access", SettingsTabKey.MAIN, R.string.tool_access_title, R.string.tool_access_work_only_hint,
        "доступ уровень файлы запись чтение полный проект только access level project full read-only tools permissions",
    ),
    CatalogEntry(
        "steps", SettingsTabKey.MAIN, R.string.settings_step_limit_title, R.string.settings_step_limit_hint,
        "шаги лимит шагов агент steps limit budget unlimited без ограничения",
    ),
    CatalogEntry("provider", SettingsTabKey.MAIN, R.string.settings_provider, keywords = "провайдер подписка api provider subscription opencode"),
    CatalogEntry("key", SettingsTabKey.MAIN, R.string.settings_key, keywords = "ключ api key токен"),
    CatalogEntry("model", SettingsTabKey.MAIN, R.string.settings_model, keywords = "модель model выбор"),
    CatalogEntry("usage", SettingsTabKey.MAIN, R.string.settings_usage, keywords = "лимиты подписки расход квота usage quota limits"),
    CatalogEntry("theme", SettingsTabKey.MAIN, R.string.settings_theme, keywords = "тема оформление тёмная светлая система appearance dark light theme"),
    CatalogEntry(
        "dynamic", SettingsTabKey.MAIN, R.string.settings_dynamic_colors, R.string.settings_dynamic_colors_hint,
        "material you обои цвета палитра dynamic color wallpaper",
    ),
    CatalogEntry(
        "amoled", SettingsTabKey.MAIN, R.string.settings_amoled, R.string.settings_amoled_hint,
        "amoled чёрный черный фон батарея black background",
    ),
    CatalogEntry("language", SettingsTabKey.MAIN, R.string.settings_language, keywords = "язык language русский english"),
    CatalogEntry(
        "app_lock", SettingsTabKey.MAIN, R.string.settings_app_lock, R.string.settings_app_lock_hint,
        "блокировка приложения lock отпечаток пароль privacy",
    ),
    CatalogEntry(
        "recents", SettingsTabKey.MAIN, R.string.settings_hide_recents, R.string.settings_hide_recents_hint,
        "недавние скриншоты recents screenshots privacy",
    ),
    CatalogEntry(
        "background", SettingsTabKey.CHAT, R.string.settings_background_runs, R.string.settings_background_runs_hint,
        "фон фоновые прогоны уведомления background runs notifications",
    ),
    CatalogEntry(
        "memory", SettingsTabKey.CHAT, R.string.settings_memory_row, R.string.settings_memory_hint,
        "память memory MEMORY.md заметки notes save_memory",
    ),
    CatalogEntry(
        "python", SettingsTabKey.CHAT, R.string.settings_python, R.string.settings_python_hint,
        "python код код исполнения run_python sympy",
    ),
    CatalogEntry(
        "web", SettingsTabKey.CHAT, R.string.settings_web_tools, R.string.settings_web_tools_hint,
        "сеть интернет web поиск search fetch_url web_search",
    ),
    CatalogEntry("effort", SettingsTabKey.CHAT, R.string.settings_effort, keywords = "рассуждения усилие reasoning effort thinking"),
    CatalogEntry("drafts", SettingsTabKey.CHAT, R.string.settings_drafts, keywords = "черновики drafts очистить delete"),
    CatalogEntry("export", SettingsTabKey.FILES, R.string.settings_export, keywords = "экспорт папка downloads сохранение export folder"),
    CatalogEntry("storage", SettingsTabKey.FILES, R.string.settings_storage, keywords = "хранилище память размер storage size"),
    CatalogEntry("about", SettingsTabKey.ABOUT, R.string.settings_about_title, keywords = "о приложении версия лицензия about version license"),
)

private fun SettingsTabKey.label(): Int = when (this) {
    SettingsTabKey.MAIN -> R.string.settings_tab_main
    SettingsTabKey.CHAT -> R.string.settings_tab_chat
    SettingsTabKey.FILES -> R.string.settings_tab_files
    SettingsTabKey.ABOUT -> R.string.settings_tab_about
}

/**
 * Results of the settings search: matching rows from every tab with the tab's name. Tapping
 * a row opens that tab (the search field clears, so the usual page appears).
 */
@Composable
fun SettingsSearchPanel(
    query: String,
    onOpen: (SettingsTabKey) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Strings are resolved here, not in the catalog, because the catalog is static.
    val entries = CATALOG.map { entry ->
        val title = stringResource(entry.title)
        val subtitle = if (entry.subtitle != 0) stringResource(entry.subtitle) else ""
        SearchableSetting(
            id = entry.id,
            tab = entry.tab,
            title = title,
            subtitle = subtitle,
            keywords = entry.keywords,
        ) to entry.tab
    }
    val results = remember(query, entries) {
        SettingsFilter.filter(entries.map { it.first }, query)
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (results.isEmpty()) {
            Text(
                text = stringResource(R.string.settings_search_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 24.dp),
            )
            return@Column
        }
        results.forEach { item ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpen(item.tab) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(text = item.title, style = MaterialTheme.typography.bodyLarge)
                        if (item.subtitle.isNotBlank()) {
                            Text(
                                text = item.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Text(
                        text = stringResource(item.tab.label()),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
        }
    }
}
