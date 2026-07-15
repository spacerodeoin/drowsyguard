package com.example.drowsyguard.ml

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.RectF
import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.face.FaceLandmark

/**
 * CameraX [ImageAnalysis.Analyzer] that:
 *  1. runs ML Kit face detection to locate the face and both eyes,
 *  2. crops each eye region and asks the TFLite [EyeStateClassifier] whether it is closed,
 *  3. falls back to ML Kit's own eye-open probability when the model is unavailable,
 *  4. emits a [FaceAnalysisResult] via [onResult].
 *
 * Results are delivered on the analyzer's executor thread; the consumer is expected to
 * hop to the appropriate thread if needed.
 */
class FaceAnalyzer(
    private val classifier: EyeStateClassifier?,
    private val onResult: (FaceAnalysisResult) -> Unit,
) : ImageAnalysis.Analyzer {

    private val detector = FaceDetection.getClient(
        FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
            .build(),
    )

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(imageProxy: ImageProxy) {
        val mediaImage = imageProxy.image
        if (mediaImage == null) {
            imageProxy.close()
            return
        }
        val rotation = imageProxy.imageInfo.rotationDegrees
        val upright = uprightDimensions(mediaImage.width, mediaImage.height, rotation)
        val inputImage = InputImage.fromMediaImage(mediaImage, rotation)

        detector.process(inputImage)
            .addOnSuccessListener { faces ->
                val result = faces.firstOrNull()
                    ?.let { face -> buildResult(face, imageProxy, rotation, upright) }
                    ?: FaceAnalysisResult.noFace(upright.first, upright.second)
                onResult(result)
            }
            .addOnFailureListener {
                onResult(FaceAnalysisResult.noFace(upright.first, upright.second))
            }
            .addOnCompleteListener { imageProxy.close() }
    }

    private fun buildResult(
        face: Face,
        imageProxy: ImageProxy,
        rotation: Int,
        upright: Pair<Int, Int>,
    ): FaceAnalysisResult {
        val faceBounds = RectF(face.boundingBox)
        val leftEyeBox = eyeBoxAround(face, FaceLandmark.LEFT_EYE, faceBounds)
        val rightEyeBox = eyeBoxAround(face, FaceLandmark.RIGHT_EYE, faceBounds)

        // Try the TFLite model on cropped eyes; fall back to ML Kit classification.
        val tfliteClosed = classifier?.let { model ->
            val upBitmap = runCatching { imageProxy.toUprightBitmap(rotation) }.getOrNull()
            if (upBitmap == null) {
                null
            } else {
                val probs = listOfNotNull(
                    crop(upBitmap, leftEyeBox)?.let(model::classifyClosedProbability),
                    crop(upBitmap, rightEyeBox)?.let(model::classifyClosedProbability),
                )
                upBitmap.recycle()
                probs.average().takeUnless { probs.isEmpty() }?.toFloat()
            }
        }

        val closedProbability = tfliteClosed ?: mlKitClosedProbability(face)

        return FaceAnalysisResult(
            faceBounds = faceBounds,
            leftEyeBox = leftEyeBox,
            rightEyeBox = rightEyeBox,
            closedProbability = closedProbability,
            faceDetected = true,
            usedTfliteModel = tfliteClosed != null,
            sourceWidth = upright.first,
            sourceHeight = upright.second,
        )
    }

    /** ML Kit reports P(open) per eye; average both and invert to P(closed). */
    private fun mlKitClosedProbability(face: Face): Float {
        val left = face.leftEyeOpenProbability
        val right = face.rightEyeOpenProbability
        val open = listOfNotNull(left, right).average().takeUnless { it.isNaN() } ?: 1.0
        return (1.0 - open).toFloat().coerceIn(0f, 1f)
    }

    private fun eyeBoxAround(face: Face, landmarkId: Int, faceBounds: RectF): RectF? {
        val center = face.getLandmark(landmarkId)?.position ?: return null
        val half = faceBounds.width() * EYE_BOX_FRACTION / 2f
        return RectF(center.x - half, center.y - half, center.x + half, center.y + half)
    }

    private fun crop(bitmap: Bitmap, box: RectF?): Bitmap? {
        if (box == null) return null
        val left = box.left.toInt().coerceIn(0, bitmap.width - 1)
        val top = box.top.toInt().coerceIn(0, bitmap.height - 1)
        val right = box.right.toInt().coerceIn(left + 1, bitmap.width)
        val bottom = box.bottom.toInt().coerceIn(top + 1, bitmap.height)
        return Bitmap.createBitmap(bitmap, left, top, right - left, bottom - top)
    }

    fun close() {
        detector.close()
    }

    private companion object {
        const val EYE_BOX_FRACTION = 0.30f

        fun uprightDimensions(width: Int, height: Int, rotation: Int): Pair<Int, Int> =
            if (rotation == 90 || rotation == 270) height to width else width to height
    }
}

/** Convert a YUV [ImageProxy] to an upright ARGB [Bitmap] matching ML Kit's coordinate space. */
private fun ImageProxy.toUprightBitmap(rotationDegrees: Int): Bitmap {
    val bitmap = toBitmap()
    if (rotationDegrees == 0) return bitmap
    val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
    val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    if (rotated !== bitmap) bitmap.recycle()
    return rotated
}
