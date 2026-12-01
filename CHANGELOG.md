# Changelog

All notable changes are documented here. Format follows Keep a Changelog; versions follow
Semantic Versioning.

## [Unreleased]

### Added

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

### Planned

- Python/SymPy tool (Chaquopy) for verified math.
- Word `.docx` generation, PDF export, attachments.
- Approval UI for file writes and destructive tools.
- Foreground service for long runs, retry with backoff, context compaction.
