package com.teamrizz.campuswhellie

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

@Composable
fun SplashScreen(onDone: () -> Unit) {
    val fade = remember { Animatable(0f) }
    val line = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        fade.animateTo(1f, tween(1500, easing = FastOutSlowInEasing))
        delay(1000)
        fade.animateTo(0f, tween(1100, easing = FastOutSlowInEasing))
        delay(250)
        onDone()
    }
    LaunchedEffect(Unit) {
        line.animateTo(1f, tween(1800, easing = FastOutSlowInEasing))
    }

    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        Column(
            Modifier.alpha(fade.value).scale(0.94f + 0.06f * fade.value),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = "Team Rizz~",
                color = Color.White,
                fontFamily = Poppins,
                fontWeight = FontWeight.Light,
                fontSize = 42.sp,
                letterSpacing = 7.sp,
            )
            Box(
                Modifier
                    .height(2.dp)
                    .width((180f * line.value).dp)
                    .background(Palette.Accent)
            )
        }
    }
}
