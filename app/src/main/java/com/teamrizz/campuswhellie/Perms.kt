package com.teamrizz.campuswhellie

import android.Manifest
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Mic
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.core.content.ContextCompat

data class PermItem(
    val id: String,
    val title: String,
    val why: String,
    val icon: ImageVector,
    val perms: List<String>,
)

object Perms {
    fun items(): List<PermItem> {
        val bluetooth = if (Build.VERSION.SDK_INT >= 31) {
            PermItem(
                "bt", "Nearby devices",
                "Lets CampusWhellie find your ESP32 robot and talk to it over Bluetooth.",
                Icons.Filled.Bluetooth,
                listOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN),
            )
        } else {
            PermItem(
                "bt", "Location (for Bluetooth)",
                "Android requires this permission to discover Bluetooth devices. Your location is never used or stored.",
                Icons.Filled.Bluetooth,
                listOf(Manifest.permission.ACCESS_FINE_LOCATION),
            )
        }
        return listOf(
            PermItem(
                "cam", "Camera",
                "The AI looks through the camera to see people, objects and obstacles in real time.",
                Icons.Filled.CameraAlt,
                listOf(Manifest.permission.CAMERA),
            ),
            PermItem(
                "mic", "Microphone",
                "The AI listens to your voice, so you can talk to the robot and give it commands.",
                Icons.Filled.Mic,
                listOf(Manifest.permission.RECORD_AUDIO),
            ),
            bluetooth,
        )
    }

    fun granted(ctx: Context, item: PermItem): Boolean =
        item.perms.all { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED }

    fun allGranted(ctx: Context): Boolean = items().all { granted(ctx, it) }

    fun hasBluetooth(ctx: Context): Boolean = granted(ctx, items().first { it.id == "bt" })

    /** Opens this app's page in Android Settings, where the permission can be switched on. */
    fun openSettings(ctx: Context) {
        val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
    }
}

fun Context.findActivity(): ComponentActivity {
    var c: Context = this
    while (c is ContextWrapper) {
        if (c is ComponentActivity) return c
        c = c.baseContext
    }
    error("No ComponentActivity found")
}
