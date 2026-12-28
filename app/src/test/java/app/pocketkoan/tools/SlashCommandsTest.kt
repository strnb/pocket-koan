package app.pocketkoan.tools

import app.pocketkoan.data.CommandStore
import com.google.common.truth.Truth.assertThat
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SlashCommandsTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val commands = listOf(
        SlashCommand(name = "sum", description = "Add numbers", template = "Add {{args}}"),
        SlashCommand(name = "summary", description = "Summarize", template = "Summarize the text."),
        SlashCommand(name = "translate", description = "Translate", template = "Translate {{args}}"),
        SlashCommand(name = "help", description = "List commands", template = "Help"),
        SlashCommand(name = "поиск", description = "Search", template = "Найди: {{args}}"),
    )

    // trigger

    @Test
    fun triggerSplitsNameAndArgs() {
        assertThat(SlashCommandRules.trigger("/sum 2+2"))
            .isEqualTo(CommandTrigger(name = "sum", args = "2+2", query = "sum"))
    }

    @Test
    fun triggerWithoutArgsHasEmptyArgs() {
        assertThat(SlashCommandRules.trigger("/sum"))
            .isEqualTo(CommandTrigger(name = "sum", args = "", query = "sum"))
    }

    @Test
    fun triggerKeepsCaseInNameAndLowercasesQuery() {
        assertThat(SlashCommandRules.trigger("/SuM 2+2"))
            .isEqualTo(CommandTrigger(name = "SuM", args = "2+2", query = "sum"))
        assertThat(SlashCommandRules.trigger("/ПОИСК Кот"))
            .isEqualTo(CommandTrigger(name = "ПОИСК", args = "Кот", query = "поиск"))
    }

    @Test
    fun triggerTrimsArgsAndSplitsAtAnyWhitespace() {
        assertThat(SlashCommandRules.trigger("/sum   2 + 2  ")?.args).isEqualTo("2 + 2")
        assertThat(SlashCommandRules.trigger("/sum\t2+2")?.args).isEqualTo("2+2")
        assertThat(SlashCommandRules.trigger("/sum\nfirst line\nsecond line"))
            .isEqualTo(CommandTrigger(name = "sum", args = "first line\nsecond line", query = "sum"))
    }

    @Test
    fun triggerAfterWhitespaceStillCarriesNameWithEmptyArgs() {
        assertThat(SlashCommandRules.trigger("/sum "))
            .isEqualTo(CommandTrigger(name = "sum", args = "", query = "sum"))
        assertThat(SlashCommandRules.trigger("/sum   "))
            .isEqualTo(CommandTrigger(name = "sum", args = "", query = "sum"))
    }

    @Test
    fun triggerOnBareSlashReturnsEmptyTriggerForAllSuggestions() {
        assertThat(SlashCommandRules.trigger("/"))
            .isEqualTo(CommandTrigger(name = "", args = "", query = ""))
    }

    @Test
    fun triggerRejectsEmptyNameOtherThanBareSlash() {
        assertThat(SlashCommandRules.trigger("/ sum")).isNull()
        assertThat(SlashCommandRules.trigger("/   ")).isNull()
    }

    @Test
    fun triggerReturnsNullWhenTextDoesNotStartWithSlash() {
        assertThat(SlashCommandRules.trigger("sum 2+2")).isNull()
        assertThat(SlashCommandRules.trigger(" /sum")).isNull()
        assertThat(SlashCommandRules.trigger("")).isNull()
        assertThat(SlashCommandRules.trigger("напиши /sum")).isNull()
    }

    // activeQuery

    @Test
    fun activeQueryReturnsLowercasePartialNameWhileTyping() {
        assertThat(SlashCommandRules.activeQuery("/")).isEqualTo("")
        assertThat(SlashCommandRules.activeQuery("/re")).isEqualTo("re")
        assertThat(SlashCommandRules.activeQuery("/SuM")).isEqualTo("sum")
        assertThat(SlashCommandRules.activeQuery("/по")).isEqualTo("по")
        assertThat(SlashCommandRules.activeQuery("/ПО")).isEqualTo("по")
    }

    @Test
    fun activeQueryIsNullAfterWhitespaceOrWithoutLeadingSlash() {
        assertThat(SlashCommandRules.activeQuery("/re ")).isNull()
        assertThat(SlashCommandRules.activeQuery("/sum\n")).isNull()
        assertThat(SlashCommandRules.activeQuery("/sum 2+2")).isNull()
        assertThat(SlashCommandRules.activeQuery("re")).isNull()
        assertThat(SlashCommandRules.activeQuery(" /re")).isNull()
        assertThat(SlashCommandRules.activeQuery("")).isNull()
    }

    // suggestions

    @Test
    fun suggestionsMatchNamePrefixSortedByName() {
        assertThat(SlashCommandRules.suggestions(commands, "s").map { it.name })
            .isEqualTo(listOf("sum", "summary"))
    }

    @Test
    fun suggestionsIgnoreCaseAndNormalizeQuery() {
        assertThat(SlashCommandRules.suggestions(commands, "SU").map { it.name })
            .isEqualTo(listOf("sum", "summary"))
        assertThat(SlashCommandRules.suggestions(commands, " /Tr ").map { it.name })
            .isEqualTo(listOf("translate"))
        assertThat(SlashCommandRules.suggestions(commands, "ПО").map { it.name })
            .isEqualTo(listOf("поиск"))
    }

    @Test
    fun suggestionsWithBlankQueryReturnAllCommandsSorted() {
        val all = listOf("help", "sum", "summary", "translate", "поиск")
        assertThat(SlashCommandRules.suggestions(commands, "").map { it.name }).isEqualTo(all)
        assertThat(SlashCommandRules.suggestions(commands, "   ").map { it.name }).isEqualTo(all)
        assertThat(SlashCommandRules.suggestions(commands, "/").map { it.name }).isEqualTo(all)
    }

    @Test
    fun suggestionsRespectLimit() {
        assertThat(SlashCommandRules.suggestions(commands, "", limit = 2).map { it.name })
            .isEqualTo(listOf("help", "sum"))
        assertThat(SlashCommandRules.suggestions(commands, "s", limit = 1).map { it.name })
            .isEqualTo(listOf("sum"))
        assertThat(SlashCommandRules.suggestions(commands, "s", limit = 0)).isEmpty()
        assertThat(SlashCommandRules.suggestions(commands, "s", limit = -3)).isEmpty()
    }

    @Test
    fun suggestionsRequirePrefixAndSortRawNamesNormalized() {
        assertThat(SlashCommandRules.suggestions(commands, "um")).isEmpty()
        assertThat(SlashCommandRules.suggestions(commands, "translation")).isEmpty()
        val raw = listOf(
            SlashCommand(name = "Beta", template = "b"),
            SlashCommand(name = "alpha", template = "a"),
        )
        assertThat(SlashCommandRules.suggestions(raw, "B").map { it.name }).isEqualTo(listOf("Beta"))
        assertThat(SlashCommandRules.suggestions(raw, "").map { it.name })
            .isEqualTo(listOf("alpha", "Beta"))
    }

    // apply

    @Test
    fun applyReplacesEveryPlaceholderWithArgs() {
        val add = SlashCommand(name = "add", template = "Add {{args}} and {{args}}.")
        assertThat(SlashCommandRules.apply("/add 2+2", listOf(add))).isEqualTo("Add 2+2 and 2+2.")
        assertThat(SlashCommandRules.apply("/ADD   5  ", listOf(add))).isEqualTo("Add 5 and 5.")
    }

    @Test
    fun applyTreatsDollarSignsAndBackslashesLiterally() {
        val price = SlashCommand(
            name = "price",
            template = "Cost \$1: {{args}} / \$1 \\ {{args}}",
        )

        assertThat(SlashCommandRules.apply("/price \$1 and \$2", listOf(price)))
            .isEqualTo("Cost \$1: \$1 and \$2 / \$1 \\ \$1 and \$2")
    }

    @Test
    fun applyAppendsArgsAfterBlankLineWhenTemplateHasNoPlaceholder() {
        val summary = commands.first { it.name == "summary" }
        assertThat(SlashCommandRules.apply("/summary some text", listOf(summary)))
            .isEqualTo("Summarize the text.\n\nsome text")
        assertThat(SlashCommandRules.apply("/SuMmArY   padded  ", listOf(summary)))
            .isEqualTo("Summarize the text.\n\npadded")
    }

    @Test
    fun applyWithoutArgsLeavesTemplateWithoutPlaceholderUnchanged() {
        val summary = commands.first { it.name == "summary" }
        assertThat(SlashCommandRules.apply("/summary", listOf(summary)))
            .isEqualTo("Summarize the text.")
        assertThat(SlashCommandRules.apply("/summary   ", listOf(summary)))
            .isEqualTo("Summarize the text.")
    }

    @Test
    fun applyWithBlankArgsRemovesPlaceholdersAndTrailingWhitespace() {
        val add = SlashCommand(name = "add", template = "Add: {{args}}\n")
        assertThat(SlashCommandRules.apply("/add", listOf(add))).isEqualTo("Add:")
        assertThat(SlashCommandRules.apply("/add    ", listOf(add))).isEqualTo("Add:")
        assertThat(SlashCommandRules.apply("/add 7", listOf(add))).isEqualTo("Add: 7\n")

        val both = SlashCommand(name = "both", template = "A {{args}} B {{args}}  \n")
        assertThat(SlashCommandRules.apply("/both", listOf(both))).isEqualTo("A  B")
    }

    @Test
    fun applyLeavesUnknownIncompleteOrNonCommandTextUnchanged() {
        assertThat(SlashCommandRules.apply("/nope hello", commands)).isEqualTo("/nope hello")
        assertThat(SlashCommandRules.apply("/summaryx hello", commands)).isEqualTo("/summaryx hello")
        assertThat(SlashCommandRules.apply("/", commands)).isEqualTo("/")
        assertThat(SlashCommandRules.apply("/ summary text", commands)).isEqualTo("/ summary text")
        assertThat(SlashCommandRules.apply("just text", commands)).isEqualTo("just text")
        assertThat(SlashCommandRules.apply(" /sum 2+2", commands)).isEqualTo(" /sum 2+2")
    }

    @Test
    fun applyMatchesCyrillicNamesCaseInsensitively() {
        val search = commands.first { it.name == "поиск" }
        assertThat(SlashCommandRules.apply("/Поиск кот", listOf(search))).isEqualTo("Найди: кот")
        assertThat(SlashCommandRules.apply("/ПОИСК", listOf(search))).isEqualTo("Найди:")
        assertThat(SlashCommandRules.apply("/поиск   кот  ", listOf(search))).isEqualTo("Найди: кот")
        assertThat(SlashCommandRules.apply("/поискx кот", listOf(search))).isEqualTo("/поискx кот")
    }

    @Test
    fun suggestionInsertionReturnsRawTemplateWithPlaceholder() {
        assertThat(SlashCommandRules.insertSuggestion(commands.first())).isEqualTo("Add {{args}}")

        val multiline = SlashCommand(name = "heavy", template = "Line 1\n{{args}}\n\$1")
        assertThat(SlashCommandRules.insertSuggestion(multiline)).isEqualTo("Line 1\n{{args}}\n\$1")
        assertThat(SlashCommandRules.insertSuggestion(multiline)).isEqualTo(multiline.template)
    }

    // normalizeName and validate

    @Test
    fun normalizeNameTrimsStripsLeadingSlashAndLowercases() {
        assertThat(SlashCommandRules.normalizeName(" /Sum ")).isEqualTo("sum")
        assertThat(SlashCommandRules.normalizeName("/ПОИСК")).isEqualTo("поиск")
        assertThat(SlashCommandRules.normalizeName("HeLLo")).isEqualTo("hello")
        assertThat(SlashCommandRules.normalizeName("/")).isEqualTo("")
        assertThat(SlashCommandRules.normalizeName("   ")).isEqualTo("")
        assertThat(SlashCommandRules.normalizeName("sum_2-fast")).isEqualTo("sum_2-fast")
    }

    @Test
    fun validateAcceptsAllowedNameCharactersIncludingCyrillic() {
        val valid = listOf(
            SlashCommand(name = "sum", template = "{{args}}"),
            SlashCommand(name = "sum_2-fast", description = "Numbers", template = "Add {{args}}"),
            SlashCommand(name = "поиск", description = "Искать", template = "Найди {{args}}"),
            SlashCommand(name = "имя_2-й", template = "x"),
            SlashCommand(name = "a".repeat(SlashCommandRules.MAX_NAME), template = "x"),
            SlashCommand(name = "/Sum", template = "x"),
        )
        for (command in valid) {
            val result = SlashCommandRules.validate(command)
            assertThat(result.ok).isTrue()
            assertThat(result.error).isNull()
        }
    }

    @Test
    fun validateRejectsInvalidNames() {
        val invalid = listOf(
            "",
            "   ",
            "/",
            "my command",
            "/ sum",
            "sum!",
            "sum.dot",
            "sum/extra",
            "имя файла",
            "emoji😀",
            "a".repeat(SlashCommandRules.MAX_NAME + 1),
        )
        for (name in invalid) {
            assertRejected(SlashCommand(name = name, template = "x"))
        }
    }

    @Test
    fun validateChecksDescriptionAndTemplateLimits() {
        val atLimits = SlashCommand(
            name = "sum",
            description = "d".repeat(SlashCommandRules.MAX_DESCRIPTION),
            template = "t".repeat(SlashCommandRules.MAX_TEMPLATE),
        )
        assertThat(SlashCommandRules.validate(atLimits).ok).isTrue()

        assertRejected(
            SlashCommand(
                name = "sum",
                description = "d".repeat(SlashCommandRules.MAX_DESCRIPTION + 1),
                template = "x",
            ),
        )
        for (blank in listOf("", "   ", "\n\t ")) {
            assertRejected(SlashCommand(name = "sum", template = blank))
        }
        assertRejected(
            SlashCommand(name = "sum", template = "t".repeat(SlashCommandRules.MAX_TEMPLATE + 1)),
        )
    }

    @Test
    fun validateRejectsDuplicateNamesIgnoringCaseAndSlash() {
        val existing = setOf("sum", "Поиск")
        assertRejected(SlashCommand(name = "sum", template = "x"), existing)
        assertRejected(SlashCommand(name = "SUM", template = "x"), existing)
        assertRejected(SlashCommand(name = "/Sum", template = "x"), existing)
        assertRejected(SlashCommand(name = "поиск", template = "x"), existing)
        assertRejected(SlashCommand(name = "ПОИСК", template = "x"), existing)
        assertRejected(SlashCommand(name = "sum", template = "x"), setOf("/SUM"))

        val fresh = SlashCommand(name = "other", template = "x")
        assertThat(SlashCommandRules.validate(fresh, existing).ok).isTrue()
    }

    @Test
    fun validateAllowsDuplicateOnlyWhenEditingThatSameCommand() {
        val existing = setOf("sum", "Поиск")
        val sum = SlashCommand(name = "sum", description = "New", template = "{{args}}")

        assertThat(SlashCommandRules.validate(sum, existing, editing = "sum").ok).isTrue()
        assertThat(SlashCommandRules.validate(sum, existing, editing = "SUM").ok).isTrue()
        assertThat(SlashCommandRules.validate(sum, existing, editing = "/Sum").ok).isTrue()
        assertThat(SlashCommandRules.validate(sum, existing, editing = "Поиск").ok).isFalse()
        assertThat(SlashCommandRules.validate(sum, existing, editing = null).ok).isFalse()
        assertThat(
            SlashCommandRules.validate(sum.copy(name = "Поиск"), existing, editing = "поиск").ok,
        ).isTrue()
    }

    // CommandStore

    @Test
    fun storeSaveThenLoadRoundTripsAndNormalizesNames() {
        val dir = temporaryFolder.newFolder("project")
        val store = CommandStore(dir)
        val saved = listOf(
            SlashCommand(
                name = "/Sum",
                description = "Add numbers",
                template = "Add {{args}} and {{args}}",
            ),
            SlashCommand(
                name = "ПОИСК",
                description = "Search",
                template = "Найди {{args}}\nCost \$1",
            ),
            SlashCommand(name = "help", template = "Help"),
        )

        assertThat(store.save(saved)).isTrue()

        val expected = listOf(
            SlashCommand(
                name = "sum",
                description = "Add numbers",
                template = "Add {{args}} and {{args}}",
            ),
            SlashCommand(
                name = "поиск",
                description = "Search",
                template = "Найди {{args}}\nCost \$1",
            ),
            SlashCommand(name = "help", description = "", template = "Help"),
        )
        assertThat(store.load()).isEqualTo(expected)
        assertThat(store.file()).isEqualTo(commandsFile(dir))
        assertThat(store.file().isFile).isTrue()

        val raw = store.file().readText(Charsets.UTF_8)
        assertThat(raw).contains("\"version\":1")
        assertThat(raw).contains("\"description\":\"\"")
    }

    @Test
    fun storeLoadReturnsEmptyForMissingFile() {
        val dir = temporaryFolder.newFolder("project")
        val store = CommandStore(dir)

        assertThat(store.load()).isEmpty()
        assertThat(store.file().exists()).isFalse()
    }

    @Test
    fun storeLoadReturnsEmptyForCorruptFile() {
        val dir = temporaryFolder.newFolder("project")
        val store = CommandStore(dir)
        val file = commandsFile(dir)
        file.parentFile!!.mkdirs()

        file.writeText("not json {{{", Charsets.UTF_8)
        assertThat(store.load()).isEmpty()

        file.writeText("""{"version":1,"commands":"nope"}""", Charsets.UTF_8)
        assertThat(store.load()).isEmpty()

        file.writeText("""{"version":1,"commands":[{"name":"sum"}]}""", Charsets.UTF_8)
        assertThat(store.load()).isEmpty()
    }

    @Test
    fun storeLoadIgnoresUnknownKeysAndAppliesDefaults() {
        val dir = temporaryFolder.newFolder("project")
        val store = CommandStore(dir)
        val file = commandsFile(dir)
        file.parentFile!!.mkdirs()
        file.writeText(
            """
            {
              "version": 1,
              "future": {"nested": true},
              "commands": [
                {"name": "/SuM", "template": "Add {{args}}", "extra": 42},
                {"name": "ПОИСК", "description": "Искать", "template": "Найди", "pinned": true}
              ]
            }
            """.trimIndent(),
            Charsets.UTF_8,
        )

        assertThat(store.load()).isEqualTo(
            listOf(
                SlashCommand(name = "sum", description = "", template = "Add {{args}}"),
                SlashCommand(name = "поиск", description = "Искать", template = "Найди"),
            ),
        )
    }

    @Test
    fun storeLoadDropsInvalidAndDuplicateCommandsAndCapsAtLimit() {
        val dir = temporaryFolder.newFolder("project")
        val store = CommandStore(dir)
        val entries = mutableListOf(
            """{"name":"first","template":"kept"}""",
            """{"name":"FIRST","template":"duplicate"}""",
            """{"name":"bad name","template":"x"}""",
            """{"name":"${"n".repeat(25)}","template":"x"}""",
            """{"name":"blank","template":"   "}""",
            """{"name":"longdesc","description":"${"d".repeat(121)}","template":"x"}""",
            """{"name":"longtpl","template":"${"t".repeat(4001)}"}""",
        )
        for (i in 2..60) {
            entries += """{"name":"cmd$i","template":"t$i"}"""
        }
        val file = commandsFile(dir)
        file.parentFile!!.mkdirs()
        file.writeText(
            """{"version":1,"commands":[${entries.joinToString(",")}]}""",
            Charsets.UTF_8,
        )

        val loaded = store.load()

        assertThat(loaded).hasSize(SlashCommandRules.MAX_COMMANDS)
        assertThat(loaded.first()).isEqualTo(SlashCommand(name = "first", template = "kept"))
        assertThat(loaded.map { it.name }).isEqualTo(listOf("first") + (2..50).map { "cmd$it" })
    }

    @Test
    fun storeSaveDropsInvalidAndDuplicateCommandsAndCapsAtLimit() {
        val dir = temporaryFolder.newFolder("project")
        val store = CommandStore(dir)
        val input = listOf(
            SlashCommand(name = "sum", description = "first", template = "{{args}}"),
            SlashCommand(name = "SUM", description = "second", template = "other"),
            SlashCommand(name = "bad name", template = "x"),
            SlashCommand(name = "blank", template = "  \n "),
            SlashCommand(name = "longdesc", description = "d".repeat(121), template = "x"),
            SlashCommand(name = "longtpl", template = "t".repeat(4001)),
        ) + (1..60).map { SlashCommand(name = "cmd$it", template = "t$it") }

        assertThat(store.save(input)).isTrue()

        val loaded = store.load()
        assertThat(loaded).hasSize(SlashCommandRules.MAX_COMMANDS)
        assertThat(loaded.first()).isEqualTo(
            SlashCommand(name = "sum", description = "first", template = "{{args}}"),
        )
        assertThat(loaded.map { it.name }).isEqualTo(listOf("sum") + (1..49).map { "cmd$it" })

        val raw = store.file().readText(Charsets.UTF_8)
        assertThat(raw).doesNotContain("second")
        assertThat(raw).doesNotContain("bad name")
        assertThat(raw).doesNotContain("longdesc")
        assertThat(raw).doesNotContain("longtpl")
        assertThat(raw).doesNotContain("cmd50")
    }

    @Test
    fun storeKeepsCommandsAtExactValidationLimits() {
        val dir = temporaryFolder.newFolder("project")
        val store = CommandStore(dir)
        val limit = SlashCommand(
            name = "n".repeat(SlashCommandRules.MAX_NAME),
            description = "d".repeat(SlashCommandRules.MAX_DESCRIPTION),
            template = "t".repeat(SlashCommandRules.MAX_TEMPLATE),
        )

        assertThat(store.save(listOf(limit))).isTrue()
        assertThat(store.load()).isEqualTo(listOf(limit))
    }

    @Test
    fun storeSaveRemovesTempFileAndReplacesPreviousContent() {
        val dir = temporaryFolder.newFolder("project")
        val store = CommandStore(dir)
        val folder = File(dir, ".koan")

        assertThat(store.save(listOf(SlashCommand(name = "one", template = "first")))).isTrue()
        assertThat(File(folder, "commands.json.tmp").exists()).isFalse()
        assertThat(folder.list().orEmpty().toList()).containsExactly("commands.json")

        assertThat(store.save(listOf(SlashCommand(name = "two", template = "second")))).isTrue()
        assertThat(File(folder, "commands.json.tmp").exists()).isFalse()
        assertThat(folder.list().orEmpty().toList()).containsExactly("commands.json")
        assertThat(store.load()).isEqualTo(listOf(SlashCommand(name = "two", template = "second")))
    }

    @Test
    fun storeSaveReturnsFalseAndCleansTempWhenTargetCannotBeReplaced() {
        val dir = temporaryFolder.newFolder("project")
        val store = CommandStore(dir)
        val target = commandsFile(dir)
        target.mkdirs()
        File(target, "blocker").writeText("x", Charsets.UTF_8)

        assertThat(store.save(listOf(SlashCommand(name = "sum", template = "x")))).isFalse()

        assertThat(tempFile(dir).exists()).isFalse()
        assertThat(target.parentFile!!.list().orEmpty().toList()).containsExactly("commands.json")
    }

    @Test
    fun storeLoadRejectsOversizedFile() {
        val dir = temporaryFolder.newFolder("project")
        val store = CommandStore(dir)
        val file = commandsFile(dir)
        file.parentFile!!.mkdirs()
        val padding = "a".repeat(2 * 1024 * 1024 + 1)
        file.writeText(
            """{"version":1,"future":"$padding","commands":[{"name":"sum","template":"x"}]}""",
            Charsets.UTF_8,
        )

        assertThat(file.length() > 2L * 1024 * 1024).isTrue()
        assertThat(store.load()).isEmpty()
    }

    @Test
    fun storeAcceptsMaxCommandsWithMaxEscapedTemplates() {
        val dir = temporaryFolder.newFolder("project")
        val store = CommandStore(dir)
        val template = "\u0001".repeat(SlashCommandRules.MAX_TEMPLATE)
        val input = (1..SlashCommandRules.MAX_COMMANDS).map {
            SlashCommand(name = "cmd$it", template = template)
        }

        assertThat(store.save(input)).isTrue()
        assertThat(store.load()).isEqualTo(input)
    }

    private fun assertRejected(
        command: SlashCommand,
        existingNames: Set<String> = emptySet(),
        editing: String? = null,
    ) {
        val result = SlashCommandRules.validate(command, existingNames, editing)
        assertThat(result.ok).isFalse()
        assertThat(result.error).isNotNull()
    }

    private fun commandsFile(dir: File): File = File(File(dir, ".koan"), "commands.json")

    private fun tempFile(dir: File): File = File(File(dir, ".koan"), "commands.json.tmp")
}
