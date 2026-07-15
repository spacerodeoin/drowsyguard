package com.example.drowsyguard.ml

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import org.tensorflow.lite.Interpreter
import org.tensorflow.lite.gpu.CompatibilityList
import org.tensorflow.lite.gpu.GpuDelegate
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel

/**
 * Wraps a TensorFlow Lite eye open/closed classifier.
 *
 * The model (`assets/eye_state.tflite`) takes a small square eye crop and outputs the
 * probability the eye is closed. This class handles the full TFLite lifecycle that this
 * demo is meant to illustrate:
 *
 *  - loading a memory-mapped `.tflite` model from assets,
 *  - selecting the fastest available accelerator (GPU delegate → CPU multithread),
 *  - reading the model's input geometry to preprocess bitmaps correctly,
 *  - running inference and interpreting either a 1-logit (sigmoid) or 2-logit (softmax) head.
 *
 * If the model asset is missing (the repo ships without a binary model), [create] returns
 * `null` and callers fall back to ML Kit's eye-open probability — so the app still runs.
 */
class EyeStateClassifier private constructor(
    private val interpreter: Interpreter,
    private val gpuDelegate: GpuDelegate?,
    private val inputWidth: Int,
    private val inputHeight: Int,
    private val inputChannels: Int,
    private val outputSize: Int,
) {
    private val inputBuffer: ByteBuffer =
        ByteBuffer.allocateDirect(inputWidth * inputHeight * inputChannels * FLOAT_BYTES)
            .order(ByteOrder.nativeOrder())

    private val pixels = IntArray(inputWidth * inputHeight)

    /** @return probability in [0,1] that the eye in [eyeCrop] is closed. */
    fun classifyClosedProbability(eyeCrop: Bitmap): Float {
        val resized = Bitmap.createScaledBitmap(eyeCrop, inputWidth, inputHeight, true)
        writePixelsTo(resized, inputBuffer)
        if (resized !== eyeCrop) resized.recycle()

        val output = Array(1) { FloatArray(outputSize) }
        interpreter.run(inputBuffer, output)

        return when (outputSize) {
            // Single sigmoid logit: value is P(open) by MRL-Eye convention → invert.
            1 -> (1f - output[0][0]).coerceIn(0f, 1f)
            // Two-logit softmax: index CLOSED_INDEX is P(closed).
            else -> output[0][CLOSED_INDEX].coerceIn(0f, 1f)
        }
    }

    private fun writePixelsTo(bitmap: Bitmap, buffer: ByteBuffer) {
        buffer.rewind()
        bitmap.getPixels(pixels, 0, inputWidth, 0, 0, inputWidth, inputHeight)
        for (pixel in pixels) {
            val r = (pixel shr 16 and 0xFF)
            val g = (pixel shr 8 and 0xFF)
            val b = (pixel and 0xFF)
            if (inputChannels == 1) {
                // Luminance, normalized to [0,1].
                val gray = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
                buffer.putFloat(gray)
            } else {
                buffer.putFloat(r / 255f)
                buffer.putFloat(g / 255f)
                buffer.putFloat(b / 255f)
            }
        }
    }

    fun close() {
        interpreter.close()
        gpuDelegate?.close()
    }

    companion object {
        private const val TAG = "EyeStateClassifier"
        private const val MODEL_ASSET = "eye_state.tflite"
        private const val FLOAT_BYTES = 4
        private const val CLOSED_INDEX = 0

        /**
         * @return a ready classifier, or `null` if the model asset is absent or fails to load
         * (callers should fall back to the ML Kit eye-open signal).
         */
        fun create(context: Context): EyeStateClassifier? {
            val model = loadModelOrNull(context) ?: run {
                Log.w(TAG, "$MODEL_ASSET not found in assets; using ML Kit fallback.")
                return null
            }

            var gpuDelegate: GpuDelegate? = null
            val options = Interpreter.Options().apply {
                if (CompatibilityList().isDelegateSupportedOnThisDevice) {
                    gpuDelegate = GpuDelegate()
                    addDelegate(gpuDelegate)
                    Log.i(TAG, "Using GPU delegate.")
                } else {
                    numThreads = Runtime.getRuntime().availableProcessors().coerceAtMost(4)
                    Log.i(TAG, "GPU delegate unavailable; using $numThreads CPU threads.")
                }
            }

            return try {
                val interpreter = Interpreter(model, options)
                val inputShape = interpreter.getInputTensor(0).shape() // [1, H, W, C]
                val outputShape = interpreter.getOutputTensor(0).shape() // [1, N]
                EyeStateClassifier(
                    interpreter = interpreter,
                    gpuDelegate = gpuDelegate,
                    inputHeight = inputShape[1],
                    inputWidth = inputShape[2],
                    inputChannels = inputShape.getOrElse(3) { 1 },
                    outputSize = outputShape.last(),
                )
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to initialise TFLite interpreter.", t)
                gpuDelegate?.close()
                null
            }
        }

        private fun loadModelOrNull(context: Context): MappedByteBuffer? {
            return try {
                context.assets.openFd(MODEL_ASSET).use { fd ->
                    FileInputStream(fd.fileDescriptor).use { input ->
                        input.channel.map(
                            FileChannel.MapMode.READ_ONLY,
                            fd.startOffset,
                            fd.declaredLength,
                        )
                    }
                }
            } catch (t: Throwable) {
                null
            }
        }
    }
}
