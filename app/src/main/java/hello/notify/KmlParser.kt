package hello.notify

import org.osmdroid.util.GeoPoint
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.InputStream

data class KmlZone(
    val name: String,
    val points: List<GeoPoint>
)

object KmlParser {
    fun parse(input: InputStream): List<KmlZone> {
        val zones = mutableListOf<KmlZone>()
        val factory = XmlPullParserFactory.newInstance()
        val parser = factory.newPullParser()
        parser.setInput(input, "UTF-8")

        var currentName = "Zone"
        var inName = false
        var inCoordinates = false
        val sb = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "name"        -> inName = true
                    "coordinates" -> { inCoordinates = true; sb.clear() }
                }
                XmlPullParser.TEXT -> {
                    if (inName) { currentName = parser.text.trim(); inName = false }
                    if (inCoordinates) sb.append(parser.text)
                }
                XmlPullParser.END_TAG -> when (parser.name) {
                    "coordinates" -> {
                        inCoordinates = false
                        val pts = sb.toString().trim()
                            .split(Regex("\\s+"))
                            .mapNotNull { coord ->
                                val p = coord.split(",")
                                if (p.size >= 2) {
                                    val lon = p[0].toDoubleOrNull()
                                    val lat = p[1].toDoubleOrNull()
                                    if (lat != null && lon != null) GeoPoint(lat, lon) else null
                                } else null
                            }
                        if (pts.size >= 3) zones.add(KmlZone(currentName, pts))
                        currentName = "Zone"
                    }
                }
            }
            event = parser.next()
        }
        return zones
    }

    /** Point-in-polygon ray casting */
    fun isInsideZone(zone: KmlZone, lat: Double, lon: Double): Boolean {
        val pts = zone.points
        var inside = false
        var j = pts.size - 1
        for (i in pts.indices) {
            val xi = pts[i].longitude; val yi = pts[i].latitude
            val xj = pts[j].longitude; val yj = pts[j].latitude
            if ((yi > lat) != (yj > lat) && lon < (xj - xi) * (lat - yi) / (yj - yi) + xi)
                inside = !inside
            j = i
        }
        return inside
    }
}
