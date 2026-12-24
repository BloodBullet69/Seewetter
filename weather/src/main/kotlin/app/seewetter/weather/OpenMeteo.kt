package app.seewetter.weather

import java.net.URLEncoder
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/** Weather data by Open-Meteo.com (CC BY 4.0): free for private use, no key, no account. */
class OpenMeteo(private val get: (url: String) -> String) {
    fun forecast(latitude: Double, longitude: Double, now: Instant = Instant.now()): Forecast = parse(get(forecastUrl(latitude, longitude)), now)

    fun search(name: String, language: String = "de"): List<Place> {
        if (name.isBlank()) return emptyList()
        val url = "https://geocoding-api.open-meteo.com/v1/search?name=${URLEncoder.encode(name.trim(), "UTF-8")}&language=$language&count=10"
        // Without a match the answer has no results at all.
        return json(get(url))["results"]?.jsonArray.orEmpty().map { it.jsonObject }.map { place ->
            fun text(key: String) = place[key]?.jsonPrimitive?.contentOrNull
            Place(text("name").orEmpty(), listOfNotNull(text("admin1"), text("country")).joinToString(", "), place.getValue("latitude").jsonPrimitive.double, place.getValue("longitude").jsonPrimitive.double)
        }
    }

    companion object {
        /** Two decimals are about one kilometre: enough for the weather, and no address. */
        fun forecastUrl(latitude: Double, longitude: Double, source: Source = Source.AUTO): String = String.format(
            Locale.ROOT,
            "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f" +
                "&hourly=temperature_2m,apparent_temperature,weather_code,precipitation,cloud_cover,visibility,wind_speed_10m,wind_gusts_10m,wind_direction_10m,snow_depth,snowfall,uv_index" +
                "&daily=sunrise,sunset&timezone=auto&timeformat=unixtime&past_days=3&forecast_days=3",
            latitude, longitude,
        ) + if (source.services.isEmpty()) "" else (source.services + Source.SPARE).joinToString(",", "&models=")

        /** The same for the weather page: as many days as say anything at all, and the humidity. */
        fun outlookUrl(latitude: Double, longitude: Double, source: Source = Source.AUTO): String =
            forecastUrl(latitude, longitude, source).replace("&forecast_days=3", "&forecast_days=${Outlook.DAYS}").replace(",uv_index", ",uv_index,relative_humidity_2m")

        private const val TEMPERATURE = "temperature_2m"

        /** One service in an answer, by the ending of its columns; without any when nobody in particular was asked. */
        private class Voice(val name: String)

        private fun json(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

        /** Hours without a temperature are dropped; other gaps get harmless values. */
        fun parse(text: String, fetched: Instant): Forecast {
            val root = json(text)
            root["reason"]?.let { error("Open-Meteo: ${it.jsonPrimitive.contentOrNull}") }
            val zone = ZoneId.of(root.getValue("timezone").jsonPrimitive.content)
            val hourly = root.getValue("hourly").jsonObject
            fun Voice.at(key: String, i: Int): Float? = (hourly[key + name] as? JsonArray)?.getOrNull(i)?.jsonPrimitive?.doubleOrNull?.toFloat()
            // Asked for certain services, the answer has a column for each; their names are those of the columns.
            val (spare, voices) = hourly.keys.filter { it.startsWith(TEMPERATURE) }.map { Voice(it.removePrefix(TEMPERATURE)) }.partition { it.name == "_" + Source.SPARE }
            fun first(key: String, i: Int): Float? = (voices + spare).firstNotNullOfOrNull { it.at(key, i) }
            fun mean(key: String, i: Int): Float? = voices.mapNotNull { it.at(key, i) }.ifEmpty { spare.mapNotNull { it.at(key, i) } }.takeIf { it.isNotEmpty() }?.average()?.toFloat()
            val times = hourly.getValue("time").jsonArray
            // Whoever has the middle amount of rain speaks for all about what falls and how the sky looks; of two the drier.
            val speakers = times.indices.map { i ->
                val amounts = voices.mapNotNull { it.at("precipitation", i) }.sorted()
                voices.firstOrNull { amounts.isNotEmpty() && it.at("precipitation", i) == amounts[(amounts.size - 1) / 2] } ?: (voices.filter { it.at("weather_code", i) != null } + spare + voices).first()
            }
            fun told(key: String, i: Int): Float? = speakers.getOrNull(i)?.at(key, i)
            val hours = times.mapIndexedNotNull { i, time ->
                // What has been summed up or was the strongest is told for the hour before; the picture shows the hour that begins.
                fun after(value: (String, Int) -> Float?, key: String): Float? = value(key, i + 1) ?: value(key, i)
                val temperature = mean(TEMPERATURE, i) ?: return@mapIndexedNotNull null
                val litres = after(::told, "precipitation") ?: 0f
                val centimetres = after(::told, "snowfall")
                val wind = mean("wind_speed_10m", i)
                Hour(
                    time = Instant.ofEpochSecond(time.jsonPrimitive.long),
                    temperature = temperature,
                    code = WeatherCodes.during(told("weather_code", i)?.toInt(), after(::told, "weather_code")?.toInt(), litres, centimetres),
                    precipitation = litres,
                    cloudCover = told("cloud_cover", i) ?: 0f,
                    visibility = first("visibility", i),
                    windSpeed = wind ?: 0f,
                    gusts = after(::mean, "wind_gusts_10m") ?: wind ?: 0f,
                    windFrom = first("wind_direction_10m", i) ?: 270f,
                    snowDepth = first("snow_depth", i) ?: 0f,
                    felt = mean("apparent_temperature", i) ?: temperature,
                    freshSnow = centimetres ?: 0f,
                    uv = after(::first, "uv_index") ?: 0f,
                    humidity = first("relative_humidity_2m", i),
                )
            }
            val daily = root.getValue("daily").jsonObject
            fun days(key: String) = daily.entries.first { it.key.startsWith(key) }.value.jsonArray
            val rise = days("sunrise")
            val set = days("sunset")
            val sun = daily.getValue("time").jsonArray.mapIndexed { i, day ->
                // All days count from midnight with the offset of today; twelve hours later is that day on any clock.
                Instant.ofEpochSecond(day.jsonPrimitive.long + 12 * 3600).atZone(zone).toLocalDate() to Sun(Instant.ofEpochSecond(rise[i].jsonPrimitive.long), Instant.ofEpochSecond(set[i].jsonPrimitive.long))
            }.toMap()
            return Forecast(zone, hours, sun, fetched)
        }
    }
}
