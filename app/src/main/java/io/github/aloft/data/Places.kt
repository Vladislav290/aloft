package io.github.aloft.data

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.Locale

/** A named place with, when one exists, a scenic photo of it. */
data class Place(
    val name: String,
    val countryCode: String,
    /** Names of the city, district, region and so on, used to match official warnings. */
    val areas: List<String>,
    val wikidata: String?,
    val photo: File?,
    val credit: String?,
)

/**
 * Finds the town for a coordinate (OpenStreetMap Nominatim) and a view of it from Wikidata:
 * an aerial view first, then a panorama, then the town's main image. Photos come from
 * Wikimedia Commons under free licences, with the author credited on screen.
 *
 * Everything is cached on disk, so a place is looked up once, not on every refresh.
 */
class Places(private val context: Context) {
    private val dir = File(context.filesDir, "places").apply { mkdirs() }

    private fun cacheFile(lat: Double, lon: Double) =
        File(dir, String.format(Locale.US, "%.2f_%.2f_%s.json", lat, lon, Locale.getDefault().language))

    /** The place from disk only, for instant start-up. */
    fun cachedOnly(lat: Double, lon: Double): Place? =
        (cacheFile(lat, lon).takeIf(File::exists) ?: anyLanguage(lat, lon))
            ?.let { runCatching { fromJson(JSONObject(it.readText())) }.getOrNull() }

    /** The same place saved in another language: better than no name and photo until the refresh. */
    private fun anyLanguage(lat: Double, lon: Double): File? {
        val key = String.format(Locale.US, "%.2f_%.2f", lat, lon)
        return dir.listFiles { f -> f.name == "$key.json" || f.name.startsWith(key + "_") }?.maxByOrNull { it.lastModified() }
    }

    /** Some authors are stored as "Photo: Name"; the app adds that word itself. */
    private fun cleanCredit(s: String) = s.replace(Regex("^(photo|foto)\\s*:\\s*", RegexOption.IGNORE_CASE), "")

    suspend fun lookup(lat: Double, lon: Double): Place {
        val cache = cacheFile(lat, lon)
        if (cache.exists()) {
            val cached = runCatching { fromJson(JSONObject(cache.readText())) }.getOrNull()
            // A missing photo is retried once a day, in case Wikimedia was only busy.
            val fresh = System.currentTimeMillis() - cache.lastModified() < 24 * 3600_000L
            if (cached != null && (cached.photo != null || cached.wikidata == null || fresh)) return cached
        }

        val lang = Locale.getDefault().language
        val geo = JSONObject(
            Http.text(
                "https://nominatim.openstreetmap.org/reverse?format=jsonv2&zoom=10&extratags=1&addressdetails=1" +
                    "&accept-language=$lang,en&lat=$lat&lon=$lon",
            ),
        )
        val address = geo.optJSONObject("address") ?: JSONObject()
        val name = listOf("city", "town", "village", "municipality", "county", "state")
            .firstNotNullOfOrNull { address.optString(it).takeIf(String::isNotBlank) }
            ?: geo.optString("name").ifBlank { "—" }
        val areas = listOf(
            "city", "town", "village", "municipality", "city_district", "district",
            "county", "state_district", "state", "region",
        ).mapNotNull { address.optString(it).takeIf(String::isNotBlank) }.distinct()
        val qid = geo.optJSONObject("extratags")?.optString("wikidata")?.takeIf { it.startsWith("Q") }

        var photo: File? = null
        var credit: String? = null
        if (qid != null) {
            runCatching { scenicPhoto(qid) }.getOrNull()?.let { (file, c) ->
                photo = file
                credit = c
            }
        }

        val place = Place(name, address.optString("country_code").lowercase(), areas, qid, photo, credit)
        cache.writeText(toJson(place).toString())
        return place
    }

    private suspend fun scenicPhoto(qid: String): Pair<File, String>? {
        val file = File(dir, "$qid.jpg")
        val creditFile = File(dir, "$qid.credit")
        if (file.exists() && creditFile.exists()) return file to creditFile.readText()

        val entity = JSONObject(Http.text("https://www.wikidata.org/wiki/Special:EntityData/$qid.json"))
            .getJSONObject("entities").getJSONObject(qid)
        val claims = entity.optJSONObject("claims") ?: return null
        val title = IMAGE_PROPERTIES.firstNotNullOfOrNull { prop ->
            claims.optJSONArray(prop)?.optJSONObject(0)
                ?.optJSONObject("mainsnak")?.optJSONObject("datavalue")?.optString("value")
                ?.takeIf { it.isNotBlank() }
        } ?: return null

        val info = JSONObject(
            Http.text(
                "https://commons.wikimedia.org/w/api.php?action=query&format=json&prop=imageinfo" +
                    "&iiprop=url|extmetadata&iiextmetadatafilter=LicenseShortName|Artist&iiurlwidth=1600" +
                    "&titles=" + URLEncoder.encode("File:$title", "UTF-8"),
            ),
        ).getJSONObject("query").getJSONObject("pages").let { pages ->
            pages.getJSONObject(pages.keys().next()).getJSONArray("imageinfo").getJSONObject(0)
        }
        val url = info.optString("thumburl").ifBlank { info.getString("url") }
        val meta = info.optJSONObject("extmetadata")
        val artist = meta?.optJSONObject("Artist")?.optString("value").orEmpty().stripHtml()
        val license = meta?.optJSONObject("LicenseShortName")?.optString("value").orEmpty()
        val credit = listOf(cleanCredit(artist).ifBlank { "Wikimedia Commons" }, license)
            .filter(String::isNotBlank).joinToString(" · ")

        Http.download(url, file)
        creditFile.writeText(credit)
        return file to credit
    }

    private fun toJson(p: Place) = JSONObject()
        .put("name", p.name)
        .put("cc", p.countryCode)
        .put("areas", p.areas.joinToString("\u001f"))
        .put("qid", p.wikidata ?: "")
        .put("photo", p.photo?.absolutePath ?: "")
        .put("credit", p.credit ?: "")

    private fun fromJson(o: JSONObject) = Place(
        name = o.getString("name"),
        countryCode = o.optString("cc"),
        areas = o.optString("areas").split('\u001f').filter(String::isNotBlank),
        wikidata = o.optString("qid").ifBlank { null },
        photo = o.optString("photo").ifBlank { null }?.let(::File)?.takeIf(File::exists),
        credit = cleanCredit(o.optString("credit")).ifBlank { null },
    )

    companion object {
        /** Aerial view, panoramic view, image, Wikivoyage banner. */
        val IMAGE_PROPERTIES = listOf("P8592", "P4291", "P18", "P948")

        fun String.stripHtml(): String =
            replace(Regex("<[^>]*>"), "").replace("&amp;", "&").replace("&quot;", "\"")
                .replace(Regex("\\s+"), " ").trim()
    }
}
