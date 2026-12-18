# SAiM Android visual-control additions

This branch keeps the existing `armeabi-v7a` Android app and adds Joyride-like capabilities using Android APIs already available to SAiM.

## Implemented in the Android app

- **Live Vision:** MediaProjection frames are sent as JPEG images to the existing Gemini Live session. The cadence is configurable from 1,000 ms to 5,000 ms in Settings (up to 1 FPS), matching the current Gemini Live video-input contract. Continuous sending can be turned off to return to change-detection mode.
- **Visual pointer:** `move_pointer` places a non-interactive cursor overlay at a normalized screen coordinate.
- **Pointer actions:** `click_pointer` supports tap, double-tap, and a long-press approximation for right-click.
- **Drag:** `drag_pointer` uses an Android Accessibility gesture from one coordinate to another.
- **Annotations:** `draw_annotation` draws a temporary arrow/line overlay; `clear_annotations` removes all marks.
- **Keyboard actions:** `press_key` supports Back, Home, Tab, Enter, Select All, Copy, Cut, and Paste. Enter/clipboard actions use the existing confirmation gate and password/financial-screen protections.
- **Quick Settings tile:** starts a SAiM voice session and can stop it; tile status follows the session.
- **Home Screen widget:** launches the SAiM voice session through MainActivity and requests microphone permission when needed.

## Deliberate ARM32 differences / limits

- This is **not** Joyride's H.264/WebRTC transport. SAiM uses its existing Gemini Live JPEG-frame channel, capped at 1 FPS to match Google's current Live API video-input guidance. A true 30 FPS H.264/WebRTC path needs a separate receiving/signaling backend; no such backend is deployed in this repository yet.
- The cursor is a visual Android overlay. Actions are delivered as touch/accessibility gestures, not as a hardware mouse device. Android right-click is approximated with long-press.
- Keyboard support is an explicit safe subset. Arbitrary key chords, Undo and Redo are not implemented in this port.
- The Quick Settings tile and widget start/stop the voice session. Screen sharing still needs the separate Android MediaProjection consent; neither shortcut bypasses that prompt.
- The app remains configured for `armeabi-v7a`; no ARM64-only native library is added.

## Safety and privacy

- Screen capture still starts only after Android's own user consent.
- Existing privacy-mode checks for password and financial screens remain active before frames are sent.
- Drag/click actions pass through SAiM's action safety assessment. Clipboard and Enter keyboard actions require confirmation.
- Annotations are local overlays and do not modify the underlying application.


## Additional user-controlled operation modes

- **Advanced editor shortcuts:** The optional SAiM Keyboard input method can send Ctrl+A/C/V/X/Z/Y, Find, Save, navigation and editing keys to the currently focused text editor. The user must enable and select the keyboard in Android settings. This is not system-wide hardware keyboard injection and not every app accepts every shortcut.
- **Persistent Voice Mode:** When enabled, a user-started voice session can continue while the screen is locked, subject to Android's foreground microphone-service and battery policies. Screen sharing is stopped on screen lock. This is not an unlimited guarantee against OS process termination.
