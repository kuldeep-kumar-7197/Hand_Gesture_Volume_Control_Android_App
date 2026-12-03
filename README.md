# Hand Gesture Volume Control — Android extension

This is a separate native Android source module for the existing Python/Streamlit desktop project. Leave `app.py`, `Volume_Control.py`, and `myenv312` unchanged. The Android app does not connect to Streamlit or a laptop at runtime. It uses the phone's front camera, MediaPipe Tasks, and Android's media volume API.

## Versions
- Existing desktop (keep): Python 3.12, MediaPipe 0.10.14, Protobuf 4.25.9, Streamlit 1.51.0, existing working streamlit-webrtc/OpenCV/PyAutoGUI versions.
- Android: MediaPipe Tasks Vision 0.10.14, CameraX 1.4.2, Kotlin 1.9.24, AGP 8.7.3, Gradle 8.9, JDK 17, compile SDK 35, target SDK 34, minimum Android 7.0/API 24. This is a local APK example, not a Play Store release configuration. Old Android MediaPipe is intentionally pinned to match your desktop version number, though they are different APIs.

## Build on Windows
1. Install Android Studio and Android SDK Platform 35 (SDK Manager); select JDK 17 for Gradle. Use a physical Android device rather than an emulator on an 8 GB RAM computer.
2. The ZIP contains project source and wrapper properties, but not Gradle wrapper executables/JAR. Generate those using an installed Gradle 8.9 (`gradle wrapper --gradle-version 8.9` from Android_App), OR create a temporary Empty Views Activity Android Studio project and copy only `gradlew`, `gradlew.bat` and `gradle/wrapper/gradle-wrapper.jar` into Android_App. Keep this project's supplied `gradle-wrapper.properties` to select 8.9. Do not overwrite other files.
3. Open Android_App in Android Studio, sync Gradle, then choose Build > Build App Bundle(s) / APK(s) > Build APK(s) (menu wording varies). Alternatively from Android_App use ` .\gradlew.bat assembleDebug ` in PowerShell.
4. The official hand model is downloaded and verified by preBuild; internet is required for initial dependencies and the model. If the download fails, download from the URL in `app/src/main/assets/README.txt` and save it as `app/src/main/assets/hand_landmarker.task`.
5. Copy `app/build/outputs/apk/debug/app-debug.apk` to your Android phone, allow installation from the trusted file source if prompted, and open the app. No laptop or network is needed for regular app use. This controls media volume, not all audio streams.

## Test
- Tap START and grant camera permission; show one hand. Yellow=index tip (8); red=thumb tip (4); green=line.
- Distance >100: increase volume one step per 200 ms at most; <40: decrease. Middle distance: hold. No hand: no action. Stop or leave app: camera and gesture control stop.
- The distance is scaled to a 640-pixel reference long edge, so it is not necessarily identical to the webcam's raw pixels. Change `100f` and `40f` in PhoneVolumeControl.kt if necessary. Actual repeat speed depends on camera and inference performance. The camera uses a processed ImageView rather than Streamlit or OpenCV on Android.
- If an Android device has fixed volume or volume restrictions, it may not respond. Native Android app controls its own phone, not other devices.

## Verification status
The project was generated and inspected as source. Android SDK/Gradle and a physical device were not available in this environment; no APK was compiled or device-tested. The binary model is not bundled in the ZIP and is downloaded during build. Older MediaPipe native binaries may have device/ABI limitations; test on a real Android device. Do not change the Python environment to fix Android build errors.

References: https://developers.google.com/edge/mediapipe/solutions/vision/hand_landmarker ; https://developer.android.com/media/camera/camerax/analyze ; https://developer.android.com/reference/android/media/AudioManager ; https://developer.android.com/build/releases/agp-8-7-0-release-notes
