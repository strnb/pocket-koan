# Changelog

All notable changes are documented here. Format follows Keep a Changelog; versions follow
Semantic Versioning.

## [Unreleased]

### Added

- Model picker modelled on OpenCode Desktop: search, Recent section, context size,
  free badge, and models on other API protocols listed but disabled.
- Model catalog cache on device (30-minute TTL) with silent revalidation when the
  picker opens, a manual refresh, and an "updated X ago" line.
- Catalog is refreshed automatically when a model disappears (404).
- Model chip in the chat header opens the picker.
- Unit tests for `ModelCatalog`: parsing, protocols, free detection, search, sections,
  and cache round-trip (14).
- Markdown rendering with LaTeX ($...$ inline, $$...$$ block) and tables in chat.
- `normalizeInlineLatex` so models that write `$...$` render correctly.
- Tool cards are restored from Room after a restart.
- Instrumentation tests: Markwon plugin set, Room repositories (5).
- Unit tests for `ApiException` parsing (6), tool-call delta merging (4), LaTeX
  normalization (5).

### Changed

- Product scope is the OpenCode subscription only; pay-as-you-go credits are out of scope.
- `GoClient` renamed to `OpenCodeClient`; the base URL constant is plan-neutral.
- Onboarding hints no longer promise credit support.

### Fixed

- Pressing Stop no longer discards the partial answer; it is saved to Room.
- Pressing Stop no longer shows a false "Socket closed" error.
- Onboarding no longer hides the submit button behind the keyboard (`imePadding`).
- User-Agent contained the old project name `pocket-sage`.
- Live tool cards no longer jump below the final answer.
- Formula size uses pixels correctly; math is no longer half-size on dense screens.
- Chat no longer crashes on open (missing `MarkwonInlineParserPlugin`).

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

## [0.1.0] - 2026-12-01

### Added

- Android app skeleton (Kotlin 2.4, Compose, Material 3, minSdk 26, targetSdk 36).
- Onboarding with API key validation and model discovery.
- Encrypted key storage via Android Keystore (AES-GCM).
- Projects with app-private folders, sessions, and Room persistence.
- Streaming chat against OpenCode (`/openai/v1/chat/completions`).
- Agent loop with tool calls: `list_files`, `read_file`, `write_file`.
- PathGuard isolation; all tool paths are project-relative.
- Subscription usage meters (5-hour, weekly, monthly) in Settings.
- Russian and English UI.
- Dark theme in the OpenCode Desktop visual direction.
- Unit tests for PathGuard, SSE parser, ToolRegistry, API error mapping.
- GitHub CI workflow and release workflow with optional keystore signing.
- Documentation: product plan, security plan, design, API notes, ADRs.

### Known limitations

- No Python, Word/PDF, attachments, or web fetch yet.
- File writes are auto-approved inside the project folder; approval UI is not implemented.
- No foreground service: a long request stops when Android kills the app.
- Error strings from the API layer are not localized yet.
