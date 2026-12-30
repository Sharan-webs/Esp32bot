package com.teamrizz.campuswhellie

/** action = forward | backward | left | right | stop. ms = 0 means until "stop". */
data class DriveCommand(val action: String, val ms: Int)

/** The only programmed words: the five drive commands. Everything else goes to the AI. */
object DriveWords {
    private fun words(s: String) = s.split(" ").toSet()

    private val dirs = mapOf(
        "forward" to words("front forward forwards straight ahead munnadi munnaadi munne aage aagey முன்னாடி முன்னால் முன்னே நேரா आगे"),
        "backward" to words("back backward backwards reverse behind pinnadi pinnaadi pinnala peeche piche பின்னாடி பின்னால் பின்னே पीछे"),
        "left" to words("left idathu edathu baaye bayen இடது बाएं"),
        "right" to words("right valathu daayen dayen வலது दाएं"),
    )
    private val stops = words("stop stops stopp halt freeze wait nillu nil niruthu ruko rukja நில்லு நில் நிறுத்து रुको")
    private val goWords = words("come go vaa va po வா போ")
    private val fillers = goWords + words(
        "move turn walk drive run please pls bro hey ok okay robot campus whellie wheelie now side to the a and then just little some slowly fast pakkam பக்கம்",
    )
    private val negations = words("no not dont never")
    private val numbers = "one two three four five six seven eight nine ten".split(" ")

    fun match(raw: String): DriveCommand? {
        var t = raw.lowercase().replace("'", "").replace("’", "")
            .replace(Regex("[^\\p{L}\\p{M}\\p{N} ]"), " ")
            .replace(Regex("\\s+"), " ").trim()
        val all = t.split(" ")

        // stop wins: any short sentence with a stop word
        if (all.size <= 5 && all.any { it in stops } && all.none { it in negations || it == "camera" || it == "bus" }) {
            return DriveCommand("stop", 0)
        }

        numbers.forEachIndexed { i, n -> t = t.replace(Regex("\\b$n (?=sec)"), "${i + 1} ") }
        var ms = 0
        Regex("\\b(?:for )?(\\d{1,3}) ?(?:seconds|second|secs|sec|s)\\b").find(t)?.let {
            ms = it.groupValues[1].toInt() * 1000
            t = t.removeRange(it.range)
        }
        t = t.replace(Regex("\\b(until|till|untill) (you (see|hit|find) )?(an |the )?obstacles?\\b"), " ")

        val tokens = t.split(" ").filter { it.isNotBlank() }
        val rest = tokens.filter { it !in fillers }
        if (rest.isEmpty()) {
            return if (tokens.any { it in goWords }) DriveCommand("forward", ms) else null
        }
        val action = dirs.entries.firstOrNull { d -> rest.all { it in d.value } }?.key ?: return null
        return DriveCommand(action, ms)
    }
}
