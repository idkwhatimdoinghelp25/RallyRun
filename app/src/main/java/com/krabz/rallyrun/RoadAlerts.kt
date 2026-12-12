package com.krabz.rallyrun

import org.json.JSONArray
import org.json.JSONObject

data class RoadAlert(val id: String, val latitude: Double, val longitude: Double,
    val label: String, val kind: String, val createdAt: Long, val expiresAt: Long = 0,
    val source: String = "Personal note") {
    fun active(now: Long) = expiresAt == 0L || expiresAt > now
}

object RoadAlerts {
    const val LIMIT = 2000
    fun validPoint(lat: Double, lon: Double) = lat.isFinite() && lon.isFinite() && lat in -90.0..90.0 && lon in -180.0..180.0
    fun eligibleFix(ageMs: Long, accuracy: Float) = ageMs in 0..15_000 && accuracy.isFinite() && accuracy in 0f..75f
    fun nearby(alerts: List<RoadAlert>, lat: Double, lon: Double, now: Long): List<Pair<RoadAlert, Double>> {
        if (!validPoint(lat,lon)) return emptyList()
        return alerts.filter { it.active(now) }.map { it to RouteMath.distanceMetres(lat,lon,it.latitude,it.longitude) }
            .filter { it.second <= 500.0 }.sortedBy { it.second }
    }
    fun encode(alerts: List<RoadAlert>): String = JSONArray().apply {
        alerts.forEach { a -> put(JSONObject().put("id",a.id).put("lat",a.latitude).put("lon",a.longitude)
            .put("label",a.label).put("kind",a.kind).put("created",a.createdAt).put("expires",a.expiresAt).put("source",a.source)) }
    }.toString()
    fun decode(text: String, limit: Int = LIMIT): List<RoadAlert> {
        val array = JSONArray(text)
        return (0 until minOf(array.length(),limit)).mapNotNull { i ->
            val a = array.optJSONObject(i) ?: return@mapNotNull null
            val lat = a.optDouble("lat",Double.NaN); val lon = a.optDouble("lon",Double.NaN)
            if (!validPoint(lat,lon) || a.optString("id").isBlank()) return@mapNotNull null
            RoadAlert(a.getString("id"),lat,lon,a.optString("label","Saved camera").take(80),
                a.optString("kind","camera"),a.optLong("created"),a.optLong("expires"),a.optString("source","Personal note"))
        }
    }
    /** A deliberately explicit schema: no guessing that arbitrary map points are cameras. */
    fun importGeoJson(text: String, now: Long): List<RoadAlert> {
        val root = JSONObject(text)
        require(root.optString("type") == "FeatureCollection") { "Choose a GeoJSON FeatureCollection." }
        val features = root.optJSONArray("features") ?: throw IllegalArgumentException("No GeoJSON features found.")
        require(features.length() <= 10_000) { "Use a smaller camera file (at most 10,000 features)." }
        val result = linkedMapOf<String,RoadAlert>()
        for (i in 0 until features.length()) {
            val f = features.optJSONObject(i) ?: continue
            val geometry = f.optJSONObject("geometry") ?: continue
            if (geometry.optString("type") != "Point") continue
            val properties = f.optJSONObject("properties") ?: continue
            val isCamera = properties.optString("highway") == "speed_camera" ||
                properties.optString("enforcement") in listOf("maxspeed","traffic_signals") ||
                properties.optString("alert_type") in listOf("camera","speed_camera","red_light_camera")
            if (!isCamera) continue
            val coordinates = geometry.optJSONArray("coordinates") ?: continue
            val lon = coordinates.optDouble(0,Double.NaN); val lat = coordinates.optDouble(1,Double.NaN)
            if (!validPoint(lat,lon)) continue
            val id = "import:"+java.lang.String.format(java.util.Locale.ROOT,"%.6f:%.6f",lat,lon)
            result[id] = RoadAlert(id,lat,lon,properties.optString("name","Imported camera").ifBlank { "Imported camera" }.take(80),
                "camera",now,0,"Imported file · unverified")
            require(result.size <= LIMIT) { "Import at most $LIMIT camera points at a time." }
        }
        require(result.isNotEmpty()) { "No explicitly tagged camera points found. See the format help." }
        return result.values.toList()
    }
}