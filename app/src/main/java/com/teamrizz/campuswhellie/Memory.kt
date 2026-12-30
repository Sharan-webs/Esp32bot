package com.teamrizz.campuswhellie

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** What the robot remembers: the current chat, lasting facts, and a short diary. */
class Memory {
    val chat = ArrayList<Turn>()
    val facts = ArrayList<String>()
    private val diary = ArrayList<String>()

    init {
        runCatching {
            val o = JSONObject(Store.memory)
            o.optJSONArray("facts")?.let { a -> for (i in 0 until a.length()) facts.add(a.getString(i)) }
            o.optJSONArray("diary")?.let { a -> for (i in 0 until a.length()) diary.add(a.getString(i)) }
            o.optJSONArray("chat")?.let { a ->
                for (i in 0 until a.length()) {
                    val t = a.getJSONObject(i)
                    chat.add(Turn(t.getString("r"), t.getString("t")))
                }
            }
        }
    }

    fun exchange(heard: String, answer: String) {
        chat.add(Turn("user", heard.take(500)))
        chat.add(Turn("assistant", answer.take(700)))
        while (chat.size > 12) chat.removeAt(0)
        save()
    }

    fun remember(fact: String) {
        if (fact.isBlank() || facts.any { it.equals(fact, true) }) return
        facts.add(fact.take(160))
        while (facts.size > 40) facts.removeAt(0)
        save()
    }

    fun forget(about: String) {
        if (about.isBlank()) return
        facts.removeAll { it.contains(about, true) }
        diary.removeAll { it.contains(about, true) }
        chat.clear()
        save()
    }

    fun note(what: String) {
        val time = LocalDateTime.now().format(DateTimeFormatter.ofPattern("d MMM h:mm a"))
        diary.add("$time: ${what.take(120)}")
        while (diary.size > 20) diary.removeAt(0)
        save()
    }

    fun describe(): String = buildString {
        if (facts.isNotEmpty()) append("\nThings you remember:\n- ").append(facts.joinToString("\n- "))
        if (diary.isNotEmpty()) append("\nYour diary (newest last):\n- ").append(diary.takeLast(6).joinToString("\n- "))
    }

    private fun save() {
        val c = JSONArray()
        chat.forEach { c.put(JSONObject().put("r", it.role).put("t", it.text)) }
        Store.memory = JSONObject()
            .put("facts", JSONArray(facts))
            .put("diary", JSONArray(diary))
            .put("chat", c)
            .toString()
    }
}
