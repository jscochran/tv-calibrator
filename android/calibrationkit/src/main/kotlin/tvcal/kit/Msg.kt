package tvcal.kit

/*
 * The engine says things to the person (warnings, advice, a round's title), but it has no Android and so
 * no string resources. It names each sentence by a resource name and hands over its numbers and names; the
 * app turns that into text in the person's language. A message is still a String, so the saved states and
 * every list of messages keep their shape: "\u0001name\u001Farg\u001Farg\u0004"; an argument may be a
 * message too. A String that does not start with \u0001 is plain text and is shown as it is.
 */

private const val OPEN = '\u0001'
private const val SEP = '\u001F'
private const val CLOSE = '\u0004'

/** A message with its arguments; a nested message is an argument that starts with \u0001. */
fun msg(key: String, vararg args: Any?): String = buildString {
    append(OPEN).append(key)
    for (a in args) append(SEP).append(a.toString())
    append(CLOSE)
}

/** A message taken apart: its key and its arguments, each a String or a [MsgParts]. */
class MsgParts(val key: String, val args: List<Any>)

/** The parts of a message, or null for plain text. */
fun parseMsg(s: String): MsgParts? {
    if (s.isEmpty() || s[0] != OPEN) return null
    val end = IntArray(1)
    val parts = parseAt(s, 0, end)
    return if (end[0] == s.length) parts else null
}

/**
 * [s] with every message in it, also one inside plain text ("Setup failed: " followed by a message), replaced by
 * [text]'s sentence for it. A String without messages comes back as it is.
 */
fun mapMsgs(s: String, text: (MsgParts) -> String): String {
    if (s.indexOf(OPEN) < 0) return s
    val out = StringBuilder(s.length)
    val end = IntArray(1)
    var i = 0
    while (i < s.length) {
        if (s[i] == OPEN) {
            val parts = parseAt(s, i, end)
            if (parts != null) {
                out.append(text(parts))
                i = end[0]
                continue
            }
        }
        out.append(s[i])
        i++
    }
    return out.toString()
}

private fun parseAt(s: String, from: Int, end: IntArray): MsgParts? {
    var i = from + 1
    val keyEnd = indexOfAny(s, i)
    if (keyEnd < 0) return null
    val key = s.substring(i, keyEnd)
    i = keyEnd
    val args = ArrayList<Any>()
    while (i < s.length) {
        when (s[i]) {
            CLOSE -> { end[0] = i + 1; return MsgParts(key, args) }
            SEP -> {
                i++
                if (i < s.length && s[i] == OPEN) {
                    val nested = parseAt(s, i, end) ?: return null
                    args.add(nested); i = end[0]
                } else {
                    val e = indexOfAny(s, i)
                    if (e < 0) return null
                    args.add(s.substring(i, e)); i = e
                }
            }
            else -> return null
        }
    }
    return null
}

private fun indexOfAny(s: String, from: Int): Int {
    for (i in from until s.length) if (s[i] == SEP || s[i] == CLOSE) return i
    return -1
}
