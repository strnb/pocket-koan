# Changelog

All notable changes are documented here. Format follows Keep a Changelog; versions follow
Semantic Versioning.

## [Unreleased]

### Added

- **In-app preview.** Tapping a file card (chat or Files screen) opens a preview:
  PDF pages rendered with the platform `PdfRenderer`, images, and text for Word
  (`word/document.xml` extraction), Markdown and plain text. No new dependencies.
- **Safe link handling:** Markdown links from model output open only `http(s)`; `intent:`,
  `javascript:`, `file:` and `content:` URLs are ignored, so a crafted answer cannot
  trigger arbitrary intents.
- **File name sanitizing on export:** separators, control characters and reserved symbols
  are replaced, leading dots trimmed, length capped — a model-supplied name cannot escape
  the chosen folder.
- **PDF generation** as the `create_pdf` tool, sharing the block model with Word:
  headings, paragraphs, bullets, code, tables with borders, images with aspect ratio,
  page breaks, A4 margins. Long content is paginated.
- File-type icons in chat cards and the Files screen: document, PDF, code, image,
  archive, generic, each tinted.
- File cards in chat only for user-facing files; scratch writes stay out of the conversation.
- Retry button after a failed request, re-running the stored history.
- `-Pabi=<abi>` Gradle property to build a single-ABI release.
- **File cards in the chat.** When the agent writes a document (`create_docx`) or a file
  (`write_file`), the conversation shows the file with Open / Share / Save to phone and its
  size. Restored from history after a restart, because arguments are read back from the
  assistant turn that requested them.
- **Python 3.13 + SymPy on device** via Chaquopy, exposed as the `run_python` tool:
  network blocked, scratch working folder, `sys.settrace` timeout plus a JVM backstop,
  output capped at 32 KB.
- **Word `.docx` generation** as the `create_docx` tool: headings, paragraphs, bullets,
  code, tables with borders, PNG/JPEG images with aspect ratio, page breaks, A4 layout,
  Cyrillic. Written by a minimal OOXML writer, no `python-docx` or `lxml`.
- Six on-device tests for Python (dsolve, big-integer arithmetic, exception traceback,
  timeout, network block, relative writes).
- Eight on-device tests for PDF: valid header, page count, pagination, tables, page
  breaks, missing images, word wrap, preview bitmaps.
- Seven unit tests for file previews: Word text extraction, entities, plain text, limits.- Twelve unit tests for the docx writer, including XML well-formedness and escaping.
- Chats inside a project: list, new chat, rename, delete, switch.
- Files screen per project: list with sizes, share via FileProvider, save to phone.
- Export destination setting: `Downloads/PocketKoan` by default, or any folder chosen
  through the system picker (persisted across restarts).
- MediaStore export on API 29+ and direct write with permission on API 26–28.
- Copy button on assistant messages and a jump-to-latest button in the chat.
- Unit tests for project file listing, MIME mapping and size formatting (7).
- Brand mark: ensō + amber dot. Master SVG in `docs/brand/icon.svg`, adaptive and
  monochrome launcher icons, in-app mark on onboarding.
- Model picker modelled on OpenCode Desktop: search, Recent section, context size,
  free badge, and models on other API protocols listed but disabled.
- Model catalog cache on device (30-minute TTL) with silent revalidation when the
  picker opens, a manual refresh, and an "updated X ago" line.
- Catalog is refreshed automatically when a model disappears (404).
- Model chip in the chat header opens the picker.
- History repair: an interrupted tool call is completed with a synthetic result before
  the next request, so a stopped run no longer breaks the conversation.
- History budget: old turns are dropped when the conversation exceeds 60% of the model's
  context window.
- `dataExtractionRules`: nothing is copied to cloud backup or device transfer on API 31+.
- Markdown rendering with LaTeX ($...$ inline, $$...$$ block) and tables in chat.
- `normalizeInlineLatex` so models that write `$...$` render correctly.
- Tool cards are restored from Room after a restart.
- Unit tests: `ToolPairRepair` (8), `HistoryBudget` (6), `ModelCatalog` (12),
  `ModelCache` (2), `ApiException` (6), tool-call merging (4), LaTeX (5).
- Instrumentation tests: Markwon plugin set, Room repositories (5).

### Changed

- Product scope is the OpenCode subscription only; pay-as-you-go credits are out of scope.
- `GoClient` renamed to `OpenCodeClient`; the base URL constant is plan-neutral.
- Onboarding hints no longer promise credit support.
- Stop keeps the run active until the coroutine unwinds, so the partial answer cannot be
  stored after the next question.

### Fixed

- The chat no longer scrolls away from the reader on every token: it follows new output
  only when the view is already near the end.
- A key that cannot be decrypted (lost Keystore entry, restored backup) now sends the user
  to onboarding instead of a chat that fails with "key not found".
- Messages written in the same millisecond keep their insertion order (`rowid` tiebreak).
- Session titles skip leading blank lines.
- Saving a file no longer appends a timestamp to every name, only on a real collision.
- Python scratch folders older than a day are removed on launch.
- Opening a file with no installed viewer now shows "use Save, then open from Downloads"
  instead of an empty system chooser.

- Pressing Stop no longer discards the partial answer; it is saved to Room.
- A partial answer from a second agent step is no longer lost.
- Pressing Stop no longer shows a false "Socket closed" error.
- Onboarding no longer hides the submit button behind the keyboard (`imePadding`).
- User-Agent contained the old project name `pocket-sage`.
- Live tool cards no longer jump below the final answer.
- Formula size uses pixels correctly; math is no longer half-size on dense screens.
- Chat no longer crashes on open (missing `MarkwonInlineParserPlugin`).
- Removed `fallbackToDestructiveMigration`: a future schema change must ship a migration
  instead of silently erasing every project and chat.

### Verified

- Real key on emulator (API 36): 35 models, usage endpoint, streaming, and a full
  `list_files` → `write_file` → `read_file` loop with `deepseek-v4.1-flash`.
- `usage.opencode.billing_source = "go"`, `cost = 0`: the request is billed to the
  subscription, not to credits.
- Python on device: `dsolve` returns `exp(-x)` with `C1` in 3.4 s including the SymPy
  import; `2**256 mod 1_000_000_007 = 792845266`; the timeout stops `while True` in 2.0 s;
  network access from Python is refused.
- `.docx` opened in Microsoft Word: 1 page, 75 words, 1 table, 1 image, Cyrillic and a
  formula render, no repair prompt.

### Planned

- Python/SymPy tool (Chaquopy) for verified math.
- Word `.docx` generation, PDF export, attachments.
- Approval UI for file writes and destructive tools.
- Foreground service for long runs, retry with backoff, context compaction.
