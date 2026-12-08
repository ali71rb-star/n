# Neural TTS by A Brothers

An Android **Text-to-Speech engine** (Settings > Text-to-speech output) with neural voices (sherpa-onnx).
Urdu, English, Hindi and Arabic voices are INSIDE the APK: nothing to download. Android 8 to 17.

English default voice: Sara (Kokoro, 330 MB, downloaded on first launch; Amy speaks until then).
Bundled: English Amy, Urdu Fasih, Hindi Priyamvada, Arabic Kareem (Piper voices, via sherpa-onnx).
Optional downloads: English Sara, Bella, Nicole, Sky, Adam, Michael, Emma, George (Kokoro, 330 MB), Ryan; Hindi Pratham, Rohan.

## Where is the APK?
It is about 275 MB, which GitHub refuses inside a repository (100 MB limit). The workflow therefore puts it on the
repository's **Releases** page (file `Neural-TTS.apk`) and also as an Actions artifact. Any other workflow that
commits the APK into the repo will fail with "exceeds GitHub's file size limit" - ignore it or turn it off.

## Build on GitHub
Upload ALL files (including `.github` and `signing`) to the repository root, run Actions > Build APK, download
the artifact. The build downloads the voices and sherpa-onnx itself, so it needs internet and takes a few minutes.
The APK is large (about 300 MB) because the voices are inside it.

## Use
1. Install, open the app: Select Language, Select Voices (Play sample), Play.
2. Android Settings > Text-to-speech output > Preferred engine > Neural TTS by A Brothers.

## Not included on purpose
Microsoft Sara/Uzma/Asad/Zo/Zariyah and Code Factory Eloquence are proprietary and not bundled or imitated.
