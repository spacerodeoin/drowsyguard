package com.example.drowsyguard

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.drowsyguard.ui.DrowsyGuardApp
import com.example.drowsyguard.ui.theme.DrowsyGuardTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            DrowsyGuardTheme {
                DrowsyGuardApp()
            }
        }
    }
}
