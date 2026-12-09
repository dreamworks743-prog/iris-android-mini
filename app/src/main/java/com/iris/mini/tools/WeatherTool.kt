package com.iris.mini.tools

import android.content.Context
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * F8 — Real weather backed by Open-Meteo (free, no API key required).
 *
 * Uses 8-second timeouts, caps response bodies at 400 KB, and caches results for up to
 * 10 minutes per city so repeated queries stay fast without stale readings.
 */
class WeatherTool(
    @Suppress("unused") private val context: Context,
    private val fetcher: (String) -> String? = ::fetchUrl,
    private val nowMs: () -> Long = System::currentTimeMillis,
) {

    data class GeoLocation(
        val name: String,
        val latitude: Double,
        val longitude: Double,
    )

    private data class CacheEntry(
        val storedAtMs: Long,
        val currentText: String,
        val forecastText: String,
    )

    fun current(city: String): ToolResult {
        val trimmed = city.trim()
        if (trimmed.isEmpty()) {
            return ToolResult(false, "Error: Please name a city so I can check the weather.")
        }
        val key = trimmed.lowercase(Locale.ROOT)
        cached(key)?.let { return ToolResult(true, it.currentText) }
        return fetchAndCache(trimmed, key, includeForecast = false)
    }

    fun forecast(city: String): ToolResult {
        val trimmed = city.trim()
        if (trimmed.isEmpty()) {
            return ToolResult(false, "Error: Please name a city so I can check the forecast.")
        }
        val key = trimmed.lowercase(Locale.ROOT)
        cached(key)?.let { return ToolResult(true, it.forecastText) }
        return fetchAndCache(trimmed, key, includeForecast = true)
    }

    private fun cached(key: String): CacheEntry? {
        val entry = cache[key] ?: return null
        return if (nowMs() - entry.storedAtMs <= CACHE_TTL_MS) {
            entry
        } else {
            cache.remove(key)
            null
        }
    }

    private fun fetchAndCache(city: String, key: String, includeForecast: Boolean): ToolResult {
        val geoUrl = geocodeUrl(city)
        val geoBody = fetcher(geoUrl)
            ?: return ToolResult(false, "Error: weather service did not respond.")
        val location = parseGeocode(geoBody)
            ?: return ToolResult(false, "Error: I could not find \"$city\". Try a bigger city nearby.")

        val forecastBody = fetcher(forecastUrl(location.latitude, location.longitude))
            ?: return ToolResult(false, "Error: weather service did not respond.")

        val currentText = formatCurrent(location.name, forecastBody)
            ?: return ToolResult(false, "Error: weather service returned an unexpected response.")
        val forecastText = formatForecast(location.name, forecastBody) ?: currentText

        cache[key] = CacheEntry(
            storedAtMs = nowMs(),
            currentText = currentText,
            forecastText = forecastText,
        )
        return ToolResult(true, if (includeForecast) forecastText else currentText)
    }

    private fun geocode(city: String): Pair<Double, Double>? {
        val body = fetcher(geocodeUrl(city)) ?: return null
        val loc = parseGeocode(body) ?: return null
        return loc.latitude to loc.longitude
    }

    companion object {
        private const val CACHE_TTL_MS = 10 * 60 * 1000L
        private const val MAX_BODY_BYTES = 400 * 1024

        private val cache = ConcurrentHashMap<String, CacheEntry>()

        private val httpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(8, TimeUnit.SECONDS)
                .readTimeout(8, TimeUnit.SECONDS)
                .writeTimeout(8, TimeUnit.SECONDS)
                .build()
        }

        internal fun clearCache() {
            cache.clear()
        }

        internal fun geocodeUrl(city: String): String {
            val encoded = URLEncoder.encode(city.trim(), "UTF-8")
            return "https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=1&language=en&format=json"
        }

        internal fun forecastUrl(latitude: Double, longitude: Double): String =
            "https://api.open-meteo.com/v1/forecast" +
                "?latitude=$latitude&longitude=$longitude" +
                "&current=temperature_2m,relative_humidity_2m,apparent_temperature,precipitation,weather_code,wind_speed_10m" +
                "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
                "&timezone=auto&forecast_days=3"

        private fun fetchUrl(url: String): String? = runCatching {
            val request = Request.Builder().url(url).get().build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@runCatching null
                val body = response.body ?: return@runCatching null
                val source = body.source()
                source.request(MAX_BODY_BYTES.toLong() + 1L)
                val bytes = source.buffer.clone().readByteArray(
                    minOf(source.buffer.size, MAX_BODY_BYTES.toLong()),
                )
                String(bytes, Charsets.UTF_8)
            }
        }.getOrNull()

        /** Parses Open-Meteo geocoding JSON into [GeoLocation], returning null when no results match. */
        internal fun parseGeocode(json: String): GeoLocation? {
            if (json.isBlank()) return null
            // Prefer org.json when available; fall back to regex for pure JVM unit tests where org.json stubs return defaults
            val fromJson = runCatching {
                val root = JSONObject(json)
                val results = root.optJSONArray("results") ?: return@runCatching null
                if (results.length() == 0) return@runCatching null
                val first = results.optJSONObject(0) ?: return@runCatching null
                val name = first.optString("name")
                val lat = first.optDouble("latitude", Double.NaN)
                val lon = first.optDouble("longitude", Double.NaN)
                if (name.isBlank() || lat.isNaN() || lon.isNaN()) null
                else GeoLocation(name, lat, lon)
            }.getOrNull()
            if (fromJson != null) return fromJson

            if (!json.contains("\"results\"")) return null
            val resultsBlock = Regex("\"results\"\\s*:\\s*\\[(.*?)\\]", RegexOption.DOT_MATCHES_ALL)
                .find(json)?.groupValues?.getOrNull(1)?.trim().orEmpty()
            if (resultsBlock.isEmpty()) return null

            val name = Regex("\"name\"\\s*:\\s*\"([^\"]+)\"").find(resultsBlock)?.groupValues?.getOrNull(1)
                ?: return null
            val lat = Regex("\"latitude\"\\s*:\\s*(-?\\d+(?:\\.\\d+)?)")
                .find(resultsBlock)?.groupValues?.getOrNull(1)?.toDoubleOrNull() ?: return null
            val lon = Regex("\"longitude\"\\s*:\\s*(-?\\d+(?:\\.\\d+)?)")
                .find(resultsBlock)?.groupValues?.getOrNull(1)?.toDoubleOrNull() ?: return null
            return GeoLocation(name, lat, lon)
        }

        internal fun formatCurrent(cityName: String, json: String): String? {
            if (json.isBlank()) return null
            val parsed = runCatching {
                val root = JSONObject(json)
                val cur = root.optJSONObject("current") ?: return@runCatching null
                val temp = cur.optDouble("temperature_2m", Double.NaN)
                if (temp.isNaN()) return@runCatching null
                val feels = cur.optDouble("apparent_temperature", temp)
                val humidity = cur.optInt("relative_humidity_2m", -1)
                val code = cur.optInt("weather_code", -1)
                val wind = cur.optDouble("wind_speed_10m", Double.NaN)

                val daily = root.optJSONObject("daily")
                val minArr = daily?.optJSONArray("temperature_2m_min")
                val maxArr = daily?.optJSONArray("temperature_2m_max")
                val rainArr = daily?.optJSONArray("precipitation_probability_max")
                val todayMin = if (minArr != null && minArr.length() > 0) minArr.optDouble(0, Double.NaN) else Double.NaN
                val todayMax = if (maxArr != null && maxArr.length() > 0) maxArr.optDouble(0, Double.NaN) else Double.NaN
                val todayRain = if (rainArr != null && rainArr.length() > 0) rainArr.optInt(0, -1) else -1

                buildCurrentSentence(
                    cityName = cityName,
                    temp = temp,
                    feels = feels,
                    code = code,
                    humidity = humidity,
                    wind = wind,
                    todayMin = todayMin,
                    todayMax = todayMax,
                    todayRain = todayRain,
                )
            }.getOrNull()
            if (!parsed.isNullOrBlank()) return parsed

            // Regex fallback for JVM unit tests without full org.json runtime
            val curSection = Regex("\"current\"\\s*:\\s*\\{([^}]*)\\}", RegexOption.DOT_MATCHES_ALL)
                .find(json)?.groupValues?.getOrNull(1) ?: return null
            val temp = extractNumber(curSection, "temperature_2m") ?: return null
            val feels = extractNumber(curSection, "apparent_temperature") ?: temp
            val humidity = extractNumber(curSection, "relative_humidity_2m")?.roundToInt() ?: -1
            val code = extractNumber(curSection, "weather_code")?.roundToInt() ?: -1
            val wind = extractNumber(curSection, "wind_speed_10m") ?: Double.NaN

            val dailySection = Regex("\"daily\"\\s*:\\s*\\{([^}]*)\\}", RegexOption.DOT_MATCHES_ALL)
                .find(json)?.groupValues?.getOrNull(1).orEmpty()
            val todayMin = extractFirstArrayNumber(dailySection, "temperature_2m_min") ?: Double.NaN
            val todayMax = extractFirstArrayNumber(dailySection, "temperature_2m_max") ?: Double.NaN
            val todayRain = extractFirstArrayNumber(dailySection, "precipitation_probability_max")?.roundToInt() ?: -1

            return buildCurrentSentence(
                cityName = cityName,
                temp = temp,
                feels = feels,
                code = code,
                humidity = humidity,
                wind = wind,
                todayMin = todayMin,
                todayMax = todayMax,
                todayRain = todayRain,
            )
        }

        internal fun formatForecast(cityName: String, json: String): String? {
            val base = formatCurrent(cityName, json) ?: return null
            val extra = runCatching {
                val daily = JSONObject(json).optJSONObject("daily") ?: return@runCatching ""
                val mins = daily.optJSONArray("temperature_2m_min") ?: return@runCatching ""
                val maxs = daily.optJSONArray("temperature_2m_max") ?: return@runCatching ""
                val rains = daily.optJSONArray("precipitation_probability_max")
                if (mins.length() < 2 || maxs.length() < 2) return@runCatching ""
                val parts = mutableListOf<String>()
                val labels = listOf("Today", "Tomorrow", "Day 3")
                for (i in 1 until minOf(mins.length(), maxs.length(), 3)) {
                    val lo = mins.optDouble(i).roundToInt()
                    val hi = maxs.optDouble(i).roundToInt()
                    val rain = if (rains != null && i < rains.length()) ", ${rains.optInt(i)}% rain" else ""
                    parts += "${labels[i]} ${lo}–${hi}°C$rain"
                }
                if (parts.isEmpty()) "" else " " + parts.joinToString("; ") + "."
            }.getOrDefault("")
            return base + extra
        }

        private fun buildCurrentSentence(
            cityName: String,
            temp: Double,
            feels: Double,
            code: Int,
            humidity: Int,
            wind: Double,
            todayMin: Double,
            todayMax: Double,
            todayRain: Int,
        ): String {
            val sb = StringBuilder()
            sb.append("$cityName: ${temp.roundToInt()}°C, feels like ${feels.roundToInt()}°C")
            if (code >= 0) sb.append(", ${describeCode(code)}")
            if (humidity >= 0) sb.append(", $humidity% humidity")
            if (!wind.isNaN()) sb.append(", wind ${wind.roundToInt()} km/h")
            sb.append(".")
            if (!todayMin.isNaN() && !todayMax.isNaN()) {
                sb.append(" Today ${todayMin.roundToInt()}–${todayMax.roundToInt()}°C")
                if (todayRain >= 0) sb.append(", $todayRain% chance of rain")
                sb.append(".")
            }
            return sb.toString()
        }

        private fun extractNumber(section: String, key: String): Double? =
            Regex("\"$key\"\\s*:\\s*(-?\\d+(?:\\.\\d+)?)")
                .find(section)?.groupValues?.getOrNull(1)?.toDoubleOrNull()

        private fun extractFirstArrayNumber(section: String, key: String): Double? =
            Regex("\"$key\"\\s*:\\s*\\[\\s*(-?\\d+(?:\\.\\d+)?)")
                .find(section)?.groupValues?.getOrNull(1)?.toDoubleOrNull()

        /** Maps Open-Meteo WMO weather interpretation codes (0..99) to short spoken phrases. */
        fun describeCode(code: Int): String = when (code) {
            0 -> "clear sky"
            1 -> "mainly clear"
            2 -> "partly cloudy"
            3 -> "overcast"
            45, 48 -> "fog"
            51, 53, 55, 56, 57 -> "drizzle"
            61 -> "light rain"
            63 -> "moderate rain"
            65 -> "heavy rain"
            66, 67 -> "freezing rain"
            71, 73, 75, 77 -> "snow"
            80, 81, 82 -> "rain showers"
            85, 86 -> "snow showers"
            95, 96, 99 -> "thunderstorm"
            else -> "changeable weather"
        }
    }
}
