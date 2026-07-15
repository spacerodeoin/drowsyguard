package com.example.drowsyguard.ui.camera

import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.drowsyguard.camera.CameraManager
import com.example.drowsyguard.viewmodel.DrowsinessViewModel

/**
 * Full-screen front-camera preview with a live drowsiness overlay. Binds CameraX to the
 * composition lifecycle and feeds frames to the ViewModel's [FaceAnalyzer][com.example.drowsyguard.ml.FaceAnalyzer].
 */
@Composable
fun CameraScreen(
    modifier: Modifier = Modifier,
    viewModel: DrowsinessViewModel = viewModel(),
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val cameraManager = remember { CameraManager(context) }
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }

    DisposableEffect(lifecycleOwner) {
        cameraManager.bind(lifecycleOwner, previewView, viewModel.analyzer)
        onDispose {
            viewModel.onMonitoringPaused()
            cameraManager.shutdown()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
        FaceOverlay(state = uiState, modifier = Modifier.fillMaxSize())
        StatusPanel(state = uiState, modifier = Modifier.fillMaxSize())
    }
}
