package hello.notify

import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.location.*
import android.os.*
import android.util.Log
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import android.widget.RemoteViews
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import org.osmdroid.util.GeoPoint
import java.util.Calendar
import hello.notify.MasterTtsStore

class GeofenceService : Service() {

    companion object {
        const val CHANNEL_ID       = "geofence_channel"
        const val CHANNEL_ID_ALERT = "geofence_alert"
        const val NOTIF_ID         = 2
        const val MERGE_NOTIF_ID   = 3
        const val ACTION_START     = "hello.notify.GEO_START"
        const val ACTION_STOP      = "hello.notify.GEO_STOP"
        const val ACTION_PAUSE     = "hello.notify.GEO_PAUSE"
        const val ACTION_RESUME    = "hello.notify.GEO_RESUME"
        const val ACTION_MERGE_YES = "hello.notify.GEO_MERGE_YES"
        const val ACTION_MERGE_NO  = "hello.notify.GEO_MERGE_NO"
        const val EXTRA_INTERVAL   = "interval_min"

        var isRunning = false
            private set
        var isPaused = false
            private set
        var linemanActive = false

        fun start(ctx: Context, intervalMin: Int) {
            val i = Intent(ctx, GeofenceService::class.java).apply {
                action = ACTION_START; putExtra(EXTRA_INTERVAL, intervalMin)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.startForegroundService(i)
            else ctx.startService(i)
        }

        fun stop(ctx: Context) =
            ctx.startService(Intent(ctx, GeofenceService::class.java).apply { action = ACTION_STOP })

        fun pause(ctx: Context) =
            ctx.startService(Intent(ctx, GeofenceService::class.java).apply { action = ACTION_PAUSE })

        fun resume(ctx: Context) =
            ctx.startService(Intent(ctx, GeofenceService::class.java).apply { action = ACTION_RESUME })

        fun setLinemanActive(ctx: Context, active: Boolean) {
            linemanActive = active
            val intent = Intent(ctx, GeofenceService::class.java).apply {
                action = if (active) ACTION_RESUME else ACTION_PAUSE
                putExtra("lineman_trigger", true)
            }
            if (isRunning) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.startForegroundService(intent)
                else ctx.startService(intent)
            } else if (active) {
                // service ยังไม่รัน → start เลย
                linemanActive = true
                val interval = ZoneStore.getIntervalMinutes(ctx)
                start(ctx, interval)
            }
        }
    }

    object TimerBus {
        var onUpdate: ((timer1Ms: Long, timer2Ms: Long, outZoneMs: Long, inZone: Boolean) -> Unit)? = null
        var lastTimer1 = 0L
        var lastTimer2 = 0L
        var lastInZone = false
    }

    private val handler    = Handler(Looper.getMainLooper())
    private var locManager: LocationManager? = null
    private val gson       = Gson()
    private var intervalMs = 60_000L

    // zone state
    private val zoneStates = mutableMapOf<String, Boolean?>()

    // timer state
    private var inZoneStart     = 0L
    private var outZoneStart    = 0L
    private var outZoneAccumMs  = 0L
    private var pendingOutMs    = 0L
    private var currentlyInZone = false
    private var timer1AccumMs   = 0L
    private var timer2AccumMs   = 0L
    private var lastTickMs      = 0L
    private var timer1LastHour  = 0
    private var timer2LastHour  = 0

    // session tracking
    private var sessionStartTime = 0L
    private var sessionStartStr  = ""
    private var totalOutZoneMs   = 0L

    // ── Runnables ─────────────────────────────────────────────────────────────
    private val tickRunnable = object : Runnable {
        override fun run() { tickTimers(); handler.postDelayed(this, 1000) }
    }

    // ── Location listener ─────────────────────────────────────────────────────
    private val locationListener = object : LocationListener {
        override fun onLocationChanged(loc: Location) {
            Log.d("นับเวลา", "loc: ${loc.latitude},${loc.longitude} acc=${loc.accuracy}m")
            checkZones(loc.latitude, loc.longitude)
        }
        override fun onStatusChanged(p: String?, s: Int, e: Bundle?) {}
        override fun onProviderEnabled(p: String) {}
        override fun onProviderDisabled(p: String) {}
    }

    // ── Lifecycle ─────────────────────────────────────────────────────────────
    override fun onCreate() {
        super.onCreate()
        createChannels()
        startForeground(NOTIF_ID, buildNotif("นับเวลา พร้อมทำงาน"))
        locManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.d("นับเวลา", "onStartCommand action=${intent?.action}")
        when (intent?.action) {
            ACTION_START -> {
                val min = intent.getIntExtra(EXTRA_INTERVAL, 1)
                intervalMs = if (min == 0) 3_000L else min * 60_000L
                isRunning = true; isPaused = false
                linemanActive = true

                // ── เช็ค schedule ก่อนทำงาน ──────────────────────────
                if (ScheduleStore.shouldPause(applicationContext)) {
                    Log.d("นับเวลา", "นอกเวลาทำงาน schedule → auto pause")
                    isPaused = true
                    updateNotif("นอกเวลาทำงาน (schedule) 🔴")
                    // บันทึก session เริ่มต้นด้วย
                    val today = TimerCheckpointStore.today(applicationContext)
                    TimerCheckpointStore.save(applicationContext, TimerCheckpoint(
                        date = today, timer1Ms = 0, timer2Ms = 0, savedAt = System.currentTimeMillis()
                    ))
                } else {
                    // โหลด checkpoint ของวันนี้ถ้ามี
                    val today = TimerCheckpointStore.today(applicationContext)
                    val cp = TimerCheckpointStore.load(applicationContext)
                    if (cp != null && cp.date == today) {
                        timer1AccumMs  = cp.timer1Ms
                        timer2AccumMs  = cp.timer2Ms
                        timer1LastHour = (cp.timer1Ms / 3_600_000).toInt()
                        timer2LastHour = (cp.timer2Ms / 3_600_000).toInt()
                        Log.d("นับเวลา", "loaded checkpoint: timer1=${cp.timer1Ms} timer2=${cp.timer2Ms}")
                    } else {
                        // วันใหม่ reset
                        timer1AccumMs = 0; timer2AccumMs = 0
                        timer1LastHour = 0; timer2LastHour = 0
                        TimerCheckpointStore.clear(applicationContext)
                    }
                    totalOutZoneMs = 0
                    sessionStartStr  = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date())
                    sessionStartTime = System.currentTimeMillis()
                    lastTickMs = System.currentTimeMillis()
                    zoneStates.clear()
                    handler.removeCallbacks(tickRunnable)
                    startLocationUpdates(intervalMs)
                    handler.post(tickRunnable)
                    updateNotif("นับเวลา กำลังทำงาน")
                }
            }
            ACTION_PAUSE -> {
                if (isRunning && !isPaused) {
                    isPaused = true
                    locManager?.removeUpdates(locationListener)
                    handler.removeCallbacks(tickRunnable)
                    val now = System.currentTimeMillis()
                    if (currentlyInZone) flushInZoneTick(now)
                    // save checkpoint ทันที
                    val today = TimerCheckpointStore.today(applicationContext)
                    TimerCheckpointStore.save(applicationContext, TimerCheckpoint(
                        date     = today,
                        timer1Ms = timer1AccumMs,
                        timer2Ms = timer2AccumMs,
                        savedAt  = System.currentTimeMillis()
                    ))
                    Log.d("นับเวลา", "checkpoint saved: timer1=$timer1AccumMs timer2=$timer2AccumMs")
                    updateNotif("LINE MAN OFFLINE 🔴")
                    saveSession()
                }
            }
            ACTION_RESUME -> {
                if (isRunning && isPaused) {
                    isPaused = false
                    lastTickMs = System.currentTimeMillis()
                    outZoneStart = 0
                    nextRandomSpeakMs = System.currentTimeMillis() + randomSpeakInterval()
                    startLocationUpdates(intervalMs)
                    handler.post(tickRunnable)
                    updateNotif("นับเวลา กำลังทำงาน")
                } else if (!isRunning) {
                    // force continue — start ใหม่จาก checkpoint
                    val interval = ZoneStore.getIntervalMinutes(applicationContext)
                    val i = Intent(applicationContext, GeofenceService::class.java).apply {
                        action = ACTION_START; putExtra(EXTRA_INTERVAL, interval)
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                        applicationContext.startForegroundService(i)
                    else applicationContext.startService(i)
                }
            }
            ACTION_STOP -> {
                saveSession()
                isRunning = false; isPaused = false
                handler.removeCallbacks(tickRunnable)
                locManager?.removeUpdates(locationListener)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            ACTION_MERGE_YES -> {
                getSystemService(NotificationManager::class.java)?.cancel(MERGE_NOTIF_ID)
                // ห้ามรวมเวลาพักกลางวัน/นอกเวลา schedule
                val pauseMs = if (ScheduleStore.isInPauseNow(applicationContext)) pendingOutMs else 0L
                if (pendingOutMs > 0 && pauseMs == 0L) {
                    timer1AccumMs += pendingOutMs
                    // timer2 บวกเฉพาะถ้าอยู่ในช่วงเวลาเร่งด่วน
                    if (isInTimeWindow2()) timer2AccumMs += pendingOutMs
                    Log.d("นับเวลา", "merge YES: +${pendingOutMs}ms t2=${isInTimeWindow2()}")
                } else if (pauseMs > 0) {
                    Log.d("นับเวลา", "merge YES: SKIP pause outMs=${pendingOutMs}")
                }
                pendingOutMs = 0; outZoneAccumMs = 0
            }
            ACTION_MERGE_NO -> {
                getSystemService(NotificationManager::class.java)?.cancel(MERGE_NOTIF_ID)
                Log.d("นับเวลา", "merge NO: discard ${pendingOutMs}ms")
                pendingOutMs = 0; outZoneAccumMs = 0
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        if (isRunning) saveSession()
        isRunning = false; isPaused = false
        handler.removeCallbacks(tickRunnable)
        locManager?.removeUpdates(locationListener)
        super.onDestroy()
    }

    private fun saveSession() {
        if (sessionStartTime == 0L || (timer1AccumMs == 0L && timer2AccumMs == 0L)) return
        val now = System.currentTimeMillis()
        if (currentlyInZone) flushInZoneTick(now)
        val endStr  = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date())
        val dateStr = java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.getDefault()).format(java.util.Date())
        val outTotal = outZoneAccumMs + if (!currentlyInZone && outZoneStart > 0) now - outZoneStart else 0L
        val record = SessionRecord(
            date      = dateStr,
            startTime = sessionStartStr,
            endTime   = endStr,
            timer1Ms  = timer1AccumMs,
            timer2Ms  = timer2AccumMs,
            inZoneMs  = timer1AccumMs,
            outZoneMs = outTotal
        )
        // upsertToday จะหักเวลาที่บันทึกก่อนหน้าออกก่อนบวกเพิ่ม
        // แต่เราส่งเวลาสะสมรวมทั้งหมด SessionStore จะ replace ไม่ใช่บวกซ้ำ
        val ctx = applicationContext
        val list = SessionStore.load(ctx).toMutableList()
        val idx  = list.indexOfFirst { it.date == dateStr }
        if (idx >= 0) list[idx] = record else { list.add(0, record); if (list.size > 90) list.subList(90, list.size).clear() }
        ctx.getSharedPreferences("notify_sessions", Context.MODE_PRIVATE)
            .edit().putString("sessions_json", com.google.gson.Gson().toJson(list)).apply()
        Log.d("นับเวลา", "session saved/updated: timer1=${timer1AccumMs}ms timer2=${timer2AccumMs}ms")
    }

    override fun onBind(i: Intent?): IBinder? = null

    // ── Location ──────────────────────────────────────────────────────────────
    private fun startLocationUpdates(minTimeMs: Long) {
        if (!hasLocPerm()) return
        try {
            locManager?.removeUpdates(locationListener)
            var started = 0
            listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).forEach { p ->
                if (locManager?.isProviderEnabled(p) == true) {
                    locManager?.requestLocationUpdates(p, minTimeMs, 0f, locationListener)
                    started++
                    Log.d("นับเวลา", "requestLocationUpdates $p minTime=${minTimeMs}ms")
                }
            }
            if (started == 0) Log.e("นับเวลา", "no location provider available!")
        } catch (e: Exception) { Log.e("นับเวลา", "startLocationUpdates: $e") }
    }

    private fun hasLocPerm() = ActivityCompat.checkSelfPermission(
        this, android.Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    // ── Zone check ────────────────────────────────────────────────────────────
    private var currentZoneName: String = ""   // เก็บชื่อโซนปัจจุบัน
    
    private fun checkZones(lat: Double, lon: Double) {
        if (!isRunning) return
        val zones = ZoneStore.load(this).filter { it.enabled }
        val insideAny = zones.any { zone ->
            val pts = parsePoints(zone.pointsJson)
            pts.size >= 3 && KmlParser.isInsideZone(KmlZone(zone.name, pts), lat, lon)
        }
        for (zone in zones) {
            val pts = parsePoints(zone.pointsJson)
            if (pts.size < 3) continue
            val inside = KmlParser.isInsideZone(KmlZone(zone.name, pts), lat, lon)
            val prev   = zoneStates[zone.id]
            if (inside) {
                if (prev != true) {
                    zoneStates[zone.id] = true
                    currentZoneName = zone.name   // ← เพิ่มบรรทัดนี้
                
                    val msg = zone.enterMessage.replace("{ชื่อ}", zone.name)
                    TTSBus.speak(msg, resolveTtsRule(zone))
                    if (zone.daySummaryMessage.isNotBlank()) TTSBus.speak(zone.daySummaryMessage.replace("{ชื่อ}", zone.name), resolveTtsRule(zone))
                    LogBus.log("geofence", "🟢 เข้าพื้นที่: ${zone.name}")
                    GeofenceBus.onEvent?.invoke(true, zone.name)
                }
            } else {
                if (prev == true) {
                    currentZoneName = ""   // ← ออกแล้วเคลียร์ชื่อ (หรือเก็บชื่อเก่าไว้ก็ได้)
                
                    val msg = zone.exitMessage.replace("{ชื่อ}", zone.name)
                    TTSBus.speak(msg, resolveTtsRule(zone))
                    LogBus.log("geofence", "🔴 ออกจากพื้นที่: ${zone.name}")
                    GeofenceBus.onEvent?.invoke(false, zone.name)
                } else if (prev == false) {
                    TTSBus.speak(zone.exitMessage.replace("{ชื่อ}", zone.name), resolveTtsRule(zone))
                }
                zoneStates[zone.id] = false
            }
        }
        handleZoneTransition(insideAny)
    }

    // ── Timer logic ───────────────────────────────────────────────────────────
    private fun handleZoneTransition(nowInside: Boolean) {
        val now = System.currentTimeMillis()
        // ถ้าอยู่ช่วงพักกลางวัน/นอกเวลา schedule = ไม่นับทั้งใน/นอกโซน
        if (ScheduleStore.isInPauseNow(applicationContext)) {
            lastTickMs = now
            return
        }
        if (nowInside && !currentlyInZone) {
            if (outZoneStart > 0) { outZoneAccumMs += now - outZoneStart; outZoneStart = 0 }
            if (outZoneAccumMs > 0) {
                pendingOutMs = outZoneAccumMs
                pushMergeNotif(pendingOutMs)
            }
            inZoneStart = now; lastTickMs = now
            currentlyInZone = true
        } else if (!nowInside && currentlyInZone) {
            if (inZoneStart > 0) flushInZoneTick(now)
            inZoneStart = 0; outZoneStart = now
            currentlyInZone = false
        }
    }

    private fun flushInZoneTick(now: Long) {
        if (lastTickMs == 0L) { lastTickMs = now; return }
        val delta = now - lastTickMs; lastTickMs = now
        if (isInTimeWindow1() && !ScheduleStore.isInPauseNow(applicationContext)) timer1AccumMs += delta
        if (isInTimeWindow2() && !ScheduleStore.isInPauseNow(applicationContext)) timer2AccumMs += delta
    }

    private var nextAutoResumeCheck = 0L
    private var nextRandomSpeakMs = 0L
    private var morningEndSpoken  = false
    private val rng = java.util.Random()

    private fun randomSpeakInterval() =
        (15 + rng.nextInt(31)) * 60_000L

    private fun pickPhrase1(ms: Long): String {
        return SpeechPhraseBank.pickTimer1(ms, applicationContext)
    }

    private fun pickPhrase2(ms: Long): String {
        return SpeechPhraseBank.pickTimer2(ms, applicationContext)
    }

    /** คำนวณ rule ที่จะใช้พูดจริง — ถ้าเปิด enableCustomTts ใช้ค่า zone, ถ้าปิดใช้ค่า master */
    private fun resolveTtsRule(zone: SavedZone): UserRule {
        val master = MasterTtsStore.load(applicationContext)
        val base = UserRule(
            speechRate = zone.speechRate,
            volume = zone.volume,
            pitch = zone.pitch,
            dingBeforeSpeak = zone.dingBeforeSpeak
        )
        return if (master.enableCustomTts) {
            base
        } else {
            base.copy(
                speechRate = master.speechRate,
                volume = master.volume,
                pitch = master.pitch,
                dingBeforeSpeak = master.dingBeforeSpeak
            )
        }
    }

    private fun tickTimers() {
        if (!isRunning || isPaused) return
        val now = System.currentTimeMillis()

        // ── hard block: พักกลางวัน/นอกเวลาทำงาน = ไม่นับเวลาเลย ──
        if (ScheduleStore.isInPauseNow(applicationContext)) {
            // reset tick基准점 เพื่อไม่ให้เด้งเวลาเยอะเมื่อกลับมาทำงาน
            lastTickMs = now
            updateTimerNotif("พักกลางวัน ⏸️", "หยุดนับช่วง 13:00-16:00")
            return
        }

        if (currentlyInZone && lastTickMs > 0) flushInZoneTick(now)
        val outMs = outZoneAccumMs + if (!currentlyInZone && outZoneStart > 0) now - outZoneStart else 0L
        TimerBus.lastTimer1 = timer1AccumMs
        TimerBus.lastTimer2 = timer2AccumMs
        TimerBus.lastInZone = currentlyInZone
        TimerBus.onUpdate?.invoke(timer1AccumMs, timer2AccumMs, outMs, currentlyInZone)
        try { TimerWidget.pushUpdate(this) } catch (_: Exception) {}
        
        val zoneDisplay = if (currentZoneName.isNotEmpty()) " (${currentZoneName})" else ""    

        val remainToday = formatMs(SpeechPhraseBank.remainingMinutesToday(applicationContext) * 60_000L)
        val need1 = (10 * 3_600_000L - timer1AccumMs).coerceAtLeast(0)
        val need2 = (8 * 3_600_000L - timer2AccumMs).coerceAtLeast(0)
        val detailLine1 = "🎯 10ชม.| ${formatMs(timer1AccumMs)}"
        val detail1aSuffix = if (need1 > 0) " | ขาด ${formatMs(need1)}" else " ✅"
        val detail1bSuffix = if (!SpeechPhraseBank.hasEnoughTimeRemaining(need1, applicationContext) && need1 > 0) " 🚨เวลาไม่พอ!" else ""
        val detailLine2 = "🎯 8ชม.| ${formatMs(timer2AccumMs)}"
        val detail2aSuffix = if (need2 > 0) " | ขาด ${formatMs(need2)}" else " ✅"
        val detail2bSuffix = if (!SpeechPhraseBank.hasEnoughTimeRemaining(need2, applicationContext) && need2 > 0) " 🚨 เวลาไม่พอ!" else ""
        val detail = "$detailLine1$detail1aSuffix$detail1bSuffix\n$detailLine2$detail2aSuffix$detail2bSuffix\n⏱️ เวลาที่เหลือของวันนี้ $remainToday"
        val status = if (currentlyInZone) "🟢 ในพื้นที่$zoneDisplay" else "🔴 นอกพื้นที่"
        updateTimerNotif(status, detail)

        if (!currentlyInZone) return  // ไม่พูดตอนนอกโซน

        val c = Calendar.getInstance()
        val nowMin = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)

        // ── สรุปตอนจบช่วงเช้า 13:00 ─────────────────────────────────────
        if (nowMin == 13 * 60 && !morningEndSpoken) {
            morningEndSpoken = true
            TTSBus.speak(SpeechPhraseBank.pickMiddaySummary(timer2AccumMs, applicationContext), resolveTtsRule(SavedZone()))
        // ระบบ default = ใช้ master เสียง
        }
        if (nowMin == 16 * 60) morningEndSpoken = false  // reset สำหรับรอบบ่าย

        // ── พูดสุ่มทุก 15-45 นาที ────────────────────────────────────────
        if (nextRandomSpeakMs == 0L) {
            nextRandomSpeakMs = now + randomSpeakInterval()
        }
        if (now >= nextRandomSpeakMs) {
            nextRandomSpeakMs = now + randomSpeakInterval()
            val inW1 = isInTimeWindow1()
            val inW2 = isInTimeWindow2()
            // สลับพูด timer1 และ timer2 แบบสุ่ม
            val zoneOverride = if (currentZoneName.isNotBlank()) ZoneStore.load(applicationContext).find { it.name == currentZoneName } else null
            when {
                inW1 && inW2 -> if (rng.nextBoolean()) TTSBus.speak(pickPhrase1(timer1AccumMs), resolveTtsRule(zoneOverride ?: SavedZone()))
                                else TTSBus.speak(pickPhrase2(timer2AccumMs), resolveTtsRule(zoneOverride ?: SavedZone()))
                inW1 -> TTSBus.speak(pickPhrase1(timer1AccumMs), resolveTtsRule(zoneOverride ?: SavedZone()))
                inW2 -> TTSBus.speak(pickPhrase2(timer2AccumMs), resolveTtsRule(zoneOverride ?: SavedZone()))
            }
        }
    }

    private fun isInTimeWindow1(): Boolean {
        // ใช้ schedule จริงที่ผู้ใช้ตั้ง แทนการ hardcode 9:30-23:00
        val s = ScheduleStore.todaySchedule(applicationContext)
        val c = Calendar.getInstance()
        val now = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
        // ถ้าไม่มี schedule → fallback 9:30-23:00
        if (s == null) return now in (9 * 60 + 30)..(23 * 60)
        // อยู่ในเวลาทำงาน และไม่อยู่ในช่วงพัก
        val inWork = now in s.first until s.second
        val pause = s.third
        val inPause = pause != null && now in pause.first until pause.second
        return inWork && !inPause
    }

    private fun isInTimeWindow2(): Boolean {
        // timer2 = ชั่วโมงอิน ต้องเป็น 2 ช่วงเวลา: เช้า(9:30-13:00) + เย็น(16:00-23:00)
        // โดยเว้นช่วงพักกลางวันที่ผู้ใช้ตั้ง
        val s = ScheduleStore.todaySchedule(applicationContext)
        val c = Calendar.getInstance()
        val now = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
        if (s == null) {
            // fallback 9:30-23:00 ถ้าไม่มี schedule
            return now in (9 * 60 + 30)..(23 * 60)
        }
        val start = s.first
        val end = s.second
        val pause = s.third
        // ถ้ามีช่วงพัก → window2 = [start, pauseStart) + [pauseEnd, end)
        // ถ้าไม่มีพัก → window2 = [start, end) (เหมือน window1)
        return if (pause != null) {
            now in start until pause.first ||
            now in pause.second until end
        } else {
            now in start until end
        }
    }

    private fun parsePoints(json: String): List<GeoPoint> = try {
        val arr: List<List<Double>> = gson.fromJson(json, object : TypeToken<List<List<Double>>>() {}.type)
        arr.map { GeoPoint(it[0], it[1]) }
    } catch (_: Exception) { emptyList() }

    // ── Notifications ─────────────────────────────────────────────────────────
    private fun createChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(NotificationChannel(CHANNEL_ID, "นับเวลา มังกร", NotificationManager.IMPORTANCE_LOW))
            nm?.createNotificationChannel(NotificationChannel(CHANNEL_ID_ALERT, "นับเวลา Alert", NotificationManager.IMPORTANCE_HIGH))
        }
    }

    private fun buildNotif(text: String) = NotificationCompat.Builder(this, CHANNEL_ID)
        .setContentTitle("Hello นับเวลามังกร")
        .setContentText(text)
        .setStyle(NotificationCompat.BigTextStyle().bigText(text))
        .setSmallIcon(android.R.drawable.ic_dialog_map)
        .setPriority(NotificationCompat.PRIORITY_LOW)
        .setOngoing(true)
        .build()

    private fun updateNotif(text: String) =
        getSystemService(NotificationManager::class.java)?.notify(NOTIF_ID, buildNotif(text))

    private fun updateTimerNotif(status: String, detail: String) {
        val fullText = status + "\n" + detail
        val n = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Hello นับเวลามังกร")
            .setContentText(status)
            .setStyle(NotificationCompat.BigTextStyle().bigText(fullText))
            .setSmallIcon(android.R.drawable.ic_dialog_map)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        getSystemService(NotificationManager::class.java)?.notify(NOTIF_ID, n)
    }

    private fun pushAlert(title: String, msg: String) {
        val n = NotificationCompat.Builder(this, CHANNEL_ID_ALERT)
            .setContentTitle(title)
            .setContentText(msg)
            .setStyle(NotificationCompat.BigTextStyle().bigText(msg))
            .setSmallIcon(android.R.drawable.ic_dialog_map)
            .setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true).build()
        getSystemService(NotificationManager::class.java)?.notify(System.currentTimeMillis().toInt(), n)
    }

        private fun pushMergeNotif(outMs: Long) {
        val flag = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val yesPI = PendingIntent.getService(this, 1,
            Intent(this, GeofenceService::class.java).apply { action = ACTION_MERGE_YES }, flag)
        val noPI  = PendingIntent.getService(this, 2,
            Intent(this, GeofenceService::class.java).apply { action = ACTION_MERGE_NO }, flag)
        val n = NotificationCompat.Builder(this, CHANNEL_ID_ALERT)
            .setContentTitle("รวมเวลานอกพื้นที่?")
            .setContentText("นอกพื้นที่ ${formatMs(outMs)} — รวมเวลานี้มั้ย?")
            .setStyle(NotificationCompat.BigTextStyle().bigText("นอกพื้นที่ ${formatMs(outMs)} — รวมเวลานี้มั้ย?"))
            .setSmallIcon(android.R.drawable.ic_dialog_map)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .addAction(0, "✅ ยืนยัน", yesPI)
            .addAction(0, "❌ ยกเลิก", noPI)
            .build()
        getSystemService(NotificationManager::class.java)?.notify(MERGE_NOTIF_ID, n)
    }
}
