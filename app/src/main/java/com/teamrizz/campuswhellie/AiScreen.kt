package com.teamrizz.campuswhellie

import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.text.style.TextOverflow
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
    val brain = remember { Brain(ctx.applicationContext, eyes) }
    LaunchedEffect(Unit) { eyes.run() }
    DisposableEffect(Unit) {
        brain.start(activity)
        onDispose { brain.stop() }
    }

    var menu by remember { mutableStateOf(false) }
    LaunchedEffect(menu) {
        if (menu) {
            delay(4000)
            menu = false
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures(onTap = { brain.interrupt() }, onLongPress = { menu = true })
            },
    ) {
        if (terminal) Terminal(brain)

        EyesCanvas(eyes, Modifier.fillMaxSize())

        Text(
            brain.status.uppercase() + if (brain.speedInfo.isNotEmpty()) "  ·  ${brain.speedInfo}" else "",
            color = Palette.Accent.copy(alpha = 0.6f),
            fontSize = 11.sp,
            letterSpacing = 3.sp,
            modifier = Modifier.align(Alignment.TopEnd).padding(16.dp),
        )

        // moves with your voice, so you can see that it hears you
        Box(
            Modifier
                .align(Alignment.TopStart)
                .padding(18.dp)
                .width((8 + 120 * brain.level).dp)
                .height(6.dp)
                .clip(RoundedCornerShape(50))
                .background(Palette.Accent),
        )

        Column(
            Modifier.align(Alignment.BottomCenter).padding(horizontal = 40.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (brain.heard.isNotEmpty()) {
                Text(
                    brain.heard,
                    color = Color.White.copy(alpha = 0.4f),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (brain.subtitle.isNotEmpty()) {
                Text(
                    brain.subtitle,
                    color = Color.White,
                    fontSize = 16.sp,
                    lineHeight = 22.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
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
private fun Terminal(brain: Brain) {
    LazyColumn(
        reverseLayout = true,
        userScrollEnabled = false,
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        items(brain.lines.asReversed(), key = { it.id }) { line ->
            val color = when (line.kind) {
                K_IN -> Color(0xFF9CFFC2)
                K_ERR -> Color(0xFFFFB86B)
                else -> Palette.Term
            }
            Text(
                "> ${line.text}",
                color = color.copy(alpha = if (line.kind == K_SYS) 0.35f else 0.55f),
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                lineHeight = 15.sp,
            )
        }
    }
}
