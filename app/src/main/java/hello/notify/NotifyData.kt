package hello.notify

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.util.Calendar
import java.util.UUID

data class RuleTrigger(
    val keyword     : String = "",
    val template    : String = "",
    val repeatCount : Int    = 1   // พูดซ้ำ 1-3 ครั้ง
)

data class UserRule(
    val id         : String              = UUID.randomUUID().toString(),
    val appPackage : String              = "",
    val appName    : String              = "",
    val triggers   : List<RuleTrigger>  = emptyList(),
    val enabled    : Boolean             = true,
    val speechRate : Float               = 1.0f,
    val volume     : Float               = 1.0f,
    val pitch      : Float               = 1.0f,
    val dingBeforeSpeak : Boolean        = false,
    val useCustomTts    : Boolean        = false
)

object RuleStore {
    private const val PREF = "notify_rules"
    private const val KEY  = "rules_json"
    private val gson = Gson()

    fun load(ctx: Context): List<UserRule> = try {
        val json = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY, null)
            ?: return seedIfEmpty(ctx)
        gson.fromJson(json, object : TypeToken<List<UserRule>>() {}.type) ?: emptyList()
    } catch (_: Exception) { emptyList() }

    fun save(ctx: Context, rules: List<UserRule>) =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putString(KEY, gson.toJson(rules)).apply()

    fun seedIfEmpty(ctx: Context): List<UserRule> {
        val existing = try {
            val json = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY, null)
            if (json != null) gson.fromJson<List<UserRule>>(json, object : TypeToken<List<UserRule>>() {}.type) else null
        } catch (_: Exception) { null }
        if (!existing.isNullOrEmpty()) return existing
        val defaults = listOf(
            UserRule(appPackage = "jp.naver.line.android", appName = "SCB via LINE",
                triggers = listOf(
                    RuleTrigger("รายการเงินเข้า", "เงินเข้าแล้ว {ยอด}บาท ขอบคุณครับ"),
                    RuleTrigger("รายการเงินออก",  "เงินโอนออก {ยอด}บาท")
                )
            ),
            UserRule(appPackage = "asuk.com.android.app", appName = "7-Eleven",
                triggers = listOf(RuleTrigger("แต้ม", "ได้รับแต้ม 7-Eleven {แต้ม}แต้ม"))
            ),
            UserRule(appPackage = "th.co.truemoney.wallet", appName = "TrueMoney",
                triggers = listOf(RuleTrigger("จ่าย", "จ่ายเงิน TrueMoney {ยอด}บาท"))
            ),
            UserRule(appPackage = "com.linecorp.lineman.driver", appName = "LINE MAN Rider",
                triggers = listOf(
                    RuleTrigger("ออเดอร์ใหม่", "ออเดอร์มาแล้ว กดรับงานได้เลยครับพี่ไรเดอร"),
                    RuleTrigger("ลูกค้า", "ข้อความจาก {ข้อความ}"),
                    RuleTrigger("ปิดรับงาน", "ยอดเพื่อนรัก งายดีดียิงให้กูบ้างก็ได้นะเพื่อน")
                )
            ),
            UserRule(appPackage = "com.kasikorn.retail.mbanking.wap", appName = "กสิกรไทย",
                triggers = listOf(
                    RuleTrigger("รายการเงินเข้า", "เงินเข้าแล้ว {ยอด}บาท ขอบคุณครับ"),
                    RuleTrigger("รายการเงินออก",  "เงินโอนออก {ยอด}บาท")
                )
            ),
            UserRule(appPackage = "com.scb.phone", appName = "SCB ไทยพาณิชย์",
                triggers = listOf(
                    RuleTrigger("รายการเงินเข้า", "เงินเข้าแล้ว {ยอด}บาท ขอบคุณครับ"),
                    RuleTrigger("รายการเงินออก",  "เงินโอนออก {ยอด}บาท")
                )
            )
        )
        save(ctx, defaults)
        return defaults
    }

    fun upsert(ctx: Context, rule: UserRule) {
        val list = load(ctx).toMutableList()
        val idx  = list.indexOfFirst { it.id == rule.id }
        if (idx >= 0) list[idx] = rule else list.add(rule)
        save(ctx, list)
    }

    fun delete(ctx: Context, id: String) = save(ctx, load(ctx).filter { it.id != id })

    fun toggle(ctx: Context, id: String) {
        val list = load(ctx).toMutableList()
        val idx  = list.indexOfFirst { it.id == id }
        if (idx >= 0) list[idx] = list[idx].copy(enabled = !list[idx].enabled)
        save(ctx, list)
    }

    fun exportJson(ctx: Context): String = gson.toJson(load(ctx))

    fun importJson(ctx: Context, json: String) {
        val rules: List<UserRule> = gson.fromJson(json, object : TypeToken<List<UserRule>>() {}.type)
        save(ctx, rules)
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// BACKUP / RESTORE — All data in one JSON
// ─────────────────────────────────────────────────────────────────────────────
data class BackupPackage(
    val version       : Int                 = 2,
    val exportedAt    : String              = "",
    val rules         : List<UserRule>      = emptyList(),
    val sessions      : List<SessionRecord> = emptyList(),
    val zones         : List<SavedZone>     = emptyList(),
    val blacklist     : List<String>        = emptyList(),
    val checkpoint    : TimerCheckpoint?    = null,
    val intervalMin   : Int                 = 1
)

object BackupManager {
    private val gson = Gson()

    fun exportAll(ctx: android.content.Context): String {
        val pkg = BackupPackage(
            exportedAt  = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
                .format(java.util.Date()),
            rules       = RuleStore.load(ctx),
            sessions    = SessionStore.load(ctx),
            zones       = ZoneStore.load(ctx),
            blacklist   = BlacklistStore.load(ctx),
            checkpoint  = TimerCheckpointStore.load(ctx),
            intervalMin = ZoneStore.getIntervalMinutes(ctx)
        )
        return gson.toJson(pkg)
    }

    fun importAll(ctx: android.content.Context, json: String): String? {
        return try {
            val pkg = gson.fromJson(json, BackupPackage::class.java)
            if (pkg.version < 1) return "ไฟล์แบ็คอัพเวอร์ชันเก่าเกินไป"

            val existingPkgs = RuleStore.load(ctx).map { it.appPackage }.toSet()
            val mergedRules = RuleStore.load(ctx).toMutableList()
            pkg.rules.forEach { r ->
                if (r.appPackage !in existingPkgs || mergedRules.none { it.id == r.id }) {
                    mergedRules.add(r)
                }
            }
            RuleStore.save(ctx, mergedRules)

            val existingDates = SessionStore.load(ctx).map { it.date }.toSet()
            val mergedSessions = SessionStore.load(ctx).toMutableList()
            pkg.sessions.forEach { s ->
                if (s.date !in existingDates) mergedSessions.add(s)
            }
            SessionStore.save(ctx, mergedSessions.sortedByDescending { it.date })

            if (pkg.zones.isNotEmpty()) ZoneStore.save(ctx, pkg.zones)
            if (pkg.blacklist.isNotEmpty()) BlacklistStore.save(ctx, pkg.blacklist)

            val today = TimerCheckpointStore.today(ctx)
            if (pkg.checkpoint != null && pkg.checkpoint.date == today) {
                TimerCheckpointStore.save(ctx, pkg.checkpoint)
            }

            ZoneStore.setIntervalMinutes(ctx, pkg.intervalMin)
            null // success
        } catch (e: Exception) {
            "เกิดข้อผิดพลาด: ${e.message}"
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
data class LogEntry(
    val timestamp : String = "",      // HH:mm:ss
    val message   : String = "",
    val source    : String = "",      // package name หรือ "geofence" / "tts" / "system"
    val fullText  : String = ""       // ข้อความที่ถูกพูด (ถ้ามี)
)

object LogBus {
    var onLog: ((String) -> Unit)? = null
    /**
     * log แบบเดิม — เรียกใช้จากที่ที่มีแค่ข้อความ
     */
    fun log(msg: String) { onLog?.invoke(msg) }

    /**
     * log แบบมี source — เรียกใช้จาก service โดยตรง
     */
    fun log(source: String, msg: String) {
        onLog?.invoke("[$source] $msg")
        val ctx = TTSBus.appContext ?: return
        val time = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date())
        LogStore.append(ctx, LogEntry(timestamp = time, message = msg, source = source))
    }

    /**
     * log พร้อม fullText ที่ถูกพูด
     */
    fun logSpeak(source: String, msg: String, spokenText: String) {
        onLog?.invoke("[$source] $msg")
        val ctx = TTSBus.appContext ?: return
        val time = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date())
        LogStore.append(ctx, LogEntry(timestamp = time, message = msg, source = source, fullText = spokenText))
    }
}

object LogStore {
    private const val PREF = "notify_log_v2"
    private const val KEY  = "entries_json"
    private const val MAX  = 200
    private val gson = Gson()

    fun load(ctx: Context): List<LogEntry> = try {
        val json = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY, null)
        if (json != null) gson.fromJson(json, object : TypeToken<List<LogEntry>>() {}.type) ?: emptyList()
        else emptyList()
    } catch (_: Exception) { emptyList() }

    fun save(ctx: Context, list: List<LogEntry>) =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putString(KEY, gson.toJson(list)).apply()

    fun append(ctx: Context, entry: LogEntry) {
        val list = load(ctx).toMutableList()
        list.add(0, entry)
        if (list.size > MAX) list.subList(MAX, list.size).clear()
        save(ctx, list)
    }

    fun clear(ctx: Context) =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().remove(KEY).apply()

    fun getBySource(ctx: Context, source: String): List<LogEntry> =
        load(ctx).filter { it.source == source }

    fun search(ctx: Context, query: String): List<LogEntry> =
        load(ctx).filter { it.message.contains(query, ignoreCase = true) || it.fullText.contains(query, ignoreCase = true) }
}

object TTSBus {
    var onSpeak: ((String, hello.notify.UserRule?) -> Unit)? = null
    var appContext: android.content.Context? = null

    fun speak(text: String, rule: hello.notify.UserRule? = null) {
        val handler = onSpeak
        if (handler != null) {
            handler(text, rule)
        } else {
            // TTS service ยังไม่ register — ส่งผ่าน Intent แทน
            val ctx = appContext ?: return
            val intent = android.content.Intent(ctx, TTSForegroundService::class.java).apply {
                action = TTSForegroundService.ACTION_SPEAK
                putExtra(TTSForegroundService.EXTRA_TEXT, text)
                rule?.let { putExtra(TTSForegroundService.EXTRA_RULE_ID, it.id) }
            }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O)
                ctx.startForegroundService(intent)
            else ctx.startService(intent)
        }
    }
}

object GeofenceBus {
    var onEvent: ((entered: Boolean, zoneName: String) -> Unit)? = null
}

// ─────────────────────────────────────────────────────────────────────────────
object BlacklistStore {
    private const val PREF = "notify_blacklist"
    private const val KEY  = "words"

    fun load(ctx: Context): List<String> =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .getString(KEY, null)
            ?.split("\n")?.filter { it.isNotBlank() } ?: emptyList()

    fun save(ctx: Context, words: List<String>) =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().putString(KEY, words.joinToString("\n")).apply()

    fun isBlocked(ctx: Context, text: String): Boolean =
        load(ctx).any { text.contains(it.trim(), ignoreCase = true) }
}

// ─────────────────────────────────────────────────────────────────────────────
data class SavedZone(
    val id           : String  = UUID.randomUUID().toString(),
    val name         : String  = "",
    val enabled      : Boolean = true,
    val enterMessage : String  = "แจ้งเตือน พี่ไรเดอร์ อยู่ในพื้นที่ เขต{ชื่อ} แล้ว",
    val exitMessage  : String  = "แจ้งเตือน พี่ไรเดอร์ อยูนอกพื้นที่ เขต{ชื่อ}",
    val pointsJson   : String  = "[]",
    val speechRate   : Float   = 1.0f,
    val volume       : Float   = 1.0f,
    val pitch        : Float   = 1.0f,
    val dingBeforeSpeak : Boolean = false,
    val useCustomTts    : Boolean = false,
    // ข้อความกลุ่ม time/target — ปล่อยว่างไว้ = ใช้ default ของระบบ
    val daySummaryMessage    : String = "", // ข้อความสรุปช่วงเช้า
    val eveningSummaryMessage: String = "", // ข้อความสรุปช่วงเย็น/ตลอดวัน
    val notEnoughTimeMessage : String = "", // เวลาไม่พอถึงเป้า
    val timeoutMessage       : String = ""  // เหลือเวลาน้อยแต่ยังไม่ถึงเป้า
)

object ZoneStore {
    private const val PREF = "notify_zones"
    private const val KEY  = "zones_json"
    private val gson = Gson()

    fun load(ctx: Context): List<SavedZone> = try {
        val json = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY, null)
        if (json != null) gson.fromJson<List<SavedZone>>(json,
            object : TypeToken<List<SavedZone>>() {}.type) else emptyList()
    } catch (_: Exception) { emptyList() }

    fun save(ctx: Context, zones: List<SavedZone>) =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().putString(KEY, gson.toJson(zones)).apply()

    fun upsert(ctx: Context, zone: SavedZone) {
        val list = load(ctx).toMutableList()
        val idx = list.indexOfFirst { it.id == zone.id }
        if (idx >= 0) list[idx] = zone else list.add(zone)
        save(ctx, list)
    }

    fun delete(ctx: Context, id: String) = save(ctx, load(ctx).filter { it.id != id })

    fun getIntervalMinutes(ctx: Context): Int =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getInt("interval_min", 1)

    fun setIntervalMinutes(ctx: Context, min: Int) =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().putInt("interval_min", min).apply()
}

// ─────────────────────────────────────────────────────────────────────────────
// SCHEDULE STORE — Geofence auto start-stop by weekday
// ─────────────────────────────────────────────────────────────────────────────
data class DaySchedule(
    val dayOfWeek    : Int    = 1,   // 1=Mon..7=Sun (Calendar)
    val enabled      : Boolean = false,
    val startMinute  : Int    = 9 * 60,   // 09:00
    val endMinute    : Int    = 18 * 60,  // 18:00
    val pauseStart   : Int?   = 12 * 60, // 12:00
    val pauseEnd     : Int?   = 13 * 60  // 13:00
)

object ScheduleStore {
    private const val PREF = "notify_schedule"
    private const val KEY  = "days_json"
    private val gson = Gson()

    fun load(ctx: Context): List<DaySchedule> = try {
        val json = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY, null)
        if (json != null) gson.fromJson(json, object : TypeToken<List<DaySchedule>>() {}.type)
            ?: emptyList()
        else emptyList()
    } catch (_: Exception) { emptyList() }

    fun save(ctx: Context, list: List<DaySchedule>) =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putString(KEY, gson.toJson(list)).apply()

    /** คืนเวลาทำงานวันนี้ (start,end,pauseStart,pauseEnd) หรือ null ถ้าวันนี้ปิด */
    fun todaySchedule(ctx: Context): Triple<Int, Int, Pair<Int, Int>?>? {
        val cal = Calendar.getInstance()
        val dow = cal.get(Calendar.DAY_OF_WEEK) // 1=Sunday..7=Saturday
        val adjustedDow = if (dow == Calendar.SUNDAY) 7 else dow - 1 // 1=Mon..7=Sun
        val today = load(ctx).find { it.dayOfWeek == adjustedDow && it.enabled } ?: return null
        return Triple(today.startMinute, today.endMinute,
            if (today.pauseStart != null && today.pauseEnd != null) today.pauseStart to today.pauseEnd else null)
    }

    /** ขณะนี้อยู่ในช่วงพักกลางวันหรือไม่ */
    fun isInPauseNow(ctx: Context): Boolean {
        val p = todaySchedule(ctx)?.third ?: return false
        val cal = Calendar.getInstance()
        val nowMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        return nowMin in p.first until p.second
    }

    /** ควร pause /service หรือไม่ (false = ต้องหยุดทำงาน) */
    fun shouldPause(ctx: Context): Boolean {
        val s = todaySchedule(ctx) ?: return false
        val cal = Calendar.getInstance()
        val nowMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        return nowMin !in s.first until s.second
    }
}

// ─────────────────────────────────────────────────────────────────────────────
fun formatMs(ms: Long): String {
    val h = ms / 3_600_000
    val m = (ms % 3_600_000) / 60_000
    val s = (ms % 60_000) / 1_000
    return if (h > 0) "${h}ชม. ${m}น." else "${m}น. ${s}ว."
}

data class TimerCheckpoint(
    val date      : String = "",
    val timer1Ms  : Long   = 0L,
    val timer2Ms  : Long   = 0L,
    val savedAt   : Long   = 0L
)

object TimerCheckpointStore {
    private const val PREF = "timer_checkpoint"
    private val gson = Gson()

    fun save(ctx: android.content.Context, cp: TimerCheckpoint) =
        ctx.getSharedPreferences(PREF, android.content.Context.MODE_PRIVATE)
            .edit().putString("cp", gson.toJson(cp)).apply()

    fun load(ctx: android.content.Context): TimerCheckpoint? = try {
        val json = ctx.getSharedPreferences(PREF, android.content.Context.MODE_PRIVATE)
            .getString("cp", null) ?: return null
        gson.fromJson(json, TimerCheckpoint::class.java)
    } catch (_: Exception) { null }

    fun clear(ctx: android.content.Context) =
        ctx.getSharedPreferences(PREF, android.content.Context.MODE_PRIVATE)
            .edit().remove("cp").apply()

    fun today(ctx: android.content.Context): String =
        java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.getDefault()).format(java.util.Date())
}

data class SessionRecord(
    val id        : String = UUID.randomUUID().toString(),
    val date      : String = "",
    val startTime : String = "",
    val endTime   : String = "",
    val timer1Ms  : Long   = 0L,
    val timer2Ms  : Long   = 0L,
    val inZoneMs  : Long   = 0L,
    val outZoneMs : Long   = 0L
)

object SessionStore {
    private const val PREF = "notify_sessions"
    private const val KEY  = "sessions_json"
    private val gson = Gson()

    fun load(ctx: Context): List<SessionRecord> = try {
        val json = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY, null)
        if (json != null) gson.fromJson<List<SessionRecord>>(json,
            object : TypeToken<List<SessionRecord>>() {}.type) else emptyList()
    } catch (_: Exception) { emptyList() }

    fun save(ctx: Context, list: List<SessionRecord>) =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().putString(KEY, gson.toJson(list)).apply()

    /** upsert by date — ถ้าวันนี้มีแล้วให้สะสมต่อ ไม่สร้างใหม่ */
    fun upsertToday(ctx: Context, record: SessionRecord) {
        val list = load(ctx).toMutableList()
        val idx  = list.indexOfFirst { it.date == record.date }
        if (idx >= 0) {
            val old = list[idx]
            list[idx] = old.copy(
                endTime  = record.endTime,
                timer1Ms = old.timer1Ms + record.timer1Ms,
                timer2Ms = old.timer2Ms + record.timer2Ms,
                inZoneMs = old.inZoneMs + record.inZoneMs,
                outZoneMs= old.outZoneMs + record.outZoneMs
            )
        } else {
            list.add(0, record)
            if (list.size > 90) list.subList(90, list.size).clear()
        }
        save(ctx, list)
    }

    fun todayRecord(ctx: Context): SessionRecord? {
        val today = java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.getDefault()).format(java.util.Date())
        return load(ctx).firstOrNull { it.date == today }
    }

    fun clear(ctx: Context) =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().remove(KEY).apply()
}

// ─────────────────────────────────────────────────────────────────────────────
// StatsHelper — สถิติการใช้งาน
// ─────────────────────────────────────────────────────────────────────────────

data class DailyStat(
    val date      : String = "",
    val timer1Ms  : Long   = 0L,
    val timer2Ms  : Long   = 0L,
    val inZoneMs  : Long   = 0L,
    val outZoneMs : Long   = 0L
)

object StatsHelper {

    /**
     * คำนวณสถิติรายวันจาก SessionStore ย้อนหลังตามจำนวนวันที่กำหนด
     */
    fun computeDailyStats(ctx: Context, days: Int = 30): List<DailyStat> {
        val sessions    = SessionStore.load(ctx)
        val cutoff     = System.currentTimeMillis() - days * 86_400_000L
        val sdf        = java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.getDefault())
        val dateSet    = mutableSetOf<String>()
        var cursor     = java.util.Date(cutoff)
        val cal        = java.util.Calendar.getInstance().apply { time = cursor }
        repeat(days) {
            dateSet.add(sdf.format(cal.time))
            cal.add(java.util.Calendar.DAY_OF_MONTH, 1)
        }

        val map = mutableMapOf<String, DailyStat>()
        dateSet.forEach { d -> map[d] = DailyStat(date = d) }

        sessions.forEach { s ->
            map[s.date]?.let { existing ->
                map[s.date] = existing.copy(
                    timer1Ms  = existing.timer1Ms + s.timer1Ms,
                    timer2Ms  = existing.timer2Ms + s.timer2Ms,
                    inZoneMs  = existing.inZoneMs + s.inZoneMs,
                    outZoneMs = existing.outZoneMs + s.outZoneMs
                )
            }
        }

        // เรียงจากวันล่าสุดไปวันเก่าสุด
        return map.entries
            .sortedByDescending { it.key }
            .map { it.value }
    }

    /**
     * วันที่ติดต่อกันล่าสุดที่มี timer1Ms > 0 (นับจากวันนี้ย้อนหลัง)
     */
    fun getStreak(ctx: Context): Int {
        val sdf    = java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.getDefault())
        val cal    = java.util.Calendar.getInstance()
        val today  = sdf.format(cal.time)
        val stats  = computeDailyStats(ctx, 365).associateBy { it.date }
        var streak = 0

        // เริ่มจากวันนี้ ย้อนหลัง
        var d = today
        while (true) {
            val stat = stats[d]
            if (stat != null && stat.timer1Ms > 0L) {
                streak++
            } else {
                // ถ้าวันนี้ยังไม่มีข้อมูลเลย ถือว่าติดต่อกัน
                if (d == today && stat == null) {
                    streak++
                } else {
                    break
                }
            }
            // เลื่อนวันย้อนหลัง
            cal.time = sdf.parse(d) ?: break
            cal.add(java.util.Calendar.DAY_OF_MONTH, -1)
            d = sdf.format(cal.time)
            // ป้องกัน infinite loop
            if (streak > 365) break
        }
        return streak
    }

    /**
     * ค่าเฉลี่ย 7 วันล่าสุด (timer1Ms, timer2Ms, inZoneMs)
     */
    fun getWeeklyAverages(ctx: Context): Triple<Long, Long, Long> {
        val stats = computeDailyStats(ctx, 7)
        if (stats.isEmpty()) return Triple(0L, 0L, 0L)

        val count = stats.size
        val sum1  = stats.sumOf { it.timer1Ms }
        val sum2  = stats.sumOf { it.timer2Ms }
        val sumZ  = stats.sumOf { it.inZoneMs }
        return Triple(sum1 / count, sum2 / count, sumZ / count)
    }

    /**
     * คำนวณเปอร์เซ็นต์ achievement จากเวลาปัจจุบันเทียบกับเป้าหมาย
     */
    fun getAchievementPercent(timerMs: Long, targetMs: Long): Float {
        if (targetMs <= 0L) return 0f
        return ((timerMs.toFloat() / targetMs.toFloat()) * 100f).coerceIn(0f, 100f)
    }
}


// ─────────────────────────────────────────────────────────────────────────────

// ─────────────────────────────────────────────────────────────────────────────
// MASTER TTS SETTINGS — ใช้เป็น default สำหรับทุกการพูด
// ─────────────────────────────────────────────────────────────────────────────
data class MasterTtsSettings(
    val speechRate      : Float   = 1.0f,
    val volume          : Float   = 1.0f,
    val pitch           : Float   = 1.0f,
    val dingBeforeSpeak : Boolean = false,
    val enableCustomTts : Boolean = true
)

object MasterTtsStore {
    private const val KEY = "tts_master"
    private const val PREF = "hello_prefs"
    private val gson = Gson()

    fun load(ctx: android.content.Context): MasterTtsSettings = try {
        val json = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY, null)
        if (json != null) gson.fromJson(json, MasterTtsSettings::class.java) else MasterTtsSettings()
    } catch (_: Exception) { MasterTtsSettings() }

    fun save(ctx: android.content.Context, s: MasterTtsSettings) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putString(KEY, gson.toJson(s)).apply()
    }
}

enum class VAppTab { HOME, SEARCH, INSTALLED, PROFILE, SETTINGS }
