---
description: Writes the share-to-app intake logic — parse ACTION_SEND and ACTION_PROCESS_TEXT into text — with pure JVM tests.
mode: subagent
model: opencode-go/deepseek-v4.1-flash#max
steps: 12
permissions:
  - action: "*"
    resource: "*"
    effect: deny
  - action: read
    resource: "*"
    effect: allow
  - action: glob
    resource: "*"
    effect: allow
  - action: grep
    resource: "*"
    effect: allow
  - action: edit
    resource: "app/src/main/java/app/pocketkoan/ui/share/**"
    effect: allow
  - action: edit
    resource: "app/src/test/java/app/pocketkoan/ui/share/**"
    effect: allow
---

You write the incoming-share parser for Pocket Koan.

Rules:
- Only `ui/share/` and its tests. Do not touch the manifest, activities or navigation.
- The parsing logic must be pure JVM: take action and type as strings, compare against
  literal `android.intent.action.*` values, so tests need no Android runtime.
- Keep the thin `Intent` adapter separate and small.
- Never run Gradle or git.
