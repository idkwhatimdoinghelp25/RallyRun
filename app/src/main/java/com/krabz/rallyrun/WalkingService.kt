package com.krabz.rallyrun

import android.Manifest
import android.app.*
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.*
import android.location.*
import android.os.*

/** Explicitly user-started location foreground service. No uploads, boot receiver or track file. */
class WalkingService : Service(), LocationListener, SensorEventListener {
    companion object {
        const val START="com.krabz.rallyrun.WALK_START"
        const val END="com.krabz.rallyrun.WALK_END"
        private const val CHANNEL="walking_recording"
        private const val NOTICE=204
        @Volatile var running=false;private set
        @Volatile var latest: TripSummary?=null;private set
        @Volatile var message="";private set
    }
    private val main=Handler(Looper.getMainLooper())
    private val store by lazy { WalkingStore(this) }
    private val locations by lazy { getSystemService(LOCATION_SERVICE) as LocationManager }
    private val sensors by lazy { getSystemService(SENSOR_SERVICE) as SensorManager }
    private var recorder: TripRecorder?=null
    private var steps=WalkingSteps()
    private var lock: PowerManager.WakeLock?=null
    private var lastGpsAt=0L
    private var lastWrite=0L
    private var diskError=false
    private var finishing=false
    override fun onBind(intent: Intent?) : IBinder?=null
    private fun notice(text: String): Notification {
        val open=PendingIntent.getActivity(this,204,Intent(this,MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val end=PendingIntent.getService(this,205,Intent(this,WalkingService::class.java).setAction(END),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val builder=if(Build.VERSION.SDK_INT>=26) Notification.Builder(this,CHANNEL) else Notification.Builder(this)
        return builder.setSmallIcon(android.R.drawable.ic_menu_mylocation).setContentTitle("Get steppin’ · recording walk")
            .setContentText(text).setStyle(Notification.BigTextStyle().bigText(text)).setContentIntent(open)
            .setOngoing(true).setOnlyAlertOnce(true).setCategory(Notification.CATEGORY_SERVICE)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .addAction(Notification.Action.Builder(null,"End & keep summary",end).build()).build()
    }
    override fun onCreate() {
        super.onCreate()
        if(Build.VERSION.SDK_INT>=26) (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
            .createNotificationChannel(NotificationChannel(CHANNEL,"Walking recording",NotificationManager.IMPORTANCE_LOW))
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            // Promote immediately, even for an end/recovery intent, before doing disk/GPS work.
            if(Build.VERSION.SDK_INT>=29) startForeground(NOTICE,notice("Starting / checking saved progress…"),ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            else startForeground(NOTICE,notice("Starting / checking saved progress…"))
            val saved=store.read()
            if(saved!=null) {
                val trips=TripStore(this).read()
                if(trips.pending?.id==saved.id || trips.saved.any { it.id==saved.id }) {
                    store.write(null);stopSelf();return START_NOT_STICKY
                }
            }
            if(intent?.action==END) { end(saved);return START_NOT_STICKY }
            if(recorder!=null) return START_STICKY
            check(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED) { "Precise location permission is needed. Saved walk kept." }
            val trips=TripStore(this).read()
            check(trips.active==null && trips.pending==null) { "Finish the existing trip first. Saved walk kept." }
            check(locations.isProviderEnabled(LocationManager.GPS_PROVIDER)) { "Turn on GPS, then resume the saved walk." }
            val summary=saved?.copy(pauses=saved.pauses+1) ?: TripSummary(java.util.UUID.randomUUID().toString(),
                "Get steppin’",System.currentTimeMillis(),carAsked=true,activity="walk")
            store.write(summary)
            steps=WalkingSteps(summary.steps)
            recorder=TripRecorder(summary).also { it.resume(SystemClock.elapsedRealtime()) }
            running=true;latest=summary;message="Waiting for fresh GPS; steps need a supported sensor."
            lock=(getSystemService(POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"RallyRun:walk").also { it.acquire() }
            locations.requestLocationUpdates(LocationManager.GPS_PROVIDER,1000L,0f,this,Looper.getMainLooper())
            val permission=Build.VERSION.SDK_INT<29 || checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION)==PackageManager.PERMISSION_GRANTED
            val counter=if(permission) sensors.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) else null
            if(counter!=null) runCatching { sensors.registerListener(this,counter,SensorManager.SENSOR_DELAY_NORMAL) }
            lastWrite=SystemClock.elapsedRealtime();main.post(tick)
            return START_STICKY
        } catch(e: Exception) {
            message=e.message ?: "Walking stopped. Any saved checkpoint was kept."
            android.widget.Toast.makeText(this,message,android.widget.Toast.LENGTH_LONG).show()
            stopSelf();return START_NOT_STICKY
        }
    }
    private fun snapshot(): TripSummary?=recorder?.summary(SystemClock.elapsedRealtime())?.copy(steps=steps.total)
    private val tick=object : Runnable {
        override fun run() {
            val trip=snapshot() ?: return
            latest=trip
            val now=SystemClock.elapsedRealtime()
            if(now-lastWrite>=10_000) {
                diskError=runCatching { store.write(trip) }.isFailure;lastWrite=now
            }
            message=if(diskError) "Storage error: progress isn't saving. Open RallyRun and retry ending."
                else if(lastGpsAt==0L || now-lastGpsAt>15_000) "GPS waiting/weak · distance may miss sections"
                else "Background recording · screen may be off"
            val imperial=getSharedPreferences("rallyrun",MODE_PRIVATE).getBoolean("imperial",false)
            val text="${StatsText.distance(trip.metres,imperial)} · ${StatsText.duration(trip.durationMs)} · ${trip.steps?.let { "$it steps" } ?: "steps unavailable / waiting"}\n$message"
            runCatching { (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(NOTICE,notice(text)) }
            main.postDelayed(this,5000)
        }
    }
    private fun end(saved: TripSummary?) {
        val summary=snapshot() ?: saved ?: run { stopSelf();return }
        try {
            store.write(summary)
            TripStore(this).finishWalk(summary)
            finishing=true
            store.write(null)
            stopSelf()
        } catch(e: Exception) {
            message=e.message ?: "Couldn't end walk. Progress kept; retry."
            android.widget.Toast.makeText(this,message,android.widget.Toast.LENGTH_LONG).show()
            // A failed end must not silently abandon an in-memory recording/checkpoint.
            if(recorder==null || finishing) stopSelf()
        }
    }
    override fun onLocationChanged(location: Location) {
        if(location.provider!=LocationManager.GPS_PROVIDER || !location.hasAccuracy()) return
        val fix=TripFix(location.latitude,location.longitude,location.elapsedRealtimeNanos/1_000_000,location.accuracy.toDouble(),
            if(location.hasSpeed()) location.speed.toDouble() else null,
            if(Build.VERSION.SDK_INT>=26 && location.hasSpeedAccuracy()) location.speedAccuracyMetersPerSecond.toDouble() else null)
        if(recorder?.add(fix,SystemClock.elapsedRealtime())==true) lastGpsAt=SystemClock.elapsedRealtime()
    }
    override fun onSensorChanged(event: SensorEvent) { if(event.sensor.type==Sensor.TYPE_STEP_COUNTER && event.values.isNotEmpty()) steps.sample(event.values[0]) }
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) { message="GPS off · distance paused; time/steps may continue" }
    @Deprecated("Legacy callback") override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        if(!finishing) snapshot()?.let { runCatching { store.write(it) } }
        runCatching { locations.removeUpdates(this) };sensors.unregisterListener(this)
        lock?.let { if(it.isHeld) it.release() };lock=null
        running=false;latest=null;recorder=null
        if(Build.VERSION.SDK_INT>=24) stopForeground(STOP_FOREGROUND_REMOVE) else stopForeground(true)
        super.onDestroy()
    }
}