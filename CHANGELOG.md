# Changelog

All notable changes are documented here. Format follows Keep a Changelog; versions follow
Semantic Versioning.

## [Unreleased]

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

- One shared `ScreenHeader` on every screen: fixed 64/76 dp height, title on the same
  baseline, actions on the right. Titles no longer jump between destinations.
- Extra unused strings removed.

## [0.1.1] — 2026-12-02

Чат стал удобнее: ответы не теряются при уходе из чата, карточки инструментов компактные.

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

### Подсчёт по возможностям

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
- Ссылки из ответов модели открываются только `http(s)`; `intent:`, `javascript:`,
  `file:`, `content:` игнорируются.
- Имена файлов при сохранении санитизируются: разделители, управляющие символы,
  ведущие точки, длина.
- Перед перезаписью существующего файла сохраняется копия в `.koan/backup`.
- Python не может импортировать сетевые модули и запускать процессы; `os.system`
  и `subprocess.*` отключены. Это защита в глубину, не песочница — см. `docs/security-plan.md`.
- `dataExtractionRules`: ни облачный бэкап, ни перенос на новое устройство не копируют
  ключ, проекты и чаты.
- CI проверяет коммиты на `oc_sk_`-токены, `.env`, `key.txt` и keystore.

### Исправлено по ходу

- «Стоп» больше не теряет недописанный ответ и не показывает ложную ошибку.
- Прерванный tool call чинится перед следующим запросом, поэтому сессия не ломается.
- Длинная история обрезается целыми ходами, а модель получает уведомление об этом.
- Чат не выдёргивает из чтения при стриме.
- Формулы в Markdown правильного размера, inline `$...$` рендерится.
- Чат не падает при открытии (не хватало inline-парсера Markwon).
- Превью PDF ограничено 20 страницами, чтобы не съесть память.
- Убрана destructive migration: изменение схемы обязано привезти миграцию.
- Исчезнувшая папка сохранения откатывается на Downloads и сбрасывает настройку.

### Проверено

- 110+ unit-тестов и 25 instrumented-тестов на эмуляторе API 36.
- Живой ключ: 35 моделей, `/v1/usage`, стрим, цикл `list_files` → `write_file`
  на `deepseek-v4.1-flash`; `billing_source = "go"`, `cost = 0`.
- Python: `dsolve` для `y'' + 2y' + y = 0` за 3,4 с с импортом SymPy;
  `2**256 mod 1_000_000_007 = 792845266`; таймаут останавливает `while True` за 2,0 с.
- `.docx` открыт в Microsoft Word без запроса восстановления.
- PDF отрендерен системным `PdfRenderer` в превью приложения.
- Release APK: arm64-v8a, 36,5 МБ, подпись проверена `apksigner`, SHA-256 совпадает.

### Планируется

- Подтверждения записи файлов и foreground service для длинных прогонов.
- Вложения и vision, `fetch_url` с защитой от SSRF.
- Шаблоны документов, формулы как объекты Word.
- Адаптеры Anthropic Messages / OpenAI Responses / Gemini.
