package com.example.drowsyguard.viewmodel

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import com.example.drowsyguard.alert.AlarmController
import com.example.drowsyguard.ml.DrowsinessAssessment
import com.example.drowsyguard.ml.DrowsinessLevel
import com.example.drowsyguard.ml.DrowsinessTracker
import com.example.drowsyguard.ml.EyeStateClassifier
import com.example.drowsyguard.ml.FaceAnalysisResult
import com.example.drowsyguard.ml.FaceAnalyzer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** UI-facing snapshot of the detector, updated once per analyzed frame. */
data class DrowsinessUiState(
    val faceResult: FaceAnalysisResult? = null,
    val level: DrowsinessLevel = DrowsinessLevel.ALERT,
    val perclos: Float = 0f,
    val continuousClosedMs: Long = 0L,
    val usingTfliteModel: Boolean = false,
    val fps: Int = 0,
)

/**
 * Owns the detection pipeline and exposes UI state. The [FaceAnalyzer] is created here and
 * handed to the camera layer, so the ViewModel is the single owner of all ML resources.
 */
class DrowsinessViewModel(application: Application) : AndroidViewModel(application) {

    private val classifier: EyeStateClassifier? = EyeStateClassifier.create(application)
    private val tracker = DrowsinessTracker()
    private val alarm = AlarmController(application)

    private val _uiState = MutableStateFlow(DrowsinessUiState())
    val uiState: StateFlow<DrowsinessUiState> = _uiState.asStateFlow()

    private var lastFrameTimestampMs = 0L

    val analyzer: FaceAnalyzer = FaceAnalyzer(classifier, ::onFrameResult)

    private fun onFrameResult(result: FaceAnalysisResult) {
        val now = SystemClock.elapsedRealtime()
        val fps = computeFps(now)

        val assessment: DrowsinessAssessment = if (result.faceDetected) {
            tracker.update(result.closedProbability, now)
        } else {
            // No face — treat as attentive but keep the window so brief occlusions don't reset.
            tracker.update(closedProbability = 0f, timestampMs = now)
        }

        alarm.setDrowsy(assessment.level == DrowsinessLevel.DROWSY)

        _uiState.value = DrowsinessUiState(
            faceResult = result,
            level = assessment.level,
            perclos = assessment.perclos,
            continuousClosedMs = assessment.continuousClosedMs,
            usingTfliteModel = result.usedTfliteModel,
            fps = fps,
        )
    }

    private fun computeFps(nowMs: Long): Int {
        val previous = lastFrameTimestampMs
        lastFrameTimestampMs = nowMs
        if (previous == 0L) return 0
        val deltaMs = nowMs - previous
        return if (deltaMs > 0) (1000 / deltaMs).toInt().coerceAtMost(60) else 0
    }

    fun onMonitoringPaused() {
        tracker.reset()
        alarm.stop()
    }

    override fun onCleared() {
        analyzer.close()
        classifier?.close()
        alarm.release()
    }
}
