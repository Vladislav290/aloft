package io.github.aloft.data

import org.json.JSONObject
import java.text.Normalizer
import java.time.OffsetDateTime

/**
 * Official warnings from the national weather services, through MeteoAlarm (EUMETNET, CC BY 4.0).
 * Each country has one feed; warnings are matched to the place by area name.
 */
object Alerts {
    /** ISO 3166 country code to MeteoAlarm feed name. */
    val FEEDS = mapOf(
        "at" to "austria", "be" to "belgium", "ba" to "bosnia-herzegovina", "bg" to "bulgaria",
        "hr" to "croatia", "cy" to "cyprus", "cz" to "czechia", "dk" to "denmark", "ee" to "estonia",
        "fi" to "finland", "fr" to "france", "de" to "germany", "gr" to "greece", "hu" to "hungary",
        "is" to "iceland", "ie" to "ireland", "il" to "israel", "it" to "italy", "lv" to "latvia",
        "lt" to "lithuania", "lu" to "luxembourg", "mt" to "malta", "md" to "moldova", "me" to "montenegro",
        "nl" to "netherlands", "mk" to "republic-of-north-macedonia", "no" to "norway", "pl" to "poland",
        "pt" to "portugal", "ro" to "romania", "rs" to "serbia", "sk" to "slovakia", "si" to "slovenia",
        "es" to "spain", "se" to "sweden", "ch" to "switzerland", "gb" to "united-kingdom", "ua" to "ukraine",
    )

    fun feedUrl(countryCode: String): String? =
        FEEDS[countryCode.lowercase()]?.let { "https://feeds.meteoalarm.org/api/v1/warnings/feeds-$it" }

    fun parse(json: JSONObject, areas: List<String>, language: String, now: Long): List<Alert> {
        val wanted = areas.map(::norm).filter { it.length >= 4 }
        if (wanted.isEmpty()) return emptyList()
        val out = mutableListOf<Alert>()
        val warnings = json.optJSONArray("warnings") ?: return emptyList()
        for (i in 0 until warnings.length()) {
            val infos = warnings.optJSONObject(i)?.optJSONObject("alert")?.optJSONArray("info") ?: continue
            val all = List(infos.length()) { infos.getJSONObject(it) }
            val info = all.firstOrNull { it.optString("language").startsWith(language, true) }
                ?: all.firstOrNull { it.optString("language").startsWith("en", true) }
                ?: all.firstOrNull() ?: continue

            val areaNames = info.optJSONArray("area")?.let { a ->
                List(a.length()) { norm(a.getJSONObject(it).optString("areaDesc")) }
            }.orEmpty()
            if (areaNames.none { area -> wanted.any { w -> area == w || area.contains(w) || w.contains(area) && area.length >= 4 } }) continue

            val expires = time(info.optString("expires")) ?: continue
            if (expires < now) continue
            val level = level(info)
            if (level < 2) continue
            out += Alert(
                event = info.optString("event"),
                headline = info.optString("headline").ifBlank { info.optString("event") },
                description = info.optString("description"),
                level = level,
                onset = time(info.optString("onset")) ?: time(info.optString("effective")) ?: now,
                expires = expires,
                sender = info.optString("senderName"),
            )
        }
        return out.distinctBy { it.event to it.onset }.sortedWith(compareByDescending<Alert> { it.level }.thenBy { it.onset })
    }

    private fun level(info: JSONObject): Int {
        val params = info.optJSONArray("parameter") ?: return 0
        for (i in 0 until params.length()) {
            val p = params.getJSONObject(i)
            if (p.optString("valueName") == "awareness_level") {
                return p.optString("value").substringBefore(';').trim().toIntOrNull() ?: 0
            }
        }
        return 0
    }

    private fun time(s: String): Long? = runCatching { OffsetDateTime.parse(s).toEpochSecond() }.getOrNull()

    fun norm(s: String): String = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()
}
