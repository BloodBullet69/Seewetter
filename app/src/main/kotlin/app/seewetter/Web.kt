package app.seewetter

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI

object Web {
    fun get(url: String): String {
        val connection = URI(url).toURL().openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 15_000
        connection.setRequestProperty("User-Agent", "Seewetter")
        try {
            val ok = connection.responseCode == 200
            val text = (if (ok) connection.inputStream else connection.errorStream)?.use { it.readBytes().decodeToString() }.orEmpty()
            if (!ok) throw IOException("HTTP ${connection.responseCode} ${text.take(120)}")
            return text
        } finally {
            connection.disconnect()
        }
    }
}
