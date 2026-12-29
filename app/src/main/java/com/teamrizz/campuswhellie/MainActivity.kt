package com.teamrizz.campuswhellie

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

sealed interface Screen {
    data object Splash : Screen
    data object Permissions : Screen
    data object Home : Screen
    data object Settings : Screen
    data object Controller : Screen
    data class Ai(val terminal: Boolean) : Screen
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        setContent {
            WhellieTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = Color.Black, contentColor = Palette.Text) {
                    var screen by remember { mutableStateOf<Screen>(Screen.Splash) }

                    BackHandler(enabled = screen is Screen.Settings || screen is Screen.Controller) {
                        screen = Screen.Home
                    }

                    Crossfade(targetState = screen, animationSpec = tween(350), label = "screens") { s ->
                        when (s) {
                            Screen.Splash -> SplashScreen(onDone = { screen = Screen.Permissions })
                            Screen.Permissions -> PermissionScreen(onContinue = { screen = Screen.Home })
                            Screen.Home -> HomeScreen(
                                onSettings = { screen = Screen.Settings },
                                onController = { screen = Screen.Controller },
                                onAi = { terminal -> screen = Screen.Ai(terminal) },
                            )
                            Screen.Settings -> SettingsScreen(onBack = { screen = Screen.Home })
                            Screen.Controller -> ControllerScreen(
                                onBack = { screen = Screen.Home },
                                onSettings = { screen = Screen.Settings },
                            )
                            is Screen.Ai -> AiScreen(terminal = s.terminal, onExit = { screen = Screen.Home })
                        }
                    }
                }
            }
        }
    }
}
