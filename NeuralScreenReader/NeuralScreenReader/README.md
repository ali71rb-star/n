# Neural TTS by A Brothers

An Android **Text-to-Speech engine** (Settings > Text-to-speech output) with neural voices (sherpa-onnx).
Urdu voice is INSIDE the APK (so the APK stays under 100 MB and can be committed to GitHub); English, Hindi and Arabic voices are downloaded (fast: 8 parallel connections). Android 8 to 17.

English default voice: Sara (Kokoro, 330 MB, downloaded on first launch; Amy speaks until then).
Inside the APK: Urdu Fasih. Downloads: Hindi Priyamvada, Pratham, Rohan; Arabic Kareem.
Downloads (exact size and pack contents are shown before and during the download): English pack Sara, Bella, Nicole, Sky, Adam, Michael, Emma, George (Kokoro); Amy; Ryan; Hindi Pratham, Rohan.
If English is requested while Sara is missing, the engine starts downloading it by itself (internet needed).

## Where is the APK?
With only the Urdu voice inside it should be about 85-95 MB, under GitHub's 100 MB file limit. If it is bigger, The workflow therefore puts it on the
repository's **Releases** page (file `Neural-TTS.apk`) and also as an Actions artifact. Any other workflow that
commits the APK into the repo will fail with "exceeds GitHub's file size limit" - ignore it or turn it off.

## Important for GitHub
The workflow file must be at the repository ROOT: `.github/workflows/build-apk.yml` (not inside a sub-folder),
otherwise GitHub ignores it and the Release step never runs.

## Build on GitHub
Upload ALL files (including `.github` and `signing`) to the repository root, run Actions > Build APK, download
the artifact. The build downloads the voices and sherpa-onnx itself, so it needs internet and takes a few minutes.
The APK is large (about 300 MB) because the voices are inside it.

## Use
1. Install, open the app: Select Language, Select Voices (Play sample), Play.
2. Android Settings > Text-to-speech output > Preferred engine > Neural TTS by A Brothers.

## Not included on purpose
Microsoft Sara/Uzma/Asad/Zo/Zariyah and Code Factory Eloquence are proprietary and not bundled or imitated.
