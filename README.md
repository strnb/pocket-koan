# Pocket Koan

[![ci](https://github.com/strnb/pocket-koan/actions/workflows/ci.yml/badge.svg)](https://github.com/strnb/pocket-koan/actions/workflows/ci.yml)
[![license: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)

**An on-device agent for Android that uses your OpenCode subscription — no computer, no server, no remote workspace.**

Pocket Koan runs the whole agent loop on the phone: it talks to OpenCode, keeps projects and
sessions locally, and edits files only inside the project folder. Nothing is executed on a PC,
because there is no PC in the loop.

> **Unofficial.** Pocket Koan is not affiliated with, endorsed by, or supported by OpenCode or
> Anomaly. "OpenCode" is a trademark of its owner. You need your own OpenCode account and a Go
> subscription.

## Status

Early MVP (`0.1.0`). The core loop works and is tested; the document and math tooling that makes
it a daily driver is next.

| Area | MVP | Next |
| --- | --- | --- |
| OpenCode chat, streaming | ✅ | retries with backoff |
| API key in Android Keystore | ✅ | biometric app lock |
| Projects, sessions, Room history | ✅ | search, export/import |
| File tools (`list`, `read`, `write`) | ✅ | `edit`, approval UI |
| Subscription limits (5h/week/month) | ✅ | warnings at 80% |
| Model picker: search, Recent, metadata | ✅ | favorites |
| Catalog cache with TTL and silent revalidation | ✅ | push updates (API has none) |
| Chats per project: list, rename, delete | ✅ | search, pinning |
| Files screen with save-to-phone and share | ✅ | preview, folders |
| Export folder: Downloads/PocketKoan or a chosen folder | ✅ | per-project target |
| Python / SymPy on device | — | v0.2 |
| Word `.docx`, PDF | — | v0.3 |
| Images, URLs, web fetch | — | v0.4 |
| Foreground service | — | v0.4 |
| GitHub release APK | ✅ workflow | Play Store |

Full plan: [`docs/plan.md`](docs/plan.md).

## Requirements

- Android 8.0+ (API 26), any ARM64/x86_64 device; no root.
- A personal API key from [OpenCode Console](https://opencode.ai/console) in a workspace with an
  active subscription (Go, Go Plus or Go Teams).
- Models available to that subscription only. Free-tier OpenCode models are not available to
  third-party clients (HTTP 403), and pay-as-you-go credits are out of scope for now.

## Install

1. Download the APK from **Releases** on GitHub.
2. Allow installation from the source you used (browser/file manager).
3. Open the app, paste the API key, wait for the model list, pick a model.

The key is encrypted with a non-exportable Keystore key and never leaves the device. Backups are
disabled for the app.

### Build from source

```bash
git clone https://github.com/strnb/pocket-koan.git
cd pocket-koan
echo "sdk.dir=$HOME/Android/Sdk" > local.properties
JAVA_HOME=/path/to/jdk-17 ./gradlew :app:assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`.

Release builds are minified and require a keystore through environment variables:

```bash
export POCKETKOAN_KEYSTORE=keystore.jks
export POCKETKOAN_KEYSTORE_PASSWORD=...
export POCKETKOAN_KEY_ALIAS=...
export POCKETKOAN_KEY_PASSWORD=...
./gradlew :app:assembleRelease
```

## How it works

```
Compose UI
   │  state + events
ChatViewModel ── AgentLoop ── GoClient (OkHttp SSE) ── opencode.ai/inference/go
                     │
                 ToolRegistry
                     ├── PathGuard → project folder
                     └── list/read/write (next: run_python, create_docx)
                     │
                 Room + filesDir/projects/<id>/
```

- One process, no local HTTP server.
- The agent persists every message and tool result; killing the app does not erase the session.
- Every model-supplied path is canonicalized and must stay inside the project root.
- Tool output is treated as untrusted data, never as instructions.

Details: [`docs/plan.md`](docs/plan.md), [`docs/api-notes.md`](docs/api-notes.md),
[`docs/design.md`](docs/design.md).

## Privacy and security

- Projects, chats, and files are stored in app-private storage. There is no cloud sync, no
  analytics, and no third-party SDK.
- Only the model API and (later) explicitly requested URLs are contacted.
- The API key is used solely in the `Authorization` header of the network layer.
- The app is not a sandbox: model-generated Python (v0.2) will run with the app's permissions.
  That trade-off is documented in [`docs/security-plan.md`](docs/security-plan.md).

Report vulnerabilities privately per [`SECURITY.md`](SECURITY.md).

## Roadmap

1. **0.2 — Math:** Chaquopy + SymPy, `run_python` tool with timeout, verification-first prompt.
2. **0.3 — Documents:** OOXML `.docx` builder, images/tables, PDF export, share sheet.
3. **0.4 — Daily driver:** attachments/vision, `fetch_url` with SSRF guard, approvals,
   foreground service, context compaction, retries.
4. **1.0 — Release:** Android matrix testing, accessibility, R8/baseline profile, signed
   GitHub release, English docs complete.

## Contributing

See [`CONTRIBUTING.md`](CONTRIBUTING.md). Issues and PRs are welcome; large changes should start
with an issue.

## License

MIT — see [`LICENSE`](LICENSE). Third-party components and their licenses are listed in
[`docs/third-party.md`](docs/third-party.md).

The name "Pocket Koan" and the app icon are project assets. The name was checked against GitHub
and Google Play on 2026-12-01; re-check before publishing to a store.
