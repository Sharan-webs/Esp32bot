package com.teamrizz.campuswhellie

import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private data class Step(val action: String, val speed: Int, val ms: Long)

/** The four wheels: driving, small body gestures, and remembering the path to go back. */
class Body(private val scope: CoroutineScope, private val log: (String) -> Unit) {
    var moving = "stopped"
        private set

    private var job: Job? = null
    private val path = ArrayList<Step>()
    private var since = 0L
    private var speedNow = 0
    private var recording = false

    private val actions = setOf("forward", "backward", "left", "right", "spin_left", "spin_right")

    private fun wheels(action: String, s: Int): Pair<Int, Int> {
        val t = (s * 0.7f).toInt()
        return when (action) {
            "forward" -> s to s
            "backward" -> -s to -s
            "left" -> -t to t
            "right" -> t to -t
            "spin_left" -> -s to s
            else -> s to -s
        }
    }

    /** ms = 0 keeps going until stop. */
    fun move(action: String, ms: Long, speed: Int = 60) {
        if (action == "stop") return stop()
        if (action !in actions) return
        if (!ready()) return
        halt()
        recording = true
        val s = speed.coerceIn(30, 100)
        begin(action, s)
        job = scope.launch {
            drive(action, s, ms)
            end()
            BtLink.send("S")
        }
    }

    fun stop() {
        halt()
        log("Wheels: stop")
    }

    fun gesture(name: String) {
        if (!Store.gestures || !BtLink.isConnected() || moving != "stopped") return
        val moves = when (name) {
            "nod" -> listOf("forward" to 140L, "backward" to 140L)
            "shake" -> listOf("spin_left" to 150L, "spin_right" to 300L, "spin_left" to 150L)
            "wiggle" -> listOf("left" to 160L, "right" to 320L, "left" to 160L)
            "dance" -> listOf("spin_left" to 450L, "spin_right" to 450L, "forward" to 250L, "backward" to 250L, "spin_left" to 900L)
            else -> return
        }
        halt()
        job = scope.launch {
            moves.forEach { (a, ms) -> drive(a, 55, ms) }
            BtLink.send("S")
        }
    }

    /** Drives the remembered path backwards. Without wheel sensors this is approximate. */
    fun retrace() {
        if (!ready()) return
        halt()
        if (path.isEmpty()) return log("No path remembered yet")
        val back = path.reversed()
        path.clear()
        job = scope.launch {
            for (step in back) {
                val opposite = when (step.action) {
                    "forward" -> "backward"
                    "backward" -> "forward"
                    "left" -> "right"
                    "right" -> "left"
                    "spin_left" -> "spin_right"
                    else -> "spin_left"
                }
                moving = opposite
                drive(opposite, step.speed, step.ms)
            }
            moving = "stopped"
            BtLink.send("S")
        }
    }

    fun forgetPath() = path.clear()

    fun pathSteps() = path.size

    private fun ready(): Boolean {
        if (BtLink.isConnected()) return true
        log("Cannot drive: ESP32 not connected")
        return false
    }

    private suspend fun drive(action: String, speed: Int, ms: Long) = kotlinx.coroutines.coroutineScope {
        val (l, r) = wheels(action, speed)
        val end = SystemClock.elapsedRealtime() + ms
        while (isActive && BtLink.isConnected() && (ms == 0L || SystemClock.elapsedRealtime() < end)) {
            BtLink.send("M,$l,$r")
            delay(if (ms == 0L) 200L else (end - SystemClock.elapsedRealtime()).coerceIn(1L, 200L))
        }
    }

    private fun begin(action: String, speed: Int) {
        moving = action
        speedNow = speed
        since = SystemClock.elapsedRealtime()
        log("Wheels: $action $speed%")
    }

    private fun end() {
        if (recording && moving != "stopped") {
            path.add(Step(moving, speedNow, SystemClock.elapsedRealtime() - since))
            while (path.size > 60) path.removeAt(0)
        }
        recording = false
        moving = "stopped"
    }

    private fun halt() {
        job?.cancel()
        job = null
        end()
        BtLink.send("S")
    }
}
