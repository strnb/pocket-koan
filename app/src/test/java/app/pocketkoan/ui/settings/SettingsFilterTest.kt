package app.pocketkoan.ui.settings

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SettingsFilterTest {

    private val catalog = listOf(
        SearchableSetting(
            id = "chat_memory",
            tab = SettingsTabKey.CHAT,
            title = "Память между чатами",
            subtitle = "Заметки проекта в MEMORY.md",
            keywords = "memory контекст заметки",
        ),
        SearchableSetting(
            id = "main_theme",
            tab = SettingsTabKey.MAIN,
            title = "Тёмная тема",
            subtitle = "Оформление экрана",
            keywords = "appearance night",
        ),
        SearchableSetting(
            id = "files_export",
            tab = SettingsTabKey.FILES,
            title = "Куда сохранять файлы",
            subtitle = "Документы агента копируются сюда",
            keywords = "export папка загрузки",
        ),
        SearchableSetting(
            id = "about_updates",
            tab = SettingsTabKey.ABOUT,
            title = "Обновления",
            subtitle = "Ещё не обновлялось",
            keywords = "version",
        ),
        SearchableSetting(
            id = "chat_background",
            tab = SettingsTabKey.CHAT,
            title = "Продолжать в фоне",
            subtitle = "Фоновая работа",
            keywords = "background уведомления",
        ),
    )

    @Test
    fun normalizeLowercasesTrimsAndCollapsesWhitespace() {
        assertThat(SettingsFilter.normalize("  \tМодель \n\n  Чата\r\n "))
            .isEqualTo("модель чата")
    }

    @Test
    fun normalizeFoldsYoToE() {
        assertThat(SettingsFilter.normalize("  ЕЩЁ   Тёмная  ")).isEqualTo("еще темная")
    }

    @Test
    fun normalizeOfBlankTextIsEmpty() {
        assertThat(SettingsFilter.normalize("")).isEmpty()
        assertThat(SettingsFilter.normalize(" \t\n ")).isEmpty()
    }

    @Test
    fun matchesSingleTermAsSubstringIgnoringCase() {
        assertThat(SettingsFilter.matches("ПАМЯТЬ", "Память между чатами")).isTrue()
        assertThat(SettingsFilter.matches("памят", "Память между чатами")).isTrue()
        assertThat(SettingsFilter.matches("python", "Память между чатами")).isFalse()
    }

    @Test
    fun matchesRequiresEveryTerm() {
        assertThat(SettingsFilter.matches("память между", "Память между чатами")).isTrue()
        assertThat(SettingsFilter.matches("память python", "Память между чатами")).isFalse()
        assertThat(SettingsFilter.matches("python память", "Память между чатами")).isFalse()
    }

    @Test
    fun matchesNormalizesWhitespaceInQuery() {
        assertThat(SettingsFilter.matches("  память \t между \n", "Память между чатами")).isTrue()
    }

    @Test
    fun blankQueryMatchesAnythingIncludingEmptyHaystack() {
        assertThat(SettingsFilter.matches("", "")).isTrue()
        assertThat(SettingsFilter.matches(" \t\n ", "Память между чатами")).isTrue()
        assertThat(SettingsFilter.matches("   ", "")).isTrue()
    }

    @Test
    fun nonBlankQueryDoesNotMatchEmptyOrBlankHaystack() {
        assertThat(SettingsFilter.matches("память", "")).isFalse()
        assertThat(SettingsFilter.matches("память", " \t\n ")).isFalse()
    }

    @Test
    fun matchesFoldsYoInBothDirections() {
        assertThat(SettingsFilter.matches("еще", "Ещё не обновлялось")).isTrue()
        assertThat(SettingsFilter.matches("ещё", "Еще не обновлялось")).isTrue()
    }

    @Test
    fun filterBlankQueryReturnsEmpty() {
        assertThat(SettingsFilter.filter(catalog, "")).isEmpty()
        assertThat(SettingsFilter.filter(catalog, "  \t\n ")).isEmpty()
        assertThat(SettingsFilter.filter(emptyList(), "память")).isEmpty()
    }

    @Test
    fun filterMatchesTitle() {
        assertThat(ids(SettingsFilter.filter(catalog, "Обновления")))
            .containsExactly("about_updates")
    }

    @Test
    fun filterMatchesSubtitle() {
        assertThat(ids(SettingsFilter.filter(catalog, "memory.md")))
            .containsExactly("chat_memory")
    }

    @Test
    fun filterMatchesKeywords() {
        assertThat(ids(SettingsFilter.filter(catalog, "appearance")))
            .containsExactly("main_theme")
        assertThat(ids(SettingsFilter.filter(catalog, "уведомления")))
            .containsExactly("chat_background")
    }

    @Test
    fun filterMatchesCyrillicCaseInsensitively() {
        val items = listOf(
            SearchableSetting(
                id = "memory",
                tab = SettingsTabKey.CHAT,
                title = "память проекта",
            ),
        )

        assertThat(ids(SettingsFilter.filter(items, "Память")))
            .containsExactly("memory")
        assertThat(ids(SettingsFilter.filter(catalog, "пАмЯтЬ")))
            .containsExactly("chat_memory")
    }

    @Test
    fun filterFindsYoWrittenAsE() {
        assertThat(ids(SettingsFilter.filter(catalog, "еще")))
            .containsExactly("about_updates")
        assertThat(ids(SettingsFilter.filter(catalog, "Темная")))
            .containsExactly("main_theme")
    }

    @Test
    fun filterMatchesTermsAcrossTitleSubtitleAndKeywords() {
        assertThat(ids(SettingsFilter.filter(catalog, "файлы копируются export")))
            .containsExactly("files_export")
        assertThat(ids(SettingsFilter.filter(catalog, "чат memory контекст")))
            .containsExactly("chat_memory")
    }

    @Test
    fun filterRequiresAllTerms() {
        assertThat(SettingsFilter.filter(catalog, "память export")).isEmpty()
    }

    @Test
    fun filterPreservesIncomingOrder() {
        val items = listOf(
            SearchableSetting(id = "z_first", tab = SettingsTabKey.FILES, title = "Фоновая загрузка"),
            SearchableSetting(id = "a_second", tab = SettingsTabKey.MAIN, title = "Фоновая тема"),
            SearchableSetting(id = "m_third", tab = SettingsTabKey.CHAT, title = "Работа в фоне"),
            SearchableSetting(id = "other", tab = SettingsTabKey.ABOUT, title = "Лицензия"),
        )

        assertThat(ids(SettingsFilter.filter(items, "фон")))
            .containsExactly("z_first", "a_second", "m_third")
            .inOrder()
    }

    @Test
    fun filterReturnsEmptyWhenNothingMatches() {
        assertThat(SettingsFilter.filter(catalog, "несуществующий раздел")).isEmpty()
    }

    @Test
    fun searchableSettingHasEmptyOptionalTextByDefault() {
        val setting = SearchableSetting(
            id = "main_theme",
            tab = SettingsTabKey.MAIN,
            title = "Тема",
        )

        assertThat(setting.subtitle).isEmpty()
        assertThat(setting.keywords).isEmpty()
    }

    @Test
    fun tabKeysMirrorSettingsTabOrder() {
        assertThat(SettingsTabKey.entries.toList())
            .containsExactly(
                SettingsTabKey.MAIN,
                SettingsTabKey.CHAT,
                SettingsTabKey.FILES,
                SettingsTabKey.ABOUT,
            )
            .inOrder()
    }

    private fun ids(items: List<SearchableSetting>): List<String> = items.map { it.id }
}
