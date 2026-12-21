package com.victorhugosz.lrr

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import com.victorhugosz.lrr.ui.LrrRoot
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { LrrRoot() }
    }

    override fun onDestroy() {
        if (isFinishing) {
            lifecycleScope.launch {
                (application as LrrApplication).container.engineManager.unload()
            }
        }
        super.onDestroy()
    }
}
