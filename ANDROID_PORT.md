# SAHI Freefall Android port

This repository keeps the original desktop application intact and adds a separate Android client under `android/`.

## What this Android port currently implements

- Native Android app shell (Kotlin), minimum Android 8.0 / API 26.
- Initial target: ARM32 (`armeabi-v7a`) Android phones, including the Infinix Android 13 device class. The current app has no bundled native `.so` libraries, so its DEX code is architecture-neutral; actual device installation still needs testing.
- OpenAI-compatible Chat Completions connection. Configure the HTTPS API base URL, model and provider key in the app.
- Provider key encryption with Android Keystore AES-GCM. The key is not committed to this repository.
- Voice input through the Android speech-recognition activity.
- One-shot screen capture through Android MediaProjection. Android displays its system consent prompt; the app captures one frame and stops.
- Optional screen control through a user-enabled Android Accessibility Service.
- Allow-listed actions only: tap, scroll, type into the currently focused field, and Android Back.
- AI action plans are displayed first. They run only after the user presses **Review & run approved actions**.
- Stop button cancels the remaining queued actions.

## What is not yet equivalent to desktop Freefall

This is an initial native Android port, not a byte-for-byte or feature-for-feature replacement of the macOS client.

- No continuous screen streaming. The current implementation captures one frame per explicit user request.
- No background mode, pointer/keyboard hooks, desktop window accessibility tree, multi-display capture, or desktop companion overlay.
- No bundled Python brain or Rust desktop clients running on Android.
- The original stdio MCP server is not exposed as an Android MCP client in this first port.
- ChatGPT-plan / Codex CLI sign-in is not implemented. A compatible API endpoint and provider key are needed for real AI requests.
- Provider vision support is required when a screenshot is attached.
- Android blocks or limits some actions in secure, protected, or other apps. Accessibility access is controlled by Android and the user.
- Android 14+ requires system-managed MediaProjection consent and foreground-service rules. The app asks for consent each capture.

## Build

The workflow `.github/workflows/android-arm32.yml` builds an Android debug APK for the ARM32 phone target:

```text
android/app/build/outputs/apk/debug/app-debug.apk
```

Run it from GitHub Actions using **Android ARM32 APK → Run workflow**, or push a change under `android/`.

The debug build is for installation/testing. A signed release APK and device testing are separate steps.

## First run

1. Install the APK on an ARM32 Android phone.
2. Enter an HTTPS OpenAI-compatible API base URL, model name and key, then save.
3. Tap **Share screen once** and approve Android's system screen-sharing prompt when screen context is needed.
4. Tap **Voice input** or type a request, then tap **Ask AI**.
5. Review the proposed action list. Tap **Enable screen control** and enable SAHI Freefall in Android Accessibility settings before approving actions.
6. Tap **Stop actions** to cancel any remaining queued steps.

Only share screens that do not contain private information. The screenshot is sent to the API endpoint configured by the user only when the user submits the request.
