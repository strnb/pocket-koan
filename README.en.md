# Pocket Koan

[![ci](https://github.com/strnb/pocket-koan/actions/workflows/ci.yml/badge.svg)](https://github.com/strnb/pocket-koan/actions/workflows/ci.yml)
[![license: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)
[![release](https://img.shields.io/github/v/release/strnb/pocket-koan)](https://github.com/strnb/pocket-koan/releases/latest)

[Русский](README.md) · **English**

<img src="docs/brand/cover-en.png" alt="Pocket Koan: an Android agent with Python, Word and web search, no server">

**An Android agent that runs on the phone itself, powered by your OpenCode subscription.
No computer, no server, no remote workspace.**

Pocket Koan runs the whole agent loop on the device: it talks to OpenCode, keeps projects and
chats locally, and reads or writes files only inside the project folder. Nothing happens on a
PC, because there is no PC in the loop.

> **Unofficial.** Pocket Koan is not affiliated with, endorsed by, or supported by OpenCode or
> Anomaly. "OpenCode" is a trademark of its owner. You need your own OpenCode account with an
> active subscription (Go, Go Plus or Go Teams).

<p>
  <img src="docs/screenshots/info.png" width="240" alt="Chat sheet: model, reasoning effort, context usage">
  <img src="docs/screenshots/drawer.png" width="240" alt="Chat drawer with last-message previews">
  <img src="docs/screenshots/settings.png" width="240" alt="Settings: provider, key, model, theme and language">
</p>

---

## Download

**[Latest release →](https://github.com/strnb/pocket-koan/releases/latest)**

[![Get it on Obtainium](docs/brand/badge_obtainium.png)](obtainium://add/https://github.com/strnb/pocket-koan)

### Through Obtainium (recommended)

[Obtainium](https://github.com/ImranR98/Obtainium) installs the APK straight from GitHub
Releases and keeps it updated — no Chrome, no manual download for every release.

1. Install Obtainium (from its GitHub Releases or F-Droid).
2. Tap the badge above, or add the source `https://github.com/strnb/pocket-koan` manually.
3. Updates arrive on their own.

### APK by hand

`PocketKoan-0.6.0-arm64.apk` — 55.9 MB, signed, with a SHA-256 file next to it.

1. Open the release page on your phone and download the APK.
2. Open the file and allow installs from this source.
3. Chrome and Play Protect will warn you — see below.

Requirements: **Android 8.0+**, **ARM64** (every modern phone). For an x86_64 emulator, build
from source with `-Pabi=x86_64`.

### Why Android warns, and how to check

Chrome warns before downloading any `.apk`, and Play Protect warns before installing any app
Google has not seen in Play. That is not a sign of a bad file, and no signature can turn the
warning off. Verifiability matters more than silence:

- The APK is built by CI from a tag in this repository; the source is open.
- Every release is signed with the same key, `CN=Pocket Koan`; a changed signature shows in
  Android.
- A SHA-256 file is published next to the APK. Verify on the phone with
  `sha256sum PocketKoan-0.6.0-arm64.apk` (or `certutil -hashfile ... SHA256` on Windows).

---

## What it does today

Version `0.6.0`: attachments that belong to the message, vision on retry, drafts and the send queue that survive a restart, a photo editor, a viewer and sorted files — on top of memory, documents and background work from 0.5.

| Capability | Now | Next |
| --- | --- | --- |
| Chat with OpenCode models, streaming answer | ✅ | retries on failures |
| **An answer survives leaving the chat** | ✅ | — |
| **Attachments: images and documents in chat** | ✅ | camera capture |
| **Links: `fetch_url` on an explicit URL** | ✅ | — |
| **Keyless search: Bing RSS + Wikipedia** | ✅ | optional Tavily/Brave key |
| **Date and honesty rules in the prompt** | ✅ | — |
| **Share from a browser into Pocket Koan** | ✅ | — |
| API key in Android Keystore | ✅ | biometric lock |
| Projects, chats, history in Room | ✅ | history search |
| File tools (`list`, `read`, `write`) | ✅ | `edit`, write confirmations |
| File tools: `list`, `read`, `write`, `edit`, `search`, `stat`, `move`, `copy`, `delete`, `view_image` | ✅ | — |
| **Python 3 + SymPy on device, persistent session** | ✅ | NumPy (waiting on the wheel) |
| **Agent access levels: read / project files / full** | ✅ | — |
| **Word `.docx`: headings, tables, code, images** | ✅ | templates, equations |
| **PDF: the same blocks, paginated** | ✅ | table of contents |
| **Built-in preview: Word, PDF, images, text, Markdown** | ✅ | in-document search |
| **Search across all chats (FTS)** | ✅ | file search |
| **Chat sheet: model, effort, context** | ✅ | — |
| **Retry and edit messages** | ✅ | — |
| **Message queue while answering** | ✅ | — |
| **Project export to ZIP and import** | ✅ | batch import |
| **Chat export to Markdown and PDF** | ✅ | — |
| **OCR from a photo (Latin)** | ✅ | Cyrillic |
| **Voice input** | ✅ | offline model |
| **"New chat" widget** | ✅ | — |
| **Claude, Gemini, GPT on the subscription** | ✅ | — |
| **Plan and Build modes** | ✅ | — |
| **Skills from Markdown files** | ✅ | in-app editor |
| **Project rules from AGENTS.md** | ✅ | — |
| **Image thumbnails in attachments and chat** | ✅ | — |
| **Tables scroll sideways** | ✅ | — |
| **Chat drawer with last-message previews** | ✅ | pinning, edge swipe |
| **Chat export and import (JSON)** | ✅ | whole-project export |
| **Theme: system / dark / light** | ✅ | — |
| **Language: system / English / Russian** | ✅ | — |
| **In-app photo gallery** | ✅ | camera |
| **Reasoning effort (low/high/max)** | ✅ | — |
| **"Working… 1:24" timer** | ✅ | — |
| Subscription limits (5 hours / week / month) | ✅ | warn at 80% |
| Model picker: search, recents, context, Free badge | ✅ | favourites |
| Model catalogue cache with TTL and quiet refresh | ✅ | — |
| Chats in a project: list, rename, delete | ✅ | search, pinning |
| Files screen: save to the phone, share | ✅ | folders |
| File card right in the chat (Open / Share / Save) | ✅ | document preview |
| Save location: `Download/PocketKoan` or your own folder | ✅ | per-project target |
| Markdown, tables and LaTeX formulas in chat | ✅ | — |
| Background work (foreground service) | ✅ | — |
| Signed APK on GitHub Releases | ✅ v0.6.0 | Play Store |

Full plan: [`docs/plan.md`](docs/plan.md).

### Gallery and settings

<p>
  <img src="docs/screenshots/info.png" width="240" alt="Chat sheet: model, reasoning effort, context usage, message count">
  <img src="docs/screenshots/settings.png" width="240" alt="Settings: provider, key, model, theme, language">
</p>

---

## Requirements

- Android 8.0+ (API 26), arm64-v8a or x86_64, no root.
- A personal API key from [OpenCode Console](https://opencode.ai/console), created in a
  workspace with an active subscription.
- Only models on your subscription are available. OpenCode's free models are not open to
  third-party clients (HTTP 403). Pay-as-you-go is not supported yet.
- Go and Go Plus behave the same: both go through the `/inference/go` gateway.
- The APK bundles Python and SymPy: **55.9 MB** for arm64 in a release build
  (`-Pabi=arm64-v8a`). That is the price of exact math on device and the bundled ML Kit
  OCR model.

---

## Install

1. Download `PocketKoan-0.6.0-arm64.apk` from **Releases**, or use Obtainium.
2. Allow installs from this source (browser or file manager).
3. Open the app, paste the key, wait for the model list, pick a model.

The key is encrypted with an Android Keystore key that cannot be exported and never leaves the
device. App backup is disabled.

### Build from source

```bash
git clone https://github.com/strnb/pocket-koan.git
cd pocket-koan
echo "sdk.dir=$HOME/Android/Sdk" > local.properties
JAVA_HOME=/path/to/jdk-17 ./gradlew :app:assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`.

The release build is minified, needs a keystore through environment variables, and Python 3.13
on the build machine (Chaquopy builds SymPy with pip):

```bash
export POCKETKOAN_KEYSTORE=keystore.jks
export POCKETKOAN_KEYSTORE_PASSWORD=...
export POCKETKOAN_KEY_ALIAS=...
export POCKETKOAN_KEY_PASSWORD=...
./gradlew :app:assembleRelease -Pabi=arm64-v8a   # omit -Pabi to build both ABIs
```

---

## How it works

```
Compose UI
   │  state + events
ChatViewModel ── AgentLoop ── OpenCodeClient (OkHttp, SSE) ── opencode.ai/inference/go
                     │
                 ToolRegistry
                     ├── PathGuard → project folder
                     ├── list / read / write
                     ├── run_python (Chaquopy + SymPy)
                     └── create_docx / create_pdf
                     │
                 Room + filesDir/projects/<id>/
```

- One process, no local HTTP server.
- The agent stores every message and tool result; killing the process does not erase the chat.
- An interrupted tool call is repaired before the next request, so "Stop" never breaks history.
- History is trimmed by whole turns when it no longer fits the model window.
- Any path from the model is canonicalised and must stay inside the project folder.
- Tool output is untrusted data, never instructions.

Details: [`docs/plan.md`](docs/plan.md), [`docs/api-notes.md`](docs/api-notes.md),
[`docs/design.md`](docs/design.md), [`docs/brand/`](docs/brand/).

### Where files live

- The project working folder is inside the app; that is where the agent writes.
- Finished documents are copied out with "Save" on the Files screen: by default to
  `Download/PocketKoan`, or to a folder chosen in Settings.
- Android 10+ uses MediaStore and needs no permission. On Android 8–9 the app asks for storage
  access on the first save.
- "Share" hands the file out through FileProvider, without copying it to external storage.

---

## Privacy and security

- Projects, chats and files live in the app's private storage. No cloud sync, no analytics, no
  third-party SDKs.
- Network traffic is the model API plus explicitly invoked `web_search` / `fetch_url` tools.
  Local and service addresses are blocked before a socket opens, including on redirects.
- The API key is used only in the network layer's `Authorization` header and is never given to
  tools or Python.
- On Android 12+, `dataExtractionRules` keeps the key, projects and chats out of cloud backup
  and device transfer.
- **The chat database is not encrypted at rest.** It sits in the app's private folder, which
  another app cannot read, but root access or a forensic dump of the phone can. The app lock
  hides the chat from someone holding an unlocked phone; it does not encrypt the disk. Say
  this plainly rather than implying more.
- **The chat is kept out of the recents thumbnail and screenshots** by default. Settings has a
  switch, because a formula is sometimes worth a screenshot.
- This is not a sandbox: Python runs with the app's privileges. The trade-off is described in
  [`docs/security-plan.md`](docs/security-plan.md).

Report vulnerabilities privately via [`SECURITY.md`](SECURITY.md).

---

## Roadmap

1. **Math and computation** — ✅ Chaquopy + SymPy, `run_python` with a timeout and network block.
2. **Documents** — ✅ `.docx` and PDF, built-in preview, save to a chosen folder.
   Next: document templates and equations as Word objects.
3. **Daily driver** — write confirmations, context compression, vision, document templates.
4. **1.0** — device matrix testing, accessibility, R8/baseline profile, signed store releases,
   complete documentation.

---

## Contributing

See [`CONTRIBUTING.md`](CONTRIBUTING.md). Issues and pull requests are welcome; discuss large
changes in an issue first.

Before a PR:

```bash
./gradlew lintDebug testDebugUnitTest assembleDebug
```

---

## License

MIT — see [`LICENSE`](LICENSE). Third-party components and their licences are listed in
[`docs/third-party.md`](docs/third-party.md).

The "Pocket Koan" name and icon are project assets. The name was checked on GitHub and Google
Play on 2026-12-01: no conflicts. Re-check before a store release.
