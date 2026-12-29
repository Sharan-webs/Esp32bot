package com.teamrizz.campuswhellie

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.delay

@Composable
fun PermissionScreen(onContinue: () -> Unit) {
    val ctx = LocalContext.current
    val items = remember { Perms.items() }

    // live check: whenever the app comes back from Settings, and also every 700 ms while visible
    var tick by remember { mutableIntStateOf(0) }
    DisposableEffect(Unit) {
        val lifecycle = ctx.findActivity().lifecycle
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(700)
            tick++
        }
    }
    val grantedMap = items.associate { it.id to run { tick; Perms.granted(ctx, it) } }
    val all = grantedMap.values.all { it }

    Column(
        Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp),
    ) {
        Spacer(Modifier.height(24.dp))
        Text("Let's get you ready", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Spacer(Modifier.height(8.dp))
        Text(
            "CampusWhellie needs a few permissions. Tap a card to open Settings and switch it on. This page updates live.",
            fontSize = 14.sp, color = Palette.Muted, lineHeight = 21.sp,
        )
        Spacer(Modifier.height(28.dp))

        items.forEachIndexed { index, item ->
            FloatingPermCard(
                index = index,
                item = item,
                granted = grantedMap[item.id] == true,
                onClick = { Perms.openSettings(ctx) },
            )
            Spacer(Modifier.height(26.dp))
        }

        Row(
            Modifier.fillMaxWidth().padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.KeyboardArrowDown, null, tint = Palette.Muted)
            Text("Scroll down and continue", color = Palette.Muted, fontSize = 13.sp)
        }
        Spacer(Modifier.height(120.dp))

        Button(
            onClick = onContinue,
            enabled = all,
            modifier = Modifier.fillMaxWidth().height(58.dp),
            shape = RoundedCornerShape(18.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = Palette.Accent,
                contentColor = Color.Black,
                disabledContainerColor = Palette.Card,
                disabledContentColor = Palette.Muted,
            ),
        ) {
            Text(
                if (all) "Continue" else "Grant all permissions to continue",
                fontSize = 16.sp, fontWeight = FontWeight.Medium,
            )
        }
        Spacer(Modifier.height(40.dp))
    }
}

@Composable
private fun FloatingPermCard(index: Int, item: PermItem, granted: Boolean, onClick: () -> Unit) {
    // entrance: slide up + fade in, staggered
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(120L * index)
        shown = true
    }
    val enter by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(650, easing = FastOutSlowInEasing),
        label = "enter",
    )
    // floating: gentle endless bobbing, each card on its own rhythm
    val inf = rememberInfiniteTransition(label = "float")
    val bob by inf.animateFloat(
        initialValue = -7f,
        targetValue = 7f,
        animationSpec = infiniteRepeatable(
            tween(2200 + index * 450, easing = androidx.compose.animation.core.CubicBezierEasing(0.45f, 0f, 0.55f, 1f)),
            RepeatMode.Reverse,
        ),
        label = "bob",
    )

    val shape = RoundedCornerShape(28.dp)
    val borderColor = if (granted) Palette.Good else Palette.Line
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 230.dp)
            .alpha(enter)
            .offset { IntOffset(0, ((1f - enter) * 80.dp.toPx() + bob.dp.toPx()).toInt()) }
            .clip(shape)
            .background(Palette.Card)
            .border(BorderStroke(1.2.dp, borderColor), shape)
            .clickable(onClick = onClick)
            .padding(24.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(56.dp).clip(CircleShape).background(Color.Black).border(1.dp, Palette.Line, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(item.icon, null, tint = if (granted) Palette.Good else Palette.Accent, modifier = Modifier.size(28.dp))
            }
            Spacer(Modifier.size(16.dp))
            Text(item.title, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
        }
        Spacer(Modifier.height(14.dp))
        Text(item.why, fontSize = 14.sp, color = Palette.Muted, lineHeight = 21.sp)
        Spacer(Modifier.height(18.dp))
        Row(
            Modifier
                .clip(RoundedCornerShape(50))
                .background(if (granted) Palette.Good.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.08f))
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (granted) {
                Icon(Icons.Filled.Check, null, tint = Palette.Good, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(6.dp))
                Text("Allowed", color = Palette.Good, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            } else {
                Text("Tap to open Settings", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}
