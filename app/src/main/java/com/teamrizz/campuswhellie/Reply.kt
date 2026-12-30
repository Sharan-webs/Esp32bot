package com.teamrizz.campuswhellie

/** A piece of the AI's streaming answer: words to speak, or an action tag for the body. */
sealed interface Piece {
    data class Say(val text: String) : Piece
    data class Tag(val name: String, val arg: String) : Piece
}

/**
 * Reads the answer while it is still arriving. Each finished sentence is handed out at once,
 * so the robot starts talking long before the model has finished writing.
 * Tags look like [mood:happy] or [move:forward,3000,60].
 */
class ReplyParser(private val emit: (Piece) -> Unit) {
    private val text = StringBuilder()
    private val tag = StringBuilder()
    private var inTag = false
    private var thinking = false
    private var spoken = 0

    fun feed(delta: String) {
        for (c in delta) accept(c)
    }

    fun finish() {
        if (inTag) {
            text.append('[').append(tag)
            tag.setLength(0)
            inTag = false
        }
        if (!thinking) flush()
        text.setLength(0)
    }

    private fun accept(c: Char) {
        if (thinking) {
            text.append(c)
            if (text.endsWith("</think>")) {
                thinking = false
                text.setLength(0)
            }
            return
        }
        if (inTag) {
            if (c == ']') {
                inTag = false
                val body = tag.toString()
                tag.setLength(0)
                val name = body.substringBefore(':').trim().lowercase()
                val arg = if (':' in body) body.substringAfter(':').trim() else ""
                if (name.isNotEmpty()) emit(Piece.Tag(name, arg))
            } else {
                tag.append(c)
                if (tag.length > 220) { // not a real tag
                    text.append(tag)
                    tag.setLength(0)
                    inTag = false
                }
            }
            return
        }
        if (c == '[') {
            flush()
            inTag = true
            return
        }
        if (c == '*' || c == '#' || c == '`') return
        // a sentence ends only when white space follows the mark, so 3.5 stays whole
        if (c.isWhitespace() && text.isNotEmpty()) {
            val last = text[text.length - 1]
            val end = last in ".!?।…" && text.length >= 2
            val earlyComma = spoken == 0 && last == ',' && text.length >= 28
            if (end || earlyComma || c == '\n') {
                flush()
                return
            }
        }
        text.append(c)
        if (text.endsWith("<think>")) {
            text.setLength(text.length - 7)
            flush()
            thinking = true
        }
    }

    private fun flush() {
        val s = text.toString().trim()
        text.setLength(0)
        if (s.any { it.isLetterOrDigit() }) {
            spoken++
            emit(Piece.Say(s))
        }
    }
}
