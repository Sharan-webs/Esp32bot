package com.teamrizz.campuswhellie

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.io.OutputStream
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.coroutines.resume

sealed interface LinkState {
    data object Disconnected : LinkState
    data class Connecting(val name: String) : LinkState
    data class Connected(val name: String) : LinkState
    data class Failed(val message: String) : LinkState
}

fun Intent.btDevice(): BluetoothDevice? =
    if (Build.VERSION.SDK_INT >= 33) {
        getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
    } else {
        @Suppress("DEPRECATION")
        getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
    }

/**
 * Bluetooth Classic (SPP) link to the ESP32.
 *
 * Protocol (one text line per command, '\n' terminated):
 *   M,<left>,<right>   wheel speeds, -100..100
 *   S                  stop
 *   P                  ping
 * ESP32 -> phone:  D,<cm>  (distance, optional sensor)   OBS,<cm>  (obstacle stop)
 */
@SuppressLint("MissingPermission")
object BtLink {
    private val SPP: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    val state = MutableStateFlow<LinkState>(LinkState.Disconnected)
    val lines = MutableSharedFlow<String>(extraBufferCapacity = 32)

    @Volatile
    var distanceCm: Int = -1

    /** Battery voltage sent by the ESP32 as BAT,<volts>. -1 = no reading yet. */
    val batteryVolts = MutableStateFlow(-1f)

    private var socket: BluetoothSocket? = null
    private var output: OutputStream? = null
    private val writer = Executors.newSingleThreadExecutor()
    private val mutex = Mutex()

    fun adapter(ctx: Context): BluetoothAdapter? =
        ctx.applicationContext.getSystemService(BluetoothManager::class.java)?.adapter

    fun isConnected(): Boolean = state.value is LinkState.Connected

    fun hasPermission(ctx: Context): Boolean =
        if (Build.VERSION.SDK_INT >= 31) {
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

    suspend fun connect(ctx: Context, device: BluetoothDevice): Boolean =
        mutex.withLock { connectLocked(ctx.applicationContext, device) }

    /** Reconnects to the last used ESP32, if there is one. */
    suspend fun ensureConnected(ctx: Context): Boolean = mutex.withLock {
        if (isConnected()) return@withLock true
        val app = ctx.applicationContext
        val address = Store.lastDeviceAddress
        if (address.isBlank() || !hasPermission(app)) return@withLock false
        val ad = adapter(app) ?: return@withLock false
        if (!ad.isEnabled) return@withLock false
        val dev = runCatching { ad.getRemoteDevice(address) }.getOrNull() ?: return@withLock false
        connectLocked(app, dev)
    }

    private suspend fun connectLocked(app: Context, device: BluetoothDevice): Boolean =
        withContext(Dispatchers.IO) {
            closeQuietly()
            val name = device.name ?: device.address
            state.value = LinkState.Connecting(name)
            try {
                adapter(app)?.cancelDiscovery()
                if (device.bondState != BluetoothDevice.BOND_BONDED) {
                    if (!awaitBond(app, device)) {
                        state.value = LinkState.Failed("Pairing was not completed. Accept the pairing request and try again.")
                        return@withContext false
                    }
                }
                var s: BluetoothSocket? = null
                try {
                    s = device.createRfcommSocketToServiceRecord(SPP)
                    s.connect()
                } catch (e: IOException) {
                    runCatching { s?.close() }
                    val m = device.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
                    s = m.invoke(device, 1) as BluetoothSocket
                    s.connect()
                }
                val ok: BluetoothSocket = s!!
                socket = ok
                output = ok.outputStream
                state.value = LinkState.Connected(name)
                Store.lastDeviceAddress = device.address
                Store.lastDeviceName = name
                startReader(ok)
                true
            } catch (e: Exception) {
                closeQuietly()
                state.value = LinkState.Failed(
                    "Could not connect (${e.message ?: e.javaClass.simpleName}). " +
                        "Check that the ESP32 is powered on, in range, and not connected to another phone."
                )
                false
            }
        }

    private suspend fun awaitBond(ctx: Context, device: BluetoothDevice): Boolean {
        val result = withTimeoutOrNull(45_000L) {
            suspendCancellableCoroutine<Boolean> { cont ->
                val receiver = object : BroadcastReceiver() {
                    override fun onReceive(c: Context, i: Intent) {
                        val d = i.btDevice() ?: return
                        if (d.address != device.address) return
                        when (i.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, -1)) {
                            BluetoothDevice.BOND_BONDED -> {
                                runCatching { ctx.unregisterReceiver(this) }
                                if (cont.isActive) cont.resume(true)
                            }
                            BluetoothDevice.BOND_NONE -> {
                                runCatching { ctx.unregisterReceiver(this) }
                                if (cont.isActive) cont.resume(false)
                            }
                        }
                    }
                }
                ContextCompat.registerReceiver(
                    ctx, receiver, IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED),
                    ContextCompat.RECEIVER_EXPORTED,
                )
                cont.invokeOnCancellation { runCatching { ctx.unregisterReceiver(receiver) } }
                if (!device.createBond()) {
                    runCatching { ctx.unregisterReceiver(receiver) }
                    if (cont.isActive) cont.resume(false)
                }
            }
        }
        return result == true
    }

    private fun startReader(s: BluetoothSocket) {
        Thread {
            val line = StringBuilder()
            try {
                val input = s.inputStream
                val buf = ByteArray(256)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    for (i in 0 until n) {
                        val ch = buf[i].toInt().toChar()
                        if (ch == '\n') {
                            handleLine(line.toString().trim())
                            line.setLength(0)
                        } else if (line.length < 120) {
                            line.append(ch)
                        }
                    }
                }
            } catch (_: IOException) {
            }
            if (socket === s) {
                closeQuietly()
                state.value = LinkState.Disconnected
            }
        }.apply {
            isDaemon = true
            start()
        }
    }

    private fun handleLine(l: String) {
        if (l.isEmpty()) return
        if (l.startsWith("D,")) distanceCm = l.substring(2).toIntOrNull() ?: -1
        if (l.startsWith("BAT,")) batteryVolts.value = l.substring(4).toFloatOrNull() ?: -1f
        lines.tryEmit(l)
    }

    /** Queues one command line. Safe to call from any thread. */
    fun send(line: String) {
        val o = output ?: return
        writer.execute {
            try {
                synchronized(this) {
                    o.write((line + "\n").toByteArray())
                    o.flush()
                }
            } catch (e: IOException) {
                if (output === o) {
                    closeQuietly()
                    state.value = LinkState.Disconnected
                }
            }
        }
    }

    fun disconnect() {
        runCatching { output?.write("S\n".toByteArray()) }
        closeQuietly()
        state.value = LinkState.Disconnected
    }

    private fun closeQuietly() {
        runCatching { output?.close() }
        runCatching { socket?.close() }
        output = null
        socket = null
        batteryVolts.value = -1f
    }
}
