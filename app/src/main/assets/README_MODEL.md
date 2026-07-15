# TFLite eye-state model

Place the trained model here as **`eye_state.tflite`**.

The app runs **without** it — `EyeStateClassifier.create()` returns `null` when the asset
is missing and the pipeline falls back to ML Kit's `eyeOpenProbability`. Drop the model in
to switch the "Model" readout in the UI from *ML Kit fallback* to *TFLite eye-state*.

## Expected tensor contract

- **Input:** `[1, H, W, C]` float32, pixels normalized to `[0,1]`.
  - `C == 1` → grayscale (luminance); `C == 3` → RGB. Both are handled automatically —
    the classifier reads `H`, `W`, `C` from the model's input tensor.
  - Typical eye-crop models use 24×24 or 32×32.
- **Output:** either
  - `[1, 1]` single sigmoid = **P(eye open)** (MRL-Eye convention — the code inverts it), or
  - `[1, 2]` softmax with index `0 = closed`, `1 = open`.

If your model uses a different convention, adjust `CLOSED_INDEX` / the inversion in
`EyeStateClassifier.kt`.

## Getting a model

- **Train:** MRL Eye Dataset (open/closed eye crops) → small Keras CNN → export with
  `tf.lite.TFLiteConverter` (int8 or float16 quantization recommended for speed).
- Or use any comparable open/closed-eye classifier exported to `.tflite`.
