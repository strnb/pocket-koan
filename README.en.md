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
  <img src="docs/screenshots/settings-chat.png" width="200" alt="Chat settings: background runs, memory, Python and drafts">
  <img src="docs/screenshots/files.png" width="200" alt="Project files with sort and group controls">
</p>

---

## Download

**[Latest release →](https://github.com/strnb/pocket-koan/releases/latest)** ·
`PocketKoan-0.9.0-arm64.apk` — signed, SHA-256 next to the file.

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
published next to it. Check with `sha256sum PocketKoan-0.9.0-arm64.apk`.

</details>

---

## What it is

A chat agent hits two walls on a phone: it has no access to your files, and it cannot compute.
Pocket Koan removes both — the project lives in the app's folder, and the math runs in real
Python on the device.

- **One process.** No local HTTP server and no PC anywhere in the loop.
- **Messages, tool results and drafts survive a restart.** They live in the database;
  leaving the chat, rotating and a process kill do not erase them. The draft is saved as
  you type; "Delete all drafts" stays in Settings.
- **File tools stay inside the project.** Every path from the model is canonicalised and must
  stay in the project folder; `.koan` and `AGENTS.md` cannot be written by tools, and
  `MEMORY.md` grows only through `save_memory`.
- **The user sets the rules.** The agent reads `AGENTS.md` but never rewrites it. Tool output
  is data, not orders.

### What is new in 0.9.0

- **Live run status.** The status row names the phase ("Thinking…", "Writing…",
  "Python · 0:07"), shows a live token estimate and tokens per second
  (`≈2.1k tokens · 74 tok/s`) and a calm "quiet N s" note when the model is silent; the red
  "provider is silent" only appears after 90 s waiting for the first token or 30 s once text
  is flowing.
- **Honest metrics under answers.** Duration, speed from the real generation time (tools and
  first-token wait excluded) and output tokens; the info sheet shows the chat's average speed.
- **Round context gauge in the chat header.** The ring fills as the next request grows
  (system prompt, rules, memory, tool schemas and all history) with the percentage inside;
  past 80 % the ring and digits turn red. A tap opens the details, including what the send
  budget would drop.
- **Compact chat header:** no reserved empty subtitle line any more.
- **Queue is visible and manageable.** Above the composer: count and waiting time
  ("waiting 0:14"); each chip has "Move up" and remove; the scheduler follows the shown order.
- **Message actions:** long-press gives Copy, Share (system chooser) and Edit for your own
  messages.
- **Follow-tail gets out of the reader's way.** A swipe up stops auto-scroll; the
  jump-to-bottom button turns accent ("New text below") and lands on the true end of the
  answer with a smooth scroll and a light animation.
- **Themes:** "Material You colours" (Android 12+, off by default) and "True black (AMOLED)".
- **Slash commands:** your templates in `.koan/commands.json`, with `/name` suggestions and
  `{{args}}` substitution on send; edited from the chat info sheet.
- **Project memory:** a list of notes with pin / edit / delete / add; pinned notes survive
  the prompt window overflow; `save_memory` skips duplicates.
- **Settings search** across every tab.
- **Audit follow-up:** tokens/s uses generation time only, the context meter counts the fixed
  prompt too, the heartbeat does not go red on slow models, slash commands are never sent
  before they load, dead code removed.

### What was new in 0.8.0

- **Chat and Work modes only — Plan is gone.** Chat answers from the model's knowledge, the
  conversation and attachments and is offered no tools at all: no files, no Python, no
  network. Work is always the full agent with the tools its access level allows. The old
  Plan | Build switch (and its prompts) is removed; old queues and settings with `plan`
  open as Work.
- **Agent step limit** in Settings: 16 / 32 / 64 / 128 (default) / No limit. With no limit
  the agent runs until it finishes, fails or you press Stop. The limit is stored with each
  queued message.
- **Project memory.** The model decides itself what is worth keeping: the `save_memory`
  tool appends a short note to `MEMORY.md` (Work only, with memory on and access at Project
  or higher). The old word triggers such as "итог" are gone; with memory off the tool is not
  offered.
- **Project rules (`AGENTS.md`)** are edited from the chat info sheet: the agent reads them
  in every Work chat but cannot change them.
- **One answer at a time.** A message sent in another chat while an answer is streaming waits
  in a shared queue ordered by send time; each keeps its mode, rules, step limit, selected
  model, network switch and access level from that moment. Lowering the level or switching
  the network off applies at once to a run already in progress.
- **Chat search** finds Cyrillic in any case and returns only user and assistant messages, not
  raw tool output.
- **Chat has its own block renderer.** Markdown is parsed into blocks (paragraphs,
  headings, lists, quotes, code, tables, math) and finished blocks are never reparsed
  while streaming, so the layout stays still. LaTeX is drawn directly with JLatexMath:
  inline formulas stay in the text line, including `$2\pi r$` and formulas inside tables;
  display formulas are centred and scroll horizontally. A formula that does not parse is
  shown as its TeX source rather than nothing, and formulas survive an app restart.
- **Editing a message** is saved in one Room transaction: the bubble shows the new text at
  once, the old answer and everything after it are dropped, and the model gets the new
  instruction. While an answer is streaming the app asks "Stop and edit?".
- **Internet tools are more reliable:** `web_search` queries Bing, DuckDuckGo (HTML and
  Lite) and Wikipedia and reports why each provider failed; `fetch_url` detects charset,
  extracts the main article text, reads JSON and text/plain, and honestly reports JS-only
  pages and 403/429 errors.
- **Message animations:** a newly sent message pops in with a fade and slight scale,
  edits cross-fade, collapsing a long question is smooth; all respect the system
  animation scale.
- **Only long questions collapse.** Model answers are always shown in full; user
  messages longer than 12 rendered lines offer Show more.
- **The header opens chat info from anywhere** — any free space, not just the title.
- **Reliable queue, drafts and undo.** The queue is written atomically and restarts itself
  after process death; drafts no longer resurrect after sending or get lost when typing
  early. Undo names what it really did for moves and newly created files, and `move_file`
  refuses to overwrite. The agent cannot write `AGENTS.md` or `.koan`, Stop interrupts
  Python's `time.sleep`, and a cut stream no longer loses its last event.
- **Python is off by default.** A separate "Python code" switch on the Chat tab enables it
  with a warning that code runs in the app process and is not a sandbox. While off,
  `run_python` is not offered and the Project access level alone no longer grants Python.
- **Shares need confirmation.** Text from another app is shown first with Send / Cancel;
  nothing is stored or sent until Send. Sending uses the shared run queue. Project import
  keeps foreign `AGENTS.md` and `MEMORY.md` as `*.imported.md`, and memory wrapper markers
  are defanged.
- **Web search no longer hangs:** each provider has an 8-second timeout and the whole
  Bing → DuckDuckGo → Wikipedia chain has a 25-second budget.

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
- Model requests go to the selected provider together with the history, attachments and tool
  results. Network tools (`fetch_url`, `web_search`) have their own switch; local and service
  addresses are blocked before a socket opens, including on redirects, and a lost POST is not
  retried automatically.
- The API key is AES-GCM encrypted under a non-exportable Android Keystore key and used for
  provider requests.
- `allowBackup="false"` and `dataExtractionRules` keep the key, projects and chats out of cloud
  backup and device transfer.
- **The database is not encrypted at rest.** The private folder is unreadable to other apps, but
  root or a forensic dump can read it. The app lock hides the chat from someone holding the
  phone; it does not encrypt the disk, and the settings text says so.
- The chat is kept out of the recents thumbnail and screenshots by default, with a switch.
- **Python runs in the app process with the app's privileges: this is not a sandbox.** It is
  off by default and needs a separate switch with a warning. Once enabled, code can reach the
  app's other data, including an attempt to decrypt the API key. Chat never offers tools or
  Python. The trade-off and limits are written down in
  [`docs/security-plan.md`](docs/security-plan.md).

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
- **Next:** document templates, formulas as Word objects, a device/Android version matrix,
  baseline profile and stores.

---

## License

MIT — see [`LICENSE`](LICENSE). Third-party components: [`docs/third-party.md`](docs/third-party.md).

"Pocket Koan" and the icon are project assets.
