package hello.notify

import android.app.*
import android.content.*
import android.os.*
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.core.app.NotificationCompat
import android.widget.RemoteViews
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

class TTSForegroundService : Service() {

    companion object {
        const val ACTION_SPEAK  = "hello.notify.SPEAK"
        const val ACTION_REINIT = "hello.notify.REINIT"
        const val EXTRA_TEXT    = "text"
        const val EXTRA_RULE_ID = "rule_id"
        const val CHANNEL_ID    = "notify_tts_channel"
        const val NOTIF_ID      = 1
        private const val TAG   = "TTS"

        fun speak(ctx: Context, text: String, rule: hello.notify.UserRule? = null) {
            ctx.startService(Intent(ctx, TTSForegroundService::class.java).apply {
                action = ACTION_SPEAK
                putExtra(EXTRA_TEXT, text)
                rule?.let { putExtra(EXTRA_RULE_ID, it.id) }
            })
        }

        fun reinit(ctx: Context) {
            Log.d(TAG, "reinit() called from UI")
            ctx.startService(Intent(ctx, TTSForegroundService::class.java).apply {
                action = ACTION_REINIT
            })
        }
    }

    private var currentRule: hello.notify.UserRule? = null

    private fun applySettings(rule: hello.notify.UserRule?) {
        currentRule = rule
        val tts = this.tts ?: return
        tts.setSpeechRate(rule?.speechRate ?: 1.0f)
        // pitch/volume ผูกกับ utterance parameter แทน
        // จะปรับได้ตอน speak โดยใช้ Param
    }

    private fun playDing(ctx: Context) {
        val ring = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION)
        val mp = android.media.MediaPlayer()
        try {
            mp.setDataSource(ctx, ring)
            mp.setAudioAttributes(android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build())
            mp.setOnCompletionListener { it.release() }
            mp.setOnErrorListener { player, _, _ -> player.release(); true }
            mp.setVolume(1.0f, 1.0f)
            mp.prepare()
            mp.start()
        } catch (e: Exception) {
            Log.w(TAG, "playDing failed: $e")
        }
    }

    private var tts: TextToSpeech? = null
    private val ttsReady  = AtomicBoolean(false)
    private val reiniting = AtomicBoolean(false)
    private val handler   = Handler(Looper.getMainLooper())
    private val pending   = mutableListOf<String>()

    override fun onCreate() {
        super.onCreate()
        createChannel()
        startForeground(NOTIF_ID, buildNotif("Starting…"))
        TTSBus.appContext = applicationContext
        TTSBus.onSpeak = { text, rule -> applySettings(rule); if (ttsReady.get()) doSpeak(text) else pending.add(text) }
        initTTS()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.d(TAG, "onStartCommand action=${intent?.action}")
        when (intent?.action) {
            ACTION_SPEAK -> {
                val text = intent.getStringExtra(EXTRA_TEXT) ?: return START_STICKY
                val ruleId = intent.getStringExtra(EXTRA_RULE_ID)
                val ctx = applicationContext
                val rule = if (ruleId != null) {
                    RuleStore.load(ctx).find { it.id == ruleId }
                } else null
                applySettings(rule)
                val shouldDing = rule?.dingBeforeSpeak ?: false
                if (shouldDing) playDing(ctx)
                if (ttsReady.get()) doSpeak(text) else pending.add(text)
            }
            ACTION_REINIT -> {
                LogBus.log("ผู้ใช้งาน รีสตาร์ท [TTS]")
                scheduleReinit(0)
            }
        }
        return START_STICKY
    }

    override fun onDestroy() { TTSBus.onSpeak = null; shutdownTTS(); super.onDestroy() }
    override fun onBind(i: Intent?): IBinder? = null

    // ── init ──────────────────────────────────────────────────────────────────

    private fun initTTS(delayMs: Long = 0) {
        if (reiniting.getAndSet(true)) { Log.d(TAG, "initTTS skipped — already reiniting"); return }
        handler.postDelayed({
            Log.d(TAG, "initTTS() start")
            shutdownTTS()
            tts = TextToSpeech(this) { status ->
                reiniting.set(false)
                Log.d(TAG, "TTS callback status=$status")
                if (status == TextToSpeech.SUCCESS) {
                    val res = tts?.setLanguage(Locale("th", "TH"))
                    Log.d(TAG, "setLanguage result=$res")
                    if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                        tts?.setLanguage(Locale.getDefault())
                        Log.d(TAG, "fallback locale")
                    }
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(id: String?) {}
                        override fun onDone(id: String?)  {}
                        override fun onError(id: String?) { scheduleReinit() }
                        @Deprecated("legacy")
                        override fun onError(id: String?, code: Int) { scheduleReinit() }
                    })
                    ttsReady.set(true)
                    
                    LogBus.log("[TTS] ready — flush ${pending.size} items")
                    pending.toList().also { pending.clear() }.forEach { doSpeak(it) }
                } else {
                    Log.e(TAG, "TTS init FAILED status=$status")
                    updateNotif("TTS error — retry…")
                    scheduleReinit(5000)
                }
            }
        }, delayMs)
    }

    private fun shutdownTTS() {
        ttsReady.set(false)
        try { tts?.stop(); tts?.shutdown() } catch (_: Exception) {}
        tts = null
    }

    private fun scheduleReinit(delayMs: Long = 1000) {
        ttsReady.set(false)
        reiniting.set(false)
        handler.postDelayed({ initTTS() }, delayMs)
    }

    // ── speak ─────────────────────────────────────────────────────────────────

    private fun doSpeak(text: String) {
        if (currentRule?.dingBeforeSpeak == true) playDing(this)
        tts?.setPitch(currentRule?.pitch ?: 1.0f)
        val params = android.os.Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, currentRule?.volume ?: 1.0f)
        }
        val r = tts?.speak(text, TextToSpeech.QUEUE_ADD, params, "utt_${System.currentTimeMillis()}")
        if (r == TextToSpeech.ERROR) {
            Log.w(TAG, "speak() ERROR — reinit")
            pending.add(0, text)
            scheduleReinit()
        }
    }

    // ── notification ──────────────────────────────────────────────────────────

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CHANNEL_ID, "Hello Notify", NotificationManager.IMPORTANCE_LOW)
            ch.description = "Service Running"
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(ch)
        }
    }

    private fun buildNotif(status: String): Notification {
        val pi = PendingIntent.getActivity(this, 0,
            packageManager.getLaunchIntentForPackage(packageName), PendingIntent.FLAG_IMMUTABLE)
        val full = RemoteViews(packageName, R.layout.noti_panel).apply {
            setTextViewText(R.id.noti_title, "Hello Notify")
            setTextViewText(R.id.noti_body, status)
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentIntent(pi)
            .setCustomContentView(full)
            .setCustomBigContentView(full)
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun updateNotif(status: String) {
        getSystemService(NotificationManager::class.java)?.notify(NOTIF_ID, buildNotif(status))
        LogBus.log("[TTS] $status")
    }
}