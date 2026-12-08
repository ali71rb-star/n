# Neural Screen Reader by A Brothers

Android app (Kotlin, Android 8.0 up to Android 17) that reads the text on the screen aloud in
Urdu, English, Hindi and Arabic with neural voices (sherpa-onnx) or the phone's own TTS.

## Build the APK on GitHub
1. Upload ALL files of this folder to a new GitHub repository (branch `main`), including the hidden `.github` folder and `signing`.
2. Open **Actions -> Build APK** (starts by itself on every push, or press *Run workflow*).
3. When it is green, download the artifact **Neural-Screen-Reader-APK**, unzip, install `app-release.apk`.
   In the run log, the step "Check voice download links" shows which voice links work (200 = good).

## Use
1. Install, open the app. Settings screen order: TTS -> Select Language -> Select Voices -> Play -> Speed -> Pitch -> Volume -> Punctuation -> Read emoji -> Numbers Voice.
2. Select Language: tick Urdu / English / Hindi / Arabic, press Save.
3. Select Voices: pick a language, pick a voice, Save. Neural voices download once (about 65-115 MB); until then the phone's own TTS is used.
4. Android Settings -> Accessibility -> this app -> turn on. (Android 13+ sideloaded apps: App info -> three dots -> "Allow restricted settings" first.)
5. If TalkBack/Jieshuo is also on, both will speak. Turn one of them off, or untick "Read screen text".

## Notes
- sherpa-onnx version is set at the top of `.github/workflows/build-apk.yml` (`SHERPA_VERSION`).
- Only `SherpaLoader.kt` touches the sherpa-onnx API; if a newer version renames something, fix that one file.
- Voice list: `Voices.kt`. MMS voices (Urdu/Hindi/Arabic MMS) are CC-BY-NC 4.0 (non-commercial).
