package io.github.straptrace.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.github.straptrace.app.ui.StrapTraceUi

class MainActivity : ComponentActivity() {
    private val hub get() = (application as StrapTraceApp).hub

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { StrapTraceUi(hub) }
    }

    override fun onStart() {
        super.onStart()
        hub.setVisible(true)
    }

    override fun onStop() {
        hub.setVisible(false)
        super.onStop()
    }

    override fun onDestroy() {
        if (isFinishing && !hub.isRecording) hub.source.disconnect()
        super.onDestroy()
    }
}
