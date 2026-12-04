# Instuner

Offline Android guitar and ukulele tuner built with Kotlin, Jetpack Compose, and Material 3.

## Build

Open this folder in Android Studio with an installed JDK 17 and Android SDK 35, let Gradle sync, then run:

```text
./gradlew test
./gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

The app requests only `RECORD_AUDIO`; it has no internet permission, accounts, ads, or analytics. The detector is pure Kotlin YIN with an RMS noise gate, confidence threshold, overlapping windows, median smoothing, and parabolic interpolation. Tunings are persisted with Preferences DataStore. Reference tones are synthesized at the selected note frequency and microphone capture is paused while they play.

## Note entry for custom tunings

The custom editor accepts MIDI note numbers to make octave selection explicit (for example E2 is 40, A4 is 69). It validates four through eight strings and the supported pitch range.
