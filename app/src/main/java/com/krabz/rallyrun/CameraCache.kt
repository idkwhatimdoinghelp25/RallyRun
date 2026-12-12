package com.krabz.rallyrun

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Separate downloaded feed: never merges into or clears the user's personal notes. */
class CameraCache(context: Context) {
    private val file = AtomicFile(File(context.filesDir,"au_camera_cache.json"))
    fun read(): CameraSnapshot? = try {
        run {
            val bytes = file.openRead().use { input ->
                val out = java.io.ByteArrayOutputStream(); val buffer = ByteArray(8192)
                while (true) {
                    val n = input.read(buffer); if (n < 0) break
                    require(out.size()+n <= 6_000_000); out.write(buffer,0,n)
                }
                out.toString("UTF-8")
            }
            val root = JSONObject(bytes)
            val points = RoadAlerts.decode(root.getJSONArray("points").toString(),AustraliaCameras.LIMIT)
            if (points.isEmpty() || root.optLong("downloaded_at") <= 0) null
            else CameraSnapshot(points,root.getLong("downloaded_at"),root.optString("osm_timestamp","unavailable"))
        }
    } catch (_: Exception) { null }

    fun save(snapshot: CameraSnapshot) {
        require(snapshot.points.isNotEmpty() && snapshot.points.size <= AustraliaCameras.LIMIT)
        val data = JSONObject().put("downloaded_at",snapshot.downloadedAt).put("osm_timestamp",snapshot.osmTimestamp)
            .put("source",AustraliaCameras.ENDPOINT).put("copyright","© OpenStreetMap contributors")
            .put("licence","ODbL-1.0").put("licence_url",AustraliaCameras.COPYRIGHT_URL)
            .put("points",JSONArray(RoadAlerts.encode(snapshot.points))).toString().toByteArray(Charsets.UTF_8)
        val stream = file.startWrite()
        try { stream.write(data); file.finishWrite(stream) }
        catch (error: Exception) { file.failWrite(stream); throw error }
    }
}