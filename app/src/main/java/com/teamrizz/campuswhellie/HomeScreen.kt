package com.teamrizz.campuswhellie

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun HomeScreen(onSettings: () -> Unit, onController: () -> Unit, onAi: (Boolean) -> Unit) {
    var sheet by remember { mutableStateOf(false) }
    val link by BtLink.state.collectAsState()

    Column(
        Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(bottom = 16.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("CampusWhellie!", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text("A Humanoid Engine", fontSize = 13.sp, color = Palette.Muted, letterSpacing = 1.sp)
            }
            IconButton(onClick = onSettings) {
                Icon(Icons.Filled.Settings, contentDescription = "Settings", tint = Color.White, modifier = Modifier.size(28.dp))
            }
        }
        Spacer(Modifier.height(14.dp))
        LinkPill(link)
        Spacer(Modifier.height(18.dp))

        ModeCard(
            modifier = Modifier.weight(1f),
            icon = Icons.Filled.AutoAwesome,
            title = "FULL AI POWERED ENGINE",
            subtitle = "Sees, hears and talks live. The AI thinks and drives the robot by itself.",
            accent = true,
            onClick = { sheet = true },
        )
        Spacer(Modifier.height(16.dp))
        ModeCard(
            modifier = Modifier.weight(1f),
            icon = Icons.Filled.SportsEsports,
            title = "BLUETOOTH CONTROLLER",
            subtitle = "Drive it yourself: front, back, left, right, 360 roll and speed.",
            accent = false,
            onClick = onController,
        )
    }

    if (sheet) {
        DisplaySheet(
            onDismiss = { sheet = false },
            onPower = { terminal ->
                sheet = false
                onAi(terminal)
            },
        )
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

@Composable
private fun ModeCard(
    modifier: Modifier,
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(30.dp)
    val border = if (accent) Palette.Accent.copy(alpha = 0.7f) else Palette.Line
    Box(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(if (accent) Color(0xFF0C1E24) else Palette.Card, Color(0xFF070809))
                )
            )
            .border(BorderStroke(1.2.dp, border), shape)
            .clickable(onClick = onClick)
            .padding(26.dp),
    ) {
        Column(Modifier.align(Alignment.CenterStart), verticalArrangement = Arrangement.Center) {
            Box(
                Modifier.size(58.dp).clip(CircleShape).background(Color.Black).border(1.dp, border, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, null, tint = if (accent) Palette.Accent else Color.White, modifier = Modifier.size(30.dp))
            }
            Spacer(Modifier.height(18.dp))
            Text(title, fontSize = 21.sp, fontWeight = FontWeight.Bold, color = Color.White, lineHeight = 27.sp)
            Spacer(Modifier.height(8.dp))
            Text(subtitle, fontSize = 13.sp, color = Palette.Muted, lineHeight = 20.sp)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DisplaySheet(onDismiss: () -> Unit, onPower: (Boolean) -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var terminal by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        containerColor = Palette.Surface,
        contentColor = Palette.Text,
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
        ) {
            Text("Full AI powered engine", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(Modifier.height(10.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(Palette.Card)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                Fact("Camera, microphone and speaker are active in real time, even in the background.")
                Fact("The AI reads everything it sees and hears and answers live.")
                Fact("Say \"come\" and it comes forward. Say \"go back\" and it reverses. The app sends the move to the ESP32.")
                Fact("It watches for obstacles and tells you about them out loud.")
                Fact("Nothing is pre-programmed. The AI thinks, speaks, reacts and drives on its own, so ask it anything.")
            }
            Spacer(Modifier.height(20.dp))
            Text("Choose display", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = Color.White)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                DisplayOption(
                    modifier = Modifier.weight(1f),
                    title = "EYE",
                    desc = "Just two eyes. Answers fade in as text.",
                    selected = !terminal,
                    withTerminal = false,
                    onClick = { terminal = false },
                )
                DisplayOption(
                    modifier = Modifier.weight(1f),
                    title = "EYE WITH TERMINAL",
                    desc = "Eyes over a live green AI terminal.",
                    selected = terminal,
                    withTerminal = true,
                    onClick = { terminal = true },
                )
            }
            Spacer(Modifier.height(24.dp))
            Button(
                onClick = { onPower(terminal) },
                modifier = Modifier.fillMaxWidth().height(60.dp),
                shape = RoundedCornerShape(20.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Palette.Accent, contentColor = Color.Black),
            ) {
                Icon(Icons.Filled.PowerSettingsNew, null)
                Spacer(Modifier.size(10.dp))
                Text("POWER ON", fontSize = 17.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
            }
        }
    }
}

@Composable
private fun Fact(text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Box(Modifier.padding(top = 8.dp).size(6.dp).clip(CircleShape).background(Palette.Accent))
        Spacer(Modifier.size(12.dp))
        Text(text, fontSize = 13.sp, color = Palette.Text, lineHeight = 20.sp)
    }
}

@Composable
private fun DisplayOption(
    modifier: Modifier,
    title: String,
    desc: String,
    selected: Boolean,
    withTerminal: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(20.dp)
    val state = remember { EyeState() }
    Column(
        modifier
            .clip(shape)
            .background(Palette.Card)
            .border(BorderStroke(if (selected) 2.dp else 1.dp, if (selected) Palette.Accent else Palette.Line), shape)
            .clickable(onClick = onClick)
            .padding(12.dp),
    ) {
        Box(
            Modifier.fillMaxWidth().height(86.dp).clip(RoundedCornerShape(12.dp)).background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            if (withTerminal) {
                Text(
                    "> wifi ok\n> heard: hello\n> ai: thinking\n> esp32: ready\n> eyes: live",
                    color = Palette.Term.copy(alpha = 0.55f),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.sp,
                    lineHeight = 11.sp,
                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp),
                )
            }
            EyesCanvas(state, Modifier.fillMaxSize())
        }
        Spacer(Modifier.height(10.dp))
        Text(title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Spacer(Modifier.height(3.dp))
        Text(desc, fontSize = 11.sp, color = Palette.Muted, lineHeight = 16.sp)
    }
}
