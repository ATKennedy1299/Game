package com.apogee.game

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.apogee.game.game.GameViewModel
import com.apogee.game.ui.AppRoot
import com.apogee.game.ui.ApogeeTheme

class MainActivity : ComponentActivity() {
    private val vm: GameViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        setContent { ApogeeTheme { AppRoot(vm) } }
    }

    override fun onResume() { super.onResume(); vm.onResume() }
    override fun onPause() { vm.onPause(); super.onPause() }
}
