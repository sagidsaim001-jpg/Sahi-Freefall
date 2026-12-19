# Saji Voice (com.saji.voice, SajiVoice_19.apk): how its mic and remote button work

Found by reading its manifest and dex (own small disassembler). Nothing copied; SAiM re-implements the ideas.

1. **Mic route.** Commands use `SpeechRecognizer.createSpeechRecognizer(context)` (default recogniser, not on-device, no `EXTRA_PREFER_OFFLINE`), `ControlService.hear()`: RECOGNIZE_SPEECH, free_form, language `en-IN`, PARTIAL_RESULTS, silence-length extras. `AudioRecord` is used only in `LiveSession.microphone` (Gemini Live, opt-in with an API key). If `isRecognitionAvailable()` is false, `remoteListen` falls back to `VoiceActivity` which starts Android's `RECOGNIZE_SPEECH` window with `startActivityForResult`.
2. **Button.** Not a default-assistant chooser. `MainActivity` sets pref `learn`; the next key seen in `ControlService.onKeyEvent` is stored as `voiceKey` (D-pad up/centre, Back, Home, Enter refused). Defaults also accepted: 231 VOICE_ASSIST, 219 ASSIST, 84 SEARCH, 82 MENU. Only on TV (UI mode, DPAD source or no touchscreen). Key filtering is declared **statically**: `accessibilityFlags=0x33` includes `FLAG_REQUEST_FILTER_KEY_EVENTS` (0x20), `canRequestFilterKeyEvents=true`. `VoiceActivity` also has `ASSIST` and `VOICE_COMMAND` filters (category DEFAULT only; no VoiceInteractionService).
3. **Alive.** The AccessibilityService is itself a foreground service (`foregroundServiceType=specialUse`, `keepAlive()` notification "SAJI background"). `AutoAccess` turns the service on through `WRITE_SECURE_SETTINGS` (granted by adb). No boot receiver. HUD/orb is a window overlay shown by `showHud()`.
4. **Audio focus.** None requested for listening; it only stops its own TTS before listening. Volume/media calls exist for commands only.

## What SAiM changed because of this (build 110)
- TV hears with the speech recogniser even online (plain recogniser, no offline preference), text goes the normal request way (local router, else Gemini text). Phones unchanged.
- Key filter flag declared statically and kept on for TV.
- If the TV has no recogniser service: Android's voice window fallback; if that is missing too, the screen says "TV has no microphone for apps".
- First remote press shows a toast "Remote button mila".

Not tested on a real TV by an AI.
