# Phone test checklist: volume, settings and text entry

Status: **not yet run on a physical device.** Automated tests use a simulated Android.

Setup: install the APK over the older one (builds share one signing key),
add the Gemini API key, allow the microphone and turn on SAiM in Accessibility.

| # | Say or do | Expected |
|---|---|---|
| 1 | "Volume down", "Volume up" | Media slider moves; short confirmation |
| 2 | "Volume 50 percent", "Volume 100 percent" | Slider at half, then full |
| 3 | "Mute volume", "Unmute" | Silent, then restored |
| 4 | "Ringtone volume 30 percent", "Notification volume up" | The matching slider moves (some phones link the two) |
| 5 | Turn on Do Not Disturb, then "Ringtone mute" | Either it mutes, or "Permission required"; never a false success |
| 6 | "Open Wi-Fi settings", then Bluetooth, Display, Sound, Battery, Location, Storage, Hotspot | The right screen (Hotspot opens network settings) |
| 7 | "Open YouTube", "Open Gallery", "Open an app that is not installed" | Opens, or says it is not installed |
| 8 | "ChatGPT kholo", "ChatGPT mein likho hello how are you" | Text appears in the message box and is not sent |
| 9 | "Ab send kar do" | A confirmation appears; it sends only after yes |
| 10 | "Text clear karo", then on a form "next field" | Field empties; focus moves |
| 11 | On a login screen, ask to type a password | Refused |
| 12 | Give a multi-step request and say "ruko" | Remaining steps are cancelled |
| 13 | On Android TV, move through the app with the remote | D-pad focus works as before |
| 14 | Turn the mic on | A ring of voice bars moves around the orb |
| 15 | On TV, move between buttons with the remote | The selected button grows and pulses |
| 16 | When a confirmation appears, wait for the question, then say "confirm" or "cancel" | It acts or cancels without a tap |
| 17 | Speak one long command for about 45 seconds with short pauses | The whole command is understood; a pause over 1.5 s ends it |
| 18 | "Screenshot lo" | A screenshot appears in the gallery |
| 19 | "Yeh text copy karo", then paste somewhere | The same text is pasted |
| 20 | In a WhatsApp chat, "yeh message delete karo" | Long press, then a confirmation before deleting |
| 21 | After the app closes by itself, open Settings history | An app_closed or app_crash line gives the reason |
| 22 | Play a video, then tap or say next, previous, pause | The player responds |
| 23 | "Torch jalao", "torch band karo" | Flashlight on and off |
| 24 | "Brightness 40 percent" before and after allowing "Modify system settings" | Permission message first, then it changes |
| 25 | "5 minute ka timer lagao", "subah 7 baje alarm lagao" | The clock app has the timer and alarm |
| 26 | Use the Quick Controls on phone and TV | Each button acts; TV focus moves across rows |
| 27 | Leave the floating orb alone for 10 seconds, then touch it | It fades but stays visible, then returns |
| 28 | Open the mic and stay silent | It closes after about 45 seconds |
| 29 | On TV, press the assigned remote button | The mic opens; pressing again closes it |
| 30 | Play music on the device, then open the mic | The music pauses, and resumes when the mic closes |
| 31 | Give a command | SAiM says what it did |
| 32 | With a video playing, open the mic and give a command | The video pauses, the command is heard, and the video resumes when the mic closes |
| 33 | Say "video suno", later "video mat suno" | The video plays and is heard without any action being taken, then pauses again |

## Offline mode (phone and TV)

Before going offline: allow the microphone, turn on Accessibility, and download the Hindi and
English offline speech packs in Google's voice settings. Also install an offline text-to-speech voice.
Then turn off Wi-Fi **and** mobile data.

| # | Say or do | Expected |
|---|---|---|
| O1 | Turn the internet off with SAiM open | Within a few seconds "OFFLINE MODE" is shown |
| O2 | Press Start, then tap the floating mic (on TV, press the assigned remote button) | "Offline mode" is spoken and the mic indicator shows. If speech is unavailable, an error says why |
| O3 | "Torch jalao", "volume kam karo", "YouTube kholo", "home jao" | Each acts and SAiM says the result |
| O4 | "Time kya hua hai", "aaj ki date", "battery kitni hai", "tumhe kisne banaya" | Spoken answer, nothing else happens |
| O5 | "Aaj ka mausam batao" | "Yeh kaam main offline nahi kar sakta. Wi-Fi on karein." |
| O6 | "Subah 7 baje alarm lagao", "5 minute ka timer lagao" | The clock app has them |
| O7 | Focus a text field, say "likho hello" | The text is typed and not sent |
| O8 | With a Send button visible, say "send button dabao", then "cancel"; repeat with "confirm" | Nothing is sent after cancel |
| O9 | On a password field, say "likho abc" | Refused |
| O10 | Say "ruko" while the mic is open | The session stops |
| O11 | Turn the internet back on | "ONLINE MODE"; a question is answered by Gemini |
| O12 | Turn the internet off while the mic is open, then on again | It changes over both ways without closing the app |
| O13 | Leave the mic open offline for a minute | No repeating error or constant beeping; it closes after about 45 seconds of silence |
