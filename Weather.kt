package com.pametnidom

import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.time.LocalDate

data class Day(val label: String, val code: Int, val max: Double, val min: Double)

data class Weather(
    val temp: Double,
    val feels: Double,
    val humidity: Int,
    val wind: Double,
    val code: Int,
    val days: List<Day>,
)

enum class WIcon { SUN, PART, CLOUD, FOG, RAIN, SNOW, STORM }

fun wIcon(c: Int): WIcon = when (c) {
    0 -> WIcon.SUN
    1, 2 -> WIcon.PART
    3 -> WIcon.CLOUD
    45, 48 -> WIcon.FOG
    in 51..67, in 80..82 -> WIcon.RAIN
    in 71..77, 85, 86 -> WIcon.SNOW
    in 95..99 -> WIcon.STORM
    else -> WIcon.CLOUD
}

fun wText(c: Int): String = when (c) {
    0 -> "Vedro"
    1 -> "Pretežno vedro"
    2 -> "Djelimično oblačno"
    3 -> "Oblačno"
    45, 48 -> "Magla"
    in 51..57 -> "Rosulja"
    in 61..67 -> "Kiša"
    in 71..77, 85, 86 -> "Snijeg"
    in 80..82 -> "Pljuskovi"
    in 95..99 -> "Grmljavina"
    else -> "Promjenjivo"
}

/** Open-Meteo: besplatno, bez API ključa. */
object WeatherApi {
    private val dayNames = arrayOf("pon", "uto", "sri", "čet", "pet", "sub", "ned")

    private fun get(url: String): JSONObject {
        val text = Net.http.newCall(Request.Builder().url(url).build()).execute().use {
            if (!it.isSuccessful) throw Exception("HTTP ${it.code}")
            it.body?.string().orEmpty()
        }
        return JSONObject(text)
    }

    fun geocode(city: String): Pair<Double, Double>? {
        val url = "https://geocoding-api.open-meteo.com/v1/search?count=1&language=bs&name=" +
            URLEncoder.encode(city, "UTF-8")
        val arr = get(url).optJSONArray("results") ?: return null
        if (arr.length() == 0) return null
        val o = arr.getJSONObject(0)
        return Pair(o.getDouble("latitude"), o.getDouble("longitude"))
    }

    fun fetch(lat: Double, lon: Double): Weather {
        val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
            "&current=temperature_2m,apparent_temperature,relative_humidity_2m,wind_speed_10m,weather_code" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=6"
        val j = get(url)
        val cur = j.getJSONObject("current")
        val d = j.getJSONObject("daily")
        val times = d.getJSONArray("time")
        val codes = d.getJSONArray("weather_code")
        val maxs = d.getJSONArray("temperature_2m_max")
        val mins = d.getJSONArray("temperature_2m_min")
        val days = (1 until times.length()).map { i ->
            val dow = LocalDate.parse(times.getString(i)).dayOfWeek.value
            Day(dayNames[dow - 1], codes.getInt(i), maxs.getDouble(i), mins.getDouble(i))
        }
        return Weather(
            temp = cur.getDouble("temperature_2m"),
            feels = cur.getDouble("apparent_temperature"),
            humidity = cur.getInt("relative_humidity_2m"),
            wind = cur.getDouble("wind_speed_10m"),
            code = cur.getInt("weather_code"),
            days = days,
        )
    }
}
