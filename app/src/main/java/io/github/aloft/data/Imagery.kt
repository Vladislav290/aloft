package io.github.aloft.data

import org.json.JSONObject

/** A free aerial imagery service: XYZ tile template, deepest zoom, and the credit it asks for. */
data class Imagery(val url: String, val maxZoom: Int, val credit: String) {
    fun toJson(): JSONObject = JSONObject().put("url", url).put("maxZoom", maxZoom).put("credit", credit)

    companion object {
        /** Sentinel-2 cloudless 2016, about 10 m per pixel: covers everything, soft up close. */
        val EUROPE = Imagery(
            "https://tiles.maps.eox.at/wmts/1.0.0/s2cloudless_3857/default/g/{z}/{y}/{x}.jpg", 14,
            "Sentinel-2 cloudless by EOX (contains modified Copernicus Sentinel data 2016 & 2017)",
        )

        private fun wmts(base: String, layer: String, style: String, set: String, matrix: String = "{z}") =
            "$base?SERVICE=WMTS&REQUEST=GetTile&VERSION=1.0.0&LAYER=$layer&STYLE=$style&TILEMATRIXSET=$set" +
                "&FORMAT=image/jpeg&TILEMATRIX=$matrix&TILEROW={y}&TILECOL={x}"

        /** Open orthophotos of national mapping agencies, 20 to 30 cm per pixel, no key needed. */
        private val NATIONAL = mapOf(
            "at" to Imagery(
                "https://mapsneu.wien.gv.at/basemap/bmaporthofoto30cm/normal/google3857/{z}/{y}/{x}.jpeg", 19, "basemap.at",
            ),
            "ch" to Imagery(
                "https://wmts.geo.admin.ch/1.0.0/ch.swisstopo.swissimage/default/current/3857/{z}/{x}/{y}.jpeg", 19, "swisstopo",
            ),
            "fr" to Imagery(
                wmts("https://data.geopf.fr/wmts", "ORTHOIMAGERY.ORTHOPHOTOS", "normal", "PM"), 19, "IGN-F/Géoportail",
            ),
            "nl" to Imagery(
                "https://service.pdok.nl/hwh/luchtfotorgb/wmts/v1_0/Actueel_orthoHR/EPSG:3857/{z}/{x}/{y}.jpeg", 19,
                "Beeldmateriaal.nl / PDOK",
            ),
            "es" to Imagery(
                wmts("https://www.ign.es/wmts/pnoa-ma", "OI.OrthoimageCoverage", "default", "GoogleMapsCompatible"), 19,
                "PNOA, © Instituto Geográfico Nacional",
            ),
            "pl" to Imagery(
                wmts(
                    "https://mapy.geoportal.gov.pl/wss/service/PZGIK/ORTO/WMTS/StandardResolution",
                    "ORTOFOTOMAPA", "default", "EPSG:3857", "EPSG:3857:{z}",
                ),
                19, "GUGiK / geoportal.gov.pl",
            ),
        )

        /** Detailed imagery for a country, or null where only [EUROPE] is available. */
        fun national(countryCode: String?): Imagery? = NATIONAL[countryCode?.lowercase()]
    }
}
