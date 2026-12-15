package com.dsh.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.dsh.app.runtime.DshService
import com.dsh.app.runtime.EnginePhase
import com.dsh.app.ui.DshAppScreen
import com.dsh.app.ui.DshTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as DshApplication

        // Auto-start local engine foreground service if bundled or already installed
        val snap = app.runtimeManager.state.value
        if (snap.hasBundledRuntime && snap.phase == EnginePhase.STOPPED) {
            DshService.sendAction(this, DshService.ACTION_START)
        }

        setContent {
            DshTheme {
                DshAppScreen(
                    runtimeManager = app.runtimeManager,
                    hostStore = app.hostStore,
                )
            }
        }
    }
}
