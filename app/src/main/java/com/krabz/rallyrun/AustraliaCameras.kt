package com.krabz.rallyrun

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class CameraSnapshot(val points: List<RoadAlert>, val downloadedAt: Long, val osmTimestamp: String)

/** Fixed mapped camera nodes, not live police, mobile deployments or a completeness guarantee. */
object AustraliaCameras {
    const val LIMIT = 10_000
    const val ENDPOINT = "https://overpass.private.coffee/api/interpreter"
    const val COPYRIGHT_URL = "https://www.openstreetmap.org/copyright"
    const val SOURCE = "© OpenStreetMap contributors · ODbL · unverified"
    const val QUERY = "[out:json][timeout:45];area[\"ISO3166-1\"=\"AU\"][\"admin_level\"=\"2\"]->.au;node[\"highway\"=\"speed_camera\"](area.au);out body 10001;"

    fun parse(text: String, now: Long): CameraSnapshot {
        require(text.trimStart().startsWith("{")) { "The camera service returned an error page. No cached data was changed. Try later." }
        val root = JSONObject(text)
        require(root.optString("remark").isBlank()) { "The camera service returned an incomplete result. The previous cache was kept." }
        val elements = root.optJSONArray("elements") ?: throw IllegalArgumentException("No camera dataset in the service response.")
        require(elements.length() <= LIMIT) { "Dataset exceeds $LIMIT points. The previous cache was kept." }
        val points = linkedMapOf<String,RoadAlert>()
        for (index in 0 until elements.length()) {
            val element = elements.optJSONObject(index) ?: continue
            val tags = element.optJSONObject("tags") ?: continue
            if (element.optString("type") != "node" || tags.optString("highway") != "speed_camera") continue
            val id = element.optLong("id",0)
            val lat = element.optDouble("lat",Double.NaN); val lon = element.optDouble("lon",Double.NaN)
            if (id <= 0 || !RoadAlerts.validPoint(lat,lon)) continue
            val label = tags.optString("name").ifBlank { tags.optString("ref").ifBlank { "Mapped fixed camera" } }.take(80)
            val key = "osm:node:$id"
            points[key] = RoadAlert(key,lat,lon,label,"camera",now,0,SOURCE)
        }
        require(points.isNotEmpty()) { "No valid Australian camera points returned. This does not mean there are no cameras. The previous cache was kept." }
        return CameraSnapshot(points.values.toList(),now,root.optJSONObject("osm3s")?.optString("timestamp_osm_base")?.take(40) ?: "unavailable")
    }

    fun download(now: Long = System.currentTimeMillis()): CameraSnapshot {
        val connection = URL(ENDPOINT).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000; connection.readTimeout = 65_000
            connection.instanceFollowRedirects = false
            connection.requestMethod = "POST"; connection.doOutput = true
            connection.setRequestProperty("User-Agent","RallyRun/0.8 (https://github.com/idkwhatimdoinghelp25/RallyRun)")
            connection.setRequestProperty("Accept","application/json")
            connection.setRequestProperty("Content-Type","application/x-www-form-urlencoded; charset=UTF-8")
            val body = ("data="+URLEncoder.encode(QUERY,"UTF-8")).toByteArray(Charsets.UTF_8)
            connection.setFixedLengthStreamingMode(body.size)
            connection.outputStream.use { it.write(body) }
            require(connection.responseCode == 200) { "Camera service unavailable (HTTP ${connection.responseCode}). The previous cache was kept." }
            val bytes = java.io.ByteArrayOutputStream()
            connection.inputStream.use { input ->
                val buffer = ByteArray(8192)
                while (true) {
                    val n = input.read(buffer); if (n < 0) break
                    require(bytes.size()+n <= 6_000_000) { "Camera response is too large. The previous cache was kept." }
                    bytes.write(buffer,0,n)
                }
            }
            return parse(bytes.toString("UTF-8"),now)
        } finally { connection.disconnect() }
    }
}