# Repository audit before the SAJI JARVIS upgrade

Audited commit: `cd8c395` on `main` (2026-12-17). Working tree clean.
Method: source reading and GitHub Actions history. No physical device was available.

## What the repository contains
- `src/`, `clients/`, `app/`: the desktop product (Python brain, Rust and Swift clients). It does not run on Android and is left untouched.
- `android/`: a separate native Kotlin client, 5 source files, ~970 lines. This is what becomes SAJI JARVIS.
- `.github/workflows/android-arm32.yml`: builds a debug APK. Last run on `main` succeeded (artifact ~0.8 MB).
- `CI` and `CodeQL` on `main` show "failure" because their Swift (macOS) jobs were cancelled; not related to Android.

## Working
- Keystore AES-GCM encryption of the API key.
- Accessibility service with tap, swipe, set-text (password fields refused) and Back.
- One-shot MediaProjection capture inside a foreground service.
- Plan review before execution; queued steps can be cancelled.
- Gradle build for minSdk 26 / targetSdk 35; no native libraries.

## Partial or missing
| Area | State |
|---|---|
| AI | OpenAI-style request/response over `HttpURLConnection`; no Gemini, streaming or function calling |
| Voice | System speech dialog only; no streaming audio, no spoken replies, no interruption |
| Screen | One frame per request; no live sharing; no UI-tree reading |
| Actions | No app launching, element lookup, results, or success detection; fixed 900 ms delays |
| Local commands, safety policy, confirmations for risky taps | Missing |
| Onboarding, settings, history, diagnostics | Missing |
| Tests | No Android tests |

## Defects and risks found
1. Scroll direction is inverted: "down" moves the finger down, which scrolls the content up.
2. Gestures are fire-and-forget, so failure is never reported.
3. Coordinates come from a possibly stale screenshot and are not re-checked.
4. `ScreenCaptureService` calls `startForeground(mediaProjection)` before checking consent data; on Android 14+ this throws if consent is absent.
5. `RECORD_AUDIO` and `POST_NOTIFICATIONS` are declared but never requested.
6. UI state lives in one Activity and is lost if it is recreated.
7. The workflow does not run tests or check APK architecture, and only triggers on `main`.
8. Debug builds are signed with a runner-generated key, so a new build cannot update an installed one (uninstall first).

## Android limits that shape the design
- Screen capture consent is per session and must be granted by the user each time.
- The microphone in the background needs a visible foreground service.
- Protected windows (banking, DRM, lock screen) may be black or unreadable.
- Apps cannot be launched from the background except with the enabled Accessibility service.

## Planned replacement (the one major change)
`AgentEngine.kt` (OpenAI-style HTTP adapter) is replaced by a Gemini Live WebSocket client, because the
specification requires bidirectional audio and function calling. The old client stays available on `main`.
The Accessibility service, capture service, secret store, application id and ARM32 filter are kept and extended.
The UI moves from hand-built Views to Jetpack Compose. Modules are Kotlin packages inside the one `app`
Gradle module, which keeps the build small.
