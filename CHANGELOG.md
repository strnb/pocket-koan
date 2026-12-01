# Changelog

All notable changes are documented here. Format follows Keep a Changelog; versions follow
Semantic Versioning.

## [Unreleased]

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
