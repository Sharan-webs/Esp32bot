package com.teamrizz.campuswhellie

import android.content.pm.ActivityInfo
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@Composable
fun LockLandscape() {
    val ctx = LocalContext.current
    DisposableEffect(Unit) {
        val activity = ctx.findActivity()
        val previous = activity.requestedOrientation
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        onDispose { activity.requestedOrientation = previous }
    }
}

@Composable
fun ControllerScreen(onBack: () -> Unit, onSettings: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val link by BtLink.state.collectAsState()
    var speed by remember { mutableFloatStateOf(70f) }
    var spinning by remember { mutableStateOf(false) }
    val connected = link is LinkState.Connected

    LockLandscape()
    LaunchedEffect(Unit) { if (!BtLink.isConnected()) BtLink.ensureConnected(ctx) }
    DisposableEffect(Unit) { onDispose { BtLink.send("S") } }

    fun drive(l: Float, r: Float) {
        val s = speed.toInt()
        BtLink.send("M,${(l * s).toInt()},${(r * s).toInt()}")
    }

    Column(
        Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .padding(horizontal = 18.dp, vertical = 6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
            Text("Bluetooth Controller", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(Modifier.weight(1f))
            if (connected) {
                LinkPill(link)
            } else {
                Box(Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onSettings)) { LinkPill(link) }
            }
        }
        if (!connected) {
            Text(
                "Not connected. Tap the status to open Settings and connect your ESP32.",
                fontSize = 12.sp, color = Palette.Bad, modifier = Modifier.padding(start = 12.dp, top = 2.dp),
            )
        }
        Spacer(Modifier.height(8.dp))

        Row(
            Modifier.fillMaxWidth().weight(1f),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // forward / back
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                HoldButton(Modifier.weight(1f).fillMaxWidth(), connected, { drive(1f, 1f) }, { BtLink.send("S") }) {
                    PadLabel(Icons.Filled.KeyboardArrowUp, "FRONT")
                }
                HoldButton(Modifier.weight(1f).fillMaxWidth(), connected, { drive(-1f, -1f) }, { BtLink.send("S") }) {
                    PadLabel(Icons.Filled.KeyboardArrowDown, "BACK")
                }
            }

            // centre: speed, stop, roll
            Column(
                Modifier.weight(1.15f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Palette.Card).padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Row {
                        Text("SPEED", fontSize = 11.sp, color = Palette.Muted, letterSpacing = 2.sp)
                        Spacer(Modifier.weight(1f))
                        Text("${speed.toInt()}%", fontSize = 14.sp, color = Palette.Accent, fontWeight = FontWeight.Bold)
                    }
                    Slider(
                        value = speed,
                        onValueChange = { speed = it },
                        valueRange = 20f..100f,
                        colors = SliderDefaults.colors(
                            thumbColor = Palette.Accent,
                            activeTrackColor = Palette.Accent,
                            inactiveTrackColor = Palette.Line,
                        ),
                    )
                }
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color(0xFF3A0D0D))
                        .border(BorderStroke(1.5.dp, Palette.Bad), RoundedCornerShape(24.dp))
                        .clickable { BtLink.send("S") },
                    contentAlignment = Alignment.Center,
                ) { Text("STOP", color = Palette.Bad, fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = 4.sp) }
                Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HoldButton(Modifier.weight(1f).fillMaxHeight(), connected, { drive(-1f, 1f) }, { BtLink.send("S") }) {
                        Text("\u27F2", fontSize = 30.sp)
                    }
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(24.dp))
                            .background(if (spinning) Palette.Accent else Palette.Card)
                            .border(BorderStroke(1.dp, Palette.Line), RoundedCornerShape(24.dp))
                            .clickable(enabled = connected && !spinning) {
                                scope.launch {
                                    spinning = true
                                    val end = System.currentTimeMillis() + 1700L
                                    while (isActive && System.currentTimeMillis() < end) {
                                        drive(1f, -1f)
                                        delay(120)
                                    }
                                    BtLink.send("S")
                                    spinning = false
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("360\u00B0", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = if (spinning) Color.Black else Color.White)
                    }
                    HoldButton(Modifier.weight(1f).fillMaxHeight(), connected, { drive(1f, -1f) }, { BtLink.send("S") }) {
                        Text("\u27F3", fontSize = 30.sp)
                    }
                }
            }

            // left / right
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                HoldButton(Modifier.weight(1f).fillMaxWidth(), connected, { drive(-0.7f, 0.7f) }, { BtLink.send("S") }) {
                    PadLabel(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "LEFT")
                }
                HoldButton(Modifier.weight(1f).fillMaxWidth(), connected, { drive(0.7f, -0.7f) }, { BtLink.send("S") }) {
                    PadLabel(Icons.AutoMirrored.Filled.KeyboardArrowRight, "RIGHT")
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun PadLabel(icon: ImageVector, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, modifier = Modifier.size(46.dp))
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
    }
}

/** A button that repeats [onHold] while a finger is on it and calls [onRelease] when lifted. */
@Composable
private fun HoldButton(
    modifier: Modifier,
    enabled: Boolean,
    onHold: () -> Unit,
    onRelease: () -> Unit,
    content: @Composable () -> Unit,
) {
    var pressed by remember { mutableStateOf(false) }
    val hold by rememberUpdatedState(onHold)
    val release by rememberUpdatedState(onRelease)
    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier
            .clip(shape)
            .background(if (pressed) Palette.Accent else Palette.Card)
            .border(BorderStroke(1.dp, if (enabled) Palette.Line else Color(0xFF1A1D21)), shape)
            .pointerInput(enabled) {
                if (enabled) {
                    detectTapGestures(onPress = {
                        pressed = true
                        coroutineScope {
                            val repeater = launch {
                                while (true) {
                                    hold()
                                    delay(120)
                                }
                            }
                            tryAwaitRelease()
                            repeater.cancel()
                        }
                        pressed = false
                        release()
                    })
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(
            LocalContentColor provides if (!enabled) Palette.Muted else if (pressed) Color.Black else Color.White
        ) {
            content()
        }
    }
}
