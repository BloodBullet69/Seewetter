package java.net

/** application/x-www-form-urlencoded in UTF-8, as the JDK writes it. */
object URLEncoder {
    fun encode(text: String, charset: String): String = buildString {
        for (b in text.encodeToByteArray()) {
            val c = (b.toInt() and 255).toChar()
            if (c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c in ".-*_") append(c) else if (c == ' ') append('+') else append('%').append((b.toInt() and 255).toString(16).uppercase().padStart(2, '0'))
        }
    }
}
