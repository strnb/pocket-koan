# Changelog

All notable changes are documented here. Format follows Keep a Changelog; versions follow
Semantic Versioning.

## [0.2.1] — 2026-12-06

### Fixed

- **Dictation did nothing.** The microphone button never asked for `RECORD_AUDIO`, the
  `SecurityException` was swallowed, and the icon simply blinked. It now asks for the
  permission on first use, starts listening afterwards, and shows a toast when the
  permission is refused or nothing was recognised.
- **The microphone looked like a camera.** The vector was a lens in a body. Redrawn as a
  capsule with a stand.

## [0.2.0] — 2026-12-06

### Added

- **Three wire protocols on the same subscription key.** Models the gateway lists under
  Anthropic Messages, OpenAI Responses and Gemini generateContent now work: adapters map
  the request and stream back into the same events, so Claude 5.5, Gemini 4 and GPT-6 answer
  through the existing OpenCode key. The catalogue carries each model's protocols and
  gateway base URL, and the client routes to the matching one. Anthropic effort maps onto
  extended-thinking budgets; OpenAI and Gemini map it onto their own fields.
- **Subscription and API providers.** Providers are grouped: OpenCode Go, Go Plus and Go
  Teams (one gateway and one key), OpenCode Zen, and direct keys for OpenAI, Anthropic, xAI,
  OpenRouter, DeepSeek and Groq, plus any custom endpoint. Each keeps its own key slot and
  its own last model.
- **Search across every chat.** Full-text index over messages (FTS4, migration `2 → 3`),
  prefix matching so `уравнен` finds `уравнение`, highlighted hits with project and time,
  and a jump straight to the message. Triggers keep the index in sync.
- **Chat info sheet.** Tapping the chat title opens a sheet with the model, reasoning
  effort, context usage (`2.9k из 1.0M` with a bar), message count, creation date, and pin,
  export, files and delete actions. Model and effort are switchable right there.
- **Retry and edit.** The newest answer has a retry button that drops it and regenerates
  without duplicating the question; long-pressing a user message edits it and discards
  everything after, with an explicit warning first.
- **Favourite models.** Star any model; favourites get their own section above recents.
- **Export formats.** Besides JSON, a chat exports as Markdown or PDF, and a whole project
  as a ZIP that can be imported back on another device. Archive entries are checked for
  traversal, size and count before anything is written.
- **Camera capture** through the system camera into a temporary file, then imported like any
  attachment, and **OCR** with ML Kit that reads text from a picked photo into an editable
  dialog before it goes into the composer. ML Kit's bundled model is Latin-only, and the
  dialog says so.
- **Voice input.** The composer microphone uses the platform recogniser, with a pulsing icon
  while listening; the text is appended to whatever is already typed.
- **Home-screen widget.** One tap creates a chat in the most recent project and opens it.
- **Animations.** Message bubbles animate their size, the send button scales in and out,
  list rows animate on insertion and reordering.
- **Message queue.** Typing while the model answers sends the message right after the turn.
- **Multi-select chat deletion** and **pinning** for chats and projects.
- **Drag selection in the photo picker**, with auto-scroll at the edges.
- **Drawers** reachable from the projects and chat lists, not only inside a chat.
- **Project rename** and a themed **attachment menu** with camera.

### Changed

- Every Material surface role is an exactly neutral grey: `surfaceDim`, `surfaceBright`,
  `inverseSurface`, `scrim` and the `surfaceContainer*` family were still violet-tinted by
  default, which kept a purple cast on cards and menus.
- Cards sit on `#1C1C1C` against a `#0A0A0A` background with a `#333333` hairline border,
  so lists stay readable on displays that crush near-blacks.
- User messages are accent bubbles; answers are plain text with a small copy icon.
- Drawer actions are quiet rows; creation uses a compact round FAB.
- The empty chat is empty: no sample prompts.
- Theme changes apply immediately; status-bar icons follow the theme.
- The chat composer keeps only the model chip; the rest moved into the info sheet.
- Usage appears only for subscriptions.

### Fixed

- Upgrading from 0.1.4 keeps the OpenCode key and model in the new provider slots.
- Queued turns could be lost between a run finishing and its job clearing.
- The "Working…" timer could jump to a huge value without a start timestamp.
- An old model cache is refetched once, so protocol routing is not silently missing.
- Pipes inside inline math broke Markdown tables.
- Selecting a chat could drop the whole selection.

## [0.1.4] — 2026-12-05

### Added

- **Chat drawer.** A menu button in the chat header opens a side sheet: project name, a
  full-width "New chat" button, the project's chats with a bold title, a one-line preview
  of the last message and the time, then Files and Settings. The current chat is
  highlighted. One query fetches all previews, not one per row.
- **Session export and import.** Export writes a versioned JSON with the title and every
  message through the system file picker. Import validates size, schema, count and each
  message, then creates a new chat in the current project. Invalid files are refused
  before anything touches the database.
- **Appearance settings.** Theme: system / dark / light, switchable without restart. The
  light palette is checked against WCAG in tests; the accent was darkened to `#A6631F`
  because white text on the previous value failed at 3.77:1.
- **Language setting.** System / English / Русский through `attachBaseContext`, without
  AppCompat. Known limit: the app label and the notification channel follow the system.
- **Background runs switch** with an honest note: Android needs a visible notification for
  a foreground service, so turning it off stops a run when the app leaves the foreground.
- **In-app photo picker.** 3-column grid of device photos, numbered multi-select up to 10,
  `loadThumbnail` with an LRU cache, partial-access support on Android 14, permission and
  empty states. The paperclip is now a menu: Photo / File.
- 25 new unit tests: light-theme contrast, export codec, permissions per SDK.

### Changed

- The chat header has a menu button; the back arrow stays on screens without a drawer.
- Empty-chat hints no longer suggest differential equations or crypto, which read as
  sample prompts rather than help.

## [0.1.3] — 2026-12-05

### Added

- **Web access.** `fetch_url` reads one HTTPS page the user named; `web_search` returns
  keyless Bing RSS results with a Wikipedia fallback. Both are guarded by `UrlGuard`, which
  also runs as the OkHttp `Dns`, so private and loopback addresses are refused before a
  socket is opened — on the first request and on every redirect.
- **Share to Pocket Koan.** Share a page from any browser, or select text and pick the app
  from the context menu; the text arrives as a user message in the last opened project.
- **Current date and honesty rules in the prompt.** Date, time, zone and network
  availability are built into every request, plus explicit rules: no "I checked online"
  without a tool result, ask for a link when freshness is needed, cite the URL used.
- **Web tools switch** in Settings: off removes both tools from the request and tells the
  model the network is unavailable.
- 70 new unit tests: URL guard ranges, HTML extraction, fetcher with a mock server, Bing
  RSS, Wikipedia JSON, provider chain, prompt contents, share parsing.

### Fixed

- A share that arrives before onboarding is no longer lost.

## [0.1.2] — 2026-12-02

### Added

- **Attachments in the chat.** A paperclip in the input opens the system picker; files are
  copied into `uploads/` inside the project. Documents contribute their first 8000
  characters to the message, so the model can answer without a tool call. Images (and the
  first PDF pages) are sent as OpenAI `image_url` parts when the model supports images;
  otherwise the message says so. The message and the attachment note are stored, so the
  history keeps the context.
- **Image support detection** from the catalog's `modalities.input`, shown as a badge in
  Settings.
- **Animations:** slide-and-fade screen transitions, expandable tool cards and file
  previews, a fading jump-to-latest button, pressed-state scale on chips and send button.
- **Detailed Settings:** key status, model with context/tools/images badges, reasoning
  effort chips, export folder, usage bars with reset times, storage used by projects,
  links to GitHub and the security policy, app version.
- **Upload sizes capped at 20 MB**, with a message per rejected file.

### Changed

- One shared `ScreenHeader` on every screen: fixed height, title on the same baseline,
  actions on the right. Titles no longer jump between destinations.
- Tool cards are collapsed by default and remember their state per call.

### Fixed

- Leaving a chat cancelled the request, so no answer arrived.
- Settings and Projects slid under the status bar.
- A file card in the chat was missing when the tool call had no text: arguments are now
  read from every assistant turn, not only the visible ones.
- Effort chips wrapped mid-word; they now wrap between chips.
- The notification permission was requested on first launch, over onboarding.

## [0.1.1] — 2026-12-02

### Added

- **Runs survive leaving the chat.** Agent turns moved out of the screen into an app-wide
  `AgentRuns` with a foreground service, so switching screens or locking the phone no
  longer cancels the request. A low-priority notification shows while it works.
- **Reasoning effort selector.** Levels come from the model catalog (`low`/`high`/`max`),
  sent as `reasoning_effort`; "default" leaves it to the model.
- **Live timer** beside "Working…", counted from the moment of sending.
- **Expandable tool cards.** One line with the tool name, first argument and status; tap
  for the full code and output.
- **File preview inside the chat.** Expanding a file card renders the first PDF page, the
  image, or document text without leaving the conversation.
- Larger type: body 17sp, titles and labels one step up.
- Round send button with the app mark; Stop becomes a square.

### Fixed

- Leaving a chat cancelled the request, so no answer arrived.
- Settings and Projects slid under the status bar.

## [0.1.0] — 2026-12-02

Первый публичный APK на GitHub Releases: `PocketKoan-0.1.0-arm64.apk`, 36,5 МБ,
подписан, SHA-256 в релизе.

### Возможности

- Чат с моделями OpenCode (Go, Go Plus, Go Teams), потоковый ответ, отмена, повтор.
- Проекты, чаты и история в Room; список чатов, переименование, удаление.
- Ключ API в Android Keystore, AES-GCM, без бэкапа и переноса на другое устройство.
- Модели: поиск, недавние, контекст, бейдж Free; чужие протоколы видны, но отключены.
- Каталог моделей кэшируется на диск на 30 минут и тихо перепроверяется.
- Инструменты: `list_files`, `read_file`, `write_file`, `run_python`,
  `create_docx`, `create_pdf`.
- Python 3.13 + SymPy 1.14 на устройстве: точные вычисления, таймаут, блокировка сети
  и процессов, скретч-папка, лимит памяти.
- Word `.docx` и PDF из общего набора блоков: заголовки, абзацы, списки, код, таблицы,
  картинки, разрывы страниц, A4.
- Встроенный просмотр: PDF-страницы, картинки, текст Word/Markdown/txt.
- Карточки созданных файлов в чате с Open / Share / Save, иконки по типу файла.
- Сохранение в `Download/PocketKoan` или в выбранную папку; MediaStore на API 29+.
- Markdown и формулы LaTeX в чате, копирование ответа.
- Лимиты подписки в настройках; понятные ошибки с кнопкой повтора.
- Русский и английский интерфейс, тёмная тема.

### Безопасность

- `PathGuard` на каждом пути: абсолютные пути, `..` и симлинки наружу отклоняются.
- Ссылки из ответов модели открываются только `http(s)`.
- Имена файлов при сохранении санитизируются.
- Перед перезаписью существующего файла сохраняется копия в `.koan/backup`.
- Python не может импортировать сетевые модули и запускать процессы.
- `dataExtractionRules`: ни бэкап, ни перенос не копируют ключ, проекты и чаты.
- CI проверяет коммиты на токены, `.env`, `key.txt` и keystore.

### Проверено

- 110+ unit-тестов и 25 instrumented-тестов на эмуляторе API 36.
- Живой ключ: 35 моделей, `/v1/usage`, стрим, цикл `list_files` → `write_file`.
- Python: `dsolve` для `y'' + 2y' + y = 0` за 3,4 с; таймаут останавливает `while True`.
- `.docx` открыт в Microsoft Word без запроса восстановления.
- Release APK: arm64-v8a, 36,5 МБ, подпись проверена `apksigner`.
