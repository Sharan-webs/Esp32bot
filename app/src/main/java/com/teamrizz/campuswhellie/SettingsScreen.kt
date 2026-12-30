package com.teamrizz.campuswhellie

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val link by BtLink.state.collectAsState()
    val volts by BtLink.batteryVolts.collectAsState()
    var picker by remember { mutableStateOf(false) }

    var groqKey by remember { mutableStateOf(Store.groqKey) }
    var groqModel by remember { mutableStateOf(Store.groqModel) }
    var geminiKey by remember { mutableStateOf(Store.geminiKey) }
    var geminiModel by remember { mutableStateOf(Store.geminiModel) }
    var voiceLang by remember { mutableStateOf(Store.voiceLang) }
    var showGroq by remember { mutableStateOf(false) }
    var showGemini by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }
    var groqTest by remember { mutableStateOf("") }
    var geminiTest by remember { mutableStateOf("") }
    var memoryCleared by remember { mutableStateOf(false) }

    fun save() {
        Store.groqKey = groqKey
        Store.groqModel = groqModel
        Store.geminiKey = geminiKey
        Store.geminiModel = geminiModel
        Store.voiceLang = voiceLang
    }

    LaunchedEffect(saved) {
        if (saved) {
            delay(2200)
            saved = false
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White)
            }
            Text("Settings", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.White)
        }
        Spacer(Modifier.height(16.dp))

        // ---------------- ESP32 ----------------
        SectionTitle("Connect with ESP32")
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Palette.Card).padding(18.dp),
        ) {
            LinkPill(link)
            if (link is LinkState.Failed) {
                Spacer(Modifier.height(10.dp))
                Text((link as LinkState.Failed).message, color = Palette.Bad, fontSize = 12.sp, lineHeight = 18.sp)
            }
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = {
                    if (Perms.hasBluetooth(ctx)) {
                        picker = true
                    } else {
                        Toast.makeText(ctx, "Allow Nearby devices / Bluetooth permission first", Toast.LENGTH_LONG).show()
                        Perms.openSettings(ctx)
                    }
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Palette.Accent, contentColor = Color.Black),
            ) {
                Icon(Icons.Filled.Bluetooth, null)
                Spacer(Modifier.size(10.dp))
                Text("Connect with ESP32", fontWeight = FontWeight.Medium)
            }
            if (link is LinkState.Connected) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { BtLink.disconnect() },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(16.dp),
                ) { Text("Disconnect", color = Color.White) }
            }
        }

        Spacer(Modifier.height(28.dp))

        // ---------------- BATTERY ----------------
        SectionTitle("Robot battery")
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Palette.Card).padding(18.dp),
        ) {
            if (volts > 0f) {
                Text("${batteryPercent(volts)}%", fontSize = 40.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text(String.format("%.2f V", volts), fontSize = 13.sp, color = Palette.Muted)
            } else {
                Text("No reading. Connect the ESP32 with the battery sensor.", fontSize = 13.sp, color = Palette.Muted)
            }
        }

        Spacer(Modifier.height(28.dp))

        // ---------------- API ----------------
        SectionTitle("API integration")
        Text(
            "Groq answers first. If Groq reaches its limit, Gemini continues with the same memory, and the other way round, so the AI never stops.",
            fontSize = 12.sp, color = Palette.Muted, lineHeight = 18.sp,
        )
        Spacer(Modifier.height(12.dp))
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Palette.Card).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Field("Groq API key", groqKey, { groqKey = it }, secret = !showGroq, onToggle = { showGroq = !showGroq }, toggled = showGroq)
            Field("Groq model", groqModel, { groqModel = it })
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    onClick = {
                        save()
                        groqTest = "Testing..."
                        scope.launch {
                            groqTest = try {
                                AiClient.ping("groq")
                                "Groq works"
                            } catch (e: Exception) {
                                "Groq error: ${e.message?.take(140)}"
                            }
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                ) { Text("Test Groq", color = Color.White, fontSize = 13.sp) }
                Spacer(Modifier.size(12.dp))
                TestResult(groqTest)
            }
            Spacer(Modifier.height(6.dp))
            Field("Gemini API key", geminiKey, { geminiKey = it }, secret = !showGemini, onToggle = { showGemini = !showGemini }, toggled = showGemini)
            Field("Gemini model", geminiModel, { geminiModel = it })
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    onClick = {
                        save()
                        geminiTest = "Testing..."
                        scope.launch {
                            geminiTest = try {
                                AiClient.ping("gemini")
                                "Gemini works"
                            } catch (e: Exception) {
                                "Gemini error: ${e.message?.take(140)}"
                            }
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                ) { Text("Test Gemini", color = Color.White, fontSize = 13.sp) }
                Spacer(Modifier.size(12.dp))
                TestResult(geminiTest)
            }
            Spacer(Modifier.height(6.dp))
            Field("Voice language (en-IN, ta-IN, hi-IN ...)", voiceLang, { voiceLang = it })
        }
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = {
                save()
                saved = true
            },
            modifier = Modifier.fillMaxWidth().height(54.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Palette.Accent, contentColor = Color.Black),
        ) { Text(if (saved) "Saved" else "Save", fontWeight = FontWeight.Medium) }

        Spacer(Modifier.height(12.dp))
        OutlinedButton(
            onClick = {
                Store.memory = "[]"
                memoryCleared = true
            },
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(16.dp),
        ) { Text(if (memoryCleared) "AI memory cleared" else "Clear AI memory", color = Color.White) }

        Spacer(Modifier.height(40.dp))
    }

    if (picker) DevicePickerSheet(onDismiss = { picker = false })
}

/** Li-ion 18650 estimate. Above 5 V is treated as two cells in series. */
private fun batteryPercent(volts: Float): Int {
    val v = if (volts > 5f) volts / 2f else volts
    val curve = listOf(
        3.30f to 0, 3.50f to 8, 3.60f to 15, 3.70f to 35, 3.75f to 45,
        3.80f to 55, 3.90f to 70, 4.00f to 82, 4.10f to 92, 4.20f to 100,
    )
    if (v <= curve.first().first) return 0
    if (v >= curve.last().first) return 100
    val i = curve.indexOfFirst { it.first >= v }
    val (v1, p1) = curve[i - 1]
    val (v2, p2) = curve[i]
    return (p1 + (v - v1) / (v2 - v1) * (p2 - p1)).toInt()
}

@Composable
private fun SectionTitle(t: String) {
    Text(t, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.padding(bottom = 10.dp))
}

@Composable
private fun TestResult(text: String) {
    if (text.isNotEmpty()) {
        val ok = text.endsWith("works")
        val color = when {
            ok -> Palette.Good
            text.startsWith("Testing") -> Palette.Muted
            else -> Palette.Bad
        }
        Text(text, color = color, fontSize = 12.sp, lineHeight = 16.sp)
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    secret: Boolean = false,
    onToggle: (() -> Unit)? = null,
    toggled: Boolean = false,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label, fontSize = 12.sp) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        trailingIcon = if (onToggle != null) {
            {
                IconButton(onClick = onToggle) {
                    Icon(
                        if (toggled) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        contentDescription = "Show or hide",
                        tint = Palette.Muted,
                    )
                }
            }
        } else null,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Palette.Accent,
            unfocusedBorderColor = Palette.Line,
            focusedLabelColor = Palette.Accent,
            unfocusedLabelColor = Palette.Muted,
            cursorColor = Palette.Accent,
            focusedTextColor = Color.White,
            unfocusedTextColor = Color.White,
        ),
    )
}

// =====================================================================
//  ESP32 device picker
// =====================================================================

private fun looksLikeEsp(d: BluetoothDevice): Boolean {
    val n = (runCatching { d.name }.getOrNull() ?: "").lowercase()
    return n.contains("esp") || n.contains("bot") || n.contains("whell")
}

@SuppressLint("MissingPermission")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DevicePickerSheet(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val adapter = remember { BtLink.adapter(ctx) }
    val link by BtLink.state.collectAsState()
    val devices = remember { mutableStateMapOf<String, BluetoothDevice>() }
    var scanning by remember { mutableStateOf(false) }
    var btOn by remember { mutableStateOf(adapter?.isEnabled == true) }

    fun loadBonded() {
        adapter?.bondedDevices?.forEach { devices[it.address] = it }
    }

    fun startScan() {
        val ad = adapter ?: return
        if (!ad.isEnabled) return
        loadBonded()
        if (ad.isDiscovering) ad.cancelDiscovery()
        scanning = ad.startDiscovery()
    }

    val enableLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        btOn = adapter?.isEnabled == true
    }

    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                when (i.action) {
                    BluetoothDevice.ACTION_FOUND -> {
                        val d = i.btDevice() ?: return
                        devices[d.address] = d
                    }
                    BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> scanning = false
                    BluetoothAdapter.ACTION_STATE_CHANGED -> btOn = adapter?.isEnabled == true
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
        }
        ContextCompat.registerReceiver(ctx, receiver, filter, ContextCompat.RECEIVER_EXPORTED)

        val lifecycle = ctx.findActivity().lifecycle
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) {
                btOn = adapter?.isEnabled == true
                loadBonded()
            }
        }
        lifecycle.addObserver(obs)

        onDispose {
            runCatching { ctx.unregisterReceiver(receiver) }
            lifecycle.removeObserver(obs)
            runCatching { adapter?.cancelDiscovery() }
        }
    }
    LaunchedEffect(btOn) { if (btOn) startScan() }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Palette.Surface,
        contentColor = Palette.Text,
    ) {
        Column(
            Modifier
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 20.dp),
        ) {
            Text("Connect with ESP32", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(Modifier.height(10.dp))

            // status line
            when (val s = link) {
                is LinkState.Connecting -> StatusRow("Connecting to ${s.name}...", Palette.Accent, busy = true)
                is LinkState.Connected -> StatusRow("Connected to ${s.name}", Palette.Good)
                is LinkState.Failed -> StatusRow(s.message, Palette.Bad)
                LinkState.Disconnected -> Text(
                    "Pick your ESP32 below (named ESP32-BOT). First time: accept the pairing request.",
                    fontSize = 12.sp, color = Palette.Muted, lineHeight = 18.sp,
                )
            }
            LaunchedEffect(link) {
                if (link is LinkState.Connected) {
                    delay(1000)
                    onDismiss()
                }
            }

            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = {
                        ctx.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    },
                    shape = RoundedCornerShape(12.dp),
                ) { Text("Bluetooth settings", color = Color.White, fontSize = 12.sp) }
                OutlinedButton(
                    onClick = { if (btOn) startScan() },
                    enabled = btOn && !scanning,
                    shape = RoundedCornerShape(12.dp),
                ) { Text(if (scanning) "Scanning..." else "Scan again", color = Color.White, fontSize = 12.sp) }
            }
            Spacer(Modifier.height(14.dp))

            if (!btOn) {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Palette.Card).padding(16.dp),
                ) {
                    Text("Bluetooth is turned off.", color = Color.White, fontSize = 14.sp)
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = { enableLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) },
                        colors = ButtonDefaults.buttonColors(containerColor = Palette.Accent, contentColor = Color.Black),
                    ) { Text("Turn on Bluetooth") }
                }
            } else {
                val list = devices.values.sortedWith(
                    compareByDescending<BluetoothDevice> { looksLikeEsp(it) }
                        .thenBy { runCatching { it.name }.getOrNull() ?: "~" }
                )
                if (list.isEmpty()) {
                    Text(
                        if (scanning) "Looking for devices..." else "No devices found. Make sure the ESP32 is powered on, then scan again.",
                        color = Palette.Muted, fontSize = 13.sp,
                    )
                }
                Column(
                    Modifier.verticalScroll(rememberScrollState()).height(300.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    list.forEach { d ->
                        val name = runCatching { d.name }.getOrNull() ?: "Unknown device"
                        val esp = looksLikeEsp(d)
                        val shape = RoundedCornerShape(16.dp)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(shape)
                                .background(Palette.Card)
                                .border(BorderStroke(if (esp) 1.5.dp else 1.dp, if (esp) Palette.Accent else Palette.Line), shape)
                                .clickable {
                                    scope.launch { BtLink.connect(ctx, d) }
                                }
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Filled.Bluetooth, null, tint = if (esp) Palette.Accent else Palette.Muted)
                            Spacer(Modifier.size(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(name, color = Color.White, fontWeight = FontWeight.Medium, fontSize = 15.sp)
                                Text(d.address, color = Palette.Muted, fontSize = 11.sp)
                            }
                            if (esp) Text("ROBOT", color = Palette.Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusRow(text: String, color: Color, busy: Boolean = false) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(color.copy(alpha = 0.12f))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(18.dp), color = color, strokeWidth = 2.dp)
        } else {
            Box(Modifier.size(9.dp).clip(CircleShape).background(color))
        }
        Spacer(Modifier.size(12.dp))
        Text(text, color = color, fontSize = 13.sp, lineHeight = 18.sp)
    }
}
