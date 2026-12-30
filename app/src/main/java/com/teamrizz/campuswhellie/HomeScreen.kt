package com.teamrizz.campuswhellie

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin

private val Violet = Color(0xFF8A5CFF)
private val Glass = Color(0x14FFFFFF)
private val GlassLine = Color(0x26FFFFFF)

@Composable
fun HomeScreen(onSettings: () -> Unit, onController: () -> Unit, onAi: (Boolean) -> Unit) {
    val link by BtLink.state.collectAsState()
    var terminal by remember { mutableStateOf(false) }
    val models = remember { AiRouter {}.routes().size }

    Box(Modifier.fillMaxSize().background(Color(0xFF04050A))) {
        Aurora()
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 20.dp, vertical = 10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("CampusWhellie", fontSize = 27.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Text("HUMANOID BRAIN", fontSize = 11.sp, color = Palette.Accent, letterSpacing = 4.sp)
                }
                IconButton(onClick = onSettings) {
                    Icon(Icons.Filled.Settings, "Settings", tint = Color.White, modifier = Modifier.size(27.dp))
                }
            }
            Spacer(Modifier.height(12.dp))
            LinkPill(link)

            Face(Modifier.weight(1f).fillMaxWidth())

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Stat("$models", "free models", Modifier.weight(1f))
                Stat("${Store.requestsToday()}", "answers today", Modifier.weight(1f))
            }
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(Glass).padding(4.dp),
            ) {
                Choice("Eyes", !terminal, Modifier.weight(1f)) { terminal = false }
                Choice("Eyes + terminal", terminal, Modifier.weight(1f)) { terminal = true }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 66.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Brush.horizontalGradient(listOf(Palette.Accent, Violet)))
                    .clickable { onAi(terminal) },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.PowerSettingsNew, null, tint = Color.Black)
                Spacer(Modifier.size(10.dp))
                Text("WAKE UP", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.Black, letterSpacing = 4.sp)
            }
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 54.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Glass)
                    .border(1.dp, GlassLine, RoundedCornerShape(20.dp))
                    .clickable(onClick = onController),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.SportsEsports, null, tint = Color.White)
                Spacer(Modifier.size(10.dp))
                Text("Drive it yourself", fontSize = 15.sp, color = Color.White, fontWeight = FontWeight.Medium)
            }
        }
    }
}

/** Slowly drifting light behind the screen. */
@Composable
private fun Aurora() {
    val t by rememberInfiniteTransition(label = "aurora").animateFloat(
        initialValue = 0f,
        targetValue = 6.2832f,
        animationSpec = infiniteRepeatable(tween(14_000, easing = LinearEasing), RepeatMode.Restart),
        label = "angle",
    )
    Canvas(Modifier.fillMaxSize()) {
        fun glow(color: Color, x: Float, y: Float) {
            val c = Offset(size.width * x, size.height * y)
            val r = size.width * 0.8f
            drawCircle(Brush.radialGradient(listOf(color, Color.Transparent), c, r), r, c)
        }
        glow(Palette.Accent.copy(alpha = 0.20f), 0.5f + 0.35f * cos(t), 0.3f + 0.1f * sin(t))
        glow(Violet.copy(alpha = 0.22f), 0.5f - 0.35f * cos(t), 0.7f - 0.1f * sin(t))
    }
}

/** A living face on the home screen. */
@Composable
private fun Face(modifier: Modifier) {
    val eyes = remember { EyeState() }
    LaunchedEffect(Unit) { eyes.run() }
    LaunchedEffect(Unit) {
        val moods = listOf("happy", "curious", "neutral", "excited", "neutral")
        var i = 0
        while (true) {
            delay(3800)
            eyes.setEmotion(moods[i++ % moods.size], 2600L)
        }
    }
    Box(modifier.clickable { eyes.setEmotion("love", 2500L) }) {
        EyesCanvas(eyes, Modifier.fillMaxSize())
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Glass)
            .border(1.dp, GlassLine, RoundedCornerShape(20.dp))
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Text(value, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Text(label, fontSize = 11.sp, color = Palette.Muted)
    }
}

@Composable
private fun Choice(text: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) Color.White else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = if (selected) Color.Black else Color.White)
    }
}

@Composable
fun LinkPill(link: LinkState) {
    val (text, color) = when (link) {
        is LinkState.Connected -> "ESP32 connected: ${link.name}" to Palette.Good
        is LinkState.Connecting -> "Connecting to ${link.name}..." to Palette.Accent
        is LinkState.Failed -> "ESP32 not connected" to Palette.Bad
        LinkState.Disconnected -> "ESP32 not connected" to Palette.Muted
    }
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.13f))
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.size(8.dp))
        Text(text, fontSize = 12.sp, color = color, fontWeight = FontWeight.Medium)
    }
}
