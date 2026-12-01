# Contributing

Thanks for helping. This project is Android-only and deliberately small: one process, no
local server, no analytics.

## Setup

Requirements:

- JDK 17 or newer (Android Studio's bundled JBR works).
- Android SDK with platform 36 and build-tools 35+.
- An OpenCode Go subscription and a personal API key for manual testing.

```bash
git clone https://github.com/strnb/pocket-koan.git
cd pocket-koan
cp local.properties.example local.properties   # or let Android Studio create it
./gradlew :app:assembleDebug
```

Create `local.properties` with `sdk.dir=...`, or open the project in Android Studio.

## Before a pull request

```bash
./gradlew lintDebug testDebugUnitTest assembleDebug
```

Rules:

- New non-trivial logic needs a unit test (PathGuard, parsers, tools, error mapping).
- Never commit keys, keystores, `local.properties`, APKs, or build output.
- Keep user-facing strings in `resources/values/strings.xml` and `values-ru/strings.xml`.
- Update `docs/plan.md` and `CHANGELOG.md` when behaviour changes.
- Follow Conventional Commits (`feat:`, `fix:`, `docs:`, `chore:`).

## Architecture rules

- UI depends on `AgentEvent`s, not on HTTP details.
- Every model-initiated file access goes through `PathGuard`.
- Tool output is untrusted data; never treat it as instructions.
- Secrets are read only in the network layer and never logged or persisted in Room.

## Review

Pull requests are reviewed for correctness, security, and scope. Features outside the roadmap
may be rejected even if well implemented. Open an issue first for anything large.

By contributing you agree that your contribution is licensed under the MIT License.
