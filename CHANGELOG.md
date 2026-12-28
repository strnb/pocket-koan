# Changelog

All notable changes are documented here. Format follows Keep a Changelog; versions follow
Semantic Versioning.

## [0.9.0] — 2026-12-28

Live run telemetry (phase, tokens/s, heartbeat), a round context gauge in the chat
header, queue waits and reorder, message actions, settings search, slash commands,
pinned memory notes, AMOLED / Material You themes and an audit follow-up that made
tokens/s honest, context counting complete and follow-tail stop fighting the reader.

### UI polish (emulator review)
- **Round context gauge in the chat header**: `ContextRing` draws a thin track with a
  coloured arc filling clockwise from 12 o'clock, percentage digits in the centre that
  count up with the arc. It animates the sweep (650 ms), the colour past 80 % and dips
  under a press; with system animations off everything snaps. The text badge is gone.
- **Compact header**: `ScreenHeader` renders its subtitle line only when a subtitle is
  passed and shrinks its minimum height from 72 to 56 dp for screens without one (chat,
  files, model picker); screens with subtitles keep their height.
- **WorkingRow**: removed the redundant "Step N of M" suffix (the step is still named in
  the ongoing notification) and switched the clocks to tabular digits. Task phases and
  the live token/speed line stay.
- **Follow-tail fixed without fighting programmatic scrolls**: a drag now ends following
  (`DragInteraction.Start`), and following resumes only when the list rests at the real
  end (`ScrollFollow.isAtEnd`). Our own scrolls (auto-follow, send jump, jump button) are
  programmatic and never switch following off, so the status row no longer disappears
  during a stream. Scrolling up mid-answer stops following, the button shows "New text
  below" in the accent colour with a bobbing arrow, and tapping it animates to the true
  end (bottom of the last item, not the top of a tall answer) and resumes following.
- **Jump-to-bottom button** is visible whenever the end is out of view, idle or
  streaming; it springs in, fades out at the bottom, and scrolls smoothly
  (`animateScrollBy`) or instantly when animations are off. `scrollToEnd` measures the
  real distance to the bottom of the last row instead of `scrollToItem(last)` (which
  parked the viewport at the top of the last answer).
- Tests: `ContextBudget.ringFraction/ringSweepDegrees/isHigh`, `ScrollFollow.distancePastTail/
  showJumpButton/isAtEnd` covered in `ChatSurfaceTest`; 878 unit tests / 89 suites.

### Added
- **Live run status.** `WorkingRow` names the phase (Thinking… / Writing… / Stopping… /
  Python · 0:07), shows a live token estimate and tokens-per-second while text streams,
  and a heartbeat when the model goes quiet. Steps are no longer printed in the row.
  Real token totals from `Usage` are tracked by `AgentRuns`; nothing is invented when the
  provider reports nothing.
- **Timing under answers.** Final answers store `durationMs` and `generationMs` (Room
  migration 8→9, defaults 0 for old rows) and show a muted meta line (duration, real
  tok/s, output tokens). `ChatInfoSheet` shows the average speed of the chat and the
  context row now says what the send budget would drop (oldest N turns) or that the
  history fits.
- **Context meter in the chat header.** A small percentage badge opens the info sheet;
  80 %+ turns it red. The numbers come from the same `ContextBudget.usage()` as the sheet.
- **Queue waits and reorder.** The queue line above the composer shows the count and how
  long the oldest waiting message has waited; each queued chip has a "move up" button
  (`TurnQueue.moveUp` swaps send times so the shared scheduler follows the shown order).
- **Message actions.** Long-press on a message opens Copy / Share / Edit (own messages);
  sharing goes through the system chooser as plain text.
- **Follow-tail scrolling.** Streaming only follows when the reader is at the bottom;
  sending always jumps down; the jump-to-bottom button gets an accent state (new text
  below) while text arrives off-screen.
- **Material You and AMOLED.** Optional "Material You colours" (Android 12+, off by
  default) and "True black (AMOLED)" (off by default) in Appearance; both live-switch
  through SharedPreferences.
- **Slash commands.** Project presets in `.koan/commands.json` (max 50, atomic writes):
  typing `/name` in the composer offers a suggestion palette; `/name args` expands the
  template (`{{args}}` placeholder or appended text) on Send, literally. Managed from the
  chat info sheet ("Slash commands…"); the model never sees them as tools.
- **Memory notes.** `MemorySheet` lists the notes from `MEMORY.md` with pin / edit /
  delete / add; free-form header text is kept; "Edit as text" still opens the whole file.
  `save_memory` skips duplicate notes (case/whitespace/punctuation ignored) and reports
  "Already remembered"; pinned notes (`- [pin] YYYY-MM-DD: …`) are sent first when the
  file outruns the 8 000-char prompt window, then the newest ordinary notes. Older notes
  are marked stale after 60 days.
- **Settings search.** A search field above the tabs filters a catalog of settings in
  both languages (ё→е, multi-word AND); a result shows its tab name and opens that tab.
- **Timed exports.** `ExportedMessage` carries `durationMs` / `generationMs` (optional,
  old files decode with 0); project archives and session imports keep them.

### Fixed (audit follow-up, before release)
- **Follow-tail no longer fights the reader.** Following stops the moment a drag, fling or
  programmatic scroll starts; it resumes only when the list rests at the true end (last
  item visible and its bottom edge inside the viewport, `ScrollFollow.isAtEnd`), not
  merely because the last item index is on screen inside a long streamed answer.
- **tok/s under answers uses generation time only.** `AgentLoop` measures the time from
  the first delta of a step to the end of that step's stream (`generationMs`), so tool
  calls, first-token wait and uploads no longer deflate the speed. The dead
  `firstTokenMs`/`firstTokenAt` and the four unread `RunState` token fields are gone; the
  migration column is `generationMs`.
- **Context badge counts the fixed prompt too.** `ContextBudget.usage()` adds the
  weighted token estimate of the system prompt, project rules, memory and the offered
  tool schemas, uses the same CJK-aware weighting as `HistoryBudget` and is computed off
  the main thread (`produceState` on `Dispatchers.Default`).
- **Heartbeat thresholds are honest.** "quiet N s" stays neutral from 5 s; "provider is
  silent" (red) needs 90 s while waiting for the first token of a thinking model or 30 s
  once text is flowing (`RunTelemetry.looksStalled(seconds, phase)`).
- **Slash commands wait for their load.** Send is disabled until the first read of
  `.koan/commands.json` has finished (`commandsLoaded`), so a fast first `/name args`
  is never sent literally.
- **Memory sheet** clears the red "Could not save" and "changed" lines after a
  successful retry. Deleted test-only helpers: `SlashCommandRules.expandSuggestion`,
  `CommandStore.find`, `MemoryNotes.orderedForPrompt`.

### Internal
- `RunState` gained phase/clock fields (`phase`, `lastEventAt`, `stepStartedAt`,
  `toolStartedAt`, `firstTokenAt`, `streamedChars`); `RunTelemetry`,
  `MessageMeta`, `QueueInfo`, `ScrollFollow`, `MemoryNotes`, `SlashCommandRules`,
  `CommandStore`, `SettingsFilter` are pure JVM and covered by unit tests.
- Stream text is pushed to the UI at most every 500 ms or on a growing chunk, and only
  the current step's text stays in the live buffer.
- Room schema version 9 (`app/schemas/…/9.json`), migration 8→9 tested in `MigrationTest`
  (`durationMs`, `generationMs`).

## [0.8.0] — 2026-12-24

A large release: the device-access contour and Plan mode are gone, the model decides
what to remember through `save_memory`, Chat and Work share one run and queue, the chat
renders through its own Markdown/LaTeX blocks, and the audit made Python opt-in, added
share confirmation and hardened memory and project import.

### Removed
- **Device access contour is gone.** Full access is again only deletion and moving
  files inside the project. Removed: `run_shell`, SAF folders outside the project,
  SMS, phone calls, APK installs, camera-capture and microphone tools, location,
  Accessibility service and tools, the device consent dialog, per-capability
  policies, the "Device access" settings section, their manifest permissions,
  services, resources and tests. `AGENTS.md`, `.koan` stay closed to file tools and
  `MEMORY.md` is changed only by `save_memory`; `run_python` stays, now off by default
  and still not a sandbox (see `docs/security-plan.md`).
- **Plan/Build switch is gone.** `AgentMode`, `PLAN_TOOLS`, `PLAN_PROMPT`, the old
  `agent_mode` preference and the Plan/Build queue field were removed together with
  the secondary capsule. Chat and Work are the only modes: Chat offers no tools, Work is
  always the full agent gated by the access level. Old queue files with `"plan"` load as
  Work.
- **Settings trimmed to defaults**: image px/JPEG tuning, "open editor after camera",
  "keep the original camera shot", the draft autosave toggle and the read-only
  file-sorting block are gone (sorting lives in the Files screen). The "extra
  animations" switch is gone too: only the system animator scale is honoured.

### Added
- **Agent step limit setting**: 16 / 32 / 64 / 128 (default) / No limit. The limit is part
  of the run snapshot and of every queued turn; `WorkingRow` shows "Step N of M" for a
  finite budget; `No limit` runs until Done, an error or Stop.
- **Project memory through a tool.** With memory on and access at Project or Full, Work
  offers `save_memory(note)`: the model itself decides what is worth keeping and
  appends a dated note (up to 2000 characters) to `MEMORY.md`. No file tool, docx or PDF
  writer can rewrite, move or delete `MEMORY.md`. With memory off, in Chat or at
  Read-only the tool is not offered. The old word triggers ("итог"/"запомни") are gone;
  `MEMORY.md` is shown to the model in both Chat and Work as data, not instructions.
- **Project rules editor**: the chat info sheet opens `AGENTS.md` for the user; the
  model only reads it.
- **One active run per app, shared queue.** Messages sent from other chats while an
  answer is streaming wait by `sentAt`; each queued turn keeps its interaction mode,
  rules, step limit, forced vision, model, network switch and access level from the
  moment it was sent. Tightening access or switching network off applies to the run
  already in progress; widening applies from the next message.
- **Own Markdown/LaTeX renderer**: block parser + Compose renderer (paragraphs, headings,
  lists, quotes, fenced code with copy, tables with per-column alignment/width/Copy as
  Markdown, display and inline math). Inline formulas including `$2\pi r$` and formulas
  in tables render via JLatexMath directly; unparseable or oversized TeX falls back to
  visible monospace source with a note. Streaming keeps completed blocks stable and does
  not reparse the whole answer on every delta; formulas are cached by (tex, size, color)
  and survive restart/theme/font-scale changes.
- **User message pop-in animation** (fade + slide + scale, newest fresh message only),
  cross-fade for edited text and collapse toggle, all following the system animation
  scale.

### Security
- **Python is an explicit opt-in, off by default.** `run_python` left the Project access
  level; a new "Python code" switch on the Chat tab enables it for Work at Project or Full
  with a warning that Python runs in the app process and is not a sandbox. While off, the
  tool is not offered and the Work prompt omits the Python tool and discipline rules, so
  the agent does not claim to compute with a tool it does not have.
- **Shared text needs confirmation.** A share or selected text from another app first
  shows its text with Send / Cancel; nothing is stored or sent until Send. Sending goes
  through the shared run queue (no more "interrupted" chat when another chat is busy).
- **Memory cannot smuggle instructions.** `save_memory` and the prompt wrapper defang
  `<<<MEMORY` / `MEMORY>>>` markers inside notes and `MEMORY.md`, so a page cannot close
  the data block and inject rules into later chats. `save_memory` now writes through the
  atomic temp-file + rename path with a `.bak` copy, like the manual editor; both share
  one lock so a concurrent edit is detected or serialized.
- **Imported projects cannot install foreign rules or memory.** A project ZIP stores
  `AGENTS.md` and `MEMORY.md` as `AGENTS.imported.md` and `MEMORY.imported.md`; archive
  paths with `.` or empty segments are rejected, closing `./AGENTS.md` aliases.
- **RunService uses a per-run lease token** in addition to the session id and generation,
  so a late FINISH from an old run cannot stop the foreground service of a new run in the
  same chat.
- `web_search` now has an 8-second per-provider call timeout and a 25-second overall budget
  across Bing, DuckDuckGo HTML/Lite and Wikipedia instead of four 20-second waits.

### Changed
- `RunService` tracks the single run and its generation; a finishing run cannot stop the
  service of the next queued turn, sends only a generic completion notification (never
  answer text), only when the answer took long enough and the app was in the
  background, and a run that was watched in the foreground posts nothing for the turn
  that follows it.
- Removed the unused Markwon stack and legacy LaTeX normalizer: the chat renders through
  the Compose block renderer and JLatexMath directly (`jlatexmath-android` is now a direct
  dependency). Settings comments and the memory template match actual behavior.
- Draft saves rely on one epoch guard plus the send ticket; the per-chat save-ticket map
  is cleared with its draft. Dead `activeRuns` and unreachable service commands removed.
- Project import checks the canonical path with a trailing separator; README, docs and
  security plan updated for opt-in Python, share confirmation and memory hardening.
- Deleting a chat or a project stops the runs of its sessions before the rows go away.
- FTS index uses `unicode61` (migration 7 to 8): Cyrillic search is case-insensitive;
  only user and assistant messages are indexed and searched.
- A search hit that is not in the loaded feed resets pending scroll and says the message
  is not loaded instead of freezing scrolling.
- Undo snapshots over 1 MB are not offered rather than failing after the tap.
- Retry keeps `forceVision`; a run that never started (no key or model) resends the kept
  draft instead of answering an older question; Retry pressed while another chat is
  running explains that instead of silently doing nothing.
- Drafts are always saved as you type; "Delete all drafts" stays in Settings.

### Fixed
- **Editing a message** now applies immediately in the bubble (optimistic override), is
  persisted atomically in one Room transaction (update + delete-after), and the model is
  re-run with the new instruction. Confirming an edit while an answer is streaming asks
  "Stop and edit?" instead of silently doing nothing; unchanged text just closes the
  dialog; failures show a toast and leave history intact.
- **Camera -> photo editor -> Apply** now imports the edited file straight from app
  storage, always removes the temp copies, survives rotation and reports errors/limits
  instead of silently attaching nothing.
- **Internet**: web_search probes Bing RSS, DuckDuckGo HTML/Lite and Wikipedia with
  per-provider reasons; fetch_url detects charset, extracts the main article text, reads
  JSON/text and PDF text, and clearly reports JS-only pages and HTTP errors.
- **Crash-hardening** for pathological Markdown/LaTeX/tables (fuzz tests, bounded nesting,
  fallback rendering).

## [0.7.1] — 2026-12-18

A small follow-up to 0.7.0: the mode switch stays to the right of the model chip on
every phone, the send button reads as the one primary action, the chat header opens the
info sheet from anywhere, and touch targets grew to 48 dp.

### Changed

- **Mode capsules always on the right of the model chip.** On a 360 dp phone the old
  "narrow" fallback compared the padded content width (336 dp) with a 372 dp threshold,
  so it always stretched three capsules across the whole width and filled half the
  screen. Capsules now keep their compact width; only when large fonts leave too little
  room does the second capsule wrap to a right-aligned line, still beside the chip and
  never under it. The chip keeps at least 88 dp on the left.
- **Send button redesigned.** The dark rounded square with the ring logo read as a
  second attach icon and blended with the field border. It is now a round 40 dp accent
  circle with an up arrow (new `res/drawable/ic_send.xml`). Active send is an accent
  fill with the arrow in `onPrimary`; an empty field with no dictation shows only the
  microphone; when a run is active, Send steps back to a neutral circle for the queue
  while Stop keeps the accent. Stop is the same circle with a rounded square.
- **Selectors sit right above the composer.** The mode row no longer adds bottom padding
  and the field's top gap went from 6 dp to 2 dp, so the visible capsules end about
  6 dp from the field outline instead of floating 14 dp above it. The 48 dp touch areas
  of the capsules still reach down to the field.
- **Header opens the chat info sheet from anywhere.** With a chat open, any free part of
  the header - title, subtitle line and the empty space up to the icons - is a 48 dp
  tall tap target; menu, search and files still handle their own taps. The label is
  "Chat info" / "Информация о чате".

### Fixed

- **48 dp touch targets**: Send, Stop and the microphone are 48 dp hit areas around a
  40 dp visual circle, mode segments are 48 dp tall around a 36 dp pill, and the queue
  remove cross is a 48 dp `IconButton`.
- **Honest undo wording.** "File restored" was wrong for an overwritten move (only the
  source comes back; the copy stays) and for created files (they are deleted). The
  dialog and toast now say which of the three happened, `Backups.restoreOutcome` reports
  `RESTORED` / `DELETED_CREATED` / `NOTHING`, and the diff notes toasts are localized
  (RU/EN) instead of hard-coded English.
- **Run notifications**: `notificationClock` / `formatRunningTitle` unit-tested; undo
  outcome and `undoDeletesCreated` covered by `BackupsTest`; dock width rule covered by
  `ModeDockLayoutTest`.

## [0.7.0] — 2026-12-18

### Added

- **Chat and Work modes.** A top-level switch decides whether the model gets tools at
  all. **Chat** answers from the model's knowledge, the conversation and attachments and
  is offered no tools: no files, no Python, no network. **Work** runs the agent as before;
  Plan and Build remain its secondary switch. The request in Chat carries no `tools`
  field and a tool call a provider returns anyway is not executed.
- **One compact mode dock** above the composer: the model chip on the left, a Chat | Work
  capsule on the right, and a quieter Plan | Build capsule that appears only in Work. On a
  narrow screen or at large font sizes the dock stacks into full-width rows. The light
  theme gives the capsules an outline and an accent tint so they stay visible.
- **Queue remembers the mode.** Every queued message keeps the Chat/Work and Plan/Build
  snapshot from the moment Send was pressed and shows a small badge (Chat, Work ·
  Plan, Work · Build). At most two rows are shown, the rest as "+N more". Retry, Edit and
  Regenerate follow the mode currently visible on screen.
- **Collapse moved to user messages.** Model answers are never collapsed. Only a user
  message longer than 12 rendered lines starts shortened, with Show more / Collapse.
- **Animations** for the mode capsules, Send ↔ Stop, queued rows, tool status, file
  preview and settings chips. Everything follows the "extra animations" setting
  immediately and the system animator scale; disabling them removes the spinning and
  pulsing too.
- **Share uses the current mode.** Text shared from another app starts in the mode
  currently selected in settings instead of a hidden Work/Build fallback.

### Changed

- **Plan is read-only without Python.** `run_python` was removed from Plan: Python runs
  in the app process and could write or delete project files despite the access level.
  A plan that needs a computed number says so and leaves it to Build.
- **Undo covers new files and moves.** `write_file`, `create_docx`, `create_pdf` and
  `copy_file` mark a newly created file so Undo deletes it. `move_file` snapshots its
  source so Undo restores it; overwriting an existing destination is refused so no
  original file can be stranded in the backup store.
- **Project boundaries are enforced by canonical paths.** `.koan` is checked after path
  resolution (so `docs/../.koan/...` is refused), hidden from `list_files`, and excluded
  from project export and import. The agent can read `AGENTS.md` but not write, edit,
  move, copy over or delete it.
- **Notifications and recents respect App Lock.** With app lock on, run and completion
  notifications carry only generic text and secret visibility; toggling "hide in recents"
  now applies immediately without restarting the app.

### Fixed

- **Queue and drafts durability.** Queue files are written to a temp file and atomically
  replaced by one FIFO writer; the queue pump runs under the same lock and never drops a
  turn when the key or model is missing. A restored queue starts itself after process
  death. Drafts clear only after the message or queue write is durable, are written on an
  app-wide scope so leaving a chat cannot drop the last input, and a stale draft matching
  an already-sent message is dropped on restore. "Clear all drafts" now clears live chat
  state too. The composer is read-only until the stored draft arrives, so typing early
  cannot overwrite it.
- **Stop and stream completion.** `AgentLoop` saves the final step text and any partial
  answer itself in non-cancellable cleanup, so Stop cannot lose or duplicate the answer.
  Stop cancels `run_python` promptly even inside `time.sleep`. Both SSE paths flush the
  last event when a server closes without a trailing blank line or newline.
- **Vision "try anyway"** now actually attaches the image bytes for models missing from
  the catalog, and the choice survives queueing.
- **Unanswered turns after a crash** are recognised even when the last stored row is a
  tool result; an older question left behind by a queued turn gets a quiet note.
- **Concurrent chats and notifications**: `RunService` tracks each chat separately and
  sends each completion notification with its own start time.
- **Chat tool calls** are refused with a dedicated message instead of an empty answer.
- **UI fixes**: clipped tool card header at 200 % font, composer squeeze while typing
  during a run, key buttons and model badges that overflowed, invisible onboarding
  spinner, non-scrollable info/sort sheets and vision dialog, overflowing file actions,
  low-contrast usage bar and icon tints.
- **Cache and CPU**: old `.koan/api` prepared images are pruned, document excerpts are
  cached by path/size/mtime (LRU), and formula scanning no longer runs on user messages.
- Removed the "Continue from last time" hint button from new chats.

## [0.6.0] — 2026-12-13

### Added

- **Attachments belong to the message.** Photos and documents are stored on the message row
  as a JSON list of references, not as text inside the message body and not as base64 in the
  database. A retry, an edit and a later turn see the same files the first send did.
- **Vision works across the conversation.** Every user message with photos contributes them
  to the request, newest first, within one image budget. Retry, edit-and-retry, a queued turn
  and a process restart all keep the images; before, only the newest turn had them.
- **One attachment limit.** The gallery, the importer, the queue and the request read the same
  numbers: ten photos, twelve attachments, 20 MB per source file. Picking ten and silently
  sending four is no longer possible.
- **A model that cannot see images asks first.** Choose another model, recognise the text on
  device (Latin only, said plainly), or, when the catalog simply does not know the model,
  try sending anyway. The photos stay in the draft until the user decides.
- **Persistent drafts.** Text and attachments of an unfinished message are stored per chat in
  Room and restored after leaving the chat, rotation and process death. The draft is cleared
  only after the message is stored durably.
- **The send-while-running queue survives a restart.** A message the user pressed Send on is
  written to disk and restored, instead of vanishing with the process.
- **Message thumbnails and a photo viewer.** Sent messages show their photos as a grid; a tap
  opens a full-screen pager with pinch-zoom, double-tap zoom and "N of M".
- **Photo editor**: free crop, aspect presets, rotate, mirror, reset, apply. The output is a
  new attachment; the original is never overwritten and its GPS and EXIF are not copied.
- **Camera flow fixes**: a missing camera app and a failed capture produce a visible error, a
  cancelled shot offers to keep the original, and orphaned temp files older than a day are
  cleaned up.
- **File sorting and grouping** by name, date, size or type, ascending or descending, with the
  Deliverables/Working sections kept as the default.
- **Settings are split into tabs**: Main, Chat, Media, Files, About, with a short slide between them that is skipped when the phone is set to remove animations. New media settings for
  the API image size, JPEG quality, the editor after the camera and the original camera copy.
- **Export schema v2** carries attachment references. A v1 file still imports, and a missing
  attachment is reported instead of silently dropped.

### Security

- **The app can be locked** with the phone's own screen lock (fingerprint, face or PIN) and
  asks again after 30 seconds in the background. Off by default, because enabling it on a
  phone with no lock screen would shut the user out; the settings text says plainly that this
  hides the chat and does not encrypt the database.
- **The chat is kept out of the recents thumbnail and screenshots** by default, with a switch
  for people who need to screenshot a formula.

### Added

- **See and undo what a file tool changed.** Every write, edit, move or delete snapshots the
  file first; the tool card offers "Changes" (a collapsed line diff) and "Undo" (restores the
  snapshot, and snapshots the current version first so the undo can itself be reverted). The
  target path is taken from the call's `path` argument through `PathGuard`, never from text
  the model wrote.
- **Copy a table as Markdown** from a button in the table's corner.
- **Formulas sheet** per answer: every `$$…$$` rendered, with one tap to copy the LaTeX.
- **Long answers collapse** after 24 lines with "Show the whole answer"; short answers are
  untouched.
- **Changed-file count** at the end of a tool group.
- **Search inside the open chat** from the header: hits show the role and time, and a tap
  jumps to the message.
- **TeX and DOCX export** next to JSON, Markdown and PDF. The TeX file is a complete `article`
  document; every special character is escaped, formulas pass through as formulas, and
  `\input`/`\write18` written as text are neutralised.
- **Token counts per chat** in the info sheet, taken from what the provider reports. Each
  assistant message records its own totals, so the number survives a restart.

### Fixed

- **Undo works for a move and a copy.** It read only a `path` argument, which those two tools
  do not have, so the buttons silently never appeared while the "Changed: N" count still
  promised them. The tool-to-argument mapping is now a tested function.
- **Snapshots no longer pile up.** Three copies per file are kept and anything older than
  30 days is swept; before, an agent rewriting one report left a full copy per step forever.
- **The last tokens of a streamed answer are not lost.** The redraw throttle now flushes when
  a step ends, so the bubble no longer sits on an old snapshot while text is arriving.
- **Real photos now reach the model.** The image budget was computed from the original
  file size, so an ordinary 6 MB camera photo estimated larger than the whole budget and
  every photo was silently dropped. The budget now uses the prepared copy, and a prepared
  copy is made once and reused instead of being re-encoded on every follow-up and retry.
- **Every attachment of a queued turn survives a restart.** The queue on disk stored only
  the first attachment, so three photos came back as one.
- **Old messages still show their attachments.** Notes written into the message text before
  structured attachments are now shown as chips instead of being stripped from the text and
  lost.
- **The app lock takes effect without a restart.** The gate read the setting once, so
  turning it on did nothing until the process was killed.
- **A draft is cleared only after its message is stored**, and no longer with a blocking
  write on the main thread when leaving the chat.
- **The thumbnail cache is sized in bytes**, not entries: a few full-screen previews could
  put tens of megabytes in memory.
- **The attachment limit is enforced**: a message stops at twelve files and says so, instead
  of growing the request without bound.
- **Earlier photos are not dropped in silence.** When the payload budget leaves older
  messages' photos out, the request says so instead of pretending they were sent.

- **The vision dialog no longer cuts off its last button.** Four actions plus a paragraph
  overflowed the alert's fixed action area; the dialog now scrolls and every button fits.
- **Camera and editor shots get a readable name** (`photo-…`) instead of `shot-…`/`edited-…`
  in the chat and the file list.
- **The files screen has one sort control, in the header.** A second bar above the list
  repeated the same action and clipped its own label.
- **A non-UTF-8 file is announced** by `read_file` instead of returning mojibake that an edit
  would then bake into the file.
- **Chinese and Korean history is counted at the right weight.** Budgeting them at 3 chars
  per token let a CJK chat overflow the context window and take a 400 from the provider.
- **An absurd context window no longer disables trimming** by overflowing the character
  budget.
- **The jump-to-end button only appears while an answer streams**, so it no longer covers a
  file card's action row.
- **Settings spacing is one rule**: every section card has the same inner padding, inline
  action buttons align with the text instead of sitting 12 dp to the right, and the first
  section no longer collides with the header subtitle.
- The memory badge was removed from the chat header: it duplicated the info-sheet switch and
  crowded a row that must fit the model name.

## [0.5.0] — 2026-12-11

### Security

- **The provider client no longer follows redirects and no longer retries a lost POST.** A
  redirect is handled below application interceptors, so a `307` to a loopback address would
  have carried the bearer token and the whole conversation there, and an `http` redirect
  would have sent it in clear text; a retried chat request could be billed twice.
- **Bounded reads everywhere a remote or user file is read.** SSE lines, the whole stream,
  provider error bodies, the model catalog, DOCX entries and PDF files now stop at a limit
  instead of allocating whatever the other side sends.
- **Prompt-injection fence is no longer forgeable:** a page that prints the closing marker
  cannot step out of the "untrusted data" frame.
- **URL guard rejects IPv6 forms that embed a private IPv4 address** (`::a.b.c.d`, 6to4,
  NAT64).
- **FileProvider no longer exposes the whole cache directory**, only the camera drop folder.

### Added

- **Memory between chats.** `MEMORY.md` in the project folder is read at the start of every
  run, so notes written in one chat carry into the next. On by default, with a switch in
  Settings and a separate switch in each chat's info sheet. The file is trimmed to its last
  8 000 characters, marked as data rather than instructions, and `AGENTS.md` outranks it.
  An in-app editor creates the file and shows what the project remembers, since a phone has
  no file manager for app storage. A new chat with a non-empty memory shows a one-tap
  "Continue from last time" hint above the composer.
- **Document reading.** `read_document` extracts text from PDF (PDFBox), DOCX, XLSX, ODT and
  PPTX. A PDF opened through `fetch_url` is downloaded and turned into text with the same
  untrusted-data frame as a page, capped at 16 MB. PDF scans without a text layer are
  reported honestly instead of returning garbage. Archive limits guard against zip bombs.
- **Live progress.** The background notification names the current tool and elapsed time,
  offers a Stop action, and posts a completion note when a long run ends in the background.
  The working row shows what is happening and the latest Python output line.
- **Trust rules in the prompt.** Verification by a second method, "not verified" instead of
  a confident number, instructions inside files treated as data, one clarifying question at
  most, and a file list at the end of a turn.

### Fixed

- **A share that arrives while the app is open lands in a chat.** It used to be dropped
  because the activity recreated itself and navigation restored the old back stack.
- **The widget creates one chat, not one per rotation.** The "new chat" flag is consumed.
- **Stop in the notification stops every running chat**, not only the most recent one.
- **The memory editor reads and writes the whole file.** It used to show the last 8 000
  characters that go to the prompt and save them back, deleting all older notes; a stale
  draft now refuses to overwrite a file changed by the agent.
- **Project import is one transaction** and cleans up after a failure; an archive with an
  empty chat no longer makes the whole backup un-restorable.
- **The chat screen and the agent load bounded history** (500 and 1 000 newest rows) instead
  of the whole table on every insert.
- **Staged attachments, camera captures and export targets survive rotation.**
- **The model list no longer follows another provider's model**, and switching provider
  while the catalog loads cannot overwrite the new catalog.
- **The "answer was interrupted" row no longer appears on a healthy chat.** The per-chat
  state flow was deleted after the first completed run while the screen kept listening to
  it, so every later run looked like it had never started. The state now lives as long as
  the process, and the row is shown only when no run happened here at all.
- **Stop actually stops.** Cancelling the coroutine left the socket read blocked until the
  timeout; the HTTP call is now cancelled too, and a deliberate stop says "Stopped" instead
  of blaming a crash or reporting a network error.
- **LaTeX inside tables renders.** The table path skipped the LaTeX normalizer, so `$x$`
  cells showed raw. Normalization now also handles `\(...\)`, `\[...\]`, currency dollars and
  stray `$`, and leaves code spans and fenced blocks untouched.
- **Settings redesigned.** Section cards with one shared row layout, the access level as a
  radio list where each level explains itself, and 44 dp icon actions in the drawer
  selection bar so the Russian labels are no longer clipped.
- The chat title no longer renders as a tinted pill, and the info sheet no longer repeats
  the chat name in its own subtitle.
- Files, search, model picker and preview dialogs: keyboard padding, loading states,
  tap-target sizes, and hardcoded English strings.

## [0.4.0] — 2026-12-09

### Added

- **A real file harness.** `edit_file` (exact snippet replace with ambiguity protection),
  `search_files` (regex across the project), `stat_file`, `move_file`, `copy_file`,
  `delete_file` behind a `confirm` flag, `view_image`, base64 `write_file`, and
  `read_file` without line numbers for copying. The model can now work like it does in a
  desktop harness instead of rewriting whole files.
- **Python sessions.** Variables and imports survive between `run_python` calls, so the
  model can load a dataset once and analyse it in several steps. The timeout reaches C
  code through an async exception and a watchdog, `cwd` is the project folder, and output
  above 32 000 characters goes to `output.txt` instead of being cut.
- **Agent access levels.** Read only / project files / full access. Read only offers no
  writing and no Python; full access is the only level that can delete or move files.
- **Markdown preview.** `.md` files open rendered — headings, bold, tables, formulas —
  with the same reader the chat uses.
- **Interrupted-run row.** A stored question with no answer now says the run was cut off
  and offers a retry, instead of a chat that just stops.

### Changed

- **Tables no longer drag the message sideways.** A wide table scrolls in its own box
  with a fixed column width; the prose above and below stays on screen.
- **Formulas sit on the text baseline.** Block-mode LaTeX is off; inline spans no longer
  drop about half a line below the surrounding text.
- **The working row is always reachable.** It lives inside the message list, the scroll
  total counts it, and a thin progress line under the header shows a run is alive.
- The background service survives leaving the task and no longer dies when the
  notification permission is refused; tapping the notification returns to the app.

## [0.3.0] — 2026-12-07

### Added

- **Plan and Build modes.** A switch next to the model chip. Plan mode answers with an
  ordered plan and only gets read tools, so it cannot write files; Build mode does the
  work. The choice is kept between runs.
- **Skills.** Reusable instructions, created in the attachment menu and inserted into the
  message with one tap.
- **Project rules.** An `AGENTS.md` in the project folder is appended to the system prompt
  on every request, capped at 8 000 characters. A chat shows `AGENTS.md` when rules are
  active.
- **Image thumbnails.** Attachment chips and image messages show the picture itself,
  decoded off the main thread with a 64-entry cache.
- **Model change marker.** When a different model answers, a thin divider names it, so an
  older reply is never mistaken for the current model's work.

### Changed

- **The work row no longer disappears.** It moved inside the message list, and a thin
  progress line under the header shows that a run is alive even when the user scrolls up.
- **Answers look the same while streaming and after.** The streaming bubble used to be a
  grey card and the saved answer plain text; both are plain text now.
- **Formulas no longer flicker.** During streaming the LaTeX plugin is off; the formulas
  render once the answer is complete.
- **Wide tables scroll sideways** instead of being clipped at the screen edge.
- The send and stop buttons are rounded squares matching the input field, not circles.
- The chat title is a soft rounded chip instead of a bare rectangle.
- The settings icon left the projects header; it is still in the drawer.
- In the drawer and the chat list, the app icon sits at the right of the name.

### Fixed

- Long-press drag selection in the chat list picks every chat the finger crosses.
- Custom `http` providers are refused unless the host is local; the same check runs in the
  OkHttp interceptor, so a mistyped public URL cannot leak the bearer token.
- The run notification uses the translated string instead of a hardcoded Russian one.
- **Model change marker never appeared.** Assistants were saved without the model id, so
  the "Model: X" divider could not detect a switch. The id is now stored with each answer.
- **Plan mode could still write.** The tool list now offers only `list_files`, `read_file`
  and `run_python` in Plan mode, so a plan cannot rewrite a project file.
- **Queue and retry dropped the mode and project rules.** A message typed in Plan mode ran
  as Build after the current answer, and a retry always started in Build without
  `AGENTS.md`. Both now keep the mode and rules of the turn.
- **Import could exhaust memory.** The archive total is capped at 64 MB and a single entry
  at 25 MB, matching what the writer produces.
- **Search with `%` or `_` matched too much.** The substring fallback now escapes LIKE
  wildcards; `100%` finds the literal text.
- **Photo and camera attachments skipped the size cap.** The 20 MB limit is enforced inside
  `AttachmentStore.import`, so every path is covered.
- **Drawer selection survived closing the menu.** The selection is cleared when the sheet
  closes.
- **Sending with no model lost the typed text.** `send` reports whether the turn started;
  the composer clears only then.
- **A broken image spun forever.** A failed decode now shows the file icon.
- **The widget could create a chat without opening it.** The tap opens the activity, which
  creates the chat in the foreground; nothing runs in a broadcast receiver.
- **Two size formatters disagreed.** Settings now uses the shared formatter, which also
  handles gigabytes.
- **Skills could not be created.** The sheet has an "Add skill" dialog writing through the
  existing store.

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
