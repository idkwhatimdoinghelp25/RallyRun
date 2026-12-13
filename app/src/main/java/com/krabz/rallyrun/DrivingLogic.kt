package com.krabz.rallyrun

import kotlin.math.*

/** Pure GPS validation shared by the live speed display and guidance, never replay. */
object DrivingGps {
    fun fresh(f: TripFix, now: Long): Boolean = RoadAlerts.validPoint(f.lat,f.lon) &&
        f.timeMs>=0 && now-f.timeMs in 0..5_000 && f.accuracy.isFinite() && f.accuracy in 0.0..25.0
    fun speed(f: TripFix?, now: Long): Double? {
        if (f==null || !fresh(f,now)) return null
        return f.speedMps?.takeIf { it.isFinite() && it in 0.0..100.0 &&
            (f.speedAccuracy==null || (f.speedAccuracy.isFinite() && f.speedAccuracy in 0.0..3.0)) }
    }
    fun display(mps: Double?, imperial: Boolean): String = mps?.let {
        (it*(if (imperial) 2.236936292 else 3.6)).roundToInt().toString()
    } ?: "—"
    fun guidanceFresh(f: TripFix,now: Long): Boolean = fresh(f,now) && now-f.timeMs<=2_000
}

data class LiveGuidance(val status: String, val speech: String? = null)

/** Conservative foreground route projection, NOT lane-level navigation or automatic rerouting.
 * Requires successive fresh fixes and forward travel. Intersections/nearby route branches,
 * off-route fixes, backwards travel and implausible jumps mute cues. No track is retained.
 */
class LiveRouteGuide(private val path: ReplayPath, private val cues: List<BendCue>) {
    private data class Match(val progress: Double,val error: Double,val heading: Double)
    private var previous: TripFix?=null
    private var progress: Double?=null
    private var confidence=0
    private var directionAnchor: TripFix?=null
    private var travelHeading: Double?=null
    private val announced=mutableSetOf<Int>()
    init { require(path.points.size<=25_000);require(path.length.isFinite() && path.length>0) }
    fun pause() { previous=null;directionAnchor=null;travelHeading=null;confidence=0 }
    private fun quiet(message: String): LiveGuidance { pause();return LiveGuidance(message) }
    private fun match(f: TripFix): Match? {
        val scale=111_195.0;val cosine=cos(Math.toRadians(f.lat)).coerceAtLeast(0.01)
        val matches=ArrayList<Match>()
        for (i in 0 until path.points.lastIndex) {
            val a=path.points[i];val b=path.points[i+1]
            // Fast bounding check before projecting segments; long segments remain eligible.
            val ay=(a.latitude-f.lat)*scale;val by=(b.latitude-f.lat)*scale
            if (min(ay,by)>35 || max(ay,by)< -35) continue
            val ax=ReplayPath.signedAngle(a.longitude-f.lon)*scale*cosine
            val bx=ax+ReplayPath.signedAngle(b.longitude-a.longitude)*scale*cosine
            if (min(ax,bx)>35 || max(ax,bx)< -35) continue
            val dx=bx-ax;val dy=by-ay;val squared=dx*dx+dy*dy
            if (squared<0.01) continue
            val t=(-(ax*dx+ay*dy)/squared).coerceIn(0.0,1.0)
            val error=hypot(ax+t*dx,ay+t*dy)
            if (error<=35) matches.add(Match(path.distances[i]+t*(path.distances[i+1]-path.distances[i]),
                error,ReplayPath.bearing(a,b)))
        }
        val best=matches.minByOrNull { it.error } ?: return null
        if (matches.any { it.error<=best.error+8 && abs(it.progress-best.progress)>60 }) return null
        return best
    }
    fun update(f: TripFix, now: Long, imperial: Boolean, personality: String, rally: Boolean): LiveGuidance {
        if (!DrivingGps.guidanceFresh(f,now)) return quiet("Callouts paused · GPS unavailable or inaccurate")
        val last=previous
        if (last!=null && f.timeMs<=last.timeMs) return LiveGuidance("Waiting for a new GPS fix")
        val matched=match(f) ?: return quiet("Callouts paused · off route or route position uncertain. No automatic rerouting.")
        val dt=last?.let { (f.timeMs-it.timeMs)/1000.0 }
        if (dt!=null && (dt>5 || dt<=0)) return quiet("Callouts paused · GPS gap; reacquiring")
        val travelled=last?.let { RouteMath.distanceMetres(it.lat,it.lon,f.lat,f.lon) } ?: 0.0
        if (dt!=null && travelled/dt>60) return quiet("Callouts paused · implausible GPS jump")
        val old=progress
        if (old!=null && (matched.progress<old-25 || matched.progress-old>max(80.0,(dt ?: 0.0)*55)))
            return quiet("Callouts paused · route progress uncertain; stop safely to replan")
        val anchor=directionAnchor
        if (anchor==null) directionAnchor=f
        else if (RouteMath.distanceMetres(anchor.lat,anchor.lon,f.lat,f.lon)>=10) {
            travelHeading=ReplayPath.bearing(RoadPoint(anchor.lat,anchor.lon),RoadPoint(f.lat,f.lon));directionAnchor=f
        }
        if (travelHeading!=null && abs(ReplayPath.signedAngle(travelHeading!!-matched.heading))>75)
            return quiet("Callouts paused · travelling away from the planned route direction")
        previous=f;progress=max(old ?: matched.progress,matched.progress);confidence++
        if (confidence<2) return LiveGuidance("Matching planned route · waiting for consecutive GPS fixes")
        if (path.length-matched.progress<25) return LiveGuidance("Near route end · end your trip when parked")
        val speed=DrivingGps.speed(f,now)
        if (speed==null || speed<1.5 || travelled<1 || travelHeading==null) return LiveGuidance("Planned trip · waiting for reliable forward movement")
        val nextIndex=cues.indexOfFirst { it.distance>matched.progress }
        if (nextIndex<0) return LiveGuidance("Continue on planned route · no further mapped cues")
        val next=cues[nextIndex];val ahead=next.distance-matched.progress
        val phrase=CoDriver.phrase(next,personality,rally,cues.getOrNull(nextIndex+1))
        val distance=CoDriver.distance(ahead,imperial)
        // Account for even a short fix delay rather than reading a turn already reached.
        if (ahead<max(25.0,speed*(2+(now-f.timeMs)/1000.0))) {
            announced.add(nextIndex)
            return LiveGuidance("Cue too close for a timely callout · follow the road and signs")
        }
        val speech=if (ahead<=(speed*10+30).coerceIn(80.0,350.0) && announced.add(nextIndex)) "$distance. $phrase" else null
        return LiveGuidance("$distance · $phrase",speech)
    }
}

data class CoDriverPersonality(val id: String,val title: String,val description: String)
object CoDriver {
    val personalities=listOf(
        CoDriverPersonality("professional","Stage professional","Clipped, composed co-driver wording."),
        CoDriverPersonality("mate","Road-trip mate","Relaxed wording, without constant banter or speed encouragement."),
        CoDriverPersonality("calm","Calm guide","Gentler lead-in and clear directions."),
        CoDriverPersonality("minimal","Minimal","Directions without conversational lead-ins."))
    fun phrase(cue: BendCue, personality: String, rally: Boolean=true, following: BendCue?=null): String {
        // Only link very close bends; do not imply a corner grade or surveyed road condition.
        val close=following?.takeIf { it.distance-cue.distance in 30.0..100.0 }
        val base=CueLanguage.phrase(cue,rally,close)
        return when (personality) {
            "professional" -> "Next, ${base.replaceFirstChar { it.lowercase() }}"
            "mate" -> "Coming up, ${base.replaceFirstChar { it.lowercase() }}"
            "calm" -> "Ahead, ${base.replaceFirstChar { it.lowercase() }}"
            else -> base
        }
    }
    fun distance(metres: Double, imperial: Boolean): String {
        val value=if (imperial) metres*3.28084 else metres
        return "${((value/10).roundToInt()*10).coerceAtLeast(10)} ${if (imperial) "feet" else "metres"}"
    }
}

object TripStart {
    fun title(planned: Boolean, destination: String): String =
        if (planned) destination.trim().take(120).ifBlank { "Planned drive" } else "Just drive"
}