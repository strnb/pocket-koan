# Pocket Koan

[![ci](https://github.com/strnb/pocket-koan/actions/workflows/ci.yml/badge.svg)](https://github.com/strnb/pocket-koan/actions/workflows/ci.yml)
[![release](https://img.shields.io/github/v/release/strnb/pocket-koan)](https://github.com/strnb/pocket-koan/releases/latest)
[![license: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)
[![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3ddc84)](https://github.com/strnb/pocket-koan/releases/latest)

[Русский](README.md) · **English**

<img src="docs/brand/cover-en.png" alt="Pocket Koan: an Android agent that reads photos and documents, writes files and computes in Python with no server">

**An agent that lives on your phone.**
Whiteboard photos, PDFs, Word, Python, project files — all on device, with no computer, server
or remote workspace.

> **Unofficial.** This project is not affiliated with OpenCode or Anomaly. You need your own
> OpenCode account with a Go, Go Plus or Go Teams subscription. Free models are not available to
> third-party clients.

<p>
  <img src="docs/screenshots/attachments.png" width="200" alt="Photos in a message">
  <img src="docs/screenshots/chat.png" width="200" alt="Table with formulas and a created file card">
  <img src="docs/screenshots/settings-media.png" width="200" alt="Image settings: size and quality">
  <img src="docs/screenshots/files.png" width="200" alt="Project files with sort and group controls">
</p>

---

## Download

**[Latest release →](https://github.com/strnb/pocket-koan/releases/latest)** ·
`PocketKoan-0.7.1-arm64.apk` — 56.1 MB, signed, SHA-256 next to the file.

[![Get it on Obtainium](docs/brand/badge_obtainium.png)](obtainium://add/https://github.com/strnb/pocket-koan)

Obtainium installs the APK from GitHub Releases and keeps it updated. Manually: download on the
phone, open it, allow install from this source.

Requirements: **Android 8.0+ (API 26)**, **arm64-v8a**, no root. For an x86_64 emulator build
with `-Pabi=x86_64`.

<details>
<summary>Why Android warns you about the APK</summary>

Chrome warns about every `.apk` download and Play Protect about any app Google has not seen in
Play. That is not a sign of a bad file. Verifiability beats silence: the APK is built from a tag
in this repository, every release is signed with the same `CN=Pocket Koan` key, and a SHA-256 is
published next to it. Check with `sha256sum PocketKoan-0.7.1-arm64.apk`.

</details>

---

## What it is

A chat agent hits two walls on a phone: it has no access to your files, and it cannot compute.
Pocket Koan removes both — the project lives in the app's folder, and the math runs in real
Python on the device.

- **One process.** No local HTTP server and no PC anywhere in the loop.
- **Nothing gets lost.** The message, the tool result and the draft live in the database;
  leaving the chat, rotating and a process kill do not erase them.
- **Files stay inside the project.** Every path from the model is canonicalised and must stay in
  the project folder.
- **Tool output is data, not orders.** Text inside a page or a file cannot rewrite the agent's
  rules.

### What is new in 0.7.1

- **Chat and Work modes.** Chat answers from the model's knowledge, the conversation and
  attachments and is offered no tools at all: no files, no Python, no network. Work runs
  the agent; Plan and Build remain its secondary switch, and Plan is now read-only —
  `run_python` is gone from it. The queue remembers each message's mode, and retry/edit
  follow the mode currently visible on screen.
- **One compact switch above the composer.** The model chip stays on the left; Chat | Work
  and Plan | Build always sit to its right, compact and never stretched across the row.
  At large fonts the second capsule wraps to a right-aligned line below, still beside the
  chip. The light theme adds an outline and accent; animations follow the system animator
  scale and the "extra animations" switch. Send is a round accent arrow, touch targets are
  48 dp, and the row is pressed close to the input field.
- **Only long questions collapse.** Model answers are always shown in full; user
  messages longer than 12 rendered lines offer Show more.
- **The header opens chat info from anywhere** — any free space, not just the title.
- **Reliable queue, drafts and undo.** The queue is written atomically and restarts itself
  after process death; drafts no longer resurrect after sending or get lost when typing
  early. Undo names what it really did for moves and newly created files, and `move_file`
  refuses to overwrite. The agent cannot write `AGENTS.md` or `.koan`, Stop interrupts
  Python's `time.sleep`, and a cut stream no longer loses its last event.

---

## Features

| What | How |
| --- | --- |
| **Models** OpenCode, Claude, Gemini, GPT via subscription; streaming, reasoning effort, plan limits | **Python 3.13 + SymPy** on device, persistent namespace, honest timeout, `cwd` = project |
| **Project files**: list, read, write, targeted edit, search, move, copy, delete | **Access levels**: read only · project files · full. One rule decides what the model is offered and what may run |
| **Documents**: `.docx`, `.pdf`, Markdown, XLSX, ODT, PPTX — read and create; built-in preview | **Photos**: gallery, camera, crop editor, in-chat thumbnails, full-screen viewer with zoom |
| **Attachments**: 10 photos, 12 files, 20 MB each; one limit for gallery, queue and request | **Diff and undo**: "Changes" and "Undo" on every file write, with a backup |
| **Memory between chats**: the project's `MEMORY.md` at the start of every run, a switch per project and per chat | **Project rules**: `AGENTS.md`, which outranks memory |
| **Search**: across all chats (FTS) and inside the open chat, with a jump to the message | **Tables and formulas**: wide tables scroll sideways, LaTeX renders, a formula copies in one tap |
| **Export**: JSON, Markdown, PDF, `.tex`, `.docx`; a whole project to ZIP and back | **Model answers** never collapse; long user messages do after 12 lines; streaming does not jump |
| **Network on request only**: `fetch_url`, `web_search`; local addresses and redirects blocked | **Voice input**, OCR (Latin only), "New chat" widget |
| **Background**: an answer arrives after you leave the app; live progress and Stop in the notification | **Theme** system/dark/light, language system/EN/RU |

Full done/next matrix: [`docs/plan.md`](docs/plan.md).

---

## How it works

```
Compose UI
   │ state + events
ChatViewModel ── AgentLoop ── OpenCodeClient (OkHttp, SSE) ── model provider
                     │
                 ToolRegistry ── PathGuard → project folder
                     │            ├─ files: list / read / write / edit / search / move / copy / delete
                     │            ├─ run_python (Chaquopy + SymPy, session, timeout)
                     │            ├─ documents: read_document, create_docx, create_pdf
                     │            └─ network: fetch_url, web_search
                     │
                 Room (projects, chats, messages, attachments, drafts) + filesDir/projects/<id>/
```

- History is trimmed by whole turns when it stops fitting the model window.
- An interrupted tool call is repaired before the next request, so Stop never breaks history.
- Images are compressed once into `.koan/api/` and reused afterwards.
- Paths are relative to the project root; edit backups live in `.koan/backup` and are excluded
  from export.

More: [`docs/design.md`](docs/design.md), [`docs/api-notes.md`](docs/api-notes.md),
[`docs/security-plan.md`](docs/security-plan.md).

---

## Screenshots

| Viewer | Settings: chat | Settings: main | Chat info |
| --- | --- | --- | --- |
| <img src="docs/screenshots/viewer.png" width="170"> | <img src="docs/screenshots/settings-chat.png" width="170"> | <img src="docs/screenshots/settings.png" width="170"> | <img src="docs/screenshots/info.png" width="170"> |

| Projects | Drawer | Models | Search in chat |
| --- | --- | --- | --- |
| <img src="docs/screenshots/projects.png" width="170"> | <img src="docs/screenshots/drawer.png" width="170"> | <img src="docs/screenshots/models.png" width="170"> | <img src="docs/screenshots/search.png" width="170"> |

---

## Privacy and security

- Projects, chats and files live in the app's private storage. No cloud sync, no analytics, no
  third-party SDKs.
- Network traffic is the model API plus explicitly invoked `fetch_url` / `web_search`. Local and
  service addresses are blocked before a socket opens, including on redirects; a lost POST is not
  retried automatically.
- The API key is AES-GCM encrypted under a non-exportable Android Keystore key and used only in
  the `Authorization` header.
- `allowBackup="false"` and `dataExtractionRules` keep the key, projects and chats out of cloud
  backup and device transfer.
- **The database is not encrypted at rest.** The private folder is unreadable to other apps, but
  root or a forensic dump can read it. The app lock hides the chat from someone holding the
  phone; it does not encrypt the disk, and the settings text says so.
- The chat is kept out of the recents thumbnail and screenshots by default, with a switch.
- Python runs with the app's privileges: this is not a sandbox, and code in the app process
  is not isolated from the app's other data. The trade-off and limits are written down in
  [`docs/security-plan.md`](docs/security-plan.md); Chat offers no tools and no Python at all.

Report vulnerabilities privately via [`SECURITY.md`](SECURITY.md).

---

## Build

```bash
git clone https://github.com/strnb/pocket-koan.git
cd pocket-koan
echo "sdk.dir=$HOME/Android/Sdk" > local.properties
JAVA_HOME=/path/to/jdk-17 ./gradlew :app:assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`.

The release build is minified, needs Python 3.13 on the machine (Chaquopy builds SymPy through
pip) and a keystore from environment variables:

```bash
export POCKETKOAN_KEYSTORE=keystore.jks
export POCKETKOAN_KEYSTORE_PASSWORD=...
export POCKETKOAN_KEY_ALIAS=...
export POCKETKOAN_KEY_PASSWORD=...
./gradlew :app:assembleRelease -Pabi=arm64-v8a
```

Gates before a PR: `./gradlew lintDebug testDebugUnitTest assembleDebug`.

---

## Roadmap

- **Done:** Chat and Work modes; Python and SymPy; Word/PDF documents with preview; attachments
  and vision across the history; drafts and the queue surviving a restart; diff and undo;
  memory between chats; access levels; app lock.
- **Next:** document templates, formulas as Word objects, a device matrix and accessibility,
  baseline profile and stores.

---

## License

MIT — see [`LICENSE`](LICENSE). Third-party components: [`docs/third-party.md`](docs/third-party.md).

"Pocket Koan" and the icon are project assets.
