package io.github.aloft.data

import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale

data class City(val name: String, val region: String, val country: String, val lat: Double, val lon: Double)

/** Place search through Open-Meteo's free geocoder (GeoNames data), in the phone's language. */
object CitySearch {
    suspend fun find(query: String): List<City> {
        val q = query.trim()
        if (q.length < 2) return emptyList()
        val lang = Locale.getDefault().language
        val json = JSONObject(
            Http.text(
                "https://geocoding-api.open-meteo.com/v1/search?count=10&format=json&language=$lang&name=" +
                    URLEncoder.encode(q, "UTF-8"),
            ),
        )
        return parse(json)
    }

    fun parse(json: JSONObject): List<City> {
        val results = json.optJSONArray("results") ?: return emptyList()
        return List(results.length()) { i ->
            val o = results.getJSONObject(i)
            City(
                name = o.optString("name"),
                region = o.optString("admin1"),
                country = o.optString("country"),
                lat = o.getDouble("latitude"),
                lon = o.getDouble("longitude"),
            )
        }
    }
}
