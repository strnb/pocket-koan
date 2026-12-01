# Security policy

## Supported versions

Only the latest release is supported. Pre-1.0 versions receive fixes on a best-effort basis.

## Reporting a vulnerability

**Do not open a public issue for security problems.**

Use GitHub's private vulnerability reporting on the repository:

1. Go to the **Security** tab.
2. Choose **Report a vulnerability**.
3. Describe the impact, steps to reproduce, app version, Android version, and device.

If private reporting is unavailable, contact the maintainer listed in the repository profile.

We aim to acknowledge a report within 72 hours and to ship a fix for confirmed high-impact
issues within 30 days. Please allow that window before public disclosure.

## Scope

In scope:

- API key disclosure, extraction from app storage, or leakage through logs/backups.
- Path traversal outside a project folder.
- Prompt-injection paths that lead to file writes, data exfiltration, or key access.
- Unsafe handling of untrusted content (documents, web pages, model output).
- Supply-chain or release-signing issues in this repository.

Out of scope:

- Vulnerabilities in OpenCode Go, model providers, or Android itself (report upstream).
- Attacks that require a rooted device or an unlocked bootloader.
- Social engineering of the device owner.
- Denial of service by the model provider.

## Safe harbor

Good-faith research on your own device and account is welcome. Do not access other users'
data, do not run attacks against OpenCode infrastructure, and do not publish exploit details
before a fix is available.

## Design notes

The full threat model and mitigations are in [`docs/security-plan.md`](docs/security-plan.md).
