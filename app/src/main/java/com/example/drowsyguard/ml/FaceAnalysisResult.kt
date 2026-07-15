package com.example.drowsyguard.ml

import android.graphics.RectF

/**
 * Per-frame output of [FaceAnalyzer], expressed in the coordinate space of an *upright*
 * image of size [sourceWidth] x [sourceHeight] (rotation already applied). The UI overlay
 * is responsible for scaling these into view coordinates and mirroring for the front camera.
 */
data class FaceAnalysisResult(
    val faceBounds: RectF?,
    val leftEyeBox: RectF?,
    val rightEyeBox: RectF?,
    /** Probability in [0,1] that the eyes are closed this frame (1 = fully closed). */
    val closedProbability: Float,
    /** True when a face was detected this frame. */
    val faceDetected: Boolean,
    /** Whether the TFLite classifier produced this result (vs. the ML Kit fallback). */
    val usedTfliteModel: Boolean,
    val sourceWidth: Int,
    val sourceHeight: Int,
) {
    companion object {
        fun noFace(sourceWidth: Int, sourceHeight: Int) = FaceAnalysisResult(
            faceBounds = null,
            leftEyeBox = null,
            rightEyeBox = null,
            closedProbability = 0f,
            faceDetected = false,
            usedTfliteModel = false,
            sourceWidth = sourceWidth,
            sourceHeight = sourceHeight,
        )
    }
}
