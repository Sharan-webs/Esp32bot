package com.teamrizz.campuswhellie

import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay

@Composable
fun AiScreen(terminal: Boolean, onExit: () -> Unit) {
    val ctx = LocalContext.current
    val activity = remember { ctx.findActivity() }

    LockLandscape()
    BackHandler { onExit() }

    // immersive + keep the screen awake while the robot is "alive"
    DisposableEffect(Unit) {
        val window = activity.window
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            controller.show(WindowInsetsCompat.Type.systemBars())
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    val eyes = remember { EyeState() }
    val engine = remember { AiEngine(ctx.applicationContext, eyes, terminal) }

    LaunchedEffect(Unit) { eyes.run() }
    DisposableEffect(Unit) {
        engine.start(activity)
        onDispose { engine.stop() }
    }

    var menu by remember { mutableStateOf(false) }
    LaunchedEffect(menu) {
        if (menu) {
            delay(5000)
            menu = false
        }
    }
    var hint by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        delay(6000)
        hint = false
    }

    // keep the last text while it fades out
    var shown by remember { mutableStateOf("") }
    val current = engine.displayText
    LaunchedEffect(current) { if (current != null) shown = current }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) { detectTapGestures(onTap = { engine.emergencyStop() }, onLongPress = { menu = true }) },
    ) {
        if (terminal) TerminalLayer(engine)

        EyesCanvas(eyes, Modifier.fillMaxSize())

        AnimatedVisibility(
            visible = current != null,
            enter = fadeIn(tween(450)),
            exit = fadeOut(tween(450)),
            modifier = Modifier.align(Alignment.Center),
        ) {
            Text(
                text = shown,
                color = Color.White,
                fontSize = 26.sp,
                lineHeight = 36.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 56.dp),
            )
        }

        AnimatedVisibility(
            visible = hint && !menu,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp),
        ) {
            Text("Long-press anywhere for the power menu", color = Color.White.copy(alpha = 0.35f), fontSize = 11.sp)
        }

        AnimatedVisibility(
            visible = menu,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 18.dp),
        ) {
            Text(
                "POWER OFF",
                color = Color.Black,
                fontWeight = FontWeight.Bold,
                letterSpacing = 3.sp,
                fontSize = 15.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Palette.Accent)
                    .clickable { onExit() }
                    .padding(horizontal = 30.dp, vertical = 14.dp),
            )
        }
    }
}

@Composable
private fun TerminalLayer(engine: AiEngine) {
    val newestFirst = engine.lines.asReversed()
    LazyColumn(
        reverseLayout = true,
        userScrollEnabled = false,
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        val live = engine.liveHeard
        if (live.isNotBlank()) {
            item(key = "live") {
                Text(
                    "> hearing: ${live}_",
                    color = Palette.Term.copy(alpha = 0.85f),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                )
            }
        }
        items(newestFirst, key = { it.id }) { line ->
            val (prefixColor, alpha) = when (line.kind) {
                K_IN -> Color(0xFF9CFFC2) to 0.9f
                K_OUT -> Palette.Term to 0.95f
                K_ACT -> Color(0xFF7DF9A8) to 0.8f
                K_ERR -> Color(0xFFFFB86B) to 0.85f
                else -> Palette.Term to 0.5f
            }
            Text(
                "> ${line.text}",
                color = prefixColor.copy(alpha = alpha),
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                lineHeight = 16.sp,
            )
        }
    }
}
