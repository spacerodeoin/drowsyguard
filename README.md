# DrowsyGuard

An Android app that detects **driver drowsiness** in real time from the front camera,
demonstrating an on-device **TensorFlow Lite** inference pipeline.

## How it works

```
Front camera (CameraX)
      │  frames (STRATEGY_KEEP_ONLY_LATEST)
      ▼
FaceAnalyzer ── ML Kit Face Detection ──► face box + eye landmarks + eye-open probability
      │  crop left/right eye regions
      ▼
EyeStateClassifier ── TensorFlow Lite ──► P(eye closed)   ← core TFLite showcase
      │                                    (falls back to ML Kit if model absent)
      ▼
DrowsinessTracker ── PERCLOS + microsleep ──► ALERT / WARNING / DROWSY
      │
      ▼
AlarmController (tone + vibration)  &  Compose overlay (boxes, PERCLOS, FPS)
```

- **ML Kit** cheaply and reliably locates the face and eyes, so the TFLite model only has
  to solve the narrow open/closed classification it excels at.
- **TensorFlow Lite** (`EyeStateClassifier`) loads a memory-mapped `.tflite`, picks a GPU
  delegate when available (CPU multithread otherwise), preprocesses eye crops, and runs
  inference. This is the piece the project is built to demonstrate.
- **`DrowsinessTracker`** converts noisy per-frame predictions into a stable signal via
  PERCLOS (proportion of eye closure over a sliding window) plus a microsleep detector
  (sustained closure). It is pure Kotlin and fully unit-tested.

## Project layout

```
app/src/main/java/com/example/drowsyguard/
├── MainActivity.kt
├── camera/CameraManager.kt          CameraX preview + analysis binding
├── ml/
│   ├── FaceAnalyzer.kt              ML Kit detection + eye crop + TFLite call
│   ├── EyeStateClassifier.kt        TensorFlow Lite interpreter
│   ├── DrowsinessTracker.kt         PERCLOS / microsleep state machine
│   └── FaceAnalysisResult.kt
├── alert/AlarmController.kt         tone + vibration
├── viewmodel/DrowsinessViewModel.kt pipeline owner + UI state
└── ui/                              Compose screens + overlay
```

## The TFLite model

The repo ships **without** a binary model so it stays text-only and runnable out of the box
(it uses the ML Kit fallback). To enable the TFLite path, add
`app/src/main/assets/eye_state.tflite` — see
[`app/src/main/assets/README_MODEL.md`](app/src/main/assets/README_MODEL.md) for the exact
input/output tensor contract and where to get/train a model.

## Build & run

Requires the Android SDK. Create `local.properties` with your SDK path (Android Studio does
this automatically on first open):

```
sdk.dir=/Users/<you>/Library/Android/sdk
```

```bash
./gradlew :app:assembleDebug          # build the APK
./gradlew :app:testDebugUnitTest      # run unit tests (DrowsinessTracker)
./gradlew :app:installDebug           # install on a connected device
```

> ⚠️ Run on a **physical device** — the front camera and TFLite GPU/NNAPI delegates are not
> available on the emulator. Verify the delegate choice in Logcat (tag `EyeStateClassifier`).

### Manual verification

1. Launch, grant camera permission — you should see the mirrored preview with a white face
   box and colored eye boxes.
2. Normal blinking → status stays **ALERT** (green).
3. Close your eyes for ~1.5 s → status escalates to **DROWSY** (red) and the alarm sounds.
4. Open your eyes → alarm stops, status returns to ALERT.

## Notes

- Fully on-device: camera frames are processed in memory; nothing leaves the device.
- Independent of any other project — simple MVVM, no shared modules.
